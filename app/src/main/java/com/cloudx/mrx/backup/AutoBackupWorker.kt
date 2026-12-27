package com.cloudx.mrx.backup

import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cloudx.mrx.TelegramDriveApp
import com.cloudx.mrx.crypto.KeyVault
import com.cloudx.mrx.data.AppDatabase
import com.cloudx.mrx.data.BackedUpMediaEntity
import com.cloudx.mrx.repository.DriveRepository
import com.cloudx.mrx.telegram.AuthState
import kotlinx.coroutines.flow.first
import java.io.File

/**
 * Runs periodically (see [BackupScheduler]). Finds DCIM photos and videos that are not in the
 * manifest yet and uploads them to [BACKUP_FOLDER_PATH] as encrypted files.
 *
 * "Already backed up" is decided by the encrypted manifest, so a reinstall or a new phone
 * does not upload the same photos again. The local table is only a fast cache on top of it.
 */
class AutoBackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!AutoBackupPrefs(applicationContext).isEnabled) return Result.success()

        val app = applicationContext as TelegramDriveApp
        val telegram = app.telegramClient

        // If TDLib is not logged in or the channel is not ready yet, try again on the next run.
        if (telegram.authState.first() !is AuthState.Ready) return Result.retry()
        if (telegram.storageChatId.first() == null) return Result.retry()

        val db = AppDatabase.get(applicationContext)
        val vault = KeyVault(applicationContext)
        val accountId = app.accountStore.activeAccountId()
        val repository = DriveRepository(
            telegram = telegram,
            fileDao = db.driveFileDao(),
            folderDao = db.driveFolderDao(),
            masterKeyProvider = { vault.load(accountId) },
            workDir = applicationContext.cacheDir
        )
        val backedUpDao = db.backedUpMediaDao()

        // If the manifest cannot be read, do not guess. Skip this run so nothing is uploaded twice.
        val inManifest = try {
            repository.backedUpSourceIds()
        } catch (e: Exception) {
            return Result.retry()
        }

        val candidates = queryDcimMedia()
        val inLocalCache = backedUpDao.filterAlreadyBackedUp(candidates.map { it.id }).toSet()
        val pending = candidates.filter { it.id !in inLocalCache && sourceIdOf(it) !in inManifest }

        for (item in pending) {
            runCatching {
                val localCopy = copyToCache(item.uri, item.displayName)
                try {
                    repository.uploadFile(localCopy, BACKUP_FOLDER_PATH, sourceId = sourceIdOf(item))
                } finally {
                    localCopy.delete()
                }
                backedUpDao.markBackedUp(BackedUpMediaEntity(item.id, System.currentTimeMillis() / 1000))
            }
            // A failed file is left unmarked, so the next run tries it again.
        }

        if (pending.isNotEmpty()) repository.refreshFolder(BACKUP_FOLDER_PATH)
        return Result.success()
    }

    private data class MediaItem(val id: Long, val uri: Uri, val displayName: String, val sizeBytes: Long)

    /** Name plus size identifies the photo on any phone. The MediaStore id does not. */
    private fun sourceIdOf(item: MediaItem): String = "media:${item.displayName}:${item.sizeBytes}"

    private fun queryDcimMedia(): List<MediaItem> {
        val result = mutableListOf<MediaItem>()
        val collections = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        )
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE
        )

        // RELATIVE_PATH exists from Android 10 (API 29). Older versions use the DATA column.
        val useRelativePath = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
        val selection = if (useRelativePath) {
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        } else {
            "${MediaStore.MediaColumns.DATA} LIKE ?"
        }
        val selectionArgs = if (useRelativePath) arrayOf("DCIM/%") else arrayOf("%/DCIM/%")

        for (collection in collections) {
            applicationContext.contentResolver.query(
                collection, projection, selection, selectionArgs, null
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol) ?: "media_$id"
                    val size = cursor.getLong(sizeCol)
                    result += MediaItem(id, Uri.withAppendedPath(collection, id.toString()), name, size)
                }
            }
        }
        return result
    }

    private fun copyToCache(uri: Uri, displayName: String): File {
        val target = File(applicationContext.cacheDir, "backup_$displayName")
        applicationContext.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }
}
