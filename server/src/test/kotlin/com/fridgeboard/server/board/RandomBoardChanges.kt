package com.fridgeboard.server.board

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.ListItem
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.board.sortKeyAfter
import com.fridgeboard.shared.board.sortKeyBetween
import kotlin.random.Random
import kotlin.uuid.Uuid

// Every kind of change, so a new kind of operation fails the convergence tests until RandomBoardChanges makes it too.
val ALL_OPERATION_KINDS = setOf(
    "AddCard", "MoveCard", "SetCardText", "SetCardColor", "SetCardTitle", "DeleteCard", "RestoreCard",
    "AddStroke", "DeleteStroke",
    "AddListItem", "SetListItemText", "CheckListItem", "MoveListItem", "DeleteListItem",
)

// Makes random changes like a person using the app would, for the convergence tests.
class RandomBoardChanges(private val random: Random) {
    private val deletedCardIds = mutableListOf<String>()

    fun changeOf(board: BoardState): BoardOperation {
        if (deletedCardIds.isNotEmpty() && random.nextInt(10) == 0) return restoredCard()
        if (board.cards.isEmpty() || random.nextInt(5) == 0) return newCard()
        val card = board.cards.random(random)
        return randomChangeOf(card)
    }

    private fun newCard(): BoardOperation = BoardOperation.AddCard(
        cardId = newId(),
        cardType = CardType.entries.random(random),
        x = randomX(),
        y = randomY(),
        color = CardColor.entries.random(random),
    )

    // Every card may be moved, recoloured or deleted; the other changes depend on its type.
    private fun randomChangeOf(card: Card): BoardOperation {
        if (random.nextInt(3) == 0) return randomCardChange(card)
        return when (card.type) {
            CardType.TEXT -> BoardOperation.SetCardText(card.id, text = "text ${random.nextInt(100)}")
            CardType.DRAWING -> randomDrawingChange(card)
            CardType.LIST -> randomListChange(card)
        }
    }

    private fun randomCardChange(card: Card): BoardOperation = when (random.nextInt(3)) {
        0 -> BoardOperation.MoveCard(card.id, x = randomX(), y = randomY())
        1 -> BoardOperation.SetCardColor(card.id, color = CardColor.entries.random(random))
        else -> deletedCard(card)
    }

    private fun deletedCard(card: Card): BoardOperation {
        deletedCardIds.add(card.id)
        return BoardOperation.DeleteCard(card.id)
    }

    // Like Undo after deleting: the phone sends only the ID (D59). The card may already be back or still on
    // the board, if the deletion was refused; the server then refuses the restore.
    private fun restoredCard(): BoardOperation {
        val cardId = deletedCardIds.random(random)
        return BoardOperation.RestoreCard(cardId)
    }

    // Several phones draw and erase on one card at once (S3).
    private fun randomDrawingChange(card: Card): BoardOperation {
        if (card.strokes.isEmpty() || random.nextBoolean()) return newStroke(card)
        val stroke = card.strokes.random(random)
        return BoardOperation.DeleteStroke(card.id, stroke.id)
    }

    private fun newStroke(card: Card): BoardOperation {
        val cardSize = BoardRules.CARD_SIZE.toInt()
        val points = List(random.nextInt(1, 6)) {
            StrokePoint(x = random.nextInt(cardSize + 1), y = random.nextInt(cardSize + 1))
        }
        return BoardOperation.AddStroke(
            cardId = card.id,
            strokeId = newId(),
            points = points,
            color = StrokeColor.entries.random(random),
            width = BoardRules.MIN_STROKE_WIDTH,
        )
    }

    // Several phones change one list at once, item by item (S5).
    private fun randomListChange(card: Card): BoardOperation {
        if (card.items.isEmpty()) return newItem(card)
        val item = card.items.random(random)
        return when (random.nextInt(6)) {
            0 -> newItem(card)
            1 -> BoardOperation.SetListItemText(card.id, item.id, text = "item ${random.nextInt(100)}")
            2 -> BoardOperation.CheckListItem(card.id, item.id, checked = random.nextBoolean())
            3 -> movedItem(card, item)
            4 -> BoardOperation.DeleteListItem(card.id, item.id)
            else -> BoardOperation.SetCardTitle(card.id, title = "title ${random.nextInt(100)}")
        }
    }

    // Like the app, a new item goes after the last one. Two phones adding at once give their items the same key.
    private fun newItem(card: Card): BoardOperation = BoardOperation.AddListItem(
        cardId = card.id,
        itemId = newId(),
        text = "item ${random.nextInt(100)}",
        sortKey = sortKeyAfter(card.items.lastOrNull()?.sortKey),
    )

    // Like the app: the item goes to a random place, with a key before the next item that has another key.
    private fun movedItem(card: Card, item: ListItem): BoardOperation {
        val otherItems = card.items.filterNot { otherItem -> otherItem.id == item.id }
        val newIndex = random.nextInt(otherItems.size + 1)
        val previousSortKey = otherItems.getOrNull(newIndex - 1)?.sortKey
        val nextItem = otherItems.drop(newIndex).firstOrNull { otherItem -> otherItem.sortKey != previousSortKey }
        val sortKey = sortKeyBetween(previousSortKey, nextItem?.sortKey)
        return BoardOperation.MoveListItem(card.id, item.id, sortKey)
    }

    // IDs come from the seeded random, so a seed always gives the same changes. The server accepts only UUIDs.
    private fun newId(): String = Uuid.fromLongs(random.nextLong(), random.nextLong()).toString()

    private fun randomX(): Float = random.nextFloat() * BoardRules.BOARD_WIDTH

    private fun randomY(): Float = random.nextFloat() * BoardRules.BOARD_HEIGHT
}
