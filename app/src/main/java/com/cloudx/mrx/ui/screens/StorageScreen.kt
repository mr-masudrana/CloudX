package com.cloudx.mrx.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cloudx.mrx.repository.RecentFile
import com.cloudx.mrx.repository.StorageCategory
import com.cloudx.mrx.repository.StorageSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    summary: StorageSummary?,
    pendingCount: Int,
    backupEnabled: Boolean,
    onClose: () -> Unit,
    onRefresh: () -> Unit
) {
    LaunchedEffect(Unit) { onRefresh() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("স্টোরেজ ও ব্যাকআপ") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (summary == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("হিসাব করা হচ্ছে…")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item { UsageCard(summary) }
                item { CategoriesCard(summary) }
                item { BackupCard(summary, pendingCount, backupEnabled) }
                item {
                    Text("সাম্প্রতিক আপলোড", style = MaterialTheme.typography.titleMedium)
                }
                items(summary.recent) { file -> RecentRow(file) }
            }
        }
    }
}

@Composable
private fun UsageCard(summary: StorageSummary) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text("মোট ব্যবহার", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(formatStorageBytes(summary.totalBytes), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text("${summary.fileCount} টি ফাইল", style = MaterialTheme.typography.bodyMedium)
            Text(
                "ট্র্যাশে: ${formatStorageBytes(summary.trashBytes)} (${summary.trashCount} টি)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CategoriesCard(summary: StorageSummary) {
    val total = summary.totalBytes.coerceAtLeast(1L)
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("ধরন অনুযায়ী", style = MaterialTheme.typography.titleMedium)
            StorageCategory.entries.forEach { category ->
                val bytes = summary.bytesByCategory[category] ?: 0L
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        Text(categoryLabel(category), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(formatStorageBytes(bytes), style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = bytes.toFloat() / total.toFloat(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun BackupCard(summary: StorageSummary, pendingCount: Int, backupEnabled: Boolean) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("ব্যাকআপের অবস্থা", style = MaterialTheme.typography.titleMedium)
            Text("অটো ব্যাকআপ: ${if (backupEnabled) "চালু" else "বন্ধ"}", style = MaterialTheme.typography.bodyMedium)
            Text("ব্যাকআপ করা ফাইল: ${summary.backupCount} টি", style = MaterialTheme.typography.bodyMedium)
            Text(
                "শেষ ব্যাকআপ: ${summary.lastBackupEpochSec?.let { formatStorageTime(it) } ?: "এখনো হয়নি"}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text("আপলোডের অপেক্ষায়: $pendingCount টি", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RecentRow(file: RecentFile) {
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(file.name, style = MaterialTheme.typography.titleSmall)
            Text(
                "${formatStorageBytes(file.sizeBytes)} · ${formatStorageTime(file.createdAtEpochSec)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                file.folder,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun categoryLabel(category: StorageCategory): String = when (category) {
    StorageCategory.IMAGE -> "ছবি"
    StorageCategory.VIDEO -> "ভিডিও"
    StorageCategory.AUDIO -> "অডিও"
    StorageCategory.DOCUMENT -> "ডকুমেন্ট"
    StorageCategory.OTHER -> "অন্যান্য"
}

private fun formatStorageBytes(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    else -> String.format(Locale.US, "%.2f GB", bytes / 1073741824.0)
}

private fun formatStorageTime(epochSec: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(epochSec * 1000))
