package com.fridgeboard.board.ui

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.Color
import com.fridgeboard.R
import com.fridgeboard.shared.board.CardColor
import com.fridgeboard.shared.board.StrokeColor

fun CardColor.toComposeColor(): Color = when (this) {
    CardColor.YELLOW -> Color(0xFFFFE9A6)
    CardColor.PINK -> Color(0xFFF3CDCF)
    CardColor.BLUE -> Color(0xFFCEE3EE)
    CardColor.GREEN -> Color(0xFFD8E8C9)
}

@StringRes
fun CardColor.nameId(): Int = when (this) {
    CardColor.YELLOW -> R.string.color_yellow
    CardColor.PINK -> R.string.color_pink
    CardColor.BLUE -> R.string.color_blue
    CardColor.GREEN -> R.string.color_green
}

fun StrokeColor.toComposeColor(): Color = when (this) {
    StrokeColor.BLACK -> Color(0xFF212121)
    StrokeColor.RED -> Color(0xFFD32F2F)
    StrokeColor.BLUE -> Color(0xFF1976D2)
    StrokeColor.GREEN -> Color(0xFF388E3C)
}

@StringRes
fun StrokeColor.nameId(): Int = when (this) {
    StrokeColor.BLACK -> R.string.pen_black
    StrokeColor.RED -> R.string.pen_red
    StrokeColor.BLUE -> R.string.pen_blue
    StrokeColor.GREEN -> R.string.pen_green
}
