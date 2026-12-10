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

    // Sent only for a change that carries the text it expects, which only newer apps send (D83).
    TEXT_CHANGED,
}
