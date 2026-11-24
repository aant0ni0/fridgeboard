package com.fridgeboard.shared.board

import kotlinx.serialization.Serializable

@Serializable
enum class RejectionReason {
    CARD_LIMIT,
    CARD_STROKE_LIMIT,
    BOARD_STROKE_LIMIT,
    LOCKED,
    NOT_FOUND,
    INVALID,
}
