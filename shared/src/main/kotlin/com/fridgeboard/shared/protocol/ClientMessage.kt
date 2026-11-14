package com.fridgeboard.shared.protocol

import com.fridgeboard.shared.board.BoardOperation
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
}
