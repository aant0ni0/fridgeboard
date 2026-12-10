package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.FakeBoardRepository
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.HeldLock
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.OnlineMember
import com.fridgeboard.shared.protocol.ServerMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource
import kotlin.time.TimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val HOUSE_ID = "house-1"
private val ANNA = Member(id = "anna-member", houseId = HOUSE_ID, displayName = "Anna")
private val BEN = Member(id = "ben-member", houseId = HOUSE_ID, displayName = "Ben")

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
    fun `change the database refuses is rejected and the house keeps working`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        boardRepository.isChangeRefused = true

        room.receive("anna", addCard(mutationId = 1, cardId = "milk"))

        val rejection = assertIs<ServerMessage.MutationRejected>(annaOutbox.receivedMessages().single())
        assertEquals(1, rejection.mutationId)
        assertEquals(RejectionReason.INVALID, rejection.reason)

        boardRepository.isChangeRefused = false
        room.receive("anna", addCard(mutationId = 2, cardId = "eggs"))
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
        room.join("ben", memberOf("ben"), lastKnownSequenceNumber = 1, outbox = benOutbox, disconnect = {})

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
        room.join("ben", memberOf("ben"), lastKnownSequenceNumber = 0, outbox = benOutbox, disconnect = {})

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
        roomAfterRestart.join("ben", memberOf("ben"), lastKnownSequenceNumber = 0, outbox = benOutbox, disconnect = {})

        val snapshot = assertIs<ServerMessage.Snapshot>(benOutbox.receivedMessages().single())
        assertEquals(listOf("milk"), snapshot.board.cards.map { card -> card.id })
    }

    @Test
    fun `phone with a full outbox is disconnected and the others still get changes`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val slowOutbox = Channel<ServerMessage>(capacity = 1)
        var disconnected = false
        room.join("slow", memberOf("slow"), lastKnownSequenceNumber = 0, outbox = slowOutbox, disconnect = {
            disconnected =
                true
        })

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
        room.join("anna", memberOf("anna"), 0, oldOutbox, disconnect = { oldDisconnected = true })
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
        room.join("ben", memberOf("ben"), lastKnownSequenceNumber = 0, outbox = benOutbox, disconnect = {})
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

    @Test
    fun `lock goes to the first phone and everyone sees who holds it`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")

        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))

        val granted = ServerMessage.LockGranted("milk", expiresInMilliseconds = 15_000)
        val changed = ServerMessage.LockChanged("milk", listOf(ANNA.id))
        assertEquals(listOf(granted, changed), annaOutbox.receivedMessages())
        assertEquals(listOf<ServerMessage>(changed), benOutbox.receivedMessages())
    }

    @Test
    fun `second phone is denied the lock with the holder's name`() = runTest {
        val room = roomWithMilkCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        benOutbox.receivedMessages()

        room.acquireLock("ben", BEN, acquireLock("milk", LockPurpose.MOVE))

        assertEquals(listOf<ServerMessage>(ServerMessage.LockDenied("milk", "Anna")), benOutbox.receivedMessages())
    }

    @Test
    fun `move without the lock is rejected and move with it is accepted`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")

        room.receive("anna", moveCard(mutationId = 2, cardId = "milk"))
        val rejection = assertIs<ServerMessage.MutationRejected>(annaOutbox.receivedMessages().single())
        assertEquals(RejectionReason.LOCKED, rejection.reason)

        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.MOVE))
        annaOutbox.receivedMessages()
        room.receive("anna", moveCard(mutationId = 3, cardId = "milk"))
        assertIs<ServerMessage.OperationAccepted>(annaOutbox.receivedMessages().single())
    }

    @Test
    fun `lock for moving does not allow editing the text`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.MOVE))
        annaOutbox.receivedMessages()

        room.receive("anna", ClientMessage.Mutation(2, BoardOperation.SetCardText("milk", "2 l")))

        val rejection = assertIs<ServerMessage.MutationRejected>(annaOutbox.receivedMessages().single())
        assertEquals(RejectionReason.LOCKED, rejection.reason)
    }

    @Test
    fun `text change made on a text someone changed since is refused`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        joinedOutbox(room, clientId = "ben")
        room.acquireLock("ben", BEN, acquireLock("milk", LockPurpose.EDIT_TEXT))
        room.receive("ben", setText(mutationId = 1, text = "Ben's text", expectedText = ""))
        room.releaseLock("ben", "milk")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        annaOutbox.receivedMessages()

        room.receive("anna", setText(mutationId = 1, text = "Anna's text", expectedText = ""))

        val rejection = assertIs<ServerMessage.MutationRejected>(annaOutbox.receivedMessages().single())
        assertEquals(RejectionReason.TEXT_CHANGED, rejection.reason)
    }

    @Test
    fun `text change made on the current text is accepted`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        room.receive("anna", setText(mutationId = 1, text = "2 l", expectedText = ""))
        annaOutbox.receivedMessages()

        room.receive("anna", setText(mutationId = 2, text = "3 l", expectedText = "2 l"))

        assertIs<ServerMessage.OperationAccepted>(annaOutbox.receivedMessages().single())
    }

    @Test
    fun `text change from an older app without the expected text is accepted`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        annaOutbox.receivedMessages()

        room.receive("anna", setText(mutationId = 1, text = "2 l", expectedText = null))

        assertIs<ServerMessage.OperationAccepted>(annaOutbox.receivedMessages().single())
    }

    @Test
    fun `lock that is not renewed expires after 15 seconds`() = runTest {
        val timeSource = TestTimeSource()
        val room = roomWithMilkCard(timeSource)
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        benOutbox.receivedMessages()

        timeSource += 14.seconds
        room.removeExpiredLocks()
        assertEquals(emptyList(), benOutbox.receivedMessages())

        timeSource += 1.seconds
        room.removeExpiredLocks()
        assertEquals(
            listOf<ServerMessage>(ServerMessage.LockChanged("milk", emptyList())),
            benOutbox.receivedMessages(),
        )
    }

    @Test
    fun `renewed lock stays after its first 15 seconds`() = runTest {
        val timeSource = TestTimeSource()
        val room = roomWithMilkCard(timeSource)
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        benOutbox.receivedMessages()

        timeSource += 10.seconds
        room.renewLock("anna", ANNA, ClientMessage.RenewLock("milk", LockPurpose.EDIT_TEXT))
        timeSource += 10.seconds
        room.removeExpiredLocks()
        room.acquireLock("ben", BEN, acquireLock("milk", LockPurpose.EDIT_TEXT))

        assertEquals(listOf<ServerMessage>(ServerMessage.LockDenied("milk", "Anna")), benOutbox.receivedMessages())
    }

    @Test
    fun `renewing a text lock that expired tells the phone to stop`() = runTest {
        val timeSource = TestTimeSource()
        val room = roomWithMilkCard(timeSource)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        timeSource += 15.seconds
        room.removeExpiredLocks()
        annaOutbox.receivedMessages()

        room.renewLock("anna", ANNA, ClientMessage.RenewLock("milk", LockPurpose.EDIT_TEXT))

        assertEquals(listOf<ServerMessage>(ServerMessage.LockDenied("milk")), annaOutbox.receivedMessages())
    }

    @Test
    fun `renewing a drawing lock of a deleted card tells the phone to stop`() = runTest {
        val timeSource = TestTimeSource()
        val room = roomWithDrawingCard(timeSource)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("drawing", LockPurpose.DRAW))
        timeSource += 15.seconds
        room.removeExpiredLocks()
        room.receive("ben", ClientMessage.Mutation(1, BoardOperation.DeleteCard("drawing")))
        annaOutbox.receivedMessages()

        room.renewLock("anna", ANNA, ClientMessage.RenewLock("drawing", LockPurpose.DRAW))

        assertEquals(listOf<ServerMessage>(ServerMessage.LockDenied("drawing")), annaOutbox.receivedMessages())
    }

    @Test
    fun `drawing lock that expired is given back while others still draw`() = runTest {
        val timeSource = TestTimeSource()
        val room = roomWithDrawingCard(timeSource)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("drawing", LockPurpose.DRAW))
        timeSource += 10.seconds
        room.acquireLock("ben", BEN, acquireLock("drawing", LockPurpose.DRAW))
        timeSource += 5.seconds
        annaOutbox.receivedMessages()

        room.renewLock("anna", ANNA, ClientMessage.RenewLock("drawing", LockPurpose.DRAW))

        val messages = annaOutbox.receivedMessages()
        assertIs<ServerMessage.LockGranted>(messages[0])
        assertEquals(ServerMessage.LockChanged("drawing", listOf(BEN.id, ANNA.id)), messages[1])
    }

    @Test
    fun `renewing a lock someone else took says who has it`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        joinedOutbox(room, clientId = "ben")
        room.acquireLock("ben", BEN, acquireLock("milk", LockPurpose.EDIT_TEXT))
        annaOutbox.receivedMessages()

        room.renewLock("anna", ANNA, ClientMessage.RenewLock("milk", LockPurpose.EDIT_TEXT))

        assertEquals(listOf<ServerMessage>(ServerMessage.LockDenied("milk", "Ben")), annaOutbox.receivedMessages())
    }

    @Test
    fun `released lock lets another phone take the card`() = runTest {
        val room = roomWithMilkCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))

        room.releaseLock("anna", "milk")
        room.acquireLock("ben", BEN, acquireLock("milk", LockPurpose.EDIT_TEXT))

        val messages = benOutbox.receivedMessages()
        assertEquals(ServerMessage.LockChanged("milk", emptyList()), messages[1])
        assertIs<ServerMessage.LockGranted>(messages[2])
    }

    @Test
    fun `lock is released when its phone disconnects`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = Channel<ServerMessage>(Channel.UNLIMITED)
        room.join("anna", memberOf("anna"), lastKnownSequenceNumber = 0, outbox = annaOutbox, disconnect = {})
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        benOutbox.receivedMessages()

        room.leave("anna", annaOutbox)

        assertEquals(
            listOf<ServerMessage>(ServerMessage.LockChanged("milk", emptyList())),
            benOutbox.receivedMessages(),
        )
    }

    @Test
    fun `card someone else is using cannot be deleted`() = runTest {
        val room = roomWithMilkCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.MOVE))
        benOutbox.receivedMessages()

        room.receive("ben", ClientMessage.Mutation(1, BoardOperation.DeleteCard("milk")))

        val rejection = assertIs<ServerMessage.MutationRejected>(benOutbox.receivedMessages().single())
        assertEquals(RejectionReason.LOCKED, rejection.reason)
    }

    @Test
    fun `card can be deleted by the phone holding it or when nobody does`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        room.receive("anna", addCard(mutationId = 1, cardId = "eggs"))
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        annaOutbox.receivedMessages()

        room.receive("anna", ClientMessage.Mutation(2, BoardOperation.DeleteCard("milk")))
        room.receive("anna", ClientMessage.Mutation(3, BoardOperation.DeleteCard("eggs")))

        val messages = annaOutbox.receivedMessages()
        assertEquals(2, messages.filterIsInstance<ServerMessage.OperationAccepted>().size)
    }

    @Test
    fun `restored card is taken from the database and sent to everyone`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.receive("anna", ClientMessage.Mutation(1, BoardOperation.SetCardColor("milk", CardColor.BLUE)))
        room.receive("anna", ClientMessage.Mutation(2, BoardOperation.DeleteCard("milk")))
        benOutbox.receivedMessages()

        room.receive("anna", ClientMessage.Mutation(3, BoardOperation.RestoreCard("milk")))

        val accepted = assertIs<ServerMessage.OperationAccepted>(benOutbox.receivedMessages().single())
        val restore = assertIs<BoardOperation.RestoreCard>(accepted.operation)
        assertEquals(CardColor.BLUE, restore.card?.color)
        assertIs<ServerMessage.OperationAccepted>(annaOutbox.receivedMessages().last())
    }

    @Test
    fun `card that was never deleted cannot be restored`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")

        room.receive("anna", ClientMessage.Mutation(1, BoardOperation.RestoreCard("missing")))

        val rejected = assertIs<ServerMessage.MutationRejected>(annaOutbox.receivedMessages().single())
        assertEquals(RejectionReason.NOT_FOUND, rejected.reason)
    }

    @Test
    fun `dragged card position reaches the other phones but not the one dragging it`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.MOVE))
        annaOutbox.receivedMessages()
        benOutbox.receivedMessages()

        room.forwardDrag("anna", ClientMessage.DragCard("milk", x = 40f, y = 50f))

        val dragged = ServerMessage.CardDragged(ANNA.id, "milk", x = 40f, y = 50f)
        assertEquals(listOf<ServerMessage>(dragged), benOutbox.receivedMessages())
        assertEquals(emptyList(), annaOutbox.receivedMessages())
    }

    @Test
    fun `drag without the lock for moving is not forwarded`() = runTest {
        val room = roomWithMilkCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))
        benOutbox.receivedMessages()

        room.forwardDrag("anna", ClientMessage.DragCard("milk", x = 40f, y = 50f))
        room.forwardDrag("ben", ClientMessage.DragCard("milk", x = 40f, y = 50f))

        assertEquals(emptyList(), benOutbox.receivedMessages())
    }

    @Test
    fun `several phones draw on one card and everyone sees all of them`() = runTest {
        val room = roomWithDrawingCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("drawing", LockPurpose.DRAW))
        benOutbox.receivedMessages()

        room.acquireLock("ben", BEN, acquireLock("drawing", LockPurpose.DRAW))

        val messages = benOutbox.receivedMessages()
        assertIs<ServerMessage.LockGranted>(messages[0])
        assertEquals(ServerMessage.LockChanged("drawing", listOf(ANNA.id, BEN.id)), messages[1])
    }

    @Test
    fun `card someone draws on cannot be moved or deleted by another phone`() = runTest {
        val room = roomWithDrawingCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("drawing", LockPurpose.DRAW))
        benOutbox.receivedMessages()

        room.acquireLock("ben", BEN, acquireLock("drawing", LockPurpose.MOVE))
        room.receive("ben", ClientMessage.Mutation(1, BoardOperation.DeleteCard("drawing")))

        val messages = benOutbox.receivedMessages()
        assertEquals(ServerMessage.LockDenied("drawing", "Anna"), messages[0])
        assertEquals(RejectionReason.LOCKED, assertIs<ServerMessage.MutationRejected>(messages[1]).reason)
    }

    @Test
    fun `card someone moves cannot be drawn on by another phone`() = runTest {
        val room = roomWithDrawingCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("drawing", LockPurpose.MOVE))
        benOutbox.receivedMessages()

        room.acquireLock("ben", BEN, acquireLock("drawing", LockPurpose.DRAW))

        assertEquals(listOf<ServerMessage>(ServerMessage.LockDenied("drawing", "Anna")), benOutbox.receivedMessages())
    }

    @Test
    fun `phone that stops drawing leaves the others on the card`() = runTest {
        val room = roomWithDrawingCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("drawing", LockPurpose.DRAW))
        room.acquireLock("ben", BEN, acquireLock("drawing", LockPurpose.DRAW))
        benOutbox.receivedMessages()

        room.releaseLock("anna", "drawing")

        assertEquals(
            listOf<ServerMessage>(ServerMessage.LockChanged("drawing", listOf(BEN.id))),
            benOutbox.receivedMessages(),
        )
    }

    @Test
    fun `stroke being drawn reaches the other phones but not the one drawing it`() = runTest {
        val room = roomWithDrawingCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")

        room.forwardStrokeProgress("anna", ANNA, strokeProgress(cardId = "drawing"))

        val strokeBeingDrawn = assertIs<ServerMessage.StrokeBeingDrawn>(benOutbox.receivedMessages().single())
        assertEquals(ANNA.id, strokeBeingDrawn.memberId)
        assertEquals("stroke", strokeBeingDrawn.strokeId)
        assertEquals(emptyList(), annaOutbox.receivedMessages())
    }

    @Test
    fun `stroke being drawn that would be refused is not forwarded`() = runTest {
        val room = roomWithDrawingCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        val outsideTheCard = strokeProgress(cardId = "drawing").copy(points = listOf(StrokePoint(x = 500, y = 10)))

        room.forwardStrokeProgress("anna", ANNA, outsideTheCard)

        assertEquals(emptyList(), benOutbox.receivedMessages())
    }

    @Test
    fun `stroke being drawn on a card that is not a drawing is not forwarded`() = runTest {
        val room = roomWithMilkCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")

        room.forwardStrokeProgress("anna", ANNA, strokeProgress(cardId = "milk"))

        assertEquals(emptyList(), benOutbox.receivedMessages())
    }

    @Test
    fun `drag with an expired lock is not forwarded`() = runTest {
        val timeSource = TestTimeSource()
        val room = roomWithMilkCard(timeSource)
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.MOVE))
        benOutbox.receivedMessages()

        timeSource += 15.seconds
        room.forwardDrag("anna", ClientMessage.DragCard("milk", x = 40f, y = 50f))

        assertEquals(emptyList(), benOutbox.receivedMessages())
    }

    @Test
    fun `everyone sees who is online when a phone joins and leaves`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")

        val anna = OnlineMember(ANNA.id, "Anna")
        val ben = OnlineMember(BEN.id, "Ben")
        assertEquals(listOf(ServerMessage.Presence(listOf(anna, ben))), annaOutbox.receivedPresence())

        room.leave("ben", benOutbox as SendChannel<ServerMessage>)
        assertEquals(listOf(ServerMessage.Presence(listOf(anna))), annaOutbox.receivedPresence())
    }

    @Test
    fun `joining phone gets who is online and which cards are taken`() = runTest {
        val room = roomWithMilkCard()
        joinedOutbox(room, clientId = "anna")
        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.EDIT_TEXT))

        val benOutbox = Channel<ServerMessage>(Channel.UNLIMITED)
        room.join("ben", BEN, lastKnownSequenceNumber = 0, outbox = benOutbox, disconnect = {})

        val snapshot = assertIs<ServerMessage.Snapshot>(benOutbox.receivedMessages().single())
        assertEquals(listOf(OnlineMember(ANNA.id, "Anna"), OnlineMember(BEN.id, "Ben")), snapshot.presence)
        assertEquals(listOf(HeldLock("milk", listOf(ANNA.id))), snapshot.locks)
    }

    // Joins as a phone that is up to date, and drops the catch-up message so tests see only new changes.
    private suspend fun joinedOutbox(room: HouseRoom, clientId: String): ReceiveChannel<ServerMessage> {
        val outbox = Channel<ServerMessage>(Channel.UNLIMITED)
        room.join(clientId, memberOf(clientId), lastKnownSequenceNumber = 0, outbox = outbox, disconnect = {})
        outbox.receivedMessages()
        return outbox
    }

    // A room whose board already has the card "milk", added by another phone that then leaves.
    private suspend fun roomWithMilkCard(timeSource: TimeSource = TimeSource.Monotonic): HouseRoom {
        val room = HouseRoom.load(HOUSE_ID, boardRepository, timeSource)
        val setupOutbox = joinedOutbox(room, clientId = "setup")
        room.receive("setup", addCard(mutationId = 1, cardId = "milk"))
        room.leave("setup", setupOutbox as SendChannel<ServerMessage>)
        return room
    }

    @Test
    fun `lock on a card that is not on the board is ignored`() = runTest {
        val room = HouseRoom.load(HOUSE_ID, boardRepository)
        val annaOutbox = joinedOutbox(room, clientId = "anna")

        room.acquireLock("anna", ANNA, acquireLock("missing", LockPurpose.EDIT_TEXT))

        assertEquals(emptyList(), annaOutbox.receivedMessages())
    }

    @Test
    fun `drawing lock on a card that is not a drawing is ignored`() = runTest {
        val room = roomWithMilkCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")

        room.acquireLock("anna", ANNA, acquireLock("milk", LockPurpose.DRAW))

        assertEquals(emptyList(), annaOutbox.receivedMessages())
    }

    @Test
    fun `several phones edit one list together`() = runTest {
        val room = roomWithListCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("list", LockPurpose.EDIT_LIST))
        benOutbox.receivedMessages()

        room.acquireLock("ben", BEN, acquireLock("list", LockPurpose.EDIT_LIST))

        val messages = benOutbox.receivedMessages()
        assertIs<ServerMessage.LockGranted>(messages[0])
        assertEquals(ServerMessage.LockChanged("list", listOf(ANNA.id, BEN.id)), messages[1])
    }

    @Test
    fun `list someone edits cannot be moved by another phone`() = runTest {
        val room = roomWithListCard()
        joinedOutbox(room, clientId = "anna")
        val benOutbox = joinedOutbox(room, clientId = "ben")
        room.acquireLock("anna", ANNA, acquireLock("list", LockPurpose.EDIT_LIST))
        benOutbox.receivedMessages()

        room.acquireLock("ben", BEN, acquireLock("list", LockPurpose.MOVE))

        assertEquals(listOf<ServerMessage>(ServerMessage.LockDenied("list", "Anna")), benOutbox.receivedMessages())
    }

    @Test
    fun `list lock on a card that is not a list is ignored`() = runTest {
        val room = roomWithDrawingCard()
        val annaOutbox = joinedOutbox(room, clientId = "anna")

        room.acquireLock("anna", ANNA, acquireLock("drawing", LockPurpose.EDIT_LIST))

        assertEquals(emptyList(), annaOutbox.receivedMessages())
    }

    @Test
    fun `list lock that expired is given back`() = runTest {
        val timeSource = TestTimeSource()
        val room = roomWithListCard(timeSource)
        val annaOutbox = joinedOutbox(room, clientId = "anna")
        room.acquireLock("anna", ANNA, acquireLock("list", LockPurpose.EDIT_LIST))
        timeSource += 16.seconds
        annaOutbox.receivedMessages()

        room.renewLock("anna", ANNA, ClientMessage.RenewLock("list", LockPurpose.EDIT_LIST))

        assertIs<ServerMessage.LockGranted>(annaOutbox.receivedMessages().first())
    }

    // A room whose board already has the drawing card "drawing".
    private suspend fun roomWithDrawingCard(timeSource: TimeSource = TimeSource.Monotonic): HouseRoom =
        roomWithCard("drawing", CardType.DRAWING, timeSource)

    // A room whose board already has the list card "list".
    private suspend fun roomWithListCard(timeSource: TimeSource = TimeSource.Monotonic): HouseRoom =
        roomWithCard("list", CardType.LIST, timeSource)

    private suspend fun roomWithCard(cardId: String, cardType: CardType, timeSource: TimeSource): HouseRoom {
        val room = HouseRoom.load(HOUSE_ID, boardRepository, timeSource)
        val setupOutbox = joinedOutbox(room, clientId = "setup")
        val addCard = BoardOperation.AddCard(cardId, cardType, x = 0f, y = 0f, color = CardColor.YELLOW)
        room.receive("setup", ClientMessage.Mutation(1, addCard))
        room.leave("setup", setupOutbox as SendChannel<ServerMessage>)
        return room
    }

    private fun strokeProgress(cardId: String) = ClientMessage.StrokeProgress(
        cardId = cardId,
        strokeId = "stroke",
        points = listOf(StrokePoint(x = 10, y = 20)),
        color = StrokeColor.BLACK,
        width = 4f,
    )

    // Every phone in these tests belongs to its own member.
    private fun memberOf(clientId: String): Member = when (clientId) {
        "anna" -> ANNA
        "ben" -> BEN
        else -> Member(id = "$clientId-member", houseId = HOUSE_ID, displayName = clientId)
    }

    private fun acquireLock(cardId: String, purpose: LockPurpose) = ClientMessage.AcquireLock(cardId, purpose)

    private fun setText(mutationId: Long, text: String, expectedText: String?) =
        ClientMessage.Mutation(mutationId, BoardOperation.SetCardText("milk", text), expectedText)

    private fun moveCard(mutationId: Long, cardId: String) =
        ClientMessage.Mutation(mutationId, BoardOperation.MoveCard(cardId, x = 10f, y = 10f))

    private fun addCard(mutationId: Long, cardId: String) = ClientMessage.Mutation(
        mutationId = mutationId,
        operation = BoardOperation.AddCard(cardId, CardType.TEXT, x = 0f, y = 0f, color = CardColor.YELLOW),
    )
}

// Who is online is checked only by its own tests, so the other tests see just the board and the locks.
private fun ReceiveChannel<ServerMessage>.receivedMessages(): List<ServerMessage> =
    receivedAll().filterNot { message -> message is ServerMessage.Presence }

private fun ReceiveChannel<ServerMessage>.receivedPresence(): List<ServerMessage.Presence> =
    receivedAll().filterIsInstance<ServerMessage.Presence>()

private fun ReceiveChannel<ServerMessage>.receivedAll(): List<ServerMessage> {
    val messages = mutableListOf<ServerMessage>()
    while (true) {
        val message = tryReceive().getOrNull() ?: return messages
        messages.add(message)
    }
}
