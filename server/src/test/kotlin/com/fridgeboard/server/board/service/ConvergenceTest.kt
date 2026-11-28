package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.FakeBoardRepository
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.ListItem
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.board.sortKeyAfter
import com.fridgeboard.shared.board.sortKeyBetween
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.requiredLockPurpose
import com.fridgeboard.sync.SyncEngine
import com.fridgeboard.sync.Transport
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.runTest

private const val SEED_COUNT = 50
private const val ROUND_COUNT = 500
private const val PHONE_COUNT = 3

// Every kind of change, so a new kind of operation fails this test until the simulation makes it too.
private val ALL_OPERATION_KINDS = setOf(
    "AddCard", "MoveCard", "SetCardText", "SetCardColor", "SetCardTitle", "DeleteCard",
    "AddStroke", "DeleteStroke",
    "AddListItem", "SetListItemText", "CheckListItem", "MoveListItem", "DeleteListItem",
)

class ConvergenceTest {
    @Test
    fun `every phone ends with the server board after random changes and disconnects`() = runTest {
        val madeOperationKinds = mutableSetOf<String>()
        for (seed in 1..SEED_COUNT) {
            val houseRoom = HouseRoom.load("house-$seed", FakeBoardRepository())
            val simulation = HouseSimulation(houseRoom, Random(seed))

            simulation.playRandomRounds(ROUND_COUNT)
            simulation.deliverEverything()

            val serverBoard = simulation.serverBoard()
            for (phone in simulation.phones) {
                assertEquals(serverBoard, phone.engine.visibleBoard.value, "seed $seed, ${phone.clientId}")
                assertEquals(0, phone.engine.status.value.pendingMutationCount, "seed $seed, ${phone.clientId}")
            }
            madeOperationKinds += simulation.madeOperationKinds
        }

        assertEquals(ALL_OPERATION_KINDS, madeOperationKinds)
    }
}

private class Phone(val clientId: String) : Transport {
    val member = Member(id = "$clientId-member", houseId = "house", displayName = clientId)
    val messagesToServer = ArrayDeque<ClientMessage>()
    var messagesFromServer = Channel<ServerMessage>(Channel.UNLIMITED)
    var isConnected = false
    val engine = SyncEngine(clientId, this)

    override fun send(message: ClientMessage) {
        if (isConnected) {
            messagesToServer.addLast(message)
        }
    }
}

private class HouseSimulation(private val houseRoom: HouseRoom, private val random: Random) {
    val phones = List(PHONE_COUNT) { phoneNumber -> Phone("phone-$phoneNumber") }
    val madeOperationKinds = mutableSetOf<String>()
    private var lastIdNumber = 0

    suspend fun playRandomRounds(roundCount: Int) {
        for (phone in phones) {
            connect(phone)
        }
        repeat(roundCount) {
            playRandomRound()
        }
    }

    suspend fun deliverEverything() {
        for (phone in phones) {
            if (!phone.isConnected) connect(phone)
        }

        var isAnythingDelivered = true
        while (isAnythingDelivered) {
            isAnythingDelivered = false
            for (phone in phones) {
                if (deliverToServer(phone)) isAnythingDelivered = true
                if (deliverToPhone(phone)) isAnythingDelivered = true
            }
        }
    }

    suspend fun serverBoard(): BoardState {
        val outbox = Channel<ServerMessage>(Channel.UNLIMITED)
        val freshMember = Member(id = "fresh-member", houseId = "house", displayName = "Fresh")
        houseRoom.join("fresh-phone", freshMember, lastKnownSequenceNumber = 0, outbox = outbox, disconnect = {})
        val snapshot = assertIs<ServerMessage.Snapshot>(outbox.receive())
        return snapshot.board
    }

    private suspend fun playRandomRound() {
        val phone = phones.random(random)
        val chance = random.nextInt(100)
        if (!phone.isConnected) {
            if (chance < 20) connect(phone)
            return
        }

        when {
            chance < 30 -> makeRandomChange(phone)
            chance < 60 -> deliverToServer(phone)
            chance < 95 -> deliverToPhone(phone)
            else -> disconnect(phone)
        }
    }

    private suspend fun connect(phone: Phone) {
        phone.messagesFromServer = Channel(Channel.UNLIMITED)
        phone.isConnected = true
        phone.engine.onConnected()
    }

    private suspend fun disconnect(phone: Phone) {
        phone.isConnected = false
        phone.engine.onDisconnected()
        phone.messagesToServer.clear()
        houseRoom.leave(phone.clientId, phone.messagesFromServer)
    }

    private suspend fun deliverToServer(phone: Phone): Boolean {
        val message = phone.messagesToServer.removeFirstOrNull() ?: return false
        when (message) {
            is ClientMessage.Hello -> houseRoom.join(
                clientId = phone.clientId,
                member = phone.member,
                lastKnownSequenceNumber = message.lastSequenceNumber,
                outbox = phone.messagesFromServer,
                disconnect = {},
            )

            is ClientMessage.Mutation -> {
                acquireNeededLock(phone, message.operation)
                houseRoom.receive(phone.clientId, message)
            }

            // Sent by the engine around a change it resends after a reconnect.
            is ClientMessage.AcquireLock -> houseRoom.acquireLock(phone.clientId, phone.member, message)

            is ClientMessage.ReleaseLock -> houseRoom.releaseLock(phone.clientId, message.cardId)

            is ClientMessage.RenewLock,
            is ClientMessage.DragCard,
            is ClientMessage.StrokeProgress,
            -> error("Phones in this test do not renew locks, drag cards or draw")
        }
        return true
    }

