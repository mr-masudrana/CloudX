package com.cloudx.mrx.sync

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class UploadUiState(val currentName: String? = null, val progress: Float = 0f)

/** The file the upload worker is sending right now. The UI reads this to show live progress. */
object UploadStatus {
    private val _state = MutableStateFlow(UploadUiState())
    val state: StateFlow<UploadUiState> = _state.asStateFlow()

    fun start(name: String) {
        _state.value = UploadUiState(name, 0f)
    }

    fun progress(value: Float) {
        _state.update { it.copy(progress = value) }
    }

    fun finish() {
        _state.value = UploadUiState()
    }
}
