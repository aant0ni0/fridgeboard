package com.fridgeboard.board.data

import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.SyncTimings
import com.fridgeboard.sync.SyncEngine
import com.fridgeboard.sync.SyncStatus
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Singleton
class BoardRepository @Inject constructor(
    private val webSocketTransport: WebSocketTransport,
    private val houseRepository: HouseRepository,
    private val boardLocalDataSource: BoardLocalDataSource,
) {
    private val syncEngine = SyncEngine(clientId = UUID.randomUUID().toString(), transport = webSocketTransport)
    private var isSavedBoardRestored = false

    val state: StateFlow<BoardState> = syncEngine.visibleBoard
    val rejections: Flow<RejectionReason> = syncEngine.rejections
    val connectionState: StateFlow<ConnectionState> = webSocketTransport.connectionState
    val syncStatus: StateFlow<SyncStatus> = syncEngine.status

    val lockDenials: Flow<ServerMessage.LockDenied> = syncEngine.lockDenials

    suspend fun submit(operation: BoardOperation): RejectionReason? = syncEngine.submit(operation)

    suspend fun acquireLock(cardId: String, purpose: LockPurpose) = syncEngine.acquireLock(cardId, purpose)

    suspend fun renewLocks() = syncEngine.renewLocks()

    suspend fun releaseLock(cardId: String) = syncEngine.releaseLock(cardId)

    suspend fun dragCard(cardId: String, x: Float, y: Float) = syncEngine.dragCard(cardId, x, y)

    suspend fun hasRequestedLock(cardId: String): Boolean = syncEngine.hasRequestedLock(cardId)

    suspend fun hasRequestedAnyLock(): Boolean = syncEngine.hasRequestedAnyLock()

    suspend fun connectAndWaitUntilClosed() {
        val membership = houseRepository.membership.filterNotNull().first()
        restoreSavedBoardOnce(membership.houseId)
        try {
            webSocketTransport.connectAndWaitUntilClosed(
                token = membership.token,
                onConnected = { syncEngine.onConnected() },
                onMessage = { message -> syncEngine.receive(message) },
            )
        } finally {
            withContext(NonCancellable) {
                syncEngine.onDisconnected()
            }
        }
    }

    @OptIn(FlowPreview::class)
    suspend fun keepSavingConfirmedChanges() {
        val membership = houseRepository.membership.filterNotNull().first()
        syncEngine.confirmedSnapshot
            .drop(1)
            .debounce(SyncTimings.SNAPSHOT_SAVE_DELAY)
            .collect { snapshot -> boardLocalDataSource.save(snapshot, membership.houseId) }
    }

    private suspend fun restoreSavedBoardOnce(houseId: String) {
        if (isSavedBoardRestored) return

        val savedSnapshot = boardLocalDataSource.load(houseId)
        syncEngine.restore(savedSnapshot)
        isSavedBoardRestored = true
    }
}
