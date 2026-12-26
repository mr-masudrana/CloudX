package com.cloudx.mrx.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cloudx.mrx.crypto.RecoveryPhrase
import kotlinx.coroutines.launch

/**
 * Used on a new device when this account already has data in the channel.
 * The user types the old 12 words. [verify] checks they open the manifest, and only then [onRestored] runs.
 */
@Composable
fun RestorePhraseScreen(
    verify: suspend (List<String>) -> Boolean,
    onRestored: (List<String>) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("আগের recovery phrase দিন", style = MaterialTheme.typography.titleLarge)
        Text(
            "এই অ্যাকাউন্টে আগের ডেটা আছে। আগের ১২টি শব্দ স্পেস দিয়ে আলাদা করে লিখুন।",
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                error = null
            },
            label = { Text("১২টি শব্দ") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth()
        )
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Button(
            onClick = {
                val words = text.trim().lowercase().split(Regex("\\s+"))
                if (words.size != 12 || !RecoveryPhrase.isValid(words)) {
                    error = "শব্দগুলো সঠিক নয়। ১২টি শব্দ আছে কিনা দেখুন।"
                } else {
                    busy = true
                    scope.launch {
                        val ok = runCatching { verify(words) }.getOrDefault(false)
                        busy = false
                        if (ok) {
                            onRestored(words)
                        } else {
                            error = "এই শব্দগুলো এই অ্যাকাউন্টের সাথে মেলেনি।"
                        }
                    }
                }
            },
            enabled = !busy && text.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "যাচাই হচ্ছে…" else "পুনরুদ্ধার করুন")
        }
    }
}
