package com.fridgeboard.board.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fridgeboard.R
import com.fridgeboard.board.data.ConnectionState
import com.fridgeboard.sync.SyncStatus

@Composable
fun DiagnosticsDialog(connectionState: ConnectionState, syncStatus: SyncStatus, onClose: () -> Unit) {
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
