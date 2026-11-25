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

        is BoardOperation.AddStroke -> strokeRejectionReason(board, operation)

        is BoardOperation.DeleteStroke -> strokeDeletionRejectionReason(board, operation)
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

    private fun isOnCard(point: StrokePoint): Boolean {
        val cardSize = CARD_SIZE.toInt()
        return point.x in 0..cardSize && point.y in 0..cardSize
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

    fun clampX(x: Float): Float = x.coerceIn(0f, BOARD_WIDTH - CARD_SIZE)

    fun clampY(y: Float): Float = y.coerceIn(0f, BOARD_HEIGHT - CARD_SIZE)
}
