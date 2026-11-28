package com.fridgeboard.board.data

import android.util.Log
import com.fridgeboard.shared.board.BoardState
import com.fridgeboard.shared.board.Card
import com.fridgeboard.sync.ConfirmedSnapshot
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private const val LOG_TAG = "BoardLocalDataSource"

@Singleton
class BoardLocalDataSource @Inject constructor(private val boardDao: BoardDao) {
    private var savedCardsById: Map<String, Card> = emptyMap()

    suspend fun load(houseId: String): ConfirmedSnapshot {
        val syncMeta = boardDao.getSyncMeta() ?: return ConfirmedSnapshot()
        if (syncMeta.houseId != houseId) {
            boardDao.clear()
            return ConfirmedSnapshot()
        }

        val cards = try {
            boardDao.getCards().map { entity -> Json.decodeFromString<Card>(entity.json) }
        } catch (exception: SerializationException) {
            Log.w(LOG_TAG, "The saved board cannot be read, the server will send it again", exception)
            boardDao.clear()
            return ConfirmedSnapshot()
        }
        savedCardsById = cards.associateBy { card -> card.id }
        // Room keeps no order, and the board keeps its cards from the bottom to the top.
        val cardsFromBottomToTop = cards.sortedBy { card -> card.z }
        return ConfirmedSnapshot(BoardState(cardsFromBottomToTop), syncMeta.lastSequenceNumber)
    }

    suspend fun clear() {
        boardDao.clear()
        savedCardsById = emptyMap()
    }

    suspend fun save(snapshot: ConfirmedSnapshot, houseId: String) {
        val currentCardsById = snapshot.board.cards.associateBy { card -> card.id }
        val changedCards = snapshot.board.cards.filter { card -> savedCardsById[card.id] != card }
        val removedCardIds = savedCardsById.keys.filter { cardId -> cardId !in currentCardsById }

        boardDao.saveChanges(
            changedCards = changedCards.map { card -> CardSnapshotEntity(card.id, Json.encodeToString(card)) },
            removedCardIds = removedCardIds,
            syncMeta = SyncMetaEntity(houseId = houseId, lastSequenceNumber = snapshot.sequenceNumber),
        )
        savedCardsById = currentCardsById
    }
}
