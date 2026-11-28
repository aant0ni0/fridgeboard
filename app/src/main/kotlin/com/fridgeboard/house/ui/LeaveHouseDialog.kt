package com.fridgeboard.house.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.fridgeboard.R

@Composable
fun LeaveHouseDialog(onLeave: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.leave_house_title)) },
        text = { Text(stringResource(R.string.leave_house_message)) },
        confirmButton = {
            TextButton(onClick = onLeave) {
                Text(stringResource(R.string.leave))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
