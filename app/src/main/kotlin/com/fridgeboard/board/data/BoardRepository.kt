package com.fridgeboard.board.data

import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.sync.SyncEngine
import com.fridgeboard.sync.SyncStatus
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Singleton
class BoardRepository @Inject constructor(
    private val webSocketTransport: WebSocketTransport,
    private val houseRepository: HouseRepository,
) {
    private val syncEngine = SyncEngine(clientId = UUID.randomUUID().toString(), transport = webSocketTransport)

    val state: StateFlow<BoardState> = syncEngine.visibleBoard
    val rejections: Flow<RejectionReason> = syncEngine.rejections
    val connectionState: StateFlow<ConnectionState> = webSocketTransport.connectionState
    val syncStatus: StateFlow<SyncStatus> = syncEngine.status

    suspend fun submit(operation: BoardOperation): RejectionReason? = syncEngine.submit(operation)

    suspend fun connectAndWaitUntilClosed() {
        val membership = houseRepository.membership.filterNotNull().first()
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
}
