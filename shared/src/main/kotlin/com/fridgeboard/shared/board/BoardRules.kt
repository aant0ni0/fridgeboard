package com.fridgeboard.shared.board

object BoardRules {
    const val BOARD_WIDTH = 1000f
    const val BOARD_HEIGHT = 1600f
    const val CARD_SIZE = 200f
    const val MAX_CARDS = 40
    const val MAX_TEXT_LENGTH = 500
    const val MAX_STROKES_PER_CARD = 150
    const val MAX_STROKES_PER_BOARD = 600
    const val MAX_POINTS_PER_STROKE = 300
    const val MIN_STROKE_WIDTH = 1f
    const val MAX_STROKE_WIDTH = 20f
    const val MAX_LIST_ITEMS = 50
    const val MAX_LIST_ITEM_LENGTH = 200
    const val MAX_LIST_TITLE_LENGTH = 100
    const val MAX_SORT_KEY_LENGTH = 100

    // PostgreSQL rejects this character in text and JSON columns.
    private const val NULL_CHARACTER = '\u0000'

    fun validate(board: BoardState, operation: BoardOperation): RejectionReason? = when (operation) {
        is BoardOperation.AddCard -> when {
            board.cards.size >= MAX_CARDS -> RejectionReason.CARD_LIMIT
            board.hasCard(operation.cardId) -> RejectionReason.INVALID
            else -> null
        }

        is BoardOperation.MoveCard -> rejectIfMissing(board, operation.cardId)

        is BoardOperation.SetCardText -> when {
            operation.text.length > MAX_TEXT_LENGTH -> RejectionReason.INVALID
            NULL_CHARACTER in operation.text -> RejectionReason.INVALID
            else -> rejectIfMissing(board, operation.cardId)
        }

        is BoardOperation.SetCardColor -> rejectIfMissing(board, operation.cardId)

        is BoardOperation.DeleteCard -> rejectIfMissing(board, operation.cardId)

        is BoardOperation.RestoreCard -> restoreRejectionReason(board, operation)

        is BoardOperation.AddStroke -> strokeRejectionReason(board, operation)

        is BoardOperation.DeleteStroke -> strokeDeletionRejectionReason(board, operation)

        is BoardOperation.SetCardTitle -> when {
            !isAllowedText(operation.title, MAX_LIST_TITLE_LENGTH) -> RejectionReason.INVALID
            else -> listCardRejectionReason(board, operation.cardId)
        }

        is BoardOperation.AddListItem -> newItemRejectionReason(board, operation)

        is BoardOperation.SetListItemText -> when {
            !isAllowedText(operation.text, MAX_LIST_ITEM_LENGTH) -> RejectionReason.INVALID
            else -> listCardRejectionReason(board, operation.cardId)
        }

        is BoardOperation.CheckListItem -> listCardRejectionReason(board, operation.cardId)

        is BoardOperation.MoveListItem -> when {
            !isValidSortKey(operation.sortKey) -> RejectionReason.INVALID
            else -> listCardRejectionReason(board, operation.cardId)
        }

        is BoardOperation.DeleteListItem -> listCardRejectionReason(board, operation.cardId)
    }

