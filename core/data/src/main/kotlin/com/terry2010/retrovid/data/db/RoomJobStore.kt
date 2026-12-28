package com.terry2010.retrovid.data.db

import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.JobStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomJobStore(
    private val dao: JobDao,
) : JobStore {
    override suspend fun get(id: Long): Job? = dao.get(id)?.toModel()

    override suspend fun list(): List<Job> = dao.list().map { it.toModel() }

    override suspend fun insert(job: Job): Long = dao.insert(JobEntity.fromModel(job))

    override suspend fun update(job: Job) = dao.update(JobEntity.fromModel(job))

    override suspend fun delete(id: Long) = dao.delete(id)

    override suspend fun findBySourceKey(key: String): Job? = dao.findBySourceKey(key)?.toModel()

    override suspend fun maxOrderKey(): Long = dao.maxOrderKey()

    override suspend fun updateStatus(
        id: Long,
        status: JobStatus,
        progress: Float?,
    ) {
        val cur = dao.get(id) ?: return
        dao.updateStatus(id, status.name, progress ?: cur.progress)
    }

    fun observe(): Flow<List<Job>> = dao.observe().map { list -> list.map { it.toModel() } }

    suspend fun resetRunningToQueued() = dao.resetRunningToQueued()

    suspend fun listRemote(): List<Job> = dao.listRemote().map { it.toModel() }

    suspend fun deleteFinished() = dao.deleteFinished()
}
