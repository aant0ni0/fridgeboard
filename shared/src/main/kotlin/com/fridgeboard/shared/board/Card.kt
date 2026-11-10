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
)

@Serializable
enum class CardType {
    TEXT,
}

@Serializable
enum class CardColor {
    YELLOW,
    PINK,
    BLUE,
    GREEN,
}
