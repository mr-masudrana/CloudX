package com.cloudx.mrx.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cloudx.mrx.crypto.RecoveryCheck
import com.cloudx.mrx.crypto.RecoveryPhrase

/** Keeps the phrase in memory for the screen's lifetime. It is never saved to disk. */
class RecoveryPhraseViewModel : ViewModel() {
    val words: List<String> = RecoveryPhrase.generate()
    val checkPositions: List<Int> = RecoveryCheck.pickPositions()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecoveryPhraseScreen(
    onConfirmed: (List<String>) -> Unit,
    vm: RecoveryPhraseViewModel = viewModel()
) {
    val context = LocalContext.current
    // Blocks screenshots and screen recording while the phrase is visible.
    DisposableEffect(context) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    var confirming by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (confirming) "Confirm recovery phrase" else "Your recovery phrase")
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!confirming) {
                ShowPhrase(words = vm.words, onNext = { confirming = true })
            } else {
                ConfirmPhrase(
                    words = vm.words,
                    positions = vm.checkPositions,
                    onConfirmed = onConfirmed
                )
            }
        }
    }
}

@Composable
private fun ShowPhrase(words: List<String>, onNext: () -> Unit) {
    Text(
        "Write these 12 words on paper, in order. Keep them private. " +
            "Without them, your encrypted files cannot be recovered.",
        style = MaterialTheme.typography.bodyMedium
    )
    words.chunked(3).forEachIndexed { row, chunk ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            chunk.forEachIndexed { col, word ->
                val number = row * 3 + col + 1
                Card(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$number. $word",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }
        }
    }
    Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
        Text("I wrote them down")
    }
}

@Composable
private fun ConfirmPhrase(
    words: List<String>,
    positions: List<Int>,
    onConfirmed: (List<String>) -> Unit
) {
    // Answers are not rememberSaveable, so they are not written to disk.
    val answers = remember(positions) {
        mutableStateListOf<String>().apply { repeat(positions.size) { add("") } }
    }
    var failed by remember { mutableStateOf(false) }

    Text(
        "Enter words ${positions.joinToString(", ") { (it + 1).toString() }} to confirm you saved the phrase.",
        style = MaterialTheme.typography.bodyMedium
    )
    positions.forEachIndexed { i, pos ->
        OutlinedTextField(
            value = answers[i],
            onValueChange = {
                answers[i] = it
                failed = false
            },
            label = { Text("Word ${pos + 1}") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
    if (failed) {
        Text(
            "Those words do not match. Check your paper and try again.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium
        )
    }
    Button(
        onClick = {
            if (RecoveryCheck.matches(words, positions, answers.toList())) {
                onConfirmed(words)
            } else {
                failed = true
            }
        },
        enabled = answers.all { it.isNotBlank() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text("Confirm")
    }
}
