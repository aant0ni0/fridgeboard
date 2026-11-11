package com.fridgeboard.board.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.fridgeboard.R
import com.fridgeboard.shared.board.CardColor

fun CardColor.toComposeColor(): Color = when (this) {
    CardColor.YELLOW -> Color(0xFFFFF59D)
    CardColor.PINK -> Color(0xFFF8BBD0)
    CardColor.BLUE -> Color(0xFFBBDEFB)
    CardColor.GREEN -> Color(0xFFC8E6C9)
}

@StringRes
fun CardColor.nameId(): Int = when (this) {
    CardColor.YELLOW -> R.string.color_yellow
    CardColor.PINK -> R.string.color_pink
    CardColor.BLUE -> R.string.color_blue
    CardColor.GREEN -> R.string.color_green
}
