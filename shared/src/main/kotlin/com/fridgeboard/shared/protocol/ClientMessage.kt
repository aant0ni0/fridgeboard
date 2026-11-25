package com.fridgeboard.shared.protocol

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface ClientMessage {
    @Serializable
    @SerialName("hello")
    data class Hello(val clientId: String, @SerialName("lastSeq") val lastSequenceNumber: Long) : ClientMessage

    @Serializable
    @SerialName("mutation")
    data class Mutation(val mutationId: Long, @SerialName("op") val operation: BoardOperation) : ClientMessage

    @Serializable
    @SerialName("lock.acquire")
    data class AcquireLock(val cardId: String, val purpose: LockPurpose) : ClientMessage

    @Serializable
    @SerialName("lock.renew")
    data class RenewLock(val cardId: String, val purpose: LockPurpose) : ClientMessage

    @Serializable
    @SerialName("lock.release")
    data class ReleaseLock(val cardId: String) : ClientMessage

    // The whole stroke drawn so far, so a phone that misses one message or joins later still sees all of it.
    @Serializable
    @SerialName("stroke.progress")
    data class StrokeProgress(
        val cardId: String,
        val strokeId: String,
        val points: List<StrokePoint>,
        val color: StrokeColor,
        val width: Float,
    ) : ClientMessage

    @Serializable
    @SerialName("drag")
    data class DragCard(
        val cardId: String,
        val x: Float,
        val y: Float,
    ) : ClientMessage
}

@Serializable
enum class LockPurpose {
    EDIT_TEXT,
    MOVE,

    // Shared: several phones may draw on one card at once (D48).
    DRAW,
}

// The lock that the phone sending a change must hold. Deleting needs none, but the server refuses it while
// another phone holds the card.
fun BoardOperation.requiredLockPurpose(): LockPurpose? = when (this) {
    is BoardOperation.MoveCard -> LockPurpose.MOVE

    is BoardOperation.SetCardText -> LockPurpose.EDIT_TEXT

    is BoardOperation.AddCard, is BoardOperation.SetCardColor, is BoardOperation.DeleteCard -> null

    // Strokes never conflict (S3), so drawing and erasing need no lock of their own.
    is BoardOperation.AddStroke, is BoardOperation.DeleteStroke -> null
}
