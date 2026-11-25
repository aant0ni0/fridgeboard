package com.fridgeboard.board.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fridgeboard.R
import com.fridgeboard.shared.board.CardType

private const val ITEM_ANIMATION_MILLISECONDS = 150
private const val ITEM_ANIMATION_STEP_MILLISECONDS = 40
private const val ITEM_COUNT = 3

// The standard opacity of a Material 3 scrim.
private const val SCRIM_ALPHA = 0.32f

// "+" opens the card types above it (D47). Built from stable Material 3 parts, because FloatingActionButtonMenu
// is still experimental in the Material 3 version this app uses. Takes the whole board, so a tap beside the open
// menu can close it.
@Composable
fun CardTypeMenu(onAddCard: (CardType) -> Unit, modifier: Modifier = Modifier) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = isExpanded) { isExpanded = false }

    Box(modifier = modifier.fillMaxSize()) {
        Scrim(isVisible = isExpanded, onTap = { isExpanded = false })
        CardTypeButtons(
            isExpanded = isExpanded,
            onToggle = { isExpanded = !isExpanded },
            onAddCard = { cardType ->
                isExpanded = false
                onAddCard(cardType)
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        )
    }
}

// Dims the board while the menu is open; a tap on it only closes the menu, so no card opens by accident.
@Composable
private fun Scrim(isVisible: Boolean, onTap: () -> Unit) {
    val closeLabel = stringResource(R.string.close_card_menu)
    AnimatedVisibility(visible = isVisible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA))
                .clickable(interactionSource = null, indication = null, onClickLabel = closeLabel, onClick = onTap),
        )
    }
}

@Composable
private fun CardTypeButtons(
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onAddCard: (CardType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CardTypeItem(
            isExpanded = isExpanded,
            distanceFromButton = 3,
            labelId = R.string.card_type_drawing,
            iconId = CardType.DRAWING.iconId(),
            isAvailable = true,
            onClick = { onAddCard(CardType.DRAWING) },
        )
        CardTypeItem(
            isExpanded = isExpanded,
            distanceFromButton = 2,
            labelId = R.string.card_type_list,
            iconId = CardType.LIST.iconId(),
            isAvailable = false,
            onClick = {},
        )
        CardTypeItem(
            isExpanded = isExpanded,
            distanceFromButton = 1,
            labelId = R.string.card_type_text,
            iconId = CardType.TEXT.iconId(),
            isAvailable = true,
            onClick = { onAddCard(CardType.TEXT) },
        )
        MenuButton(isExpanded = isExpanded, onClick = onToggle)
    }
}

// The "+" turns by 45 degrees into "×" while the menu is open.
@Composable
private fun MenuButton(isExpanded: Boolean, onClick: () -> Unit) {
    val iconRotation by animateFloatAsState(targetValue = if (isExpanded) 45f else 0f, label = "menu icon rotation")
    val description = stringResource(if (isExpanded) R.string.close_card_menu else R.string.add_card)

    FloatingActionButton(
        onClick = onClick,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_add),
            contentDescription = null,
            modifier = Modifier.rotate(iconRotation),
        )
    }
}

// Items closer to the button appear first and disappear last, so the menu unfolds from the button.
@Composable
private fun CardTypeItem(
    isExpanded: Boolean,
    distanceFromButton: Int,
    @StringRes labelId: Int,
    @DrawableRes iconId: Int,
    isAvailable: Boolean,
    onClick: () -> Unit,
) {
    val appearDelay = (distanceFromButton - 1) * ITEM_ANIMATION_STEP_MILLISECONDS
    val disappearDelay = (ITEM_COUNT - distanceFromButton) * ITEM_ANIMATION_STEP_MILLISECONDS

    AnimatedVisibility(
        visible = isExpanded,
        enter = fadeIn(tween(ITEM_ANIMATION_MILLISECONDS, appearDelay)) +
            slideInVertically(tween(ITEM_ANIMATION_MILLISECONDS, appearDelay)) { itemHeight -> itemHeight / 2 },
        exit = fadeOut(tween(ITEM_ANIMATION_MILLISECONDS, disappearDelay)) +
            slideOutVertically(tween(ITEM_ANIMATION_MILLISECONDS, disappearDelay)) { itemHeight -> itemHeight / 2 },
    ) {
        FilledTonalButton(
            onClick = onClick,
            enabled = isAvailable,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.height(48.dp),
        ) {
            Icon(
                painter = painterResource(iconId),
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(labelId), style = MaterialTheme.typography.labelLarge)
            if (!isAvailable) {
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.coming_soon), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

// The same icon marks a card type in the menu and on an empty card.
@DrawableRes
fun CardType.iconId(): Int = when (this) {
    CardType.TEXT -> R.drawable.ic_notes
    CardType.LIST -> R.drawable.ic_checklist
    CardType.DRAWING -> R.drawable.ic_draw
}
