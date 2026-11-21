package com.fridgeboard.board.data

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Transaction
import androidx.room3.Upsert

@Dao
interface BoardDao {
    @Query("SELECT * FROM card_snapshot")
    suspend fun getCards(): List<CardSnapshotEntity>

    @Query("SELECT * FROM sync_meta LIMIT 1")
    suspend fun getSyncMeta(): SyncMetaEntity?

    @Upsert
    suspend fun upsertCards(cards: List<CardSnapshotEntity>)

    @Query("DELETE FROM card_snapshot WHERE cardId IN (:cardIds)")
    suspend fun deleteCards(cardIds: List<String>)

    @Upsert
    suspend fun upsertSyncMeta(syncMeta: SyncMetaEntity)

    @Query("DELETE FROM card_snapshot")
    suspend fun deleteAllCards()

    @Query("DELETE FROM sync_meta")
    suspend fun deleteSyncMeta()

    @Transaction
    suspend fun clear() {
        deleteAllCards()
        deleteSyncMeta()
    }

    @Transaction
    suspend fun saveChanges(
        changedCards: List<CardSnapshotEntity>,
        removedCardIds: List<String>,
        syncMeta: SyncMetaEntity,
    ) {
        upsertCards(changedCards)
        deleteCards(removedCardIds)
        upsertSyncMeta(syncMeta)
    }
}
