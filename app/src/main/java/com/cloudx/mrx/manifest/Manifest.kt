package com.cloudx.mrx.manifest

import kotlinx.serialization.Serializable

/**
 * The account's file index: names, folders and trash state. It is stored encrypted in Telegram,
 * so Telegram never sees real names or folder paths.
 * Each entry has a random id, and that id is the only thing written in the file's caption.
 */
@Serializable
data class ManifestEntry(
    val id: String,
    val name: String,
    val folder: String,
    val sizeBytes: Long,
    val mimeType: String? = null,
    val trashedFrom: String? = null,
    val createdAtEpochSec: Long,
    /** Where the file came from, for example a gallery photo. Used to skip duplicates in auto backup. */
    val sourceId: String? = null
)

@Serializable
data class Manifest(
    val version: Int = 1,
    val updatedAtEpochSec: Long,
    val folders: List<String> = emptyList(),
    val entries: List<ManifestEntry> = emptyList()
) {
    fun add(entry: ManifestEntry): Manifest = copy(entries = entries + entry)

    fun update(id: String, change: (ManifestEntry) -> ManifestEntry): Manifest =
        copy(entries = entries.map { if (it.id == id) change(it) else it })

    fun remove(id: String): Manifest = copy(entries = entries.filterNot { it.id == id })

    fun addFolder(path: String): Manifest =
        if (path in folders) this else copy(folders = folders + path)

    fun entriesIn(folder: String): List<ManifestEntry> =
        entries.filter { it.folder == folder && it.trashedFrom == null }

    fun trashed(): List<ManifestEntry> = entries.filter { it.folder == TRASH_PATH }

    fun touched(nowEpochSec: Long): Manifest = copy(updatedAtEpochSec = nowEpochSec)

    companion object {
        const val TRASH_PATH = "/.Trash"
    }
}
