package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.FakeBoardRepository
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.ServerMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val HOUSE_ID = "house-1"

class HouseRoomTest {
    private val boardRepository = FakeBoardRepository()

    @Test
    fun `accepted change reaches everyone with the next sequence number`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")

        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))

        val expected = ServerMessage.OperationAccepted(
            sequenceNumber = 1,
            clientId = "anna",
            mutationId = 1,
            operation = addCard(mutationId = 1, cardId = "milk").operation,
        )
        assertEquals(listOf(expected), annaOutbox.receivedMessages())
        assertEquals(listOf(expected), benOutbox.receivedMessages())
    }

    @Test
    fun `rejected change goes only to its author`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")

        room.receive("anna", ClientMessage.Mutation(mutationId = 1, operation = BoardOperation.DeleteCard("missing")))

        val expected = ServerMessage.MutationRejected(mutationId = 1, reason = RejectionReason.NOT_FOUND)
        assertEquals(listOf<ServerMessage>(expected), annaOutbox.receivedMessages())
        assertEquals(emptyList(), benOutbox.receivedMessages())
    }

    @Test
    fun `change sent twice is applied once`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")

        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))
        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))

        assertEquals(1, annaOutbox.receivedMessages().size)
        assertEquals(1, boardRepository.loadOperationsAfter(HOUSE_ID, sequenceNumber = 0).size)
    }

    @Test
    fun `change that cannot be saved is not applied and not sent`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        boardRepository.isSaveFailing = true

        assertFails {
            room.receive("anna", addCard(mutationId = 1, cardId = "milk"))
        }
        assertEquals(emptyList(), annaOutbox.receivedMessages())

        boardRepository.isSaveFailing = false
        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))
        val accepted = assertIs<ServerMessage.OperationAccepted>(annaOutbox.receivedMessages().single())
        assertEquals(1, accepted.sequenceNumber)
    }

    @Test
    fun `change saved while its phone disconnects is still remembered`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val savingCanFinish = CompletableDeferred<Unit>()
        boardRepository.pauseAfterSaving = savingCanFinish

        val receiving = launch { room.receive("anna", addCard(mutationId = 1, cardId = "milk")) }
        runCurrent()
        receiving.cancel()
        savingCanFinish.complete(Unit)
        receiving.join()

        boardRepository.pauseAfterSaving = null
        room.receive("anna", addCard(mutationId = 2, cardId = "eggs"))
        val sequenceNumbers = annaOutbox.receivedMessages().map { message ->
            assertIs<ServerMessage.OperationAccepted>(message).sequenceNumber
        }
        assertEquals(listOf(1L, 2L), sequenceNumbers)
    }

    @Test
    fun `phone that was away gets the changes it missed`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        joinedOutbox(room, clientId = "anna")
        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))
        room.receive("anna", addCard(mutationId = 2, cardId = "eggs"))

        val benOutbox = Channel<ServerMessage>(Channel.UNLIMITED)
        room.join("ben", lastKnownSequenceNumber = 1, outbox = benOutbox, disconnect = {})

        val catchUp = assertIs<ServerMessage.CatchUp>(benOutbox.receivedMessages().single())
        val missedSequenceNumbers = catchUp.operations.map { sequencedOperation -> sequencedOperation.sequenceNumber }
        assertEquals(listOf(2L), missedSequenceNumbers)
    }

    @Test
    fun `new phone gets the whole board`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        joinedOutbox(room, clientId = "anna")
        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))

        val benOutbox = Channel<ServerMessage>(Channel.UNLIMITED)
        room.join("ben", lastKnownSequenceNumber = 0, outbox = benOutbox, disconnect = {})

        val snapshot = assertIs<ServerMessage.Snapshot>(benOutbox.receivedMessages().single())
        assertEquals(1, snapshot.sequenceNumber)
        assertEquals(listOf("milk"), snapshot.board.cards.map { card -> card.id })
    }

    @Test
    fun `room loaded after a restart continues numbering and still skips duplicates`() = runTest {
        val firstRoom = HouseRoom.load(HOUSE_ID, boardRepository)
        joinedOutbox(firstRoom, clientId = "anna")
        firstRoom.receive("anna", addCard(mutationId = 1, cardId = "milk"))

        val roomAfterRestart = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(roomAfterRestart, clientId = "anna")
        roomAfterRestart.receive("anna", addCard(mutationId = 1, cardId = "milk"))
        roomAfterRestart.receive("anna", addCard(mutationId = 2, cardId = "eggs"))

        val accepted = assertIs<ServerMessage.OperationAccepted>(annaOutbox.receivedMessages().single())
        assertEquals(2, accepted.sequenceNumber)
    }

    @Test
    fun `room loaded after a restart keeps the cards`() = runTest {
        val firstRoom = HouseRoom.load(HOUSE_ID, boardRepository)
        joinedOutbox(firstRoom, clientId = "anna")
        firstRoom.receive("anna", addCard(mutationId = 1, cardId = "milk"))

        val roomAfterRestart = HouseRoom.load(HOUSE_ID, boardRepository)
        val benOutbox = Channel<ServerMessage>(Channel.UNLIMITED)
        roomAfterRestart.join("ben", lastKnownSequenceNumber = 0, outbox = benOutbox, disconnect = {})

        val snapshot = assertIs<ServerMessage.Snapshot>(benOutbox.receivedMessages().single())
        assertEquals(listOf("milk"), snapshot.board.cards.map { card -> card.id })
    }

    @Test
    fun `phone with a full outbox is disconnected and the others still get changes`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val slowOutbox = Channel<ServerMessage>(capacity = 1)
        var disconnected = false
        room.join("slow", lastKnownSequenceNumber = 0, outbox = slowOutbox, disconnect = { disconnected = true })

        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))

        assertTrue(disconnected)
        slowOutbox.receive() // the snapshot sent when the phone joined
        assertTrue(slowOutbox.receiveCatching().isClosed)
        assertEquals(1, annaOutbox.receivedMessages().size)
    }

    @Test
    fun `old connection leaving does not remove the new connection`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val oldOutbox = Channel<ServerMessage>(capacity = 1)
        var oldDisconnected = false
        room.join("anna", 0, oldOutbox, disconnect = { oldDisconnected = true })
        val newOutbox = joinedOutbox(room, clientId = "anna")

        room.leave("anna", oldOutbox)
        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))

        assertTrue(oldDisconnected)
        assertIs<ServerMessage.OperationAccepted>(newOutbox.receivedMessages().single())
    }

    @Test
    fun `change from a phone that is no longer connected is ignored`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val benOutbox = Channel<ServerMessage>(Channel.UNLIMITED)
        room.join("ben", lastKnownSequenceNumber = 0, outbox = benOutbox, disconnect = {})
        room.leave("ben", benOutbox)

        room.receive("ben", addCard(mutationId = 1, cardId = "milk"))

        assertEquals(emptyList(), annaOutbox.receivedMessages())
        assertEquals(emptyList(), boardRepository.loadOperationsAfter(HOUSE_ID, sequenceNumber = 0))
    }

    @Test
    fun `full board rejects a new card`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        for (cardNumber in 1..BoardRules.MAX_CARDS) {
            room.receive("anna", addCard(mutationId = cardNumber.toLong(), cardId = "card-$cardNumber"))
        }
        annaOutbox.receivedMessages()

        room.receive("anna", addCard(mutationId = 100, cardId = "one-too-many"))

        val rejection = assertIs<ServerMessage.MutationRejected>(annaOutbox.receivedMessages().single())
        assertEquals(RejectionReason.CARD_LIMIT, rejection.reason)
    }

    // Joins as a phone that is up to date, and drops the catch-up message so tests see only new changes.
    private suspend fun joinedOutbox(room: HouseRoom, clientId: String): ReceiveChannel<ServerMessage> {
        val outbox = Channel<ServerMessage>(Channel.UNLIMITED)
        room.join(clientId, lastKnownSequenceNumber = 0, outbox = outbox, disconnect = {})
        outbox.receivedMessages()
        return outbox
    }

    private fun addCard(mutationId: Long, cardId: String) = ClientMessage.Mutation(
        mutationId = mutationId,
        operation = BoardOperation.AddCard(cardId, CardType.TEXT, x = 0f, y = 0f, color = CardColor.YELLOW),
    )
}

private fun ReceiveChannel<ServerMessage>.receivedMessages(): List<ServerMessage> {
    val messages = mutableListOf<ServerMessage>()
    while (true) {
        val message = tryReceive().getOrNull() ?: return messages
        messages.add(message)
    }
}
