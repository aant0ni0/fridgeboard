package com.fridgeboard.shared.board

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface BoardOperation {
    val cardId: String

    @Serializable
    @SerialName("card.add")
    data class AddCard(
        override val cardId: String,
        val cardType: CardType,
        val x: Float,
        val y: Float,
        val color: CardColor,
    ) : BoardOperation

    @Serializable
    @SerialName("card.move")
    data class MoveCard(
        override val cardId: String,
        val x: Float,
        val y: Float,
    ) : BoardOperation

    @Serializable
    @SerialName("card.setText")
    data class SetCardText(override val cardId: String, val text: String) : BoardOperation

    @Serializable
    @SerialName("card.setColor")
    data class SetCardColor(override val cardId: String, val color: CardColor) : BoardOperation

    @Serializable
    @SerialName("card.delete")
    data class DeleteCard(override val cardId: String) : BoardOperation

    @Serializable
    @SerialName("stroke.add")
    data class AddStroke(
        override val cardId: String,
        val strokeId: String,
        val points: List<StrokePoint>,
        val color: StrokeColor,
        val width: Float,
    ) : BoardOperation

    @Serializable
    @SerialName("stroke.delete")
    data class DeleteStroke(override val cardId: String, val strokeId: String) : BoardOperation
}
