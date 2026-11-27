package com.fridgeboard.server.database

import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.CardType
import com.fridgeboard.shared.board.StrokeColor
import com.fridgeboard.shared.board.StrokePoint
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.json.jsonb

object BoardTable : Table("board") {
    val id = uuid("id")
    val houseId = uuid("house_id")
    val kind = text("kind")

    override val primaryKey = PrimaryKey(id)
}

object CardTable : Table("card") {
    val id = uuid("id")
    val boardId = uuid("board_id")
    val type = enumerationByName<CardType>("type", length = 32)
    val x = float("x")
    val y = float("y")
    val z = long("z")
    val color = enumerationByName<CardColor>("color", length = 32)
    val text = text("text")
    val title = text("title")
    val deleted = bool("deleted")

    override val primaryKey = PrimaryKey(boardId, id)
}

object StrokeTable : Table("stroke") {
    val id = uuid("id")
    val boardId = uuid("board_id")
    val cardId = uuid("card_id")
    val points = jsonb("points", Json, ListSerializer(StrokePoint.serializer()))
    val color = enumerationByName<StrokeColor>("color", length = 32)
    val width = float("width")
    val z = long("z")
    val deleted = bool("deleted")

    override val primaryKey = PrimaryKey(boardId, id)
}

object ListItemTable : Table("list_item") {
    val id = uuid("id")
    val boardId = uuid("board_id")
    val cardId = uuid("card_id")
    val text = text("text")
    val checked = bool("checked")
    val sortKey = text("sort_key")
    val deleted = bool("deleted")

    override val primaryKey = PrimaryKey(boardId, id)
}

object OperationTable : Table("operation") {
    val houseId = uuid("house_id")
    val sequenceNumber = long("seq")
    val clientId = uuid("client_id")
    val mutationId = long("mutation_id")
    val operation = jsonb("payload", Json, BoardOperation.serializer())

    override val primaryKey = PrimaryKey(houseId, sequenceNumber)
}
