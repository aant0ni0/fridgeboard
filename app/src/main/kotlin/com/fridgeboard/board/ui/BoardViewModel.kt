package com.fridgeboard.board.ui

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fridgeboard.R
import com.fridgeboard.board.data.BoardRepository
import com.fridgeboard.board.data.ConnectionState
import com.fridgeboard.di.ApplicationScope
import com.fridgeboard.house.data.HouseFailure
import com.fridgeboard.house.data.HouseRepository
import com.fridgeboard.house.data.HouseResult
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.BoardRules
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.RejectionReason
import com.fridgeboard.shared.board.Stroke
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import com.fridgeboard.shared.board.sortKeyAfter
import com.fridgeboard.shared.board.sortKeyBetween
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.ServerMessage
import com.fridgeboard.shared.protocol.SyncTimings
import com.fridgeboard.sync.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val NEW_CARD_SHIFT = 30f
private const val GAP_BETWEEN_NEW_CARDS = 20f

// A message about a deleted card offers Undo, which brings the card back (D59).
// Others may join a drawing or a list someone is using (D48); a text card is theirs alone.
val CardType.canBeJoined: Boolean
    get() = this == CardType.DRAWING || this == CardType.LIST

data class BoardMessage(
    @StringRes val textId: Int,
    val holderName: String? = null,
    val deletedCardId: String? = null,
)

data class BoardUiState(
    val cards: List<Card>,
    val openCard: Card? = null,
    val message: BoardMessage? = null,
    val cardUserNames: Map<String, List<String>> = emptyMap(),
    val strokesBeingDrawn: Map<String, List<Stroke>> = emptyMap(),
    val onlineNames: List<String> = emptyList(),
    val isReadOnly: Boolean = true,
    val isLoading: Boolean = true,
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val syncStatus: SyncStatus = SyncStatus(),
    // Null until the membership is read, and on phones that joined before the server sent the name (D70).
    val houseName: String? = null,
    val inviteCode: String = "",
)

// What the others are doing right now: who uses which card, who is online and what they are drawing.
private data class BoardPresence(
    val cardUserNames: Map<String, List<String>>,
    val onlineNames: List<String>,
    val strokesBeingDrawn: Map<String, List<Stroke>>,
)

private data class Diagnostics(val connectionState: ConnectionState, val syncStatus: SyncStatus)

