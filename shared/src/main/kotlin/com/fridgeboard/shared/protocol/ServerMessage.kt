package com.fridgeboard.shared.protocol

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface ServerMessage {
    @Serializable
    @SerialName("op")
    data class OperationAccepted(
        @SerialName("seq") val sequenceNumber: Long,
        val clientId: String,
        val mutationId: Long,
        @SerialName("op") val operation: BoardOperation,
    ) : ServerMessage

    @Serializable
    @SerialName("reject")
    data class MutationRejected(val mutationId: Long, val reason: RejectionReason) : ServerMessage

    @Serializable
    @SerialName("sync")
    data class CatchUp(
        @SerialName("ops") val operations: List<SequencedOperation>,
        val lastMutationId: Long,
        val presence: List<OnlineMember> = emptyList(),
        val locks: List<HeldLock> = emptyList(),
    ) : ServerMessage

    @Serializable
    @SerialName("snapshot")
    data class Snapshot(
        @SerialName("seq") val sequenceNumber: Long,
        val board: BoardState,
        val lastMutationId: Long,
        val presence: List<OnlineMember> = emptyList(),
        val locks: List<HeldLock> = emptyList(),
    ) : ServerMessage

    @Serializable
    @SerialName("lock.granted")
    data class LockGranted(val cardId: String, @SerialName("expiresInMs") val expiresInMilliseconds: Long) :
        ServerMessage

    @Serializable
    @SerialName("lock.denied")
    // holderName is null when the lock was lost and nobody else holds the card.
    data class LockDenied(val cardId: String, val holderName: String? = null) : ServerMessage

    @Serializable
    @SerialName("lock.changed")
    // Everyone holding a valid lock on the card; empty when the card is free (D48).
    data class LockChanged(val cardId: String, val holderMemberIds: List<String>) : ServerMessage

    @Serializable
    @SerialName("presence")
    data class Presence(val members: List<OnlineMember>) : ServerMessage

    @Serializable
    @SerialName("drag")
    data class CardDragged(
        val memberId: String,
        val cardId: String,
        val x: Float,
        val y: Float,
    ) : ServerMessage

    @Serializable
    @SerialName("stroke.progress")
    data class StrokeBeingDrawn(
        val memberId: String,
        val cardId: String,
        val strokeId: String,
        val points: List<StrokePoint>,
        val color: StrokeColor,
        val width: Float,
    ) : ServerMessage

    @Serializable
    @SerialName("error")
    data class Error(val code: ProtocolErrorCode) : ServerMessage
}

@Serializable
enum class ProtocolErrorCode {
    INVALID_MESSAGE,
    UPDATE_REQUIRED,
}

@Serializable
data class OnlineMember(val memberId: String, val displayName: String)

@Serializable
data class HeldLock(val cardId: String, val holderMemberIds: List<String>)

@Serializable
data class SequencedOperation(
    @SerialName("seq") val sequenceNumber: Long,
    @SerialName("op") val operation: BoardOperation,
)
