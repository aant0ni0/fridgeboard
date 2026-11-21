package com.fridgeboard.board.data

class InMemoryBoardDao : BoardDao {
    private val cardsById = mutableMapOf<String, CardSnapshotEntity>()
    private var syncMeta: SyncMetaEntity? = null

    override suspend fun getCards(): List<CardSnapshotEntity> = cardsById.values.toList()

    override suspend fun getSyncMeta(): SyncMetaEntity? = syncMeta

    override suspend fun upsertCards(cards: List<CardSnapshotEntity>) {
        for (card in cards) {
            cardsById[card.cardId] = card
        }
    }

    override suspend fun deleteCards(cardIds: List<String>) {
        for (cardId in cardIds) {
            cardsById.remove(cardId)
        }
    }

    override suspend fun upsertSyncMeta(syncMeta: SyncMetaEntity) {
        this.syncMeta = syncMeta
    }

    override suspend fun deleteAllCards() {
        cardsById.clear()
    }

    override suspend fun deleteSyncMeta() {
        syncMeta = null
    }
}
