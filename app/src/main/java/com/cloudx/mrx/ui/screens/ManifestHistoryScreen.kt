package com.cloudx.mrx.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cloudx.mrx.repository.DriveRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lists saved account-data versions. Restoring one keeps the current version in the history too. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManifestHistoryScreen(
    versions: List<DriveRepository.ManifestVersion>,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    onRestore: (DriveRepository.ManifestVersion) -> Unit
) {
    var pending by remember { mutableStateOf<DriveRepository.ManifestVersion?>(null) }

    LaunchedEffect(Unit) { onRefresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ব্যাকআপের ইতিহাস") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (versions.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("কোনো ইতিহাস পাওয়া যায়নি")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(versions) { index, version ->
                    ElevatedCard(Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (index == 0) "সর্বশেষ সংস্করণ" else "পুরোনো সংস্করণ",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    formatTime(version.savedAtEpochSec),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (index != 0) {
                                TextButton(onClick = { pending = version }) { Text("ফেরান") }
                            }
                        }
                    }
                }
            }
        }
    }

    pending?.let { version ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("এই সংস্করণে ফেরাবেন?") },
            text = {
                Text(
                    "${formatTime(version.savedAtEpochSec)} তারিখের অবস্থায় ফিরে যাবে। " +
                        "বর্তমান অবস্থাও ইতিহাসে থাকবে, তাই আবার ফেরানো যাবে।"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRestore(version)
                    pending = null
                }) { Text("ফেরান") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("বাতিল") } }
        )
    }
}

private fun formatTime(epochSec: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(epochSec * 1000))
