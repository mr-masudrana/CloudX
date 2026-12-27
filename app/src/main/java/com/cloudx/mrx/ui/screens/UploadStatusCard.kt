package com.cloudx.mrx.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cloudx.mrx.data.PendingUploadEntity
import com.cloudx.mrx.sync.UploadUiState

/** Shows the upload queue: what is sending now, how many are waiting, and which ones had problems. */
@Composable
fun UploadStatusCard(
    pending: List<PendingUploadEntity>,
    state: UploadUiState,
    modifier: Modifier = Modifier
) {
    if (pending.isEmpty() && state.currentName == null) return

    val failed = pending.count { it.attempts > 0 }
    val waiting = if (state.currentName != null) pending.size - 1 else pending.size

    ElevatedCard(modifier = modifier.padding(start = 16.dp, end = 16.dp, bottom = 96.dp).fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (state.currentName != null) {
                Text(
                    "আপলোড হচ্ছে: ${state.currentName}",
                    style = MaterialTheme.typography.titleSmall
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = state.progress, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(4.dp))
                Text(
                    "${(state.progress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (waiting > 0) {
                    Text(
                        "আরও $waiting টি ফাইল অপেক্ষায়",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Text(
                    "${pending.size} টি ফাইল আপলোডের অপেক্ষায়",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "নেটওয়ার্ক পেলে নিজে থেকেই আপলোড হবে",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (failed > 0) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "$failed টি ফাইলে সমস্যা হয়েছে, আবার চেষ্টা চলবে",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
