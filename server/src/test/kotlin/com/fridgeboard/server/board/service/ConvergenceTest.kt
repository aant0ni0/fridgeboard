package com.fridgeboard.server.board.service

import com.fridgeboard.server.board.data.FakeBoardRepository
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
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

class ConvergenceTest {
    @Test
    fun `every phone ends with the server board after random changes and disconnects`() = runTest {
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
        }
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
    private var lastCardNumber = 0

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
        if (cards.isEmpty() || random.nextInt(5) == 0) {
            phone.engine.submit(newCard())
            return
        }

        val card = cards.random(random)
        phone.engine.submit(randomChangeOf(card))
    }

    private fun newCard(): BoardOperation {
        lastCardNumber++
        return BoardOperation.AddCard(
            cardId = "card-$lastCardNumber",
            cardType = CardType.TEXT,
            x = randomX(),
            y = randomY(),
            color = CardColor.entries.random(random),
        )
    }

    private fun randomChangeOf(card: Card): BoardOperation = when (random.nextInt(4)) {
        0 -> BoardOperation.MoveCard(card.id, x = randomX(), y = randomY())
        1 -> BoardOperation.SetCardText(card.id, text = "text ${random.nextInt(100)}")
        2 -> BoardOperation.SetCardColor(card.id, color = CardColor.entries.random(random))
        else -> BoardOperation.DeleteCard(card.id)
    }

    private fun randomX(): Float = random.nextFloat() * BoardRules.BOARD_WIDTH

    private fun randomY(): Float = random.nextFloat() * BoardRules.BOARD_HEIGHT
}
