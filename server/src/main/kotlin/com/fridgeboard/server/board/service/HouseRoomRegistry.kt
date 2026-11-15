package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.BoardRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HouseRoomRegistry(private val boardRepository: BoardRepository) {
    private val mutex = Mutex()
    private val roomByHouse = mutableMapOf<String, HouseRoom>()

    suspend fun roomFor(houseId: String): HouseRoom {
        mutex.withLock {
            val existingRoom = roomByHouse[houseId]
            if (existingRoom != null) return existingRoom

            val loadedRoom = HouseRoom.load(houseId, boardRepository)
            roomByHouse[houseId] = loadedRoom
            return loadedRoom
        }
    }
}
