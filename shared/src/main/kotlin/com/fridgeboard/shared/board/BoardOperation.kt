package com.fridgeboard.shared.board

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface BoardOperation {
    @Serializable
    @SerialName("card.add")
    data class AddCard(
        val cardId: String,
        val cardType: CardType,
        val x: Float,
        val y: Float,
        val color: CardColor,
    ) : BoardOperation

    @Serializable
    @SerialName("card.move")
    data class MoveCard(
        val cardId: String,
        val x: Float,
        val y: Float,
    ) : BoardOperation

    @Serializable
    @SerialName("card.setText")
    data class SetCardText(val cardId: String, val text: String) : BoardOperation

    @Serializable
    @SerialName("card.setColor")
    data class SetCardColor(val cardId: String, val color: CardColor) : BoardOperation

    @Serializable
    @SerialName("card.delete")
    data class DeleteCard(val cardId: String) : BoardOperation
}
