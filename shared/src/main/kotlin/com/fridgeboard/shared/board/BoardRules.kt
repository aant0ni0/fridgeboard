package com.fridgeboard.shared.board

object BoardRules {
    const val BOARD_WIDTH = 1000f
    const val BOARD_HEIGHT = 1600f
    const val CARD_SIZE = 200f
    const val MAX_CARDS = 40
    const val MAX_TEXT_LENGTH = 500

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

            is BoardOperation.MoveCard -> board.updateCard(operation.cardId) { card ->
                card.copy(x = clampX(operation.x), y = clampY(operation.y), z = sequenceNumber)
            }

            is BoardOperation.SetCardText -> board.updateCard(operation.cardId) { card ->
                card.copy(text = operation.text)
            }

            is BoardOperation.SetCardColor -> board.updateCard(operation.cardId) { card ->
                card.copy(color = operation.color)
            }

            is BoardOperation.DeleteCard -> board.copy(
                cards = board.cards.filterNot { card -> card.id == operation.cardId },
            )
        }

    private fun rejectIfMissing(board: BoardState, cardId: String): RejectionReason? =
        if (board.hasCard(cardId)) null else RejectionReason.NOT_FOUND

    private fun BoardState.hasCard(cardId: String): Boolean = cards.any { card -> card.id == cardId }

    private fun BoardState.updateCard(cardId: String, change: (Card) -> Card): BoardState =
        copy(cards = cards.map { card -> if (card.id == cardId) change(card) else card })

    fun clampX(x: Float): Float = x.coerceIn(0f, BOARD_WIDTH - CARD_SIZE)

    fun clampY(y: Float): Float = y.coerceIn(0f, BOARD_HEIGHT - CARD_SIZE)
}
