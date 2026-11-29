package com.fridgeboard.server.board.data

import com.fridgeboard.server.database.CardTable
import com.fridgeboard.shared.board.Card
import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.upsert

// Queries on the card table. They run inside the transaction of PostgresBoardRepository.
object CardDao {
    fun loadCards(boardId: Uuid): List<Card> = CardTable
        .selectAll()
        .where { (CardTable.boardId eq boardId) and (CardTable.deleted eq false) }
        .orderBy(CardTable.z)
        .map { row -> row.toCard() }

    fun loadDeletedCard(boardId: Uuid, cardId: String): Card? {
        val row = CardTable
            .selectAll()
            .where {
                (CardTable.boardId eq boardId) and (CardTable.id eq Uuid.parse(cardId)) and (CardTable.deleted eq true)
            }
            .singleOrNull()
        return row?.toCard()
    }

    fun upsertCard(boardId: Uuid, card: Card) {
        CardTable.upsert { row ->
            row[CardTable.id] = Uuid.parse(card.id)
            row[CardTable.boardId] = boardId
            row[CardTable.type] = card.type
            row[CardTable.x] = card.x
            row[CardTable.y] = card.y
            row[CardTable.z] = card.z
            row[CardTable.color] = card.color
            row[CardTable.text] = card.text
            row[CardTable.title] = card.title
            row[CardTable.deleted] = false
        }
    }

    fun markCardDeleted(boardId: Uuid, cardId: String) {
        CardTable.update(where = { (CardTable.boardId eq boardId) and (CardTable.id eq Uuid.parse(cardId)) }) { row ->
            row[CardTable.deleted] = true
        }
    }

    private fun ResultRow.toCard(): Card = Card(
        id = this[CardTable.id].toString(),
        type = this[CardTable.type],
        x = this[CardTable.x],
        y = this[CardTable.y],
        z = this[CardTable.z],
        color = this[CardTable.color],
        text = this[CardTable.text],
        title = this[CardTable.title],
    )
}
