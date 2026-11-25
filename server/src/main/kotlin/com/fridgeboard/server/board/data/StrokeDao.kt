package com.fridgeboard.server.board.data

import com.fridgeboard.server.database.StrokeTable
import com.fridgeboard.shared.board.Stroke
import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

// Queries on the stroke table. They run inside the transaction of PostgresBoardRepository.
object StrokeDao {
    // The strokes of each card, from the bottom one to the top one.
    fun loadStrokesByCardId(boardId: Uuid): Map<String, List<Stroke>> {
        val rows = StrokeTable
            .selectAll()
            .where { (StrokeTable.boardId eq boardId) and (StrokeTable.deleted eq false) }
            .orderBy(StrokeTable.z)
        val strokesByCardId = mutableMapOf<String, MutableList<Stroke>>()
        for (row in rows) {
            val cardId = row[StrokeTable.cardId].toString()
            val strokesOfCard = strokesByCardId.getOrPut(cardId) { mutableListOf() }
            strokesOfCard.add(row.toStroke())
        }
        return strokesByCardId
    }

    fun insertStroke(boardId: Uuid, cardId: String, stroke: Stroke) {
        StrokeTable.insert { row ->
            row[StrokeTable.id] = Uuid.parse(stroke.id)
            row[StrokeTable.boardId] = boardId
            row[StrokeTable.cardId] = Uuid.parse(cardId)
            row[StrokeTable.points] = stroke.points
            row[StrokeTable.color] = stroke.color
            row[StrokeTable.width] = stroke.width
            row[StrokeTable.z] = stroke.z
            row[StrokeTable.deleted] = false
        }
    }

    // Only a stroke of the given card is marked, the same as the board rules remove it only from that card.
    fun markStrokeDeleted(boardId: Uuid, cardId: String, strokeId: String) {
        val isThatStroke = (StrokeTable.boardId eq boardId) and
            (StrokeTable.cardId eq Uuid.parse(cardId)) and
            (StrokeTable.id eq Uuid.parse(strokeId))
        StrokeTable.update(where = { isThatStroke }) { row ->
            row[StrokeTable.deleted] = true
        }
    }

    private fun ResultRow.toStroke(): Stroke = Stroke(
        id = this[StrokeTable.id].toString(),
        points = this[StrokeTable.points],
        color = this[StrokeTable.color],
        width = this[StrokeTable.width],
        z = this[StrokeTable.z],
    )
}
