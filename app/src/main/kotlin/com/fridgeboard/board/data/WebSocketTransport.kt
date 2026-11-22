package com.fridgeboard.board.data

import android.util.Log
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.sync.Transport
import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.websocket.Frame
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
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

private const val LOG_TAG = "WebSocketTransport"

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
            httpClient.webSocket(path = "/ws", request = { bearerAuth(token) }) {
                val outbox = Channel<ClientMessage>(Channel.UNLIMITED)
                currentOutbox = outbox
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
            mutableConnectionState.value = ConnectionState.DISCONNECTED
        }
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

            val message = Json.decodeFromString<ServerMessage>(frame.readText())
            onMessage(message)
        }
    }
}
