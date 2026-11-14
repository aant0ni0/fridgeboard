package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.OperationRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HouseRoomRegistry(private val operationRepository: OperationRepository) {
    private val mutex = Mutex()
    private val roomByHouse = mutableMapOf<String, HouseRoom>()

    suspend fun roomFor(houseId: String): HouseRoom {
        mutex.withLock {
            val existingRoom = roomByHouse[houseId]
            if (existingRoom != null) return existingRoom

            val loadedRoom = HouseRoom.load(houseId, operationRepository)
            roomByHouse[houseId] = loadedRoom
            return loadedRoom
        }
    }
}
