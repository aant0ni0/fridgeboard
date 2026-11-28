package com.fridgeboard.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fridgeboard.BuildConfig
import com.fridgeboard.R
import com.fridgeboard.board.data.ConnectionState
import com.fridgeboard.sync.SyncStatus

private val MagnetColors = listOf(
    Color(0xFFD8E8C9),
    Color(0xFFCEE3EE),
    Color(0xFFF3CDCF),
    Color(0xFFFFE9A6),
)

@Composable
fun BoardStatusBar(
    onlineNames: List<String>,
    isReadOnly: Boolean,
    connectionState: ConnectionState,
    syncStatus: SyncStatus,
) {
    var isDiagnosticsShown by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isReadOnly) {
            Text(
                text = stringResource(R.string.view_only_without_connection),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
        } else {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (name in onlineNames) {
                    MemberMagnet(name)
                }
            }
        }
        if (BuildConfig.DEBUG) {
            TextButton(onClick = { isDiagnosticsShown = true }) {
                Text(stringResource(R.string.debug))
            }
        }
    }
    if (BuildConfig.DEBUG && isDiagnosticsShown) {
        DiagnosticsDialog(connectionState, syncStatus, onClose = { isDiagnosticsShown = false })
    }
}

@Composable
private fun MemberMagnet(name: String) {
    val words = name.trim().split(Regex("\\s+")).filter { word -> word.isNotEmpty() }
    val initials = words.take(2).joinToString("") { word ->
        String(Character.toChars(word.codePointAt(0)))
    }.uppercase()
    val color = MagnetColors[name.hashCode().mod(MagnetColors.size)]
    val description = stringResource(R.string.member_online, name)
    Row(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(36.dp).background(color, CircleShape)) {
            Text(initials, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 120.dp),
        )
    }
}

@Composable
private fun DiagnosticsDialog(connectionState: ConnectionState, syncStatus: SyncStatus, onClose: () -> Unit) {
    val latency = syncStatus.latency
    val latencyText = if (latency == null) {
        stringResource(R.string.latency_unknown)
    } else {
        stringResource(R.string.latency_milliseconds, latency.inWholeMilliseconds)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.diagnostics_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DiagnosticValue(stringResource(R.string.connection_label), connectionState.name)
                DiagnosticValue(stringResource(R.string.sequence_label), syncStatus.lastSequenceNumber.toString())
                DiagnosticValue(stringResource(R.string.pending_label), syncStatus.pendingMutationCount.toString())
                DiagnosticValue(stringResource(R.string.latency_label), latencyText)
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
        },
    )
}

@Composable
private fun DiagnosticValue(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}
