package com.cloudx.mrx.repository

import android.util.Base64
import android.webkit.MimeTypeMap
import com.cloudx.mrx.crypto.FileCipher
import com.cloudx.mrx.data.DriveFileDao
import com.cloudx.mrx.data.DriveFileEntity
import com.cloudx.mrx.data.DriveFolderDao
import com.cloudx.mrx.data.DriveFolderEntity
import com.cloudx.mrx.manifest.Manifest
import com.cloudx.mrx.manifest.ManifestCodec
import com.cloudx.mrx.manifest.ManifestEntry
import com.cloudx.mrx.manifest.ManifestEvents
import com.cloudx.mrx.data.PendingUploadEntity
import com.cloudx.mrx.telegram.TelegramClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.UUID

const val TRASH_PATH = "/.Trash"

private const val MANIFEST_TAG = "#manifest"
private const val ID_TAG = "#id:"
private const val MANIFEST_TIMEOUT_MS = 120_000L
/** How many manifest versions to keep, so a bad change can be undone. */
private const val MANIFEST_KEEP_VERSIONS = 5
private const val UPLOAD_TIMEOUT_MS = 300_000L

/**
 * Channel messages carry only an opaque id in their caption (#id:<uuid>).
 * Names, folders and trash state live in one encrypted manifest message (#manifest),
 * so Telegram never sees real names or folder paths.
 *
 * Every change writes a new manifest first, reads it back, and only then deletes the old one.
 */
enum class StorageCategory { IMAGE, VIDEO, AUDIO, DOCUMENT, OTHER }

fun categoryOf(mime: String?): StorageCategory = when {
    mime == null -> StorageCategory.OTHER
    mime.startsWith("image/") -> StorageCategory.IMAGE
    mime.startsWith("video/") -> StorageCategory.VIDEO
    mime.startsWith("audio/") -> StorageCategory.AUDIO
    mime == "application/pdf" || mime.contains("document") || mime.contains("text") ||
        mime.contains("word") || mime.contains("sheet") || mime.contains("presentation") -> StorageCategory.DOCUMENT
    else -> StorageCategory.OTHER
}

data class RecentFile(val name: String, val sizeBytes: Long, val createdAtEpochSec: Long, val folder: String)

data class StorageSummary(
    val totalBytes: Long,
    val fileCount: Int,
    val bytesByCategory: Map<StorageCategory, Long>,
    val trashBytes: Long,
    val trashCount: Int,
    val backupCount: Int,
    val lastBackupEpochSec: Long?,
    val recent: List<RecentFile>
)

