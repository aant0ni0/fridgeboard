package com.fridgeboard.board.data

import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.house.data.HouseResult
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.ProtocolErrorCode
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.SyncTimings
import com.fridgeboard.sync.Rejection
import com.fridgeboard.sync.SyncEngine
import com.fridgeboard.sync.SyncStatus
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Singleton
class BoardRepository @Inject constructor(
    private val webSocketTransport: WebSocketTransport,
    private val houseRepository: HouseRepository,
    private val boardLocalDataSource: BoardLocalDataSource,
    private val syncEngine: SyncEngine,
) {
    private var isSavedBoardRestored = false

    // Taken when connecting, not read from the membership flow, which comes from a file and would hold back every
    // update of the board until it is read. Without a connection nobody's locks are known, so null shows no names.
    private val connectedMemberId = MutableStateFlow<String?>(null)

    // Set when the server refuses this version of the app; it stays until the app is updated and restarted (D72).
    private val mutableIsUpdateRequired = MutableStateFlow(false)
    val isUpdateRequired: StateFlow<Boolean> = mutableIsUpdateRequired.asStateFlow()

    val state: StateFlow<BoardState> = syncEngine.visibleBoard
    val rejections: Flow<Rejection> = syncEngine.rejections
    val connectionState: StateFlow<ConnectionState> = webSocketTransport.connectionState
    val syncStatus: StateFlow<SyncStatus> = syncEngine.status

    val lockDenials: Flow<ServerMessage.LockDenied> = syncEngine.lockDenials
    val strokesBeingDrawn: StateFlow<Map<String, List<Stroke>>> = syncEngine.strokesBeingDrawn
    val lockGrants: Flow<String> = syncEngine.lockGrants

    val onlineNames: Flow<List<String>> = syncEngine.collaboration.map { collaboration ->
        collaboration.onlineMembers.map { member -> member.displayName }
    }

    val cardUserNames: Flow<Map<String, List<String>>> = combine(
        syncEngine.collaboration,
        connectedMemberId,
    ) { collaboration, memberId ->
        collaboration.cardUserNamesSeenBy(memberId)
    }

    suspend fun submit(operation: BoardOperation): RejectionReason? = syncEngine.submit(operation)

    suspend fun acquireLock(cardId: String, purpose: LockPurpose) = syncEngine.acquireLock(cardId, purpose)

    suspend fun renewLocks() = syncEngine.renewLocks()

    suspend fun releaseLock(cardId: String) = syncEngine.releaseLock(cardId)

    suspend fun dragCard(cardId: String, x: Float, y: Float) = syncEngine.dragCard(cardId, x, y)

    suspend fun sendStrokeProgress(
        cardId: String,
        strokeId: String,
        points: List<StrokePoint>,
        color: StrokeColor,
        width: Float,
    ) = syncEngine.sendStrokeProgress(cardId, strokeId, points, color, width)

    suspend fun hasRequestedLock(cardId: String): Boolean = syncEngine.hasRequestedLock(cardId)

    suspend fun hasRequestedAnyLock(): Boolean = syncEngine.hasRequestedAnyLock()

    suspend fun connectAndWaitUntilClosed() {
        val membership = houseRepository.membership.filterNotNull().first()
        restoreSavedBoardOnce(membership.houseId)
        connectedMemberId.value = membership.memberId
        try {
            webSocketTransport.connectAndWaitUntilClosed(
                token = membership.token,
                onConnected = { syncEngine.onConnected() },
                onMessage = { message ->
                    rememberIfUpdateRequired(message)
                    syncEngine.receive(message)
                },
            )
        } finally {
            withContext(NonCancellable) {
                syncEngine.onDisconnected()
            }
        }
    }

    // Saving follows the membership, so after leaving a house nothing more is saved for it (D58).
    @OptIn(FlowPreview::class)
    suspend fun keepSavingConfirmedChanges() {
        houseRepository.membership.collectLatest { membership ->
            if (membership == null) return@collectLatest
            syncEngine.confirmedSnapshot
                .drop(1)
                .debounce(SyncTimings.SNAPSHOT_SAVE_DELAY)
                .collect { snapshot -> boardLocalDataSource.save(snapshot, membership.houseId) }
        }
    }

    // The membership goes first, so the connection is not opened again for this house; then nothing of the
    // house's board stays on the phone (D58).
    // Not cancellable: closing the app while leaving cancels the ViewModel's scope, which would otherwise stop
    // the cleaning half way.
    suspend fun leaveHouse(): HouseResult<Unit> = withContext(NonCancellable) {
        val result = houseRepository.leaveHouse()
        if (result is HouseResult.Failure) return@withContext result

        webSocketTransport.disconnect()
        syncEngine.clear()
        boardLocalDataSource.clear()
        connectedMemberId.value = null
        isSavedBoardRestored = false
        result
    }

    private fun rememberIfUpdateRequired(message: ServerMessage) {
        if (message !is ServerMessage.Error) return
        if (message.code != ProtocolErrorCode.UPDATE_REQUIRED) return
        mutableIsUpdateRequired.value = true
    }

    private suspend fun restoreSavedBoardOnce(houseId: String) {
        if (isSavedBoardRestored) return

        val savedSnapshot = boardLocalDataSource.load(houseId)
        syncEngine.restore(savedSnapshot)
        isSavedBoardRestored = true
    }
}
