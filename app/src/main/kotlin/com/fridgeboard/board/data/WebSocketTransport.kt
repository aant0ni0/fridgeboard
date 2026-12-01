package com.fridgeboard.board.data

import android.util.Log
import com.fridgeboard.BuildConfig
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.sync.Transport
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.http.URLProtocol
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.ktor.websocket.send
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val LOG_TAG = "WebSocketTransport"

// Ktor's webSocket(path) always asks for ws://, even when the server address is https://,
// so an https server is reached with the encrypted wss:// instead (D73).
private val WEBSOCKET_PROTOCOL: URLProtocol =
    if (BuildConfig.SERVER_URL.startsWith("https://")) URLProtocol.WSS else URLProtocol.WS

// The "type" names of every server message this version can read, taken from the protocol classes themselves.
private val KNOWN_MESSAGE_TYPES: Set<String> =
    ServerMessage.serializer().descriptor.getElementDescriptor(1).elementNames.toSet()

enum class ConnectionState {
    CONNECTING,
    CONNECTED,
    DISCONNECTED,
}

// One connection for the whole app, shared by the BoardRepository and its SyncEngine.
@Singleton
class WebSocketTransport @Inject constructor(private val httpClient: HttpClient) : Transport {
    @Volatile
    private var currentOutbox: SendChannel<ClientMessage>? = null

    @Volatile
    private var currentSession: DefaultClientWebSocketSession? = null

    private val mutableConnectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = mutableConnectionState.asStateFlow()

    override fun send(message: ClientMessage) {
        currentOutbox?.trySend(message)
    }

    suspend fun connectAndWaitUntilClosed(
        token: String,
        onConnected: suspend () -> Unit,
        onMessage: suspend (ServerMessage) -> Unit,
    ) {
        mutableConnectionState.value = ConnectionState.CONNECTING
        try {
            httpClient.webSocket(
                path = "/ws",
                request = {
                    url.protocol = WEBSOCKET_PROTOCOL
                    bearerAuth(token)
                },
            ) {
                val outbox = Channel<ClientMessage>(Channel.UNLIMITED)
                currentOutbox = outbox
                currentSession = this
                mutableConnectionState.value = ConnectionState.CONNECTED
                val sending = launch { sendOutbox(outbox) }

                onConnected()
                receiveMessages(onMessage)
                sending.cancel()
            }
        } catch (exception: Exception) {
            currentCoroutineContext().ensureActive()
            Log.w(LOG_TAG, "The board connection ended", exception)
        } finally {
            currentOutbox = null
            currentSession = null
            mutableConnectionState.value = ConnectionState.DISCONNECTED
        }
    }

    // Ends the connection and waits until it is closed, so no message reaches the phone after it returns.
    // A connection that is still being opened is closed as soon as it opens.
    suspend fun disconnect() {
        connectionState
            .onEach { currentSession?.close() }
            .first { state -> state == ConnectionState.DISCONNECTED }
    }

    private suspend fun DefaultClientWebSocketSession.sendOutbox(outbox: ReceiveChannel<ClientMessage>) {
        for (message in outbox) {
            val text = Json.encodeToString<ClientMessage>(message)
            send(text)
        }
    }

    private suspend fun DefaultClientWebSocketSession.receiveMessages(onMessage: suspend (ServerMessage) -> Unit) {
        for (frame in incoming) {
            if (frame !is Frame.Text) continue

            val message = readServerMessage(frame.readText()) ?: continue
            onMessage(message)
        }
    }
}

// A newer server may send a kind of message this version does not know, such as a live preview of a new
// feature. It is skipped, so the app keeps working without that feature. A known kind of message that cannot
// be read may carry a change of the board, and skipping it would leave this phone with a different board,
// so it ends the connection as before.
internal fun readServerMessage(text: String): ServerMessage? {
    try {
        return Json.decodeFromString<ServerMessage>(text)
    } catch (exception: SerializationException) {
        if (isKnownMessageType(text)) throw exception
        Log.w(LOG_TAG, "Skipped a kind of message this version does not know", exception)
        return null
    }
}

private fun isKnownMessageType(text: String): Boolean {
    val messageType = try {
        Json.parseToJsonElement(text).jsonObject["type"]?.jsonPrimitive?.content
    } catch (exception: IllegalArgumentException) {
        // Not even a JSON object, so it cannot be told apart from a broken change.
        return true
    }
    return messageType in KNOWN_MESSAGE_TYPES
}
