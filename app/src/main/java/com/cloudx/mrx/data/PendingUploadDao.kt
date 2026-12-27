package com.cloudx.mrx.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingUploadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: PendingUploadEntity)

    @Query("SELECT * FROM pending_uploads ORDER BY createdAtEpochSec ASC")
    suspend fun all(): List<PendingUploadEntity>

    @Query("SELECT * FROM pending_uploads ORDER BY createdAtEpochSec ASC")
    fun observeAll(): Flow<List<PendingUploadEntity>>

    @Query("SELECT COUNT(*) FROM pending_uploads")
    fun observeCount(): Flow<Int>

    @Query("UPDATE pending_uploads SET attempts = attempts + 1, lastError = :error WHERE uploadId = :id")
    suspend fun markFailed(id: String, error: String?)

    @Query("DELETE FROM pending_uploads WHERE uploadId = :id")
    suspend fun delete(id: String)
}
