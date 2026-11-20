package com.fridgeboard.board.ui

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fridgeboard.R
import com.fridgeboard.board.data.BoardRepository
import com.fridgeboard.board.data.ConnectionState
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.sync.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val NEW_CARD_SHIFT = 30f

data class BoardUiState(
    val cards: List<Card>,
    val openCard: Card? = null,
    @StringRes val messageId: Int? = null,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val syncStatus: SyncStatus = SyncStatus(),
)

@HiltViewModel
class BoardViewModel @Inject constructor(private val boardRepository: BoardRepository) : ViewModel() {
    private val openCardId = MutableStateFlow<String?>(null)
    private val messageId = MutableStateFlow<Int?>(null)

    val uiState: StateFlow<BoardUiState> = combine(
        boardRepository.state,
        openCardId,
        messageId,
        boardRepository.connectionState,
        boardRepository.syncStatus,
    ) { board, currentOpenCardId, currentMessageId, connectionState, syncStatus ->
        toUiState(board, currentOpenCardId, currentMessageId, connectionState, syncStatus)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = toUiState(
            board = boardRepository.state.value,
            openCardId = null,
            messageId = null,
            connectionState = boardRepository.connectionState.value,
            syncStatus = boardRepository.syncStatus.value,
        ),
    )

    init {
        viewModelScope.launch { boardRepository.connectUntilClosed() }
        viewModelScope.launch {
            boardRepository.rejections.collect { rejectionReason -> showRejection(rejectionReason) }
        }
    }

    fun addCard(visibleCenter: Offset) {
        val centeredSpot = Offset(
            x = visibleCenter.x - BoardRules.CARD_SIZE / 2,
            y = visibleCenter.y - BoardRules.CARD_SIZE / 2,
        )
        val spot = findFreeSpot(startingAt = clampToBoard(centeredSpot))
        val newCard = BoardOperation.AddCard(
            cardId = UUID.randomUUID().toString(),
            cardType = CardType.TEXT,
            x = spot.x,
            y = spot.y,
            color = nextCardColor(),
        )
        submit(newCard)
    }

    fun moveCard(cardId: String, x: Float, y: Float) {
        submit(BoardOperation.MoveCard(cardId, x, y))
    }

    fun openCard(cardId: String) {
        openCardId.value = cardId
    }

    fun closeCardAndSaveText(newText: String) {
        val cardId = openCardId.value ?: return
        openCardId.value = null
        val currentText = boardRepository.state.value.cards.find { card -> card.id == cardId }?.text
        if (newText != currentText) {
            submit(BoardOperation.SetCardText(cardId, newText))
        }
    }

    fun changeOpenCardColor(color: CardColor) {
        val cardId = openCardId.value ?: return
        submit(BoardOperation.SetCardColor(cardId, color))
    }

    fun deleteOpenCard() {
        val cardId = openCardId.value ?: return
        openCardId.value = null
        submit(BoardOperation.DeleteCard(cardId))
    }

    fun messageShown() {
        messageId.value = null
    }

    private fun submit(operation: BoardOperation) {
        viewModelScope.launch {
            val rejectionReason = boardRepository.submit(operation)
            if (rejectionReason != null) {
                showRejection(rejectionReason)
            }
        }
    }

    private fun showRejection(rejectionReason: RejectionReason) {
        messageId.value = messageFor(rejectionReason)
    }

    // A new card is shifted so it does not hide another one at exactly the same spot (D7).
    // The board holds at most MAX_CARDS cards, so one of that many different spots is always free.
    private fun findFreeSpot(startingAt: Offset): Offset {
        var spot = startingAt
        repeat(BoardRules.MAX_CARDS) {
            if (!isCardAt(spot)) return spot
            spot = nextSpotAfter(spot)
        }
        return spot
    }

    // Moves down and to the right; past an edge it starts again from the opposite edge.
    private fun nextSpotAfter(spot: Offset): Offset {
        val maxX = BoardRules.BOARD_WIDTH - BoardRules.CARD_SIZE
        val maxY = BoardRules.BOARD_HEIGHT - BoardRules.CARD_SIZE
        val nextX = if (spot.x + NEW_CARD_SHIFT > maxX) 0f else spot.x + NEW_CARD_SHIFT
        val nextY = if (spot.y + NEW_CARD_SHIFT > maxY) 0f else spot.y + NEW_CARD_SHIFT
        return Offset(nextX, nextY)
    }

    // Following the number of cards makes cards added one after another differ in color (D29).
    private fun nextCardColor(): CardColor {
        val colors = CardColor.entries
        val cardCount = boardRepository.state.value.cards.size
        return colors[cardCount % colors.size]
    }

    private fun isCardAt(spot: Offset): Boolean {
        val cards = boardRepository.state.value.cards
        return cards.any { card -> card.x == spot.x && card.y == spot.y }
    }

    private fun clampToBoard(spot: Offset) = Offset(BoardRules.clampX(spot.x), BoardRules.clampY(spot.y))

    private fun messageFor(rejectionReason: RejectionReason): Int = when (rejectionReason) {
        RejectionReason.CARD_LIMIT -> R.string.fridge_full
        RejectionReason.NOT_FOUND -> R.string.card_not_found
        RejectionReason.INVALID -> R.string.change_not_allowed
    }

    // Cards later in the list are drawn on top, so the order follows z.
    private fun toUiState(
        board: BoardState,
        openCardId: String?,
        messageId: Int?,
        connectionState: ConnectionState,
        syncStatus: SyncStatus,
    ): BoardUiState {
        val cardsFromBottomToTop = board.cards.sortedBy { card -> card.z }
        val openCard = board.cards.find { card -> card.id == openCardId }
        return BoardUiState(
            cards = cardsFromBottomToTop,
            openCard = openCard,
            messageId = messageId,
            connectionState = connectionState,
            syncStatus = syncStatus,
        )
    }
}
