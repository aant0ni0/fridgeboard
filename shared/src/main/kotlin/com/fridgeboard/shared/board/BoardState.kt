package com.fridgeboard.shared.board

import kotlinx.serialization.Serializable

@Serializable
data class BoardState(val cards: List<Card> = emptyList())
