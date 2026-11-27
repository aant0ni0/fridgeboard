package com.fridgeboard.shared.board

import kotlinx.serialization.Serializable

@Serializable
data class Card(
    val id: String,
    val type: CardType,
    val x: Float,
    val y: Float,
    val z: Long,
    val color: CardColor,
    val text: String = "",
    val title: String = "",
    val strokes: List<Stroke> = emptyList(),
    val items: List<ListItem> = emptyList(),
)

@Serializable
enum class CardType {
    TEXT,
    LIST,
    DRAWING,
}

@Serializable
enum class CardColor {
    YELLOW,
    PINK,
    BLUE,
    GREEN,
}
