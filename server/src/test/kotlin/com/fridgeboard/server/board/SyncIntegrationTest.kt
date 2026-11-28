package com.fridgeboard.server.board

import com.fridgeboard.server.TestDatabase
import com.fridgeboard.server.board.data.PostgresBoardRepository
import com.fridgeboard.server.module
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.CreateHouseRequest
import com.fridgeboard.shared.protocol.CreateHouseResponse
import com.fridgeboard.shared.protocol.JoinHouseRequest
import com.fridgeboard.shared.protocol.JoinHouseResponse
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.requiredLockPurpose
import com.fridgeboard.sync.SyncEngine
import com.fridgeboard.sync.Transport
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

private const val SEED = 1
private const val CHANGE_COUNT = 300
private val LONGEST_PAUSE_BETWEEN_CHANGES = 10.milliseconds
private val TIME_TO_SETTLE = 10.seconds
private val CHECK_INTERVAL = 50.milliseconds

// The convergence test of ConvergenceTest, but through the real server: WebSockets, JSON and PostgreSQL (D19).
class SyncIntegrationTest {
    private val boardRepository = PostgresBoardRepository(TestDatabase.migratedDatabase)

    @Test
    fun `every phone ends with the saved board after random changes and a reconnect`() = testApplication {
        val client = startServer()
        val house = createHouse(client)
        val phones = listOf(
            SocketPhone(client, house.token),
            SocketPhone(client, joinHouse(client, house.inviteCode, "Ben")),
            SocketPhone(client, joinHouse(client, house.inviteCode, "Cleo")),
        )
        val random = Random(SEED)
        val randomBoardChanges = RandomBoardChanges(random)
        val reconnectingPhone = phones.first()

        coroutineScope {
            for (phone in phones) {
                phone.connect(this)
            }

            for (changeNumber in 1..CHANGE_COUNT) {
                // The phone is offline for the middle third, so its changes wait and are sent after the reconnect.
                if (changeNumber == CHANGE_COUNT / 3) reconnectingPhone.disconnect()
                if (changeNumber == CHANGE_COUNT * 2 / 3) {
                    assertTrue(reconnectingPhone.engine.status.value.pendingMutationCount > 0)
                    reconnectingPhone.connect(this)
                }

                val phone = phones.random(random)
                val change = randomBoardChanges.changeOf(phone.engine.visibleBoard.value)
                phone.make(change)
                delay(random.nextLong(LONGEST_PAUSE_BETWEEN_CHANGES.inWholeMilliseconds + 1))
            }

            waitUntilEveryPhoneHasTheSavedBoard(phones, house.houseId)

            val savedBoard = loadSavedBoard(house.houseId)
            for (phone in phones) {
                assertEquals(savedBoard, phone.engine.visibleBoard.value, phone.clientId)
                assertEquals(0, phone.engine.status.value.pendingMutationCount, phone.clientId)
            }
            // Equal boards alone would also pass if the server refused some kind of change every time.
            assertEquals(ALL_OPERATION_KINDS, savedOperationKinds(house.houseId))

            for (phone in phones) {
                phone.disconnect()
            }
        }
    }

    // When the time runs out the assertions after it show what is different.
    private suspend fun waitUntilEveryPhoneHasTheSavedBoard(phones: List<SocketPhone>, houseId: String) {
        withTimeoutOrNull(TIME_TO_SETTLE) {
            while (!hasEveryPhoneTheSavedBoard(phones, houseId)) {
                delay(CHECK_INTERVAL)
            }
        }
    }

    private suspend fun hasEveryPhoneTheSavedBoard(phones: List<SocketPhone>, houseId: String): Boolean {
        val savedBoard = loadSavedBoard(houseId)
        return phones.all { phone ->
            val hasNothingPending = phone.engine.status.value.pendingMutationCount == 0
            hasNothingPending && phone.engine.visibleBoard.value == savedBoard
        }
    }

    private suspend fun savedOperationKinds(houseId: String): Set<String> {
        val savedOperations = boardRepository.loadOperationsAfter(houseId, sequenceNumber = 0)
        return savedOperations.map { savedOperation -> savedOperation.operation::class.simpleName.orEmpty() }.toSet()
    }

    private suspend fun loadSavedBoard(houseId: String): BoardState = boardRepository.loadBoard(houseId).board

    private fun ApplicationTestBuilder.startServer(): HttpClient {
        application { module(TestDatabase.settings) }
        return createClient {
            install(ContentNegotiation) {
                json()
            }
            install(WebSockets)
        }
    }

    private suspend fun createHouse(client: HttpClient): CreateHouseResponse {
        val response = client.post("/api/houses") {
            contentType(ContentType.Application.Json)
            setBody(CreateHouseRequest(houseName = "Flat", displayName = "Anna"))
        }
        return response.body()
    }

    private suspend fun joinHouse(client: HttpClient, inviteCode: String, displayName: String): String {
        val response = client.post("/api/houses/join") {
            contentType(ContentType.Application.Json)
            setBody(JoinHouseRequest(inviteCode = inviteCode, displayName = displayName))
        }
        return response.body<JoinHouseResponse>().token
    }
}

// A phone without a screen: the real SyncEngine, connected to the server by a real WebSocket.
private class SocketPhone(private val client: HttpClient, private val token: String) : Transport {
    val clientId = Uuid.random().toString()
    val engine = SyncEngine(clientId, this)

    // Null while offline, so nothing is sent; the engine sends its pending changes again after the reconnect.
    @Volatile
    private var messagesToServer: Channel<ClientMessage>? = null
    private var connection: Job? = null

    override fun send(message: ClientMessage) {
        messagesToServer?.trySend(message)
    }

    fun connect(scope: CoroutineScope) {
        connection = scope.launch {
            client.webSocket("/ws", request = { bearerAuth(token) }) {
                val outgoingMessages = Channel<ClientMessage>(Channel.UNLIMITED)
                messagesToServer = outgoingMessages
                engine.onConnected()
                launch { sendAll(outgoingMessages) }
                receiveAll()
            }
        }
    }

    suspend fun disconnect() {
        messagesToServer = null
        connection?.cancelAndJoin()
        engine.onDisconnected()
    }

    // Like the app: take the card's lock, change the card, give the lock back.
    suspend fun make(change: BoardOperation) {
        val lockPurpose = change.requiredLockPurpose()
        if (lockPurpose == null) {
            engine.submit(change)
            return
        }
        engine.acquireLock(change.cardId, lockPurpose)
        engine.submit(change)
        engine.releaseLock(change.cardId)
    }

    private suspend fun DefaultClientWebSocketSession.sendAll(outgoingMessages: Channel<ClientMessage>) {
        for (message in outgoingMessages) {
            val text = Json.encodeToString<ClientMessage>(message)
            send(text)
        }
    }

    private suspend fun DefaultClientWebSocketSession.receiveAll() {
        for (frame in incoming) {
            if (frame !is Frame.Text) continue
            val message = Json.decodeFromString<ServerMessage>(frame.readText())
            engine.receive(message)
        }
    }
}
