package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.BoardRepository
import com.fridgeboard.shared.protocol.ServerMessage
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HouseRoomRegistry(private val boardRepository: BoardRepository) {
    private val lockByHouseId = ConcurrentHashMap<String, Mutex>()
    private val houseRoomByHouseId = ConcurrentHashMap<String, HouseRoom>()

    suspend fun join(
        houseId: String,
        clientId: String,
        lastKnownSequenceNumber: Long,
        outbox: SendChannel<ServerMessage>,
        disconnect: () -> Unit,
    ): HouseRoom {
        lockFor(houseId).withLock {
            val houseRoom = houseRoomByHouseId.getOrPut(houseId) { HouseRoom.load(houseId, boardRepository) }
            houseRoom.join(clientId, lastKnownSequenceNumber, outbox, disconnect)
            return houseRoom
        }
    }

    suspend fun leave(houseId: String, clientId: String, outbox: SendChannel<ServerMessage>) {
        lockFor(houseId).withLock {
            val houseRoom = houseRoomByHouseId[houseId] ?: return
            houseRoom.leave(clientId, outbox)
            if (!houseRoom.hasConnections()) {
                houseRoomByHouseId.remove(houseId)
            }
        }
    }

    suspend fun removeExpiredLocks() {
        for (houseRoom in houseRoomByHouseId.values) {
            houseRoom.removeExpiredLocks()
        }
    }

    private fun lockFor(houseId: String): Mutex = lockByHouseId.computeIfAbsent(houseId) { Mutex() }
}
