package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.FakeBoardRepository
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.protocol.ServerMessage
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val HOUSE_ID = "house-1"
private const val SLOW_HOUSE_ID = "slow-house"

class HouseRoomRegistryTest {
    private val boardRepository = FakeBoardRepository()
    private val registry = HouseRoomRegistry(boardRepository)

    @Test
    fun `phones of the same house share one HouseRoom`() = runTest {
        val annaHouseRoom = registry.join("anna", member("anna", HOUSE_ID), 0, newOutbox()) {}
        val benHouseRoom = registry.join("ben", member("ben", HOUSE_ID), 0, newOutbox()) {}

        assertSame(annaHouseRoom, benHouseRoom)
    }

    @Test
    fun `slow loading house does not block another house`() = runTest {
        val slowLoading = CompletableDeferred<Unit>()
        boardRepository.pauseLoadingByHouse[SLOW_HOUSE_ID] = slowLoading
        val slowJoin = launch { registry.join("anna", member("anna", SLOW_HOUSE_ID), 0, newOutbox()) {} }
        runCurrent()

        val benOutbox = newOutbox()
        registry.join("ben", member("ben", HOUSE_ID), 0, benOutbox) {}

        assertIs<ServerMessage.Snapshot>(benOutbox.tryReceive().getOrNull())
        assertTrue(slowJoin.isActive)
        slowLoading.complete(Unit)
    }

    @Test
    fun `HouseRoom stays while another phone is still connected`() = runTest {
        val annaOutbox = newOutbox()
        val annaHouseRoom = registry.join("anna", member("anna", HOUSE_ID), 0, annaOutbox) {}
        registry.join("ben", member("ben", HOUSE_ID), 0, newOutbox()) {}

        registry.leave(HOUSE_ID, "anna", annaOutbox)
        val carlHouseRoom = registry.join("carl", member("carl", HOUSE_ID), 0, newOutbox()) {}

        assertSame(annaHouseRoom, carlHouseRoom)
    }

    @Test
    fun `HouseRoom is removed when the last phone leaves`() = runTest {
        val annaOutbox = newOutbox()
        val firstHouseRoom = registry.join("anna", member("anna", HOUSE_ID), 0, annaOutbox) {}

        registry.leave(HOUSE_ID, "anna", annaOutbox)
        val secondHouseRoom = registry.join("anna", member("anna", HOUSE_ID), 0, newOutbox()) {}

        assertNotSame(firstHouseRoom, secondHouseRoom)
    }

    private fun member(name: String, houseId: String) =
        Member(id = "$name-member", houseId = houseId, displayName = name)

    private fun newOutbox() = Channel<ServerMessage>(Channel.UNLIMITED)
}
