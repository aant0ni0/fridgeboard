package com.fridgeboard.sync

import com.fridgeboard.shared.board.RejectionReason

// cardId is null when the rejected change is no longer known on this phone.
data class Rejection(val reason: RejectionReason, val cardId: String?)
