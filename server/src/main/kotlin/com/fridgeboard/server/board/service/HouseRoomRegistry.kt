package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.BoardRepository
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.protocol.ServerMessage
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HouseRoomRegistry(private val boardRepository: BoardRepository) {
    private val lockByHouseId = ConcurrentHashMap<String, Mutex>()
    private val houseRoomByHouseId = ConcurrentHashMap<String, HouseRoom>()

    suspend fun join(
        clientId: String,
        member: Member,
        lastKnownSequenceNumber: Long,
        outbox: SendChannel<ServerMessage>,
        disconnect: () -> Unit,
    ): HouseRoom {
        val houseId = member.houseId
        lockFor(houseId).withLock {
            val houseRoom = houseRoomByHouseId.getOrPut(houseId) { HouseRoom.load(houseId, boardRepository) }
            houseRoom.join(clientId, member, lastKnownSequenceNumber, outbox, disconnect)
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
