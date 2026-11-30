package com.fridgeboard.board.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val content = when {
            !isReadOnly -> StatusBarContent.MEMBERS

            // Also right after the connection opens, before the sync engine counts it as connected.
            connectionState == ConnectionState.DISCONNECTED -> StatusBarContent.OFFLINE

            else -> StatusBarContent.CONNECTING
        }
        AnimatedContent(
            targetState = content,
            modifier = Modifier.weight(1f),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "connection status",
        ) { shownContent ->
            when (shownContent) {
                StatusBarContent.CONNECTING -> ConnectingBadge()

                StatusBarContent.OFFLINE -> OfflineBadge()

                StatusBarContent.MEMBERS -> Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (name in onlineNames) {
                        MemberMagnet(name)
                    }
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

private enum class StatusBarContent { MEMBERS, CONNECTING, OFFLINE }

@Composable
private fun ConnectingBadge() {
    // Not announced: without a network it alternates with the offline badge on every attempt.
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(
            text = stringResource(R.string.connecting),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OfflineBadge() {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFFFFE9BA),
        contentColor = Color(0xFF674719),
        modifier = Modifier
            .wrapContentWidth(Alignment.Start)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_wifi_off),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = stringResource(R.string.view_only_without_connection),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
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
    // The name sits under the magnet, so many members fit in one row.
    Column(
        modifier = Modifier.clearAndSetSemantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .shadow(2.dp, CircleShape)
                .background(Brush.verticalGradient(listOf(Color.White, color)), CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape),
        ) {
            Text(initials, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        Text(
            text = name,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 64.dp),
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
