package com.fridgeboard.server.board.data

import com.fridgeboard.server.database.ListItemTable
import com.fridgeboard.shared.board.ListItem
import com.fridgeboard.shared.board.sortedForDisplay
import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

// Queries on the list item table. They run inside the transaction of PostgresBoardRepository.
object ListItemDao {
    // The items of each list card, in the same order as the board rules keep them.
    fun loadItemsByCardId(boardId: Uuid): Map<String, List<ListItem>> {
        val rows = ListItemTable
            .selectAll()
            .where { (ListItemTable.boardId eq boardId) and (ListItemTable.deleted eq false) }
        val itemsByCardId = mutableMapOf<String, MutableList<ListItem>>()
        for (row in rows) {
            val cardId = row[ListItemTable.cardId].toString()
            val itemsOfCard = itemsByCardId.getOrPut(cardId) { mutableListOf() }
            itemsOfCard.add(row.toListItem())
        }
        return itemsByCardId.mapValues { (_, items) -> items.sortedForDisplay() }
    }

    fun upsertItem(boardId: Uuid, cardId: String, item: ListItem) {
        ListItemTable.upsert { row ->
            row[ListItemTable.id] = Uuid.parse(item.id)
            row[ListItemTable.boardId] = boardId
            row[ListItemTable.cardId] = Uuid.parse(cardId)
            row[ListItemTable.text] = item.text
            row[ListItemTable.checked] = item.checked
            row[ListItemTable.sortKey] = item.sortKey
            row[ListItemTable.deleted] = false
        }
    }

    // Only an item of the given card is marked, the same as the board rules remove it only from that card.
    fun markItemDeleted(boardId: Uuid, cardId: String, itemId: String) {
        val isThatItem = (ListItemTable.boardId eq boardId) and
            (ListItemTable.cardId eq Uuid.parse(cardId)) and
            (ListItemTable.id eq Uuid.parse(itemId))
        ListItemTable.update(where = { isThatItem }) { row ->
            row[ListItemTable.deleted] = true
        }
    }

    private fun ResultRow.toListItem(): ListItem = ListItem(
        id = this[ListItemTable.id].toString(),
        text = this[ListItemTable.text],
        checked = this[ListItemTable.checked],
        sortKey = this[ListItemTable.sortKey],
    )
}