class DriveRepository(
    private val telegram: TelegramClient,
    private val fileDao: DriveFileDao,
    private val folderDao: DriveFolderDao,
    /** Returns the active account's master key, or null if recovery setup is not finished. */
    private val masterKeyProvider: () -> ByteArray?,
    /** App cache dir for temporary encrypted and decrypted copies. */
    private val workDir: File
) {
    private val mutex = Mutex()
    private var cachedManifest: Manifest? = null
    private var cachedManifestMessageId: Long = 0L

    fun observeFolder(folderPath: String): Flow<List<DriveFileEntity>> =
        fileDao.observeFolder(folderPath)

    fun observeSubFolders(parentPath: String): Flow<List<String>> =
        folderDao.observeChildren(parentPath).map { list -> list.map { it.name } }

    // ---- Upload / folders / refresh ----

    /** Encrypts locally, uploads only the ciphertext, then records the file in the manifest. */
    suspend fun uploadFile(localFile: File, folderPath: String, sourceId: String? = null): Int {
        val chatId = chatIdOrThrow()
        val key = keyOrThrow()
        val id = UUID.randomUUID().toString()
        val name = localFile.name
        val size = localFile.length()
        val mime = mimeTypeOf(name)

        removeStaleUploads()
        val encrypted = File(workDir, "upload_${System.nanoTime()}.enc")
        try {
            withContext(Dispatchers.IO) {
                localFile.inputStream().use { input ->
                    encrypted.outputStream().use { output -> FileCipher.encrypt(input, output, key) }
                }
            }
        } finally {
            key.fill(0)
            localFile.delete() // plaintext copy is no longer needed
        }

        val fileId = telegram.uploadFile(chatId, encrypted.absolutePath, "$ID_TAG$id")
        mutate { m -> m.add(ManifestEntry(id, name, folderPath, size, mime, null, nowSec(), sourceId)) }
        return fileId
    }

    suspend fun createFolder(parentPath: String, name: String) {
        val childPath = joinPath(parentPath, name)
        mutate { it.addFolder(childPath) }
        refreshFolder(parentPath)
    }

    /** Rebuilds the local cache for [folderPath] (files and direct sub-folders) from the manifest. */
    suspend fun refreshFolder(folderPath: String) {
        val chatId = telegram.storageChatId.value ?: return
        if (masterKeyProvider() == null) return // not set up on this device yet
        val messages = allMessages()
        val manifest = loadManifest(messages)
        val byId = fileMessagesById(messages)

        val entries = if (folderPath == TRASH_PATH) manifest.trashed() else manifest.entriesIn(folderPath)
        val files = entries.mapNotNull { e -> byId[e.id]?.toEntity(e, chatId) }
        fileDao.replaceFolder(folderPath, files)

        val folders = manifest.folders
            .filter { parentOf(it) == folderPath }
            .map { path ->
                DriveFolderEntity(
                    messageId = stableFolderKey(path),
                    chatId = chatId,
                    path = path,
                    parentPath = folderPath,
                    name = path.trimEnd('/').substringAfterLast('/')
                )
            }
        folderDao.replaceChildren(folderPath, folders)
    }

    // ---- Download ----

    /** Downloads the ciphertext, decrypts it into the app cache, and returns the plaintext file. */
    suspend fun downloadFile(entity: DriveFileEntity): File {
        val key = keyOrThrow()
        // TDLib file ids are only valid for the current session. If the saved one is stale,
        // reload the folder, look up the fresh id by message id, and try once more.
        val encryptedPath = try {
            telegram.downloadFileSync(entity.telegramFileId)
        } catch (e: Exception) {
            refreshFolder(entity.folderPath)
            val fresh = fileDao.getByMessageId(entity.messageId) ?: throw e
            telegram.downloadFileSync(fresh.telegramFileId)
        }
        val outDir = File(workDir, "decrypted").apply { mkdirs() }
        outDir.listFiles()?.forEach { it.delete() } // keep only one decrypted copy at a time
        val target = File(outDir, entity.fileName.replace('/', '_'))
        try {
            withContext(Dispatchers.IO) {
                File(encryptedPath).inputStream().use { input ->
                    target.outputStream().use { output -> FileCipher.decrypt(input, output, key) }
                }
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            key.fill(0)
        }
        return target
    }

    // ---- File operations (all change the manifest, not the channel captions) ----

    /** Soft delete: the entry moves to Trash, remembering where it came from. */
    suspend fun deleteFile(entity: DriveFileEntity) {
        mutate { m -> m.update(entity.manifestId) { it.copy(folder = TRASH_PATH, trashedFrom = it.folder) } }
        fileDao.delete(entity.messageId)
    }

    suspend fun restoreFile(entity: DriveFileEntity) {
        mutate { m -> m.update(entity.manifestId) { it.copy(folder = it.trashedFrom ?: "/", trashedFrom = null) } }
        fileDao.delete(entity.messageId)
    }

    /** Really deletes the message from Telegram, then removes its manifest entry. */
    suspend fun permanentlyDeleteFile(entity: DriveFileEntity) {
        telegram.deleteMessage(entity.chatId, entity.messageId)
        mutate { it.remove(entity.manifestId) }
        fileDao.delete(entity.messageId)
    }

    suspend fun emptyTrash() {
        val chatId = telegram.storageChatId.value ?: return
        val messages = allMessages()
        val byId = fileMessagesById(messages)
        val trashed = mutex.withLock { loadManifest(messages).trashed() }
        for (e in trashed) {
            val msg = byId[e.id] ?: continue
            telegram.deleteMessage(chatId, msg.id)
        }
        mutate { m -> trashed.fold(m) { acc, e -> acc.remove(e.id) } }
        fileDao.clearFolder(TRASH_PATH)
    }

    suspend fun renameFile(entity: DriveFileEntity, newName: String) {
        mutate { m -> m.update(entity.manifestId) { it.copy(name = newName) } }
        fileDao.upsert(entity.copy(fileName = newName))
    }

    /** Sends a new message that points at the same encrypted document, then lists it in the destination. */
    suspend fun copyFile(entity: DriveFileEntity, destFolderPath: String) {
        val newId = UUID.randomUUID().toString()
        telegram.copyDocument(entity.chatId, entity.remoteFileId, "$ID_TAG$newId")
        mutate { m ->
            m.add(ManifestEntry(newId, entity.fileName, destFolderPath, entity.sizeBytes, entity.mimeType, null, nowSec()))
        }
        refreshFolder(destFolderPath)
    }

    /** A move only changes the folder in the manifest. The Telegram message stays as it is. */
    suspend fun moveFile(entity: DriveFileEntity, destFolderPath: String) {
        mutate { m -> m.update(entity.manifestId) { it.copy(folder = destFolderPath, trashedFrom = null) } }
        fileDao.delete(entity.messageId)
        refreshFolder(destFolderPath)
    }

    suspend fun getShareLink(entity: DriveFileEntity): String =
        telegram.getMessageLink(entity.chatId, entity.messageId)

    /** Sums the size of every document in the channel (includes the small manifest). */
    suspend fun getTotalStorageBytes(): Long {
        var total = 0L
        for (m in allMessages()) {
            val doc = (m.content as? TdApi.MessageDocument)?.document
            if (doc != null) total += doc.document.size.toLong()
        }
        return total
    }

    data class ManifestVersion(val messageId: Long, val savedAtEpochSec: Long, val sizeBytes: Long)

    /** Saved manifest versions, newest first. */
    suspend fun listManifestVersions(): List<ManifestVersion> =
        allMessages()
            .filter { it.id > 0 && isManifest(it) }
            .sortedByDescending { it.id }
            .map { m ->
                ManifestVersion(
                    messageId = m.id,
                    savedAtEpochSec = m.date.toLong(),
                    sizeBytes = (m.content as TdApi.MessageDocument).document.document.size.toLong()
                )
            }

    /**
     * Makes an older version the current one by saving its content as a new version.
     * Nothing is lost: the version it was restored from is still kept until it falls out of the history.
     */
    suspend fun restoreManifestVersion(version: ManifestVersion) = mutex.withLock {
        val msg = allMessages().firstOrNull { it.id == version.messageId }
            ?: error("Manifest version not found")
        val old = readManifest(msg)
        saveManifest(old.touched(nowSec()))
    }

    /**
     * Sends one queued, already-encrypted file, then records it in the manifest.
     * Safe to run again: if the message is already in the channel, the upload is skipped.
     */
    suspend fun pushPendingUpload(item: PendingUploadEntity, onProgress: (Float) -> Unit = {}) {
        val chatId = chatIdOrThrow()
        val alreadySent = allMessages().any { it.id > 0 && captionId(it) == item.uploadId }
        if (!alreadySent) {
            val fileId = telegram.uploadFile(chatId, item.encryptedPath, "$ID_TAG${item.uploadId}")
            val done = withTimeoutOrNull(UPLOAD_TIMEOUT_MS) {
                telegram.fileProgress.map { it[fileId] }.filterNotNull()
                    .onEach { onProgress(it.progress) }
                    .first { it.completed }
            }
            check(done != null) { "Upload did not finish" }
        }
        mutate { m ->
            if (m.entries.any { it.id == item.uploadId }) {
                m
            } else {
                m.add(
                    ManifestEntry(
                        item.uploadId, item.fileName, item.folderPath, item.sizeBytes,
                        item.mimeType, null, item.createdAtEpochSec
                    )
                )
            }
        }
    }

    /** Source ids already stored in the manifest. Lets a reinstalled app skip photos it backed up before. */
    suspend fun backedUpSourceIds(): Set<String> =
        loadManifest().entries.mapNotNull { it.sourceId }.toSet()

    /** Totals, categories, trash and backup status, all from the manifest. Sizes are the original file sizes. */
    suspend fun storageSummary(): StorageSummary {
        val m = loadManifest()
        val live = m.entries.filter { it.folder != TRASH_PATH }
        val trash = m.trashed()
        val backups = live.filter { it.sourceId != null }
        return StorageSummary(
            totalBytes = live.sumOf { it.sizeBytes },
            fileCount = live.size,
            bytesByCategory = live.groupBy { categoryOf(it.mimeType) }
                .mapValues { (_, list) -> list.sumOf { it.sizeBytes } },
            trashBytes = trash.sumOf { it.sizeBytes },
            trashCount = trash.size,
            backupCount = backups.size,
            lastBackupEpochSec = backups.maxOfOrNull { it.createdAtEpochSec },
            recent = live.sortedByDescending { it.createdAtEpochSec }.take(8).map {
                RecentFile(it.name, it.sizeBytes, it.createdAtEpochSec, it.folder)
            }
        )
    }

    /** True if the channel already holds an encrypted manifest, i.e. there is existing data. */
    suspend fun hasManifest(): Boolean = allMessages().any { it.id > 0 && isManifest(it) }

    /** Checks that [key] opens the latest manifest. Changes nothing. */
    suspend fun manifestOpensWith(key: ByteArray): Boolean {
        val latest = allMessages().filter { it.id > 0 && isManifest(it) }.maxByOrNull { it.id }
            ?: return false
        return try {
            val doc = (latest.content as TdApi.MessageDocument).document
            val path = telegram.downloadFileSync(doc.document.id)
            ManifestCodec.open(File(path).readBytes(), key)
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun getMe() = telegram.getMe()

    suspend fun logOut() {
        telegram.logOut()
        cachedManifest = null
        cachedManifestMessageId = 0L
        fileDao.clearAll()
        folderDao.clearAll()
    }

    /** Every file that is not in Trash, for global search. */
    suspend fun getAllFiles(): List<DriveFileEntity> {
        val chatId = telegram.storageChatId.value ?: return emptyList()
        val messages = allMessages()
        val byId = fileMessagesById(messages)
        val manifest = loadManifest(messages)
        return manifest.entries
            .filter { it.folder != TRASH_PATH }
            .mapNotNull { e -> byId[e.id]?.toEntity(e, chatId) }
    }

    // ---- Path helpers ----

    fun joinPath(parent: String, name: String): String =
        if (parent == "/") "/$name" else "$parent/$name"

    fun parentOf(path: String): String {
        val trimmed = path.trimEnd('/')
        val idx = trimmed.lastIndexOf('/')
        return if (idx <= 0) "/" else trimmed.substring(0, idx)
    }

    // ---- Manifest: load, save, mutate ----

    /** Applies one change to the manifest, saves it safely, and never runs two changes at once. */
    private suspend fun mutate(change: (Manifest) -> Manifest) = mutex.withLock {
        val current = loadManifest()
        saveManifest(change(current).touched(nowSec()))
    }

    private suspend fun loadManifest(messages: List<TdApi.Message>? = null): Manifest {
        val all = messages ?: allMessages()
        val latest = all.filter { it.id > 0 && isManifest(it) }.maxByOrNull { it.id }
            ?: return Manifest(updatedAtEpochSec = nowSec())
        val cached = cachedManifest
        if (cached != null && cachedManifestMessageId == latest.id) return cached
        val m = readManifest(latest)
        cachedManifest = m
        cachedManifestMessageId = latest.id
        return m
    }

    private suspend fun saveManifest(manifest: Manifest) {
        val chatId = chatIdOrThrow()
        val key = keyOrThrow()
        val tmp = File(workDir, "manifest_${System.nanoTime()}.enc")
        val before = allMessages().filter { it.id > 0 && isManifest(it) }.maxOfOrNull { it.id } ?: 0L
        try {
            tmp.writeBytes(ManifestCodec.seal(manifest, key))
            val fileId = telegram.uploadFile(chatId, tmp.absolutePath, MANIFEST_TAG)
            val finished = withTimeoutOrNull(MANIFEST_TIMEOUT_MS) {
                telegram.fileProgress.map { it[fileId] }.filterNotNull().first { it.completed }
            }
            check(finished != null) { "Manifest upload did not finish" }

            val messages = allMessages()
            val newest = messages.filter { it.id > 0 && isManifest(it) }.maxByOrNull { it.id }
                ?: error("Manifest not found after upload")
            val readBack = readManifest(newest)
            check(readBack.updatedAtEpochSec == manifest.updatedAtEpochSec) { "Manifest read-back mismatch" }

            // Keep the newest few versions. Anything older is removed only after the new copy is verified.
            messages.filter { it.id > 0 && isManifest(it) }
                .sortedByDescending { it.id }
                .drop(MANIFEST_KEEP_VERSIONS)
                .forEach { telegram.deleteMessage(chatId, it.id) }
            cachedManifest = readBack
            cachedManifestMessageId = newest.id
            ManifestEvents.bump()
        } catch (e: Exception) {
            // Remove any half-written new manifest, so the last good one stays the latest.
            runCatching {
                allMessages().filter { it.id > 0 && isManifest(it) && it.id > before }
                    .forEach { telegram.deleteMessage(chatId, it.id) }
            }
            throw e
        } finally {
            tmp.delete()
            key.fill(0)
        }
    }

    private suspend fun readManifest(msg: TdApi.Message): Manifest {
        val key = keyOrThrow()
        try {
            val doc = (msg.content as TdApi.MessageDocument).document
            val path = telegram.downloadFileSync(doc.document.id)
            return ManifestCodec.open(File(path).readBytes(), key)
        } finally {
            key.fill(0)
        }
    }

    // ---- Channel helpers ----

    /** Pages through the whole channel history. */
    private suspend fun allMessages(): List<TdApi.Message> {
        val chatId = telegram.storageChatId.value ?: return emptyList()
        val out = mutableListOf<TdApi.Message>()
        var fromId = 0L
        while (true) {
            val page = telegram.listMessages(chatId, fromMessageId = fromId, limit = 100)
            if (page.isEmpty()) break
            out += page
            fromId = page.last().id
            if (page.size < 100) break
        }
        return out
    }

    private fun fileMessagesById(messages: List<TdApi.Message>): Map<String, TdApi.Message> =
        messages.asSequence()
            .filter { it.id > 0 && !isManifest(it) }
            .mapNotNull { m -> captionId(m)?.let { it to m } }
            .toMap()

    private fun captionOf(m: TdApi.Message): String =
        (m.content as? TdApi.MessageDocument)?.caption?.text.orEmpty()

    private fun isManifest(m: TdApi.Message): Boolean = captionOf(m).startsWith(MANIFEST_TAG)

    private fun captionId(m: TdApi.Message): String? =
        captionOf(m).lines()
            .firstOrNull { it.startsWith(ID_TAG) }
            ?.removePrefix(ID_TAG)?.trim()?.takeIf { it.isNotEmpty() }

    private fun TdApi.Message.toEntity(entry: ManifestEntry, chatId: Long): DriveFileEntity? {
        val doc = (content as? TdApi.MessageDocument)?.document ?: return null
        val thumbnail = runCatching {
            doc.minithumbnail?.data?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        }.getOrNull()
        return DriveFileEntity(
            messageId = id,
            chatId = chatId,
            fileName = entry.name,
            folderPath = entry.folder,
            sizeBytes = entry.sizeBytes,
            mimeType = entry.mimeType,
            telegramFileId = doc.document.id,
            remoteFileId = doc.document.remote.id,
            thumbnailBase64 = thumbnail,
            trashedFromPath = entry.trashedFrom,
            uploadedAtEpochSec = entry.createdAtEpochSec,
            manifestId = entry.id
        )
    }

    private fun chatIdOrThrow(): Long =
        telegram.storageChatId.value ?: error("Storage channel not ready yet")

    private fun keyOrThrow(): ByteArray =
        masterKeyProvider() ?: error("Recovery setup is not finished")

    private fun removeStaleUploads() {
        val cutoff = System.currentTimeMillis() - 30 * 60_000L
        workDir.listFiles { f -> f.name.startsWith("upload_") && f.name.endsWith(".enc") }
            ?.filter { it.lastModified() < cutoff }
            ?.forEach { it.delete() }
    }

    private fun mimeTypeOf(name: String): String? =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())

    private fun stableFolderKey(path: String): Long =
        -(path.hashCode().toLong() and 0x7fffffffL) - 1L

    private fun nowSec(): Long = System.currentTimeMillis() / 1000
}
