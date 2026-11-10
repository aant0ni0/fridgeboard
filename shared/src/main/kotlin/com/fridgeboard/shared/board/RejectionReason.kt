package com.fridgeboard.shared.board

import kotlinx.serialization.Serializable

@Serializable
enum class RejectionReason {
    CARD_LIMIT,
    NOT_FOUND,
    INVALID,
}
