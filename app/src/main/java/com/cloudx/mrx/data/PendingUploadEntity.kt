package com.cloudx.mrx.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A file that is encrypted and waiting to be sent to Telegram.
 * The row survives app restarts and network loss. [uploadId] is also the #id in the channel caption.
 */
@Entity(tableName = "pending_uploads")
data class PendingUploadEntity(
    @PrimaryKey val uploadId: String,
    val encryptedPath: String,
    val fileName: String,
    val folderPath: String,
    val sizeBytes: Long,
    val mimeType: String?,
    val attempts: Int = 0,
    val lastError: String? = null,
    val createdAtEpochSec: Long
)
