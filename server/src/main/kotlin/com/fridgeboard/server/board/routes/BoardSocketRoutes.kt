package com.fridgeboard.server.board.routes

import com.fridgeboard.server.board.service.HouseRoom
import com.fridgeboard.server.board.service.HouseRoomRegistry
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.server.house.routes.DEVICE_TOKEN_AUTHENTICATION
import com.fridgeboard.shared.protocol.ClientMessage
import com.fridgeboard.shared.protocol.ProtocolErrorCode
import com.fridgeboard.shared.protocol.ServerMessage
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.routing.Route
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlin.uuid.Uuid
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

private const val OUTBOX_CAPACITY = 64

fun Route.boardSocketRoutes(houseRoomRegistry: HouseRoomRegistry) {
    authenticate(DEVICE_TOKEN_AUTHENTICATION) {
        webSocket("/ws") {
            val member = call.principal<Member>() ?: return@webSocket
            runBoardSession(member.houseId, houseRoomRegistry)
        }
    }
}

private suspend fun DefaultWebSocketServerSession.runBoardSession(
    houseId: String,
    houseRoomRegistry: HouseRoomRegistry,
) {
    val firstFrame = incoming.receiveCatching().getOrNull() ?: return
    val hello = readHello(firstFrame)
    if (hello == null) return closeWithInvalidMessage()

    val outbox = Channel<ServerMessage>(OUTBOX_CAPACITY)
    val houseRoom = houseRoomRegistry.join(houseId, hello.clientId, hello.lastSequenceNumber, outbox) {
        // disconnect is not suspending, so the close runs as a separate coroutine.
        launch { close() }
    }
    launch { sendOutbox(outbox) }

    try {
        receiveMutations(houseRoom, hello.clientId)
    } finally {
        // Leaving must finish even when the connection was cancelled, or the HouseRoom would keep this phone.
        withContext(NonCancellable) {
            houseRoomRegistry.leave(houseId, hello.clientId, outbox)
        }
    }
}

private suspend fun DefaultWebSocketServerSession.receiveMutations(houseRoom: HouseRoom, clientId: String) {
    for (frame in incoming) {
        val mutation = readMutation(frame)
        if (mutation == null) return closeWithInvalidMessage()

        houseRoom.receive(clientId, mutation)
    }
}

private suspend fun DefaultWebSocketServerSession.sendOutbox(outbox: ReceiveChannel<ServerMessage>) {
    for (message in outbox) {
        sendServerMessage(message)
    }
}

private suspend fun DefaultWebSocketServerSession.closeWithInvalidMessage() {
    sendServerMessage(ServerMessage.Error(ProtocolErrorCode.INVALID_MESSAGE))
    close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Invalid message"))
}

private suspend fun DefaultWebSocketServerSession.sendServerMessage(message: ServerMessage) {
    val text = Json.encodeToString<ServerMessage>(message)
    send(text)
}

private fun readHello(frame: Frame): ClientMessage.Hello? {
    val hello = decodeClientMessage(frame) as? ClientMessage.Hello ?: return null
    if (!isUuid(hello.clientId)) return null
    return hello
}

private fun readMutation(frame: Frame): ClientMessage.Mutation? {
    val mutation = decodeClientMessage(frame) as? ClientMessage.Mutation ?: return null
    if (!isUuid(mutation.operation.cardId)) return null
    return mutation
}

private fun decodeClientMessage(frame: Frame): ClientMessage? {
    if (frame !is Frame.Text) return null
    return try {
        Json.decodeFromString<ClientMessage>(frame.readText())
    } catch (exception: IllegalArgumentException) {
        null
    }
}

// Only the lowercase form with dashes, so one card cannot be added twice under two spellings.
private fun isUuid(text: String): Boolean = Uuid.parseOrNull(text)?.toString() == text