@HiltViewModel
class BoardViewModel @Inject constructor(
    private val boardRepository: BoardRepository,
    houseRepository: HouseRepository,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {
    private val openCardId = MutableStateFlow<String?>(null)
    private val message = MutableStateFlow<BoardMessage?>(null)
    private var cardIdWaitingForLock: String? = null
    private var movingCardId: String? = null
    private var lockRenewal: Job? = null
    private var textSaving: Job? = null

    private val presence = combine(
        boardRepository.cardUserNames,
        boardRepository.onlineNames,
        boardRepository.strokesBeingDrawn,
        ::BoardPresence,
    )

    private val diagnostics = combine(
        boardRepository.connectionState,
        boardRepository.syncStatus,
        ::Diagnostics,
    )

    private val boardUiState = combine(
        boardRepository.state,
        openCardId,
        message,
        presence,
        diagnostics,
    ) { board, currentOpenCardId, currentMessage, currentPresence, currentDiagnostics ->
        toUiState(board, currentOpenCardId, currentMessage, currentPresence, currentDiagnostics)
    }

    // The house details come from the membership saved on the phone (D70).
    val uiState: StateFlow<BoardUiState> = combine(
        boardUiState,
        // The board must not wait until the membership file is read.
        houseRepository.membership.onStart { emit(null) },
    ) { currentBoardUiState, membership ->
        currentBoardUiState.copy(
            houseName = membership?.houseName,
            inviteCode = membership?.inviteCode.orEmpty(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000),
        initialValue = toUiState(
            board = boardRepository.state.value,
            openCardId = null,
            message = null,
            presence = BoardPresence(
                cardUserNames = emptyMap(),
                onlineNames = emptyList(),
                strokesBeingDrawn = emptyMap(),
            ),
            diagnostics = Diagnostics(boardRepository.connectionState.value, boardRepository.syncStatus.value),
        ),
    )

    init {
        viewModelScope.launch {
            boardRepository.rejections.collect { rejection -> showRejection(rejection.reason, rejection.cardId) }
        }
        viewModelScope.launch {
            boardRepository.lockDenials.collect { lockDenial -> showLockDenial(lockDenial) }
        }
        viewModelScope.launch {
            boardRepository.lockGrants.collect { cardId -> openCardIfWaiting(cardId) }
        }
        viewModelScope.launch {
            boardRepository.syncStatus.collect { syncStatus ->
                if (isReadOnly(syncStatus)) giveUpCardsWithoutConnection()
            }
        }
    }

    fun addCard(visibleArea: Rect, cardType: CardType) {
        if (isReadOnly(boardRepository.syncStatus.value)) return

        val spot = findUncoveredSpot(visibleArea) ?: findFreeSpot(startingAt = spotCenteredOn(visibleArea.center))
        val newCard = BoardOperation.AddCard(
            cardId = UUID.randomUUID().toString(),
            cardType = cardType,
            x = spot.x,
            y = spot.y,
            color = nextCardColor(),
        )
        submit(newCard)
    }

    fun startMovingCard(cardId: String) {
        if (isReadOnly(boardRepository.syncStatus.value)) return

        viewModelScope.launch {
            if (isUsedInAnotherWindow(cardId)) {
                message.value = BoardMessage(R.string.card_open_in_another_window)
                return@launch
            }
            // Moving asks for the card's lock again, so a grant that follows is for moving, not for opening.
            if (cardIdWaitingForLock == cardId) {
                cardIdWaitingForLock = null
            }
            movingCardId = cardId
            takeLock(cardId, LockPurpose.MOVE)
        }
    }

    fun dragCard(cardId: String, x: Float, y: Float) {
        viewModelScope.launch { boardRepository.dragCard(cardId, x, y) }
    }

    // A card dropped just after the connection was lost goes back to its place: nothing may change offline.
    fun moveCard(cardId: String, x: Float, y: Float) {
        if (movingCardId != cardId) return
        movingCardId = null

        viewModelScope.launch {
            val isOnline = !isReadOnly(boardRepository.syncStatus.value)
            if (isOnline && boardRepository.hasRequestedLock(cardId)) {
                submitAndShowRejection(BoardOperation.MoveCard(cardId, x, y))
            }
            boardRepository.releaseLock(cardId)
        }
    }

    fun cancelMovingCard(cardId: String) {
        if (movingCardId != cardId) return
        movingCardId = null

        viewModelScope.launch { boardRepository.releaseLock(cardId) }
    }

    // The card opens only when the server grants its lock, so a card that someone else took never flashes open.
    fun openCard(cardId: String) {
        if (isReadOnly(boardRepository.syncStatus.value)) return
        val blockingUserName = nameOfUserBlocking(cardId)
        if (blockingUserName != null) {
            message.value = BoardMessage(R.string.card_used_by, blockingUserName)
            return
        }
        if (openCardId.value != null) return
        if (cardIdWaitingForLock == cardId) return

        viewModelScope.launch {
            if (isUsedInAnotherWindow(cardId)) {
                message.value = BoardMessage(R.string.card_open_in_another_window)
                return@launch
            }
            // The last tap wins: a card that got no answer, for example because it was just deleted, is given up.
            stopWaitingForLock()
            cardIdWaitingForLock = cardId
            takeLock(cardId, editingPurposeOf(cardId))
        }
    }

    private fun nameOfUserBlocking(cardId: String): String? {
        val card = boardRepository.state.value.cards.find { boardCard -> boardCard.id == cardId } ?: return null
        if (card.type.canBeJoined) return null
        return uiState.value.cardUserNames[cardId]?.firstOrNull()
    }

    // The phone holds one lock per card for all its windows, so a second window must not take the card:
    // giving the lock back there would take it from the window that is still editing.
    private suspend fun isUsedInAnotherWindow(cardId: String): Boolean {
        if (cardId in cardIdsUsedByThisWindow()) return false
        return boardRepository.hasRequestedLock(cardId)
    }

    private fun cardIdsUsedByThisWindow(): List<String> =
        listOfNotNull(openCardId.value, cardIdWaitingForLock, movingCardId)

    // Several people may draw on one card or edit one list at once, but only one may write a card's text (D48).
    private fun editingPurposeOf(cardId: String): LockPurpose {
        val card = boardRepository.state.value.cards.find { boardCard -> boardCard.id == cardId }
        if (card?.type == CardType.DRAWING) return LockPurpose.DRAW
        if (card?.type == CardType.LIST) return LockPurpose.EDIT_LIST
        return LockPurpose.EDIT_TEXT
    }

    // Saved a moment after the last keystroke, so the others see the text as it is written (D46).
    fun changeOpenCardText(newText: String) {
        val cardId = openCardId.value ?: return
        textSaving?.cancel()
        textSaving = viewModelScope.launch {
            delay(SyncTimings.TEXT_SAVE_DELAY)
            saveTextIfChanged(cardId, newText)
        }
    }

    fun closeCardAndSaveText(newText: String) {
        val cardId = openCardId.value ?: return
        openCardId.value = null
        textSaving?.cancel()
        viewModelScope.launch {
            saveTextIfChanged(cardId, newText)
            boardRepository.releaseLock(cardId)
        }
    }

    // Sent to the others while the finger moves; the engine sends it at most every 50 ms (T9).
    fun shareStrokeInProgress(strokeId: String, points: List<StrokePoint>, penColor: StrokeColor) {
        val cardId = openCardId.value ?: return
        viewModelScope.launch {
            boardRepository.sendStrokeProgress(cardId, strokeId, points, penColor, STROKE_WIDTH)
        }
    }

    fun addStrokeToOpenCard(strokeId: String, points: List<StrokePoint>, penColor: StrokeColor) {
        val cardId = openCardId.value ?: return
        val newStroke = BoardOperation.AddStroke(
            cardId = cardId,
            strokeId = strokeId,
            points = points,
            color = penColor,
            width = STROKE_WIDTH,
        )
        submit(newStroke)
    }

    fun eraseStrokeFromOpenCard(strokeId: String) {
        val cardId = openCardId.value ?: return
        submit(BoardOperation.DeleteStroke(cardId, strokeId))
    }

    // The list functions take the card id, because the last edit of a list is sent while it closes,
    // when the card is no longer open (D51).
    fun changeListTitle(cardId: String, title: String) {
        submitListChange(BoardOperation.SetCardTitle(cardId, title))
    }

    fun addListItem(cardId: String, text: String) {
        val card = boardRepository.state.value.cards.find { boardCard -> boardCard.id == cardId } ?: return
        val lastSortKey = card.items.lastOrNull()?.sortKey
        val newItem = BoardOperation.AddListItem(
            cardId = cardId,
            itemId = UUID.randomUUID().toString(),
            text = text,
            sortKey = sortKeyAfter(lastSortKey),
        )
        submitListChange(newItem)
    }

    fun changeListItemText(cardId: String, itemId: String, text: String) {
        submitListChange(BoardOperation.SetListItemText(cardId, itemId, text))
    }

    fun checkListItem(cardId: String, itemId: String, checked: Boolean) {
        submitListChange(BoardOperation.CheckListItem(cardId, itemId, checked))
    }

    // Puts the item right after previousItemId, or at the top when it is null. Only the moved item gets a new key,
    // between its new neighbours, so moves of other items never clash (D20).
    fun moveListItem(cardId: String, itemId: String, previousItemId: String?) {
        val card = boardRepository.state.value.cards.find { boardCard -> boardCard.id == cardId } ?: return
        val oldIndex = card.items.indexOfFirst { item -> item.id == itemId }
        if (oldIndex == -1) return

        val otherItems = card.items.filterNot { item -> item.id == itemId }
        val previousIndex = otherItems.indexOfFirst { item -> item.id == previousItemId }
        // Someone deleted the item above meanwhile, so the dropped item stays where it was.
        if (previousItemId != null && previousIndex == -1) return
        val newIndex = previousIndex + 1
        if (newIndex == oldIndex) return

        val previousSortKey = otherItems.getOrNull(previousIndex)?.sortKey
        // Items added at the same moment may share a key (D20) and no key fits between them, so the next
        // neighbour is the first item with another key; the moved item then goes right after the whole group.
        val nextItem = otherItems.drop(newIndex).firstOrNull { item -> item.sortKey != previousSortKey }
        val sortKey = sortKeyBetween(previousSortKey, nextItem?.sortKey)
        submitListChange(BoardOperation.MoveListItem(cardId, itemId, sortKey))
    }

    fun deleteListItem(cardId: String, itemId: String) {
        submitListChange(BoardOperation.DeleteListItem(cardId, itemId))
    }

    fun changeOpenCardColor(color: CardColor) {
        val cardId = openCardId.value ?: return
        submit(BoardOperation.SetCardColor(cardId, color))
    }

    fun deleteOpenCard() {
        val cardId = openCardId.value ?: return
        openCardId.value = null
        textSaving?.cancel()
        deleteAndGiveBackLock(cardId)
    }

    // A moved card dropped on the trash.
    fun deleteMovedCard(cardId: String) {
        if (movingCardId != cardId) return
        movingCardId = null

        deleteAndGiveBackLock(cardId)
    }

    // The lock taken for opening or moving is given back.
    // A card dropped just after the connection was lost stays, because nothing may change offline (S6).
    private fun deleteAndGiveBackLock(cardId: String) {
        viewModelScope.launch {
            if (!isReadOnly(boardRepository.syncStatus.value)) {
                deleteAndOfferUndo(cardId)
            }
            boardRepository.releaseLock(cardId)
        }
    }

    private suspend fun deleteAndOfferUndo(cardId: String) {
        val rejectionReason = boardRepository.submit(BoardOperation.DeleteCard(cardId))
        if (rejectionReason != null) {
            showRejection(rejectionReason, cardId)
            return
        }
        message.value = BoardMessage(R.string.card_deleted, deletedCardId = cardId)
    }

    fun undoDelete(cardId: String) {
        if (isReadOnly(boardRepository.syncStatus.value)) return
        submit(BoardOperation.RestoreCard(cardId))
    }

    // Allowed even when the board is view only: a phone the server has already removed can no longer connect,
    // and leaving again is the only way out (D58).
    fun leaveHouse() {
        viewModelScope.launch {
            val result = boardRepository.leaveHouse()
            if (result is HouseResult.Failure) {
                message.value = BoardMessage(messageFor(result.reason))
            }
        }
    }

    fun messageShown() {
        message.value = null
    }

    private fun submit(operation: BoardOperation) {
        viewModelScope.launch { submitAndShowRejection(operation) }
    }

    // A list closed because the connection was lost sends nothing, because nothing may change offline (S6).
    // A list closed because it was deleted sends nothing either: its last edit is not needed.
    private fun submitListChange(operation: BoardOperation) {
        if (isReadOnly(boardRepository.syncStatus.value)) return
        val isCardOnBoard = boardRepository.state.value.cards.any { card -> card.id == operation.cardId }
        if (!isCardOnBoard) return
        submit(operation)
    }

    private suspend fun saveTextIfChanged(cardId: String, newText: String) {
        val currentText = boardRepository.state.value.cards.find { card -> card.id == cardId }?.text
        if (newText == currentText) return
        if (!boardRepository.hasRequestedLock(cardId)) return

        submitAndShowRejection(BoardOperation.SetCardText(cardId, newText))
    }

    private suspend fun submitAndShowRejection(operation: BoardOperation) {
        val rejectionReason = boardRepository.submit(operation)
        if (rejectionReason != null) {
            showRejection(rejectionReason, operation.cardId)
        }
    }

    private fun takeLock(cardId: String, purpose: LockPurpose) {
        viewModelScope.launch {
            boardRepository.acquireLock(cardId, purpose)
            keepRenewingLocks()
        }
    }

    // Runs while any lock is requested, and stops with this screen, so a lock left by a closed screen expires.
    private fun keepRenewingLocks() {
        if (lockRenewal?.isActive == true) return

        lockRenewal = viewModelScope.launch {
            while (boardRepository.hasRequestedAnyLock()) {
                delay(SyncTimings.LOCK_RENEW_INTERVAL)
                boardRepository.renewLocks()
            }
        }
    }

    // The locks belong to the phone and another open window keeps renewing them, so a closed window
    // gives back the card it has open, is waiting for or is moving. Its own scope has already stopped by now.
    override fun onCleared() {
        val cardIdsOfThisWindow = cardIdsUsedByThisWindow()
        applicationScope.launch {
            for (cardId in cardIdsOfThisWindow) {
                boardRepository.releaseLock(cardId)
            }
        }
    }

    // Without a connection the board is view only (S6): no change could be confirmed, and no lock granted.
    private fun isReadOnly(syncStatus: SyncStatus): Boolean = !syncStatus.isConnected

    private fun messageFor(failure: HouseFailure): Int = when (failure) {
        HouseFailure.NO_CONNECTION -> R.string.error_no_connection

        HouseFailure.INVALID_NAME,
        HouseFailure.INVITE_CODE_NOT_FOUND,
        HouseFailure.TOO_MANY_ATTEMPTS,
        HouseFailure.SERVER_ERROR,
        -> R.string.error_server
    }

    // An open card is closed without saving what was typed in the last moment, because nothing may change offline.
    private fun giveUpCardsWithoutConnection() {
        stopWaitingForLock()
        val cardId = openCardId.value ?: return
        openCardId.value = null
        textSaving?.cancel()
        viewModelScope.launch { boardRepository.releaseLock(cardId) }
    }

    private fun stopWaitingForLock() {
        val cardId = cardIdWaitingForLock ?: return
        cardIdWaitingForLock = null
        viewModelScope.launch { boardRepository.releaseLock(cardId) }
    }

    private fun openCardIfWaiting(cardId: String) {
        if (cardId != cardIdWaitingForLock) return

        cardIdWaitingForLock = null
        openCardId.value = cardId
    }

    private fun showLockDenial(lockDenial: ServerMessage.LockDenied) {
        if (cardIdWaitingForLock == lockDenial.cardId) {
            cardIdWaitingForLock = null
        }
        // After a reconnect the lock of an open card is asked for again, and someone else may have taken it.
        if (openCardId.value == lockDenial.cardId) {
            openCardId.value = null
        }
        val holderName = lockDenial.holderName
        if (holderName == null) {
            message.value = BoardMessage(R.string.card_locked)
            return
        }
        message.value = BoardMessage(R.string.card_used_by, holderName)
    }

    // A card someone else is using is refused with their name, when this phone knows who it is.
    private fun showRejection(rejectionReason: RejectionReason, cardId: String?) {
        val cardUserName = cardId?.let { rejectedCardId -> uiState.value.cardUserNames[rejectedCardId]?.first() }
        if (rejectionReason == RejectionReason.LOCKED && cardUserName != null) {
            message.value = BoardMessage(R.string.card_used_by, cardUserName)
            return
        }
        message.value = BoardMessage(messageFor(rejectionReason))
    }

    // Tries spots next to each other around the middle of the visible part of the board, nearest first, and takes
    // the first one where the new card covers no other card. Null when the visible part has no such spot (D86).
    private fun findUncoveredSpot(visibleArea: Rect): Offset? {
        val middleSpot = spotCenteredOn(visibleArea.center)
        val spotsNearestFirst = spotsAround(middleSpot).sortedBy { spot -> (spot - middleSpot).getDistance() }
        return spotsNearestFirst.firstOrNull { spot -> fitsInside(spot, visibleArea) && !coversAnyCard(spot) }
    }

    private fun spotsAround(middleSpot: Offset): List<Offset> {
        val step = BoardRules.CARD_SIZE + GAP_BETWEEN_NEW_CARDS
        val stepsAcrossBoard = (BoardRules.BOARD_HEIGHT / step).toInt()
        val spots = mutableListOf<Offset>()
        for (row in -stepsAcrossBoard..stepsAcrossBoard) {
            for (column in -stepsAcrossBoard..stepsAcrossBoard) {
                spots += Offset(middleSpot.x + column * step, middleSpot.y + row * step)
            }
        }
        return spots
    }

    private fun fitsInside(spot: Offset, visibleArea: Rect): Boolean {
        val cardArea = cardAreaAt(spot)
        return cardArea.left >= visibleArea.left &&
            cardArea.top >= visibleArea.top &&
            cardArea.right <= visibleArea.right &&
            cardArea.bottom <= visibleArea.bottom
    }

    private fun coversAnyCard(spot: Offset): Boolean {
        val newCardArea = cardAreaAt(spot)
        val cards = boardRepository.state.value.cards
        return cards.any { card -> newCardArea.overlaps(cardAreaAt(Offset(card.x, card.y))) }
    }

    private fun cardAreaAt(spot: Offset) = Rect(spot, Size(BoardRules.CARD_SIZE, BoardRules.CARD_SIZE))

    private fun spotCenteredOn(center: Offset): Offset {
        val centeredSpot = Offset(x = center.x - BoardRules.CARD_SIZE / 2, y = center.y - BoardRules.CARD_SIZE / 2)
        return clampToBoard(centeredSpot)
    }

    // When the visible part is full, a new card is shifted so it does not hide another one
    // at exactly the same spot (D7).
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
        RejectionReason.CARD_STROKE_LIMIT -> R.string.drawing_full
        RejectionReason.BOARD_STROKE_LIMIT -> R.string.board_drawings_full
        RejectionReason.LOCKED -> R.string.card_locked
        RejectionReason.NOT_FOUND -> R.string.card_not_found
        RejectionReason.INVALID -> R.string.change_not_allowed
        RejectionReason.TEXT_CHANGED -> R.string.text_changed_meanwhile
    }

    // Cards later in the list are drawn on top, so the order follows z.
    private fun toUiState(
        board: BoardState,
        openCardId: String?,
        message: BoardMessage?,
        presence: BoardPresence,
        diagnostics: Diagnostics,
    ): BoardUiState {
        val cardsFromBottomToTop = board.cards.sortedBy { card -> card.z }
        val openCard = board.cards.find { card -> card.id == openCardId }
        return BoardUiState(
            cards = cardsFromBottomToTop,
            openCard = openCard,
            message = message,
            cardUserNames = presence.cardUserNames,
            strokesBeingDrawn = presence.strokesBeingDrawn,
            onlineNames = presence.onlineNames,
            isReadOnly = isReadOnly(diagnostics.syncStatus),
            isLoading = !diagnostics.syncStatus.isBoardLoaded,
            connectionState = diagnostics.connectionState,
            syncStatus = diagnostics.syncStatus,
        )
    }
}
