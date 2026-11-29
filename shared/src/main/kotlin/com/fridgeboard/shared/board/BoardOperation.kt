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
    @SerialName("card.setTitle")
    data class SetCardTitle(override val cardId: String, val title: String) : BoardOperation

    @Serializable
    @SerialName("card.delete")
    data class DeleteCard(override val cardId: String) : BoardOperation

    // Undo of a deletion. The phone sends only the ID, because a drawing is too large for one message;
    // the server takes the card from its database and sends it to everyone in `card` (D59).
    @Serializable
    @SerialName("card.restore")
    data class RestoreCard(override val cardId: String, val card: Card? = null) : BoardOperation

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

    @Serializable
    @SerialName("item.add")
    data class AddListItem(
        override val cardId: String,
        val itemId: String,
        val text: String,
        val sortKey: String,
    ) : BoardOperation

    @Serializable
    @SerialName("item.setText")
    data class SetListItemText(
        override val cardId: String,
        val itemId: String,
        val text: String,
    ) : BoardOperation

    @Serializable
    @SerialName("item.check")
    data class CheckListItem(
        override val cardId: String,
        val itemId: String,
        val checked: Boolean,
    ) : BoardOperation

    @Serializable
    @SerialName("item.move")
    data class MoveListItem(
        override val cardId: String,
        val itemId: String,
        val sortKey: String,
    ) : BoardOperation

    @Serializable
    @SerialName("item.delete")
    data class DeleteListItem(override val cardId: String, val itemId: String) : BoardOperation
}
