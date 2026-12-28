package com.terry2010.retrovid.model

import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/** Wall clock abstraction for deterministic gating/cache tests. */
interface AppClock {
    fun nowMs(): Long
}

object SystemAppClock : AppClock {
    override fun nowMs(): Long = System.currentTimeMillis()
}

enum class ProcessSignal { STOP, CONT, KILL, TERM }

data class SpawnSpec(
    val executable: String,
    val args: List<String>,
    val cwd: String? = null,
    val env: Map<String, String> = emptyMap(),
)

data class CaptureResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
)

data class CaptureBytesResult(
    val exitCode: Int,
    val bytes: ByteArray,
    val stderr: String,
    val timedOut: Boolean = false,
)

data class RunResult(
    val exitCode: Int,
    val cancelled: Boolean = false,
    val timedOut: Boolean = false,
    val stderrTail: String = "",
)

interface ManagedProcess {
    val pid: Long
    val stdout: InputStream
    val stderr: InputStream

    fun waitFor(): Int

    fun exitValueOrNull(): Int?

    fun destroy()

    fun destroyForcibly()
}

interface ProcessSupervisor {
    fun spawn(spec: SpawnSpec): ManagedProcess

    /** Short blocking-style capture with timeout and parallel stdout/stderr draining. */
    suspend fun capture(
        spec: SpawnSpec,
        timeoutMs: Long = 15_000,
        maxBytes: Int = 4 * 1024 * 1024,
    ): CaptureResult

    /** Capture raw stdout bytes (used for single-frame stereo detection). */
    suspend fun captureBytes(
        spec: SpawnSpec,
        timeoutMs: Long,
        maxBytes: Int = 8 * 1024 * 1024,
    ): CaptureBytesResult

    /**
     * Run a conversion, reading line-delimited progress from stdout and collecting
     * a stderr tail. Cancellation is checked by an independent watchdog (100 ms) so
     * a hung child that produces no output is still killed promptly.
     */
    suspend fun run(
        spec: SpawnSpec,
        timeoutMs: Long = 0,
        cancel: AtomicBoolean? = null,
        progress: Boolean = true,
        onLine: (String) -> Unit = {},
    ): RunResult

    fun signal(
        pid: Long,
        signal: ProcessSignal,
    )

    /** List live child processes of this app (pid + cmdline) for orphan/tests. */
    fun childPids(): List<Long> = emptyList()
}

interface AppLogger {
    fun line(entry: String)
}

object NoopLogger : AppLogger {
    override fun line(entry: String) = Unit
}

/** Repository contract used by queue/controller code (implemented by Room in core:data). */
interface JobStore {
    suspend fun get(id: Long): Job?

    suspend fun list(): List<Job>

    suspend fun insert(job: Job): Long

    suspend fun update(job: Job)

    suspend fun delete(id: Long)

    suspend fun findBySourceKey(key: String): Job?

    suspend fun maxOrderKey(): Long

    suspend fun updateStatus(
        id: Long,
        status: JobStatus,
        progress: Float? = null,
    )
}

/** Persist app state; implemented with DataStore in core:data. */
interface SettingsStore {
    suspend fun load(): Settings

    suspend fun save(settings: Settings)

    suspend fun update(transform: (Settings) -> Settings)
}