    // A phone takes the lock right before moving or editing a card. Another phone holding it gets the change rejected.
    private suspend fun acquireNeededLock(phone: Phone, operation: BoardOperation) {
        val purpose = operation.requiredLockPurpose() ?: return
        houseRoom.acquireLock(phone.clientId, phone.member, ClientMessage.AcquireLock(operation.cardId, purpose))
    }

    private suspend fun deliverToPhone(phone: Phone): Boolean {
        val message = phone.messagesFromServer.tryReceive().getOrNull() ?: return false
        phone.engine.receive(message)
        return true
    }

    private suspend fun makeRandomChange(phone: Phone) {
        val cards = phone.engine.visibleBoard.value.cards
        val change = if (cards.isEmpty() || random.nextInt(5) == 0) {
            newCard()
        } else {
            randomChangeOf(cards.random(random))
        }
        phone.engine.submit(change)
        madeOperationKinds += change::class.simpleName.orEmpty()
    }

    private fun newCard(): BoardOperation = BoardOperation.AddCard(
        cardId = newId("card"),
        cardType = CardType.entries.random(random),
        x = randomX(),
        y = randomY(),
        color = CardColor.entries.random(random),
    )

    // Every card may be moved, recoloured or deleted; the other changes depend on its type.
    private fun randomChangeOf(card: Card): BoardOperation {
        if (random.nextInt(3) == 0) return randomCardChange(card)
        return when (card.type) {
            CardType.TEXT -> BoardOperation.SetCardText(card.id, text = "text ${random.nextInt(100)}")
            CardType.DRAWING -> randomDrawingChange(card)
            CardType.LIST -> randomListChange(card)
        }
    }

    private fun randomCardChange(card: Card): BoardOperation = when (random.nextInt(3)) {
        0 -> BoardOperation.MoveCard(card.id, x = randomX(), y = randomY())
        1 -> BoardOperation.SetCardColor(card.id, color = CardColor.entries.random(random))
        else -> BoardOperation.DeleteCard(card.id)
    }

    // Several phones draw and erase on one card at once (S3).
    private fun randomDrawingChange(card: Card): BoardOperation {
        if (card.strokes.isEmpty() || random.nextBoolean()) return newStroke(card)
        val stroke = card.strokes.random(random)
        return BoardOperation.DeleteStroke(card.id, stroke.id)
    }

    private fun newStroke(card: Card): BoardOperation {
        val cardSize = BoardRules.CARD_SIZE.toInt()
        val points = List(random.nextInt(1, 6)) {
            StrokePoint(x = random.nextInt(cardSize + 1), y = random.nextInt(cardSize + 1))
        }
        return BoardOperation.AddStroke(
            cardId = card.id,
            strokeId = newId("stroke"),
            points = points,
            color = StrokeColor.entries.random(random),
            width = BoardRules.MIN_STROKE_WIDTH,
        )
    }

    // Several phones change one list at once, item by item (S5).
    private fun randomListChange(card: Card): BoardOperation {
        if (card.items.isEmpty()) return newItem(card)
        val item = card.items.random(random)
        return when (random.nextInt(6)) {
            0 -> newItem(card)
            1 -> BoardOperation.SetListItemText(card.id, item.id, text = "item ${random.nextInt(100)}")
            2 -> BoardOperation.CheckListItem(card.id, item.id, checked = random.nextBoolean())
            3 -> movedItem(card, item)
            4 -> BoardOperation.DeleteListItem(card.id, item.id)
            else -> BoardOperation.SetCardTitle(card.id, title = "title ${random.nextInt(100)}")
        }
    }

    // Like the app, a new item goes after the last one. Two phones adding at once give their items the same key.
    private fun newItem(card: Card): BoardOperation = BoardOperation.AddListItem(
        cardId = card.id,
        itemId = newId("item"),
        text = "item ${random.nextInt(100)}",
        sortKey = sortKeyAfter(card.items.lastOrNull()?.sortKey),
    )

    // Like the app: the item goes to a random place, with a key before the next item that has another key.
    private fun movedItem(card: Card, item: ListItem): BoardOperation {
        val otherItems = card.items.filterNot { otherItem -> otherItem.id == item.id }
        val newIndex = random.nextInt(otherItems.size + 1)
        val previousSortKey = otherItems.getOrNull(newIndex - 1)?.sortKey
        val nextItem = otherItems.drop(newIndex).firstOrNull { otherItem -> otherItem.sortKey != previousSortKey }
        val sortKey = sortKeyBetween(previousSortKey, nextItem?.sortKey)
        return BoardOperation.MoveListItem(card.id, item.id, sortKey)
    }

    private fun newId(kind: String): String {
        lastIdNumber++
        return "$kind-$lastIdNumber"
    }

    private fun randomX(): Float = random.nextFloat() * BoardRules.BOARD_WIDTH

    private fun randomY(): Float = random.nextFloat() * BoardRules.BOARD_HEIGHT
}
