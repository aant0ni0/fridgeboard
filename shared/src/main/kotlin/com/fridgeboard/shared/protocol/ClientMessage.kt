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
    data class Hello(
        val clientId: String,
        @SerialName("lastSeq") val lastSequenceNumber: Long,
        // Missing in the hello of an app released before the version was sent; such an app is too old (D72).
        val protocolVersion: Int = 0,
    ) : ClientMessage

    @Serializable
    @SerialName("mutation")
    data class Mutation(
        val mutationId: Long,
        @SerialName("op") val operation: BoardOperation,
        // For a text change: the text the phone saw before it. The server refuses the change when the card's
        // text is different by then, so a change sent again after a lost connection overwrites no one (D83).
        val expectedText: String? = null,
    ) : ClientMessage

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

// A shared lock may be held by several phones at once, but only together with locks of the same purpose (D48).
@Serializable
enum class LockPurpose(val isShared: Boolean) {
    EDIT_TEXT(isShared = false),
    MOVE(isShared = false),
    DRAW(isShared = true),
    EDIT_LIST(isShared = true),
}

// The lock that the phone sending a change must hold. Deleting needs none, but the server refuses it while
// another phone holds the card.
fun BoardOperation.requiredLockPurpose(): LockPurpose? = when (this) {
    is BoardOperation.MoveCard -> LockPurpose.MOVE

    is BoardOperation.SetCardText -> LockPurpose.EDIT_TEXT

    is BoardOperation.AddCard,
    is BoardOperation.SetCardColor,
    is BoardOperation.DeleteCard,
    is BoardOperation.RestoreCard,
    -> null

    // Strokes never conflict (S3), so drawing and erasing need no lock of their own.
    is BoardOperation.AddStroke, is BoardOperation.DeleteStroke -> null

    // List items are changed one by one and the later change wins (S5, D51), so they need no lock of their own.
    is BoardOperation.SetCardTitle,
    is BoardOperation.AddListItem,
    is BoardOperation.SetListItemText,
    is BoardOperation.CheckListItem,
    is BoardOperation.MoveListItem,
    is BoardOperation.DeleteListItem,
    -> null
}
