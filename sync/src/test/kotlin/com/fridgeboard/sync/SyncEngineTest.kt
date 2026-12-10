package com.fridgeboard.sync

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.HeldLock
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.OnlineMember
import com.fridgeboard.shared.protocol.PROTOCOL_VERSION
import com.fridgeboard.shared.protocol.SequencedOperation
import com.fridgeboard.shared.protocol.ServerMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

private const val CLIENT_ID = "anna"
private const val OTHER_CLIENT_ID = "ben"

class SyncEngineTest {
    private val transport = RecordingTransport()
    private val engine = SyncEngine(CLIENT_ID, transport)

    @Test
    fun `submitted change shows on the board at once and is sent to the server`() = runTest {
        engine.onConnected()
        transport.sentMessages.clear()

        val rejectionReason = engine.submit(addCard("milk"))

        assertNull(rejectionReason)
        assertEquals(listOf("milk"), visibleCardIds())
        assertEquals(listOf<ClientMessage>(ClientMessage.Mutation(1, addCard("milk"))), transport.sentMessages)
    }

    @Test
    fun `change made before hello waits and is sent right after it`() = runTest {
        engine.submit(addCard("milk"))
        assertEquals(emptyList(), transport.sentMessages)

        engine.onConnected()

        val expected = listOf(
            ClientMessage.Hello(CLIENT_ID, 0, PROTOCOL_VERSION),
            ClientMessage.Mutation(1, addCard("milk")),
        )
        assertEquals(expected, transport.sentMessages)
    }

    @Test
    fun `status counts pending changes until the server confirms them`() = runTest {
        engine.submit(addCard("milk"))
        assertEquals(SyncStatus(lastSequenceNumber = 0, pendingMutationCount = 1), engine.status.value)

        engine.receive(accepted(sequenceNumber = 5, CLIENT_ID, mutationId = 1, addCard("milk")))

        assertEquals(SyncStatus(lastSequenceNumber = 5, pendingMutationCount = 0), engine.status.value)
    }

    @Test
    fun `clearing after leaving the house forgets the board, the pending changes and the locks`() = runTest {
        engine.receive(accepted(sequenceNumber = 5, "other-phone", mutationId = 1, addCard("milk")))
        engine.submit(addCard("bread"))
        engine.acquireLock("milk", LockPurpose.EDIT_TEXT)

        engine.clear()
        engine.onConnected()

        assertEquals(emptyList(), visibleCardIds())
        assertEquals(
            SyncStatus(lastSequenceNumber = 0, pendingMutationCount = 0, isConnected = true),
            engine.status.value,
        )
        assertEquals(listOf<ClientMessage>(ClientMessage.Hello(CLIENT_ID, 0, PROTOCOL_VERSION)), transport.sentMessages)
    }

    @Test
    fun `change made after the connection is lost is not sent`() = runTest {
        engine.onConnected()
        engine.onDisconnected()
        transport.sentMessages.clear()

        engine.submit(addCard("milk"))

        assertEquals(emptyList(), transport.sentMessages)
        assertEquals(listOf("milk"), visibleCardIds())
    }

    @Test
    fun `change that breaks the rules is refused at once and not sent`() = runTest {
        val rejectionReason = engine.submit(BoardOperation.DeleteCard("missing"))

        assertEquals(RejectionReason.NOT_FOUND, rejectionReason)
        assertEquals(emptyList(), transport.sentMessages)
    }

