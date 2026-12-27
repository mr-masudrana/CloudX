package com.cloudx.mrx.sync

import android.content.Context
import android.webkit.MimeTypeMap
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.cloudx.mrx.TelegramDriveApp
import com.cloudx.mrx.crypto.FileCipher
import com.cloudx.mrx.crypto.KeyVault
import com.cloudx.mrx.data.AppDatabase
import com.cloudx.mrx.data.PendingUploadEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Encrypts a picked file right away and puts it in the upload queue. The network upload happens later. */
object UploadQueue {
    const val MAX_ATTEMPTS = 20

    suspend fun enqueue(context: Context, localFile: File, folderPath: String) {
        val app = context.applicationContext as TelegramDriveApp
        val accountId = app.accountStore.activeAccountId()
        val key = KeyVault(context).load(accountId) ?: error("Recovery setup is not finished")

        val id = UUID.randomUUID().toString()
        val name = localFile.name
        val size = localFile.length()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
        val dir = File(context.filesDir, "upload_queue").apply { mkdirs() }
        val encrypted = File(dir, "$id.enc")

        try {
            withContext(Dispatchers.IO) {
                localFile.inputStream().use { input ->
                    encrypted.outputStream().use { output -> FileCipher.encrypt(input, output, key) }
                }
            }
        } catch (e: Exception) {
            encrypted.delete()
            throw e
        } finally {
            key.fill(0)
            localFile.delete() // the plaintext copy is no longer needed
        }

        AppDatabase.get(context).pendingUploadDao().insert(
            PendingUploadEntity(
                uploadId = id,
                encryptedPath = encrypted.absolutePath,
                fileName = name,
                folderPath = folderPath,
                sizeBytes = size,
                mimeType = mime,
                createdAtEpochSec = System.currentTimeMillis() / 1000
            )
        )
        UploadScheduler.schedule(context)
    }
}

object UploadScheduler {
    private const val WORK_NAME = "cloudx-uploads"

    /** Runs when the device is online. KEEP means a run already in progress is not interrupted. */
    fun schedule(context: Context) {
        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }
}
