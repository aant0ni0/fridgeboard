package com.fridgeboard.board.ui

import androidx.compose.ui.graphics.Color
import com.fridgeboard.shared.board.CardColor

fun CardColor.toComposeColor(): Color = when (this) {
    CardColor.YELLOW -> Color(0xFFFFF59D)
    CardColor.PINK -> Color(0xFFF8BBD0)
    CardColor.BLUE -> Color(0xFFBBDEFB)
    CardColor.GREEN -> Color(0xFFC8E6C9)
}