    @Test
    fun `change from another phone appears on the board`() = runTest {
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("eggs")))

        assertEquals(listOf("eggs"), visibleCardIds())
    }

    @Test
    fun `own change confirmed by the server is no longer pending`() = runTest {
        engine.submit(addCard("milk"))
        engine.receive(accepted(sequenceNumber = 1, CLIENT_ID, mutationId = 1, addCard("milk")))

        engine.receive(accepted(sequenceNumber = 2, OTHER_CLIENT_ID, mutationId = 1, BoardOperation.DeleteCard("milk")))

        assertEquals(emptyList(), visibleCardIds())
    }

    @Test
    fun `rejected change disappears and the reason is reported`() = runTest {
        val rejections = collectedFrom(engine.rejections)
        engine.submit(addCard("milk"))

        engine.receive(ServerMessage.MutationRejected(mutationId = 1, reason = RejectionReason.CARD_LIMIT))

        assertEquals(emptyList(), visibleCardIds())
        assertEquals(listOf(Rejection(RejectionReason.CARD_LIMIT, cardId = "milk")), rejections)
    }

    @Test
    fun `pending move stays on top of a move from another phone`() = runTest {
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("milk")))
        engine.submit(BoardOperation.MoveCard("milk", x = 300f, y = 300f))

        engine.receive(
            accepted(
                sequenceNumber = 2,
                OTHER_CLIENT_ID,
                mutationId = 2,
                BoardOperation.MoveCard("milk", x = 500f, y = 500f),
            ),
        )

        val card = visibleCard("milk")
        assertEquals(300f, card.x)
        assertEquals(300f, card.y)
    }

    @Test
    fun `pending change to a card deleted by another phone is hidden`() = runTest {
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("milk")))
        engine.submit(BoardOperation.MoveCard("milk", x = 300f, y = 300f))

        engine.receive(accepted(sequenceNumber = 2, OTHER_CLIENT_ID, mutationId = 2, BoardOperation.DeleteCard("milk")))

        assertEquals(emptyList(), visibleCardIds())
    }

    @Test
    fun `phone says hello with the last sequence number it knows`() = runTest {
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("eggs")))

        engine.onConnected()

        assertEquals(
            listOf<ClientMessage>(ClientMessage.Hello(CLIENT_ID, lastSequenceNumber = 1, PROTOCOL_VERSION)),
            transport.sentMessages,
        )
    }

    @Test
    fun `pending changes are sent again right after hello and in order`() = runTest {
        engine.submit(addCard("milk"))
        engine.submit(addCard("eggs"))
        transport.sentMessages.clear()

        engine.onConnected()

        val expected = listOf(
            ClientMessage.Hello(CLIENT_ID, lastSequenceNumber = 0, PROTOCOL_VERSION),
            ClientMessage.Mutation(1, addCard("milk")),
            ClientMessage.Mutation(2, addCard("eggs")),
        )
        assertEquals(expected, transport.sentMessages)
    }

    @Test
    fun `catch-up drops changes the server already processed`() = runTest {
        engine.submit(addCard("milk"))
        engine.submit(addCard("eggs"))
        val milkOperation = SequencedOperation(sequenceNumber = 1, operation = addCard("milk"))

        engine.receive(ServerMessage.CatchUp(operations = listOf(milkOperation), lastMutationId = 1))
        transport.sentMessages.clear()
        engine.onConnected()

        val expected = listOf(
            ClientMessage.Hello(CLIENT_ID, lastSequenceNumber = 1, PROTOCOL_VERSION),
            ClientMessage.Mutation(2, addCard("eggs")),
        )
        assertEquals(expected, transport.sentMessages)
        assertEquals(listOf("milk", "eggs"), visibleCardIds())
    }

    @Test
    fun `snapshot replaces the whole board`() = runTest {
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("old")))
        val board =
            BoardState(cards = listOf(Card("new", CardType.TEXT, x = 0f, y = 0f, z = 7, color = CardColor.BLUE)))

        engine.receive(ServerMessage.Snapshot(sequenceNumber = 7, board = board, lastMutationId = 0))
        engine.onConnected()

        assertEquals(listOf("new"), visibleCardIds())
        assertEquals(
            listOf<ClientMessage>(ClientMessage.Hello(CLIENT_ID, lastSequenceNumber = 7, PROTOCOL_VERSION)),
            transport.sentMessages,
        )
    }

    @Test
    fun `restored board is shown and its sequence number is used in hello`() = runTest {
        val savedBoard = BoardState(listOf(Card("eggs", CardType.TEXT, x = 0f, y = 0f, z = 3, color = CardColor.PINK)))

        engine.restore(ConfirmedSnapshot(savedBoard, sequenceNumber = 7))
        engine.onConnected()

        assertEquals(listOf("eggs"), visibleCardIds())
        assertEquals(
            listOf<ClientMessage>(ClientMessage.Hello(CLIENT_ID, lastSequenceNumber = 7, PROTOCOL_VERSION)),
            transport.sentMessages,
        )
    }

    @Test
    fun `confirmed snapshot leaves out changes the server has not confirmed`() = runTest {
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("eggs")))

        engine.submit(addCard("milk"))

        val confirmedCardIds = engine.confirmedSnapshot.value.board.cards.map { card -> card.id }
        assertEquals(listOf("eggs"), confirmedCardIds)
        assertEquals(1, engine.confirmedSnapshot.value.sequenceNumber)
    }

    @Test
    fun `latency is the time from sending a change to its confirmation`() = runTest {
        val timeSource = TestTimeSource()
        val engine = SyncEngine(CLIENT_ID, transport, timeSource)
        engine.onConnected()
        assertNull(engine.status.value.latency)

        engine.submit(addCard("milk"))
        timeSource += 42.milliseconds
        engine.receive(accepted(sequenceNumber = 1, CLIENT_ID, mutationId = 1, addCard("milk")))

        assertEquals(42.milliseconds, engine.status.value.latency)
    }

    @Test
    fun `change sent again after a reconnect is measured from the second sending`() = runTest {
        val timeSource = TestTimeSource()
        val engine = SyncEngine(CLIENT_ID, transport, timeSource)
        engine.onConnected()
        engine.submit(addCard("milk"))
        engine.onDisconnected()

        timeSource += 5.seconds
        engine.onConnected()
        timeSource += 20.milliseconds
        engine.receive(accepted(sequenceNumber = 1, CLIENT_ID, mutationId = 1, addCard("milk")))

        assertEquals(20.milliseconds, engine.status.value.latency)
    }

    @Test
    fun `changes of other people do not change the latency`() = runTest {
        val timeSource = TestTimeSource()
        val engine = SyncEngine(CLIENT_ID, transport, timeSource)
        engine.onConnected()

        timeSource += 42.milliseconds
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("eggs")))

        assertNull(engine.status.value.latency)
    }

    @Test
    fun `lock is asked for before the change that needs it`() = runTest {
        engine.onConnected()
        engine.submit(addCard("milk"))
        transport.sentMessages.clear()

        engine.acquireLock("milk", LockPurpose.MOVE)
        engine.submit(BoardOperation.MoveCard("milk", x = 10f, y = 20f))
        engine.releaseLock("milk")

        val expected = listOf(
            ClientMessage.AcquireLock("milk", LockPurpose.MOVE),
            ClientMessage.Mutation(2, BoardOperation.MoveCard("milk", x = 10f, y = 20f)),
            ClientMessage.ReleaseLock("milk"),
        )
        assertEquals(expected, transport.sentMessages)
    }

    @Test
    fun `held lock is asked for again after a reconnect, between hello and the pending changes`() = runTest {
        engine.submit(addCard("milk"))
        engine.acquireLock("milk", LockPurpose.EDIT_TEXT)
        engine.submit(BoardOperation.SetCardText("milk", "2 l"))

        engine.onConnected()

        val expected = listOf(
            ClientMessage.Hello(CLIENT_ID, 0, PROTOCOL_VERSION),
            ClientMessage.AcquireLock("milk", LockPurpose.EDIT_TEXT),
            ClientMessage.Mutation(1, addCard("milk")),
            ClientMessage.Mutation(2, BoardOperation.SetCardText("milk", "2 l"), expectedText = ""),
        )
        assertEquals(expected, transport.sentMessages)
    }

    @Test
    fun `text change carries the text the phone saw, its own unconfirmed change included`() = runTest {
        engine.onConnected()
        engine.submit(addCard("milk"))
        transport.sentMessages.clear()

        engine.submit(BoardOperation.SetCardText("milk", "2 l"))
        engine.submit(BoardOperation.SetCardText("milk", "3 l"))

        val expected = listOf<ClientMessage>(
            ClientMessage.Mutation(2, BoardOperation.SetCardText("milk", "2 l"), expectedText = ""),
            ClientMessage.Mutation(3, BoardOperation.SetCardText("milk", "3 l"), expectedText = "2 l"),
        )
        assertEquals(expected, transport.sentMessages)
    }

    @Test
    fun `change whose lock was already given back takes it again when resent after a reconnect`() = runTest {
        engine.submit(addCard("milk"))
        engine.acquireLock("milk", LockPurpose.MOVE)
        engine.submit(BoardOperation.MoveCard("milk", x = 10f, y = 20f))
        engine.releaseLock("milk")

        engine.onConnected()

        val expected = listOf(
            ClientMessage.Hello(CLIENT_ID, 0, PROTOCOL_VERSION),
            ClientMessage.Mutation(1, addCard("milk")),
            ClientMessage.AcquireLock("milk", LockPurpose.MOVE),
            ClientMessage.Mutation(2, BoardOperation.MoveCard("milk", x = 10f, y = 20f)),
            ClientMessage.ReleaseLock("milk"),
        )
        assertEquals(expected, transport.sentMessages)
    }

    @Test
    fun `held locks are renewed only while connected`() = runTest {
        engine.acquireLock("milk", LockPurpose.EDIT_TEXT)
        engine.renewLocks()
        assertEquals(emptyList(), transport.sentMessages)

        engine.onConnected()
        transport.sentMessages.clear()
        engine.renewLocks()

        assertEquals(
            listOf<ClientMessage>(ClientMessage.RenewLock("milk", LockPurpose.EDIT_TEXT)),
            transport.sentMessages,
        )
    }

    @Test
    fun `released lock is not asked for again after a reconnect`() = runTest {
        engine.acquireLock("milk", LockPurpose.MOVE)
        engine.releaseLock("milk")

        engine.onConnected()

        assertEquals(listOf<ClientMessage>(ClientMessage.Hello(CLIENT_ID, 0, PROTOCOL_VERSION)), transport.sentMessages)
    }

    @Test
    fun `denied lock is dropped and reported with the holder's name`() = runTest {
        val lockDenials = collectedFrom(engine.lockDenials)
        engine.onConnected()
        engine.acquireLock("milk", LockPurpose.MOVE)

        engine.receive(ServerMessage.LockDenied("milk", holderName = "Ben"))

        assertFalse(engine.hasRequestedLock("milk"))
        assertEquals(listOf(ServerMessage.LockDenied("milk", holderName = "Ben")), lockDenials)
    }

    @Test
    fun `every listener hears a granted lock`() = runTest {
        val firstWindowGrants = collectedFrom(engine.lockGrants)
        val secondWindowGrants = collectedFrom(engine.lockGrants)
        engine.onConnected()
        engine.acquireLock("milk", LockPurpose.EDIT_TEXT)

        engine.receive(ServerMessage.LockGranted("milk", expiresInMilliseconds = 15_000))

        assertEquals(listOf("milk"), firstWindowGrants)
        assertEquals(listOf("milk"), secondWindowGrants)
    }

    @Test
    fun `dragged card position is sent at most every 50 milliseconds`() = runTest {
        val timeSource = TestTimeSource()
        val engine = SyncEngine(CLIENT_ID, transport, timeSource)
        engine.onConnected()
        engine.acquireLock("milk", LockPurpose.MOVE)
        transport.sentMessages.clear()

        engine.dragCard("milk", x = 1f, y = 1f)
        timeSource += 30.milliseconds
        engine.dragCard("milk", x = 2f, y = 2f)
        timeSource += 20.milliseconds
        engine.dragCard("milk", x = 3f, y = 3f)

        val expected = listOf<ClientMessage>(
            ClientMessage.DragCard("milk", x = 1f, y = 1f),
            ClientMessage.DragCard("milk", x = 3f, y = 3f),
        )
        assertEquals(expected, transport.sentMessages)
    }

    @Test
    fun `card dragged by someone else is shown where it is until the move is saved`() = runTest {
        engine.onConnected()
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("milk")))

        engine.receive(ServerMessage.CardDragged(memberId = "ben-member", cardId = "milk", x = 40f, y = 50f))
        assertEquals(40f, visibleCard("milk").x)
        assertEquals(Long.MAX_VALUE, visibleCard("milk").z)
        assertEquals(0f, engine.confirmedSnapshot.value.board.cards.single().x)

        val move = BoardOperation.MoveCard("milk", x = 60f, y = 70f)
        engine.receive(accepted(sequenceNumber = 2, OTHER_CLIENT_ID, mutationId = 2, move))
        assertEquals(60f, visibleCard("milk").x)
    }

    @Test
    fun `cancelled drag of someone else puts the card back`() = runTest {
        engine.onConnected()
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("milk")))
        engine.receive(ServerMessage.CardDragged(memberId = "ben-member", cardId = "milk", x = 40f, y = 50f))

        engine.receive(ServerMessage.LockChanged("milk", emptyList()))

        assertEquals(0f, visibleCard("milk").x)
    }

    @Test
    fun `card dragged by someone else goes back to its saved place when the connection is lost`() = runTest {
        engine.onConnected()
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addCard("milk")))
        engine.receive(ServerMessage.CardDragged(memberId = "ben-member", cardId = "milk", x = 40f, y = 50f))

        engine.onDisconnected()

        assertEquals(0f, visibleCard("milk").x)
    }

    @Test
    fun `people online and taken cards come with the board and follow lock changes`() = runTest {
        engine.onConnected()
        val ben = OnlineMember("ben-member", "Ben")
        val snapshot = ServerMessage.Snapshot(
            sequenceNumber = 0,
            board = BoardState(),
            lastMutationId = 0,
            presence = listOf(ben),
            locks = listOf(HeldLock("milk", listOf("ben-member"))),
        )

        engine.receive(snapshot)
        assertEquals(Collaboration(listOf(ben), mapOf("milk" to listOf("ben-member"))), engine.collaboration.value)

        engine.receive(ServerMessage.LockChanged("milk", emptyList()))
        engine.receive(ServerMessage.LockChanged("eggs", listOf("ben-member", "carl-member")))
        val expectedHolders = mapOf("eggs" to listOf("ben-member", "carl-member"))
        assertEquals(expectedHolders, engine.collaboration.value.lockHoldersByCardId)
    }

    @Test
    fun `people online and taken cards are forgotten when the connection is lost`() = runTest {
        engine.onConnected()
        engine.receive(ServerMessage.Presence(listOf(OnlineMember("ben-member", "Ben"))))
        engine.receive(ServerMessage.LockChanged("milk", listOf("ben-member")))

        engine.onDisconnected()

        assertEquals(Collaboration(), engine.collaboration.value)
    }

    @Test
    fun `card user names leave out the cards of this member`() {
        val collaboration = Collaboration(
            onlineMembers = listOf(OnlineMember("anna-member", "Anna"), OnlineMember("ben-member", "Ben")),
            lockHoldersByCardId = mapOf("milk" to listOf("anna-member"), "eggs" to listOf("anna-member", "ben-member")),
        )

        assertEquals(mapOf("eggs" to listOf("Ben")), collaboration.cardUserNamesSeenBy("anna-member"))
    }

    @Test
    fun `board counts as loaded once it is restored or comes from the server, until the house is left`() = runTest {
        assertFalse(engine.status.value.isBoardLoaded)

        engine.restore(ConfirmedSnapshot())
        assertFalse(engine.status.value.isBoardLoaded)

        engine.receive(ServerMessage.Snapshot(0, BoardState(), 0, emptyList(), emptyList()))
        assertTrue(engine.status.value.isBoardLoaded)

        engine.clear()
        assertFalse(engine.status.value.isBoardLoaded)

        engine.receive(ServerMessage.CatchUp(emptyList(), 0, emptyList(), emptyList()))
        assertTrue(engine.status.value.isBoardLoaded)

        engine.clear()
        engine.restore(ConfirmedSnapshot(BoardState(), sequenceNumber = 5))
        assertTrue(engine.status.value.isBoardLoaded)
    }

    @Test
    fun `status says whether the phone is connected`() = runTest {
        assertFalse(engine.status.value.isConnected)

        engine.onConnected()
        assertTrue(engine.status.value.isConnected)

        engine.onDisconnected()
        assertFalse(engine.status.value.isConnected)
    }

    @Test
    fun `stroke being drawn is sent at most every 50 milliseconds`() = runTest {
        val timeSource = TestTimeSource()
        val engine = SyncEngine(CLIENT_ID, transport, timeSource)
        engine.onConnected()
        transport.sentMessages.clear()

        engine.sendStrokeProgress("drawing", "stroke", listOf(StrokePoint(1, 1)), StrokeColor.BLACK, width = 4f)
        timeSource += 30.milliseconds
        engine.sendStrokeProgress("drawing", "stroke", listOf(StrokePoint(2, 2)), StrokeColor.BLACK, width = 4f)
        timeSource += 20.milliseconds
        engine.sendStrokeProgress("drawing", "stroke", listOf(StrokePoint(3, 3)), StrokeColor.BLACK, width = 4f)

        val sentPoints = transport.sentMessages.filterIsInstance<ClientMessage.StrokeProgress>().map { it.points }
        assertEquals(listOf(listOf(StrokePoint(1, 1)), listOf(StrokePoint(3, 3))), sentPoints)
    }

    @Test
    fun `stroke someone is drawing is shown until it is saved`() = runTest {
        engine.onConnected()
        receiveDrawing()
        engine.receive(strokeBeingDrawn(memberId = "ben-member"))
        assertEquals(listOf("stroke"), strokesBeingDrawnOnDrawing())

        val savedStroke = BoardOperation.AddStroke("drawing", "stroke", listOf(StrokePoint(1, 1)), StrokeColor.RED, 4f)
        engine.receive(accepted(sequenceNumber = 2, OTHER_CLIENT_ID, mutationId = 2, savedStroke))

        assertEquals(emptyList(), strokesBeingDrawnOnDrawing())
    }

    @Test
    fun `stroke of someone who left or of a lost connection is forgotten`() = runTest {
        engine.onConnected()
        receiveDrawing()
        engine.receive(strokeBeingDrawn(memberId = "ben-member"))
        engine.receive(ServerMessage.Presence(listOf(OnlineMember("anna-member", "Anna"))))
        assertEquals(emptyList(), strokesBeingDrawnOnDrawing())

        engine.receive(strokeBeingDrawn(memberId = "anna-member"))
        engine.onDisconnected()
        assertEquals(emptyList(), strokesBeingDrawnOnDrawing())
    }

    @Test
    fun `stroke stopped half way is forgotten when its card is closed`() = runTest {
        engine.onConnected()
        receiveDrawing()
        engine.receive(strokeBeingDrawn(memberId = "ben-member"))

        engine.receive(ServerMessage.LockChanged("drawing", emptyList()))

        assertEquals(emptyList(), strokesBeingDrawnOnDrawing())
    }

    @Test
    fun `stroke of someone still drawing stays when another person joins the card`() = runTest {
        engine.onConnected()
        receiveDrawing()
        engine.receive(ServerMessage.LockChanged("drawing", listOf("ben-member")))
        engine.receive(strokeBeingDrawn(memberId = "ben-member"))

        engine.receive(ServerMessage.LockChanged("drawing", listOf("ben-member", "carl-member")))

        assertEquals(listOf("stroke"), strokesBeingDrawnOnDrawing())
    }

    @Test
    fun `each person has one stroke being drawn at a time`() = runTest {
        engine.onConnected()
        receiveDrawing()
        engine.receive(strokeBeingDrawn(memberId = "ben-member"))

        engine.receive(strokeBeingDrawn(memberId = "ben-member").copy(strokeId = "next-stroke"))

        assertEquals(listOf("next-stroke"), strokesBeingDrawnOnDrawing())
    }

    @Test
    fun `stroke someone is drawing is forgotten when the drawing fills up meanwhile`() = runTest {
        engine.onConnected()
        receiveDrawing()
        for (strokeNumber in 1 until BoardRules.MAX_STROKES_PER_CARD) {
            val savedStroke = BoardOperation.AddStroke(
                "drawing",
                "saved-$strokeNumber",
                listOf(StrokePoint(1, 1)),
                StrokeColor.RED,
                4f,
            )
            engine.receive(
                accepted(sequenceNumber = strokeNumber + 1L, OTHER_CLIENT_ID, strokeNumber + 1L, savedStroke),
            )
        }
        engine.receive(strokeBeingDrawn(memberId = "ben-member"))
        assertEquals(listOf("stroke"), strokesBeingDrawnOnDrawing())

        val lastStroke = BoardOperation.AddStroke("drawing", "last", listOf(StrokePoint(1, 1)), StrokeColor.RED, 4f)
        engine.receive(accepted(sequenceNumber = 1000, OTHER_CLIENT_ID, mutationId = 1000, lastStroke))

        assertEquals(emptyList(), strokesBeingDrawnOnDrawing())
    }

    private suspend fun receiveDrawing() {
        engine.receive(accepted(sequenceNumber = 1, OTHER_CLIENT_ID, mutationId = 1, addDrawing()))
    }

    // Starts listening at once, like a board screen that is already open.
    private fun <T> TestScope.collectedFrom(events: Flow<T>): List<T> {
        val collectedEvents = mutableListOf<T>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            events.toList(collectedEvents)
        }
        return collectedEvents
    }

    private fun strokesBeingDrawnOnDrawing(): List<String> =
        engine.strokesBeingDrawn.value["drawing"].orEmpty().map { stroke -> stroke.id }

    private fun strokeBeingDrawn(memberId: String) = ServerMessage.StrokeBeingDrawn(
        memberId = memberId,
        cardId = "drawing",
        strokeId = "stroke",
        points = listOf(StrokePoint(1, 1)),
        color = StrokeColor.RED,
        width = 4f,
    )

    private fun addDrawing() =
        BoardOperation.AddCard("drawing", CardType.DRAWING, x = 0f, y = 0f, color = CardColor.YELLOW)

    private fun visibleCardIds(): List<String> = engine.visibleBoard.value.cards.map { card -> card.id }

    private fun visibleCard(cardId: String): Card = engine.visibleBoard.value.cards.single { card -> card.id == cardId }

    private fun addCard(cardId: String) =
        BoardOperation.AddCard(cardId, CardType.TEXT, x = 0f, y = 0f, color = CardColor.YELLOW)

    private fun accepted(sequenceNumber: Long, clientId: String, mutationId: Long, operation: BoardOperation) =
        ServerMessage.OperationAccepted(sequenceNumber, clientId, mutationId, operation)
}

private class RecordingTransport : Transport {
    val sentMessages = mutableListOf<ClientMessage>()

    override fun send(message: ClientMessage) {
        sentMessages.add(message)
    }
}
