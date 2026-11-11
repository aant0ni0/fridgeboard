package com.fridgeboard.board.data

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Singleton
class BoardRepository @Inject constructor() {
    private val mutableState = MutableStateFlow(BoardState())
    val state: StateFlow<BoardState> = mutableState.asStateFlow()

    private var lastSequenceNumber = 0L

    init {
        exampleCards.forEach { operation -> submit(operation) }
    }

    fun submit(operation: BoardOperation): RejectionReason? {
        val currentBoard = mutableState.value
        val rejectionReason = BoardRules.validate(currentBoard, operation)
        if (rejectionReason == null) {
            lastSequenceNumber++
            mutableState.value = BoardRules.applyOperation(currentBoard, operation, lastSequenceNumber)
        }
        return rejectionReason
    }
}

private val exampleCards = listOf(
    BoardOperation.AddCard("example-milk", CardType.TEXT, x = 80f, y = 120f, color = CardColor.YELLOW),
    BoardOperation.SetCardText("example-milk", text = "Buy milk"),
    BoardOperation.AddCard("example-plants", CardType.TEXT, x = 520f, y = 300f, color = CardColor.GREEN),
    BoardOperation.SetCardText("example-plants", text = "Water the plants"),
    BoardOperation.AddCard("example-rent", CardType.TEXT, x = 300f, y = 900f, color = CardColor.PINK),
    BoardOperation.SetCardText("example-rent", text = "Rent due Friday"),
    BoardOperation.AddCard("example-hello", CardType.TEXT, x = 380f, y = 1000f, color = CardColor.BLUE),
    BoardOperation.SetCardText("example-hello", text = "Hello!"),
)