    // Expects an operation that passed validate().
    fun applyOperation(board: BoardState, operation: BoardOperation, sequenceNumber: Long): BoardState =
        when (operation) {
            is BoardOperation.AddCard -> {
                val newCard = Card(
                    id = operation.cardId,
                    type = operation.cardType,
                    x = clampX(operation.x),
                    y = clampY(operation.y),
                    z = sequenceNumber,
                    color = operation.color,
                )
                board.copy(cards = board.cards + newCard)
            }

            is BoardOperation.MoveCard -> board.moveCardToTop(operation.cardId) { card ->
                card.copy(x = clampX(operation.x), y = clampY(operation.y), z = sequenceNumber)
            }

            is BoardOperation.SetCardText -> board.updateCard(operation.cardId) { card ->
                card.copy(text = operation.text)
            }

            is BoardOperation.SetCardColor -> board.updateCard(operation.cardId) { card ->
                card.copy(color = operation.color)
            }

            is BoardOperation.RestoreCard -> restoreCard(board, operation, sequenceNumber)

            is BoardOperation.DeleteCard -> board.copy(
                cards = board.cards.filterNot { card -> card.id == operation.cardId },
            )

            is BoardOperation.AddStroke -> board.updateCard(operation.cardId) { card ->
                val newStroke = Stroke(
                    id = operation.strokeId,
                    points = operation.points,
                    color = operation.color,
                    width = operation.width,
                    z = sequenceNumber,
                )
                card.copy(strokes = card.strokes + newStroke)
            }

            is BoardOperation.DeleteStroke -> board.updateCard(operation.cardId) { card ->
                card.copy(strokes = card.strokes.filterNot { stroke -> stroke.id == operation.strokeId })
            }

            is BoardOperation.SetCardTitle -> board.updateCard(operation.cardId) { card ->
                card.copy(title = operation.title)
            }

            is BoardOperation.AddListItem -> board.updateCard(operation.cardId) { card ->
                val newItem = ListItem(
                    id = operation.itemId,
                    text = operation.text,
                    checked = false,
                    sortKey = operation.sortKey,
                )
                val items = card.items + newItem
                card.copy(items = items.sortedForDisplay())
            }

            is BoardOperation.SetListItemText -> board.updateListItem(operation.cardId, operation.itemId) { item ->
                item.copy(text = operation.text)
            }

            is BoardOperation.CheckListItem -> board.updateListItem(operation.cardId, operation.itemId) { item ->
                item.copy(checked = operation.checked)
            }

            is BoardOperation.MoveListItem -> board.updateCard(operation.cardId) { card ->
                val items = card.items.map { item ->
                    if (item.id == operation.itemId) item.copy(sortKey = operation.sortKey) else item
                }
                card.copy(items = items.sortedForDisplay())
            }

            is BoardOperation.DeleteListItem -> board.updateCard(operation.cardId) { card ->
                card.copy(items = card.items.filterNot { item -> item.id == operation.itemId })
            }
        }

    // The limits keep a drawing card and the whole board small enough to store and load (D50).
    private fun strokeRejectionReason(board: BoardState, operation: BoardOperation.AddStroke): RejectionReason? {
        val card = board.findCard(operation.cardId) ?: return RejectionReason.NOT_FOUND
        if (card.type != CardType.DRAWING) return RejectionReason.INVALID
        if (operation.points.isEmpty() || operation.points.size > MAX_POINTS_PER_STROKE) return RejectionReason.INVALID
        if (!operation.points.all { point -> isOnCard(point) }) return RejectionReason.INVALID
        if (operation.width !in MIN_STROKE_WIDTH..MAX_STROKE_WIDTH) return RejectionReason.INVALID
        if (board.hasStroke(operation.strokeId)) return RejectionReason.INVALID
        if (card.strokes.size >= MAX_STROKES_PER_CARD) return RejectionReason.CARD_STROKE_LIMIT
        if (board.strokeCount() >= MAX_STROKES_PER_BOARD) return RejectionReason.BOARD_STROKE_LIMIT
        return null
    }

    // A stroke that is already gone is not an error: two people may erase it at the same time (S3).
    private fun strokeDeletionRejectionReason(
        board: BoardState,
        operation: BoardOperation.DeleteStroke,
    ): RejectionReason? {
        val card = board.findCard(operation.cardId) ?: return RejectionReason.NOT_FOUND
        if (card.type != CardType.DRAWING) return RejectionReason.INVALID
        return null
    }

    // A change to an item that someone has just deleted is not an error and changes nothing, like erasing
    // a stroke twice: two people may work on one list at the same time (S5).
    private fun listCardRejectionReason(board: BoardState, cardId: String): RejectionReason? {
        val card = board.findCard(cardId) ?: return RejectionReason.NOT_FOUND
        if (card.type != CardType.LIST) return RejectionReason.INVALID
        return null
    }

