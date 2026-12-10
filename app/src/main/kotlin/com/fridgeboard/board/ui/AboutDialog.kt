package com.fridgeboard.board.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fridgeboard.BuildConfig
import com.fridgeboard.R
import com.fridgeboard.ui.FridgeIllustration

private const val TAPS_TO_SHOW_DIAGNOSTICS = 7

// Tapping the version 7 times opens the connection details, like the build number opens the developer
// options in Android's settings. They stay hidden from everyday users of the store app (D84).
@Composable
fun AboutDialog(onShowDiagnostics: () -> Unit, onClose: () -> Unit) {
    var versionTapCount by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onClose,
        icon = { FridgeIllustration(Modifier.size(48.dp, 64.dp)) },
        title = { Text(stringResource(R.string.app_name)) },
        text = {
            Text(
                text = stringResource(R.string.app_version, BuildConfig.VERSION_NAME),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(interactionSource = null, indication = null) {
                        versionTapCount++
                        if (versionTapCount == TAPS_TO_SHOW_DIAGNOSTICS) {
                            onShowDiagnostics()
                        }
                    },
            )
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
        },
    )
}
