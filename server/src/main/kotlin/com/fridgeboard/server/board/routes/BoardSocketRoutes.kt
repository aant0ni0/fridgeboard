package com.fridgeboard.server.board.routes

import com.fridgeboard.server.board.service.HouseRoom
import com.fridgeboard.server.board.service.HouseRoomRegistry
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.server.house.routes.DEVICE_TOKEN_AUTHENTICATION
import com.fridgeboard.shared.board.BoardOperation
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

// The oldest protocol version this server still understands. Apps sending an older one must be updated (D72).
private const val MIN_SUPPORTED_PROTOCOL_VERSION = 1

fun Route.boardSocketRoutes(houseRoomRegistry: HouseRoomRegistry) {
    authenticate(DEVICE_TOKEN_AUTHENTICATION) {
        webSocket("/ws") {
            val member = call.principal<Member>() ?: return@webSocket
            runBoardSession(member, houseRoomRegistry)
        }
    }
}

private suspend fun DefaultWebSocketServerSession.runBoardSession(
    member: Member,
    houseRoomRegistry: HouseRoomRegistry,
) {
    val houseId = member.houseId
    val firstFrame = incoming.receiveCatching().getOrNull() ?: return
    val hello = readHello(firstFrame)
    if (hello == null) return closeWithInvalidMessage()
    if (hello.protocolVersion < MIN_SUPPORTED_PROTOCOL_VERSION) return closeWithUpdateRequired()

    val outbox = Channel<ServerMessage>(OUTBOX_CAPACITY)
    val houseRoom = houseRoomRegistry.join(hello.clientId, member, hello.lastSequenceNumber, outbox) {
        // disconnect is not suspending, so the close runs as a separate coroutine.
        launch { close() }
    }
    launch { sendOutbox(outbox) }

    try {
        receiveMessages(houseRoom, hello.clientId, member)
    } finally {
        // Leaving must finish even when the connection was cancelled, or the HouseRoom would keep this phone.
        withContext(NonCancellable) {
            houseRoomRegistry.leave(houseId, hello.clientId, outbox)
        }
    }
}

private suspend fun DefaultWebSocketServerSession.receiveMessages(
    houseRoom: HouseRoom,
    clientId: String,
    member: Member,
) {
    for (frame in incoming) {
        val message = readSessionMessage(frame)
        when (message) {
            is ClientMessage.Mutation -> houseRoom.receive(clientId, message)
            is ClientMessage.AcquireLock -> houseRoom.acquireLock(clientId, member, message)
            is ClientMessage.RenewLock -> houseRoom.renewLock(clientId, member, message)
            is ClientMessage.ReleaseLock -> houseRoom.releaseLock(clientId, message.cardId)
            is ClientMessage.DragCard -> houseRoom.forwardDrag(clientId, message)
            is ClientMessage.StrokeProgress -> houseRoom.forwardStrokeProgress(clientId, member, message)
            is ClientMessage.Hello, null -> return closeWithInvalidMessage()
        }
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

private suspend fun DefaultWebSocketServerSession.closeWithUpdateRequired() {
    sendServerMessage(ServerMessage.Error(ProtocolErrorCode.UPDATE_REQUIRED))
    close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "Update required"))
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

private fun readSessionMessage(frame: Frame): ClientMessage? {
    val message = decodeClientMessage(frame) ?: return null
    val cardId = when (message) {
        is ClientMessage.Hello -> return message
        is ClientMessage.Mutation -> message.operation.cardId
        is ClientMessage.AcquireLock -> message.cardId
        is ClientMessage.RenewLock -> message.cardId
        is ClientMessage.ReleaseLock -> message.cardId
        is ClientMessage.DragCard -> message.cardId
        is ClientMessage.StrokeProgress -> message.cardId
    }
    if (!isUuid(cardId)) return null
    if (!hasValidStrokeOrItemId(message)) return null
    return message
}

// A stroke or list item id becomes a database key and is sent to the other phones, like a card id.
private fun hasValidStrokeOrItemId(message: ClientMessage): Boolean {
    if (message is ClientMessage.StrokeProgress) return isUuid(message.strokeId)
    if (message !is ClientMessage.Mutation) return true
    return when (val operation = message.operation) {
        is BoardOperation.AddStroke -> isUuid(operation.strokeId)
        is BoardOperation.DeleteStroke -> isUuid(operation.strokeId)
        is BoardOperation.AddListItem -> isUuid(operation.itemId)
        is BoardOperation.SetListItemText -> isUuid(operation.itemId)
        is BoardOperation.CheckListItem -> isUuid(operation.itemId)
        is BoardOperation.MoveListItem -> isUuid(operation.itemId)
        is BoardOperation.DeleteListItem -> isUuid(operation.itemId)
        else -> true
    }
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