    // The limits keep a list small enough to store and load (D50).
    private fun newItemRejectionReason(board: BoardState, operation: BoardOperation.AddListItem): RejectionReason? {
        val card = board.findCard(operation.cardId) ?: return RejectionReason.NOT_FOUND
        if (card.type != CardType.LIST) return RejectionReason.INVALID
        if (!isAllowedText(operation.text, MAX_LIST_ITEM_LENGTH)) return RejectionReason.INVALID
        if (!isValidSortKey(operation.sortKey)) return RejectionReason.INVALID
        if (board.hasListItem(operation.itemId)) return RejectionReason.INVALID
        if (card.items.size >= MAX_LIST_ITEMS) return RejectionReason.INVALID
        return null
    }

    private fun isAllowedText(text: String, maxLength: Int): Boolean =
        text.length <= maxLength && NULL_CHARACTER !in text

    private fun BoardState.hasListItem(itemId: String): Boolean =
        cards.any { card -> card.items.any { item -> item.id == itemId } }

    private fun BoardState.updateListItem(cardId: String, itemId: String, change: (ListItem) -> ListItem): BoardState =
        updateCard(cardId) { card ->
            card.copy(items = card.items.map { item -> if (item.id == itemId) change(item) else item })
        }

    private fun isOnCard(point: StrokePoint): Boolean {
        val cardSize = CARD_SIZE.toInt()
        return point.x in 0..cardSize && point.y in 0..cardSize
    }

    // Without the card (on the phone, before the server sends it) only the free place on the board is checked.
    private fun restoreRejectionReason(board: BoardState, operation: BoardOperation.RestoreCard): RejectionReason? {
        if (board.hasCard(operation.cardId)) return RejectionReason.INVALID
        if (board.cards.size >= MAX_CARDS) return RejectionReason.CARD_LIMIT

        val card = operation.card ?: return null
        if (card.id != operation.cardId) return RejectionReason.INVALID
        if (board.strokeCount() + card.strokes.size > MAX_STROKES_PER_BOARD) return RejectionReason.BOARD_STROKE_LIMIT
        return null
    }

    // The card comes back on top, like a moved card, so it goes to the end of the list (D7, D59).
    private fun restoreCard(
        board: BoardState,
        operation: BoardOperation.RestoreCard,
        sequenceNumber: Long,
    ): BoardState {
        val card = operation.card ?: return board
        val cardOnTop = card.copy(z = sequenceNumber)
        return board.copy(cards = board.cards + cardOnTop)
    }

    private fun BoardState.hasStroke(strokeId: String): Boolean =
        cards.any { card -> card.strokes.any { stroke -> stroke.id == strokeId } }

    private fun BoardState.strokeCount(): Int = cards.sumOf { card -> card.strokes.size }

    private fun rejectIfMissing(board: BoardState, cardId: String): RejectionReason? =
        if (board.hasCard(cardId)) null else RejectionReason.NOT_FOUND

    private fun BoardState.hasCard(cardId: String): Boolean = cards.any { card -> card.id == cardId }

    private fun BoardState.findCard(cardId: String): Card? = cards.find { card -> card.id == cardId }

    private fun BoardState.updateCard(cardId: String, change: (Card) -> Card): BoardState =
        copy(cards = cards.map { card -> if (card.id == cardId) change(card) else card })

    // The cards are kept from the bottom to the top (z), like the database gives them, so every copy of a board is equal.
    private fun BoardState.moveCardToTop(cardId: String, change: (Card) -> Card): BoardState {
        val card = findCard(cardId) ?: return this
        val otherCards = cards.filterNot { otherCard -> otherCard.id == cardId }
        return copy(cards = otherCards + change(card))
    }

    fun clampX(x: Float): Float = x.coerceIn(0f, BOARD_WIDTH - CARD_SIZE)

    fun clampY(y: Float): Float = y.coerceIn(0f, BOARD_HEIGHT - CARD_SIZE)
}
