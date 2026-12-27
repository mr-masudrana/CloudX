package com.cloudx.mrx.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.cloudx.mrx.TelegramDriveApp
import com.cloudx.mrx.crypto.KeyVault
import com.cloudx.mrx.data.AppDatabase
import com.cloudx.mrx.repository.DriveRepository
import java.io.File

/** Sends queued files one by one and reports progress. On the first failure it stops and asks WorkManager to retry later. */
class UploadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as TelegramDriveApp
        val db = AppDatabase.get(applicationContext)
        val dao = db.pendingUploadDao()
        val vault = KeyVault(applicationContext)
        val accountId = app.accountStore.activeAccountId()
        val repo = DriveRepository(
            telegram = app.telegramClient,
            fileDao = db.driveFileDao(),
            folderDao = db.driveFolderDao(),
            masterKeyProvider = { vault.load(accountId) },
            workDir = applicationContext.cacheDir
        )

        for (item in dao.all().filter { it.attempts < UploadQueue.MAX_ATTEMPTS }) {
            UploadStatus.start(item.fileName)
            try {
                repo.pushPendingUpload(item) { UploadStatus.progress(it) }
                dao.delete(item.uploadId)
                File(item.encryptedPath).delete()
            } catch (e: Exception) {
                dao.markFailed(item.uploadId, e.message)
                UploadStatus.finish()
                return Result.retry()
            }
            UploadStatus.finish()
        }
        UploadStatus.finish()
        return Result.success()
    }
}
