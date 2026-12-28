package com.terry2010.retrovid.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface JobDao {
    @Query("SELECT * FROM jobs ORDER BY order_key ASC, id ASC")
    suspend fun list(): List<JobEntity>

    @Query("SELECT * FROM jobs ORDER BY order_key ASC, id ASC")
    fun observe(): Flow<List<JobEntity>>

    @Query("SELECT * FROM jobs WHERE id = :id")
    suspend fun get(id: Long): JobEntity?

    @Query("SELECT * FROM jobs WHERE source_key = :key ORDER BY id ASC LIMIT 1")
    suspend fun findBySourceKey(key: String): JobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(job: JobEntity): Long

    @Update
    suspend fun update(job: JobEntity)

    @Query("DELETE FROM jobs WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COALESCE(MAX(order_key), 0) FROM jobs")
    suspend fun maxOrderKey(): Long

    @Query("UPDATE jobs SET status = :status, progress = :progress WHERE id = :id")
    suspend fun updateStatus(
        id: Long,
        status: String,
        progress: Float,
    )

    @Query("UPDATE jobs SET status = 'QUEUED', interrupted = 1 WHERE status = 'RUNNING'")
    suspend fun resetRunningToQueued()

    @Query("DELETE FROM jobs WHERE status IN ('DONE', 'FAILED', 'CANCELLED')")
    suspend fun deleteFinished()

    @Query("SELECT * FROM jobs WHERE kind = 'REMOTE' ORDER BY order_key ASC, id ASC")
    suspend fun listRemote(): List<JobEntity>

    @Query("SELECT * FROM jobs WHERE kind = 'REMOTE' AND source_key = :key LIMIT 1")
    suspend fun findRemoteByKey(key: String): JobEntity?
}
