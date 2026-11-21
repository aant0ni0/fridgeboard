package com.fridgeboard.shared.board

import kotlinx.serialization.Serializable

@Serializable
enum class RejectionReason {
    CARD_LIMIT,
    LOCKED,
    NOT_FOUND,
    INVALID,
}
