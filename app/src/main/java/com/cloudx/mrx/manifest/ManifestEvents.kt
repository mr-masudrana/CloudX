package com.cloudx.mrx.manifest

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Counts every saved manifest change. Any action that changes files or folders bumps it,
 * so the screens can refresh themselves. Upload-queue saves go through the same path.
 */
object ManifestEvents {
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    fun bump() {
        _version.update { it + 1 }
    }
}
