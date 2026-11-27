package com.fridgeboard.shared.board

import kotlinx.serialization.Serializable

// One line of a list card. Each item is changed on its own, so people editing different items never interfere (S5).
@Serializable
data class ListItem(
    val id: String,
    val text: String,
    val checked: Boolean,
    val sortKey: String,
)

// Two items with the same sort key are put in the order of their ids, so every phone shows the same order (D20).
fun List<ListItem>.sortedForDisplay(): List<ListItem> =
    sortedWith(compareBy({ item -> item.sortKey }, { item -> item.id }))
