package com.terry2010.retrovid.data.queue

import com.terry2010.retrovid.data.db.RoomJobStore
import com.terry2010.retrovid.data.detect.DetectResult
import com.terry2010.retrovid.data.detect.LocalStereoDetector
import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.data.presets.PresetRegistry
import com.terry2010.retrovid.data.probe.ProbeRunner
import com.terry2010.retrovid.data.settings.SettingsRepository
import com.terry2010.retrovid.data.storage.MediaPublisher
import com.terry2010.retrovid.data.storage.PublishedFile
import com.terry2010.retrovid.data.subtitle.SubtitlePipeline
import com.terry2010.retrovid.engine.command.CommandBuilder
import com.terry2010.retrovid.engine.command.ConvertSpec
import com.terry2010.retrovid.engine.command.ProgressParser
import com.terry2010.retrovid.engine.command.withSourceDimensions
import com.terry2010.retrovid.engine.estimate.OutputNaming
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.model.AppClock
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.model.SystemAppClock
import com.terry2010.retrovid.model.resolveOutput3d
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

data class RemoteInputs(
    val videoFile: File,
    val audioFile: File? = null,
    val probe: ProbeSummary? = null,
)

sealed interface RemotePrepareResult {
    data class Ok(
        val inputs: RemoteInputs,
    ) : RemotePrepareResult

    data object Cancelled : RemotePrepareResult

    data class Failed(
        val code: String,
        val message: String,
    ) : RemotePrepareResult
}

interface RemoteJobPreparer {
    suspend fun prepare(
        job: Job,
        destDir: File,
        cancel: AtomicBoolean,
        onProgress: (downloaded: Long, total: Long?) -> Unit,
    ): RemotePrepareResult

    /**
     * Optional fast path for short test/demo conversions: expose loopback
     * bridge URLs directly so ffmpeg range-streams only the needed segment
     * instead of downloading the whole online video first.
     */
    suspend fun prepareStream(
        job: Job,
        cancel: AtomicBoolean,
    ): RemoteStreamResult? = null
}

data class RemoteStreamInputs(
    val videoUrl: String,
    val audioUrl: String? = null,
    val probe: ProbeSummary? = null,
    val cleanup: () -> Unit = {},
)

sealed interface RemoteStreamResult {
    data class Ok(
        val inputs: RemoteStreamInputs,
    ) : RemoteStreamResult

    data object Cancelled : RemoteStreamResult

    data class Failed(
        val code: String,
        val message: String,
    ) : RemoteStreamResult
}

sealed interface PreviewResult {
    data class Ok(
        val file: File,
        val displayName: String,
    ) : PreviewResult

    data object Cancelled : PreviewResult

    data class Failed(
        val message: String,
        val logTail: String,
    ) : PreviewResult
}

class QueueController(
    private val store: RoomJobStore,
    private val settings: SettingsRepository,
    private val presets: PresetRegistry,
    private val supervisor: ProcessSupervisor,
    private val probeRunner: ProbeRunner,
    private val subtitlePipeline: SubtitlePipeline,
    private val publisher: MediaPublisher,
    private val detector: LocalStereoDetector?,
    private val remotePreparer: RemoteJobPreparer?,
    private val ffmpegPath: String,
    private val env: Map<String, String>,
    private val cacheDir: File,
    private val filesDir: File,
    private val clock: AppClock = SystemAppClock,
    private val log: AppLog = AppLog(),
    private val scope: CoroutineScope,
    private val autoProbe: Boolean = true,
) {
    private val _jobs = MutableStateFlow<List<Job>>(emptyList())
    val jobs: StateFlow<List<Job>> = _jobs

    private val ioMutex = Mutex()
    private val inboxDir get() = File(filesDir, "inbox")

    private val lock = Any()
    private val pending = ArrayDeque<Long>()
    private var worker: kotlinx.coroutines.Job? = null

    @Volatile
    private var currentCancel: AtomicBoolean? = null

    @Volatile
    private var currentJobId: Long? = null

    @Volatile
    private var previewCancel: AtomicBoolean? = null
    private val previewRunning = AtomicBoolean(false)
    private val interruptedByTimeout = AtomicBoolean(false)

    suspend fun initialize() {
        if (settings.state.value.defaultPreset
                .isEmpty()
        ) {
            settings.load()
        }
        if (_jobs.value.isEmpty()) {
            val existing = store.list()
            for (j in existing) {
                when (j.status) {
                    JobStatus.RUNNING ->
                        store.update(j.copy(status = JobStatus.QUEUED, interrupted = true, progress = 0f))
                    JobStatus.CANCELLED, JobStatus.FAILED -> store.update(j.transientReset())
                    else -> {}
                }
            }
            cleanupStartup(existing)
            _jobs.value = store.list()
        }
    }

    private fun Job.transientReset(): Job =
        copy(
            status = JobStatus.QUEUED,
            progress = 0f,
            errorCode = null,
            errorMessage = null,
            interrupted = false,
            finishedAt = null,
        )

    /**
     * Clear transient terminal statuses (Cancelled/Failed) back to a neutral
     * queued row. Called when leaving the Home view so those labels are only
     * shown temporarily, and on startup so they never survive an app restart.
     */
    suspend fun clearTransientStatuses() {
        ioMutex.withLock {
            var changed = false
            for (j in store.list()) {
                if (j.status == JobStatus.CANCELLED || j.status == JobStatus.FAILED) {
                    store.update(j.transientReset())
                    changed = true
                }
            }
            if (changed) _jobs.value = store.list()
        }
    }

    private fun cleanupStartup(existing: List<Job>) {
        try {
            File(cacheDir, "staging").listFiles()?.forEach { if (it.isFile) it.delete() }
            File(cacheDir, "test").listFiles()?.forEach { it.deleteRecursively() }
            File(cacheDir, "ass").listFiles()?.forEach { it.deleteRecursively() }
            File(cacheDir, "relay-sessions").listFiles()?.forEach { it.deleteRecursively() }
            File(cacheDir, "relay-dl").listFiles()?.forEach { it.deleteRecursively() }
            val referenced = existing.mapNotNull { it.stagedPath }.toSet()
            inboxDir.listFiles()?.forEach { dir ->
                val dirPrefix = dir.absolutePath + File.separator
                val anyRef = referenced.any { p -> p.startsWith(dirPrefix) }
                if (!anyRef) dir.deleteRecursively()
            }
            val demoReferenced =
                existing
                    .filter { it.demo }
                    .mapNotNull { it.outputUri?.removePrefix("file://")?.let(::File)?.name }
                    .toSet()
            File(cacheDir, "demo").listFiles()?.forEach { f ->
                if (f.name !in demoReferenced) f.deleteRecursively()
            }
        } catch (e: Exception) {
            log.warn("queue", "startup cleanup failed: ${e.message}")
        }
    }

    private suspend fun refresh() {
        _jobs.value = store.list()
    }

    /** Refresh the exposed jobs StateFlow after external (remote detect) store writes. */
    suspend fun reload() {
        refresh()
    }

    private suspend fun persist(job: Job) {
        ioMutex.withLock {
            store.update(job)
            _jobs.value = store.list()
        }
    }

    private suspend fun nextOrderKey(): Long = max(store.maxOrderKey() + 1, clock.nowMs())

    fun defaultPresetId(): String {
        val cur = presets.get(settings.state.value.defaultPreset)
        return cur?.id ?: presets.list().firstOrNull()?.id ?: "3ds-sbs"
    }

    suspend fun enqueueLocal(
        displayName: String,
        stagedPath: String,
        originalUri: String? = null,
        sizeBytes: Long = 0,
        subtitleExternalPath: String? = null,
    ): Long {
        val f = File(stagedPath)
        val unique = UUID.randomUUID().toString()
        val key = "local:$stagedPath:${f.length()}:${f.lastModified()}:$unique"
        val job =
            Job(
                kind = JobKind.LOCAL,
                displayName = displayName,
                sourceKey = key,
                stagedPath = stagedPath,
                originalUri = originalUri,
                sizeBytes = if (sizeBytes > 0) sizeBytes else f.length(),
                presetId = defaultPresetId(),
                subtitleSource =
                    if (subtitleExternalPath != null) {
                        com.terry2010.retrovid.model.SubtitleSource
                            .External(subtitleExternalPath)
                            .encode()
                    } else {
                        "none"
                    },
                status = JobStatus.QUEUED,
                createdAt = clock.nowMs(),
                orderKey = nextOrderKey(),
            )
        val id =
            ioMutex.withLock {
                val newId = store.insert(job)
                _jobs.value = store.list()
                newId
            }
        if (autoProbe) {
            scope.launch { probeJob(id) }
        }
        return id
    }

    suspend fun enqueueRemote(
        entry: RemoteEntry,
        input3d: String? = null,
        output3d: String? = null,
    ): Long {
        val key = "${entry.site.key}:${entry.vid}"
        val existing = store.findBySourceKey(key)
        if (existing != null) {
            _jobs.value = store.list()
            return existing.id
        }
        val job =
            Job(
                kind = JobKind.REMOTE,
                displayName = entry.title,
                sourceKey = key,
                remoteSite = entry.site.key,
                remoteVid = entry.vid,
                remotePageUrl = entry.url,
                remoteUploader = entry.uploader,
                remoteDurationSecs = entry.durationSecs,
                presetId = defaultPresetId(),
                input3d = input3d ?: "auto",
                output3d = output3d ?: "auto",
                status = JobStatus.QUEUED,
                createdAt = clock.nowMs(),
                orderKey = nextOrderKey(),
            )
        return ioMutex.withLock {
            val id = store.insert(job)
            _jobs.value = store.list()
            id
        }
    }

    suspend fun updateJob(
        id: Long,
        transform: (Job) -> Job,
    ) {
        ioMutex.withLock {
            val cur = store.get(id) ?: return@withLock
            store.update(transform(cur))
            _jobs.value = store.list()
        }
    }

    suspend fun removeJob(id: Long) {
        if (currentJobId == id) cancelRunning()
        var toDelete: Job? = null
        ioMutex.withLock {
            toDelete = store.get(id)
            store.delete(id)
            _jobs.value = store.list()
        }
        toDelete?.let { j ->
            if (j.demo) deleteOwnedDemoOutput(j)
            deleteStagedIfUnreferenced(j)
        }
    }

    private fun deleteOwnedDemoOutput(job: Job) {
        val raw = job.outputUri?.removePrefix("file://") ?: return
        try {
            val demoRoot = File(cacheDir, "demo").canonicalFile
            val f = File(raw).canonicalFile
            if (f.path.startsWith(demoRoot.path + File.separator) && f.isFile) f.delete()
        } catch (_: Exception) {
        }
    }

    suspend fun clearFinished() {
        val finished =
            store.list().filter {
                it.status == JobStatus.DONE || it.status == JobStatus.FAILED || it.status == JobStatus.CANCELLED
            }
        val remaining =
            store.list().filter {
                !(it.status == JobStatus.DONE || it.status == JobStatus.FAILED || it.status == JobStatus.CANCELLED)
            }
        ioMutex.withLock {
            store.deleteFinished()
            _jobs.value = store.list()
        }
        for (j in finished) {
            if (j.demo) {
                deleteOwnedDemoOutput(j)
            } else if (remaining.none { it.stagedPath == j.stagedPath } && j.stagedPath != null) {
                deleteStagedIfUnreferenced(j)
            }
        }
    }

    private fun deleteStagedIfUnreferenced(job: Job) {
        val path = job.stagedPath ?: return
        val inboxRoot = inboxDir.absolutePath + File.separator
        if (!path.startsWith(inboxRoot)) return
        val refs = _jobs.value.any { it.id != job.id && it.stagedPath == path }
        if (!refs) {
            val parent = File(path).parentFile
            if (parent != null && (parent.absolutePath + File.separator).startsWith(inboxRoot)) parent.deleteRecursively()
        }
    }

    suspend fun probeJob(id: Long) {
        val job = store.get(id) ?: return
        if (job.kind != JobKind.LOCAL) return
        val path = job.stagedPath ?: return
        if (!File(path).exists()) return
        val outcome = probeRunner.probe(path)
        val summary = outcome.summary
        if (summary == null) {
            val latest = store.get(id) ?: return
            persist(latest.copy(errorCode = "probe_failed", errorMessage = "Cannot probe input (${outcome.stderr.take(120)})"))
            return
        }
        var det: DetectResult? = null
        if (detector != null) {
            det =
                try {
                    detector.detect(job.displayName, summary, path)
                } catch (e: Exception) {
                    null
                }
        }
        val latest = store.get(id) ?: return
        var updated =
            latest.copy(
                probeJson = summary.rawJson,
                errorCode = if (latest.errorCode == "probe_failed") null else latest.errorCode,
                errorMessage = if (latest.errorCode == "probe_failed") null else latest.errorMessage,
            )
        if (latest.input3dEnum == Input3DFormat.AUTO && latest.detected3d == null) {
            // Detection always reaches a terminal UI state: pixel verdict when
            // available, otherwise conservative 2D fallback ("auto") so a normal
            // 2D source never stays stuck on "detecting…" and downgrades 3DS SBS
            // presets to 3DS 2D via resolvedOutput3d.
            val resolved = det ?: DetectResult(Input3DFormat.FLAT_2D, "auto")
            updated = updated.copy(detected3d = resolved.format.key, detectSource = resolved.source)
            updated = updated.copy(interrupted = latest.interrupted)
        }
        persist(updated)
    }

    suspend fun reDetect(id: Long) {
        updateJob(id) { it.copy(detected3d = null, detectSource = null) }
        probeJob(id)
    }

    suspend fun startAll() {
        val queued = store.list().filter { it.status == JobStatus.QUEUED }.map { it.id }
        enqueueRequests(queued)
    }

    suspend fun startJob(id: Long) {
        ioMutex.withLock {
            val cur = store.get(id) ?: return@withLock
            val reset =
                when (cur.status) {
                    JobStatus.FAILED, JobStatus.CANCELLED ->
                        cur.copy(
                            status = JobStatus.QUEUED,
                            progress = 0f,
                            errorCode = null,
                            errorMessage = null,
                            interrupted = false,
                            finishedAt = null,
                        )
                    else -> cur
                }
            if (reset !== cur) store.update(reset)
            _jobs.value = store.list()
        }
        enqueueRequests(listOf(id))
    }

    fun cancelRunning() {
        currentCancel?.set(true)
    }

    fun isWorking(): Boolean {
        val pendingNonEmpty = synchronized(lock) { pending.isNotEmpty() }
        if (pendingNonEmpty || currentJobId != null) return true
        return _jobs.value.any { it.status == JobStatus.RUNNING }
    }

    /**
     * Android 15 FGS timeout path: abort ffmpeg immediately, move the running
     * task back to QUEUED with interrupted=true (no automatic restart).
     */
    suspend fun handleServiceTimeout() {
        val id = currentJobId
        if (id == null) {
            // Timeout fired after the worker already drained: do not leave a
            // sticky timeout flag that would misclassify the next manual cancel.
            currentCancel?.set(true)
            return
        }
        var marked = false
        ioMutex.withLock {
            val j = store.get(id)
            if (j != null && j.status == JobStatus.RUNNING) {
                interruptedByTimeout.set(true)
                marked = true
                store.update(j.copy(status = JobStatus.QUEUED, interrupted = true, progress = 0f, finishedAt = null))
                _jobs.value = store.list()
            }
        }
        if (!marked) interruptedByTimeout.set(false)
        currentCancel?.set(true)
    }

    private fun enqueueRequests(ids: List<Long>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            for (id in ids) if (!pending.contains(id)) pending.addLast(id)
            if (worker == null || worker?.isActive != true) {
                worker = scope.launch { runWorker() }
            }
        }
    }

    private suspend fun runWorker() {
        while (true) {
            val id =
                synchronized(lock) {
                    if (pending.isEmpty()) {
                        worker = null
                        return
                    }
                    pending.removeFirst()
                }
            try {
                runJob(id)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                log.error("queue", "runJob $id failed: ${e.message}")
            }
        }
    }

    /** Test helper: wait until the worker drained and no job is RUNNING. */
    suspend fun awaitIdle(timeoutMs: Long = 30_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val idle = synchronized(lock) { pending.isEmpty() && (worker == null || worker?.isActive != true) }
            val running = store.list().any { it.status == JobStatus.RUNNING }
            if (idle && !running) return true
            delay(20)
        }
        return false
    }

    private fun resolveEffectiveInput(
        job: Job,
        probe: ProbeSummary,
    ): Input3DFormat =
        when (job.input3dEnum) {
            Input3DFormat.AUTO -> job.detected3dEnum ?: probe.stereoHint ?: Input3DFormat.FLAT_2D
            else -> job.input3dEnum
        }

    private suspend fun runJob(id: Long) {
        val initial = store.get(id) ?: return
        if (initial.status == JobStatus.DONE && !initial.demo) return
        val preset = presets.get(initial.presetId) ?: presets.get("3ds-sbs")
        if (preset == null) {
            persist(initial.copy(status = JobStatus.FAILED, errorCode = "preset_missing", errorMessage = "Preset not found"))
            return
        }
        var job =
            initial.copy(
                status = JobStatus.RUNNING,
                progress = 0f,
                errorCode = null,
                errorMessage = null,
                logTail = null,
                interrupted = false,
                finishedAt = null,
            )
        persist(job)
        val cancel = AtomicBoolean(false)
        currentCancel = cancel
        currentJobId = id
        val logTail = ArrayList<String>()
        var remoteDir: File? = null
        var workDir: File? = null
        var staging: File? = null
        var streamCleanup: (() -> Unit)? = null
        try {
            val remoteWeight: Float
            val inputFile: String
            val audioInput: String?
            var probe: ProbeSummary?
            if (job.kind == JobKind.REMOTE) {
                val preparer = remotePreparer
                if (preparer == null) {
                    failJob(job, "resolver_unavailable", "Online resolver unavailable", logTail)
                    return
                }
                val stream = if (job.demo) preparer.prepareStream(job, cancel) else null
                if (stream != null) {
                    when (stream) {
                        is RemoteStreamResult.Cancelled -> {
                            finishCancelled(job, logTail)
                            return
                        }
                        is RemoteStreamResult.Failed -> {
                            failJob(job, stream.code, stream.message, logTail)
                            return
                        }
                        is RemoteStreamResult.Ok -> {
                            streamCleanup = stream.inputs.cleanup
                            inputFile = stream.inputs.videoUrl
                            audioInput = stream.inputs.audioUrl
                            probe = stream.inputs.probe ?: probeRunner.probe(inputFile).summary
                            remoteWeight = 0f
                        }
                    }
                } else {
                    val dir = File(cacheDir, "relay-dl/${job.id}")
                    dir.deleteRecursively()
                    dir.mkdirs()
                    remoteDir = dir
                    var lastDownloadPersist = 0L
                    val prep =
                        preparer.prepare(job, dir, cancel) { done, total ->
                            if (total != null && total > 0) {
                                val p = (done.toDouble() / total * 0.30).toFloat().coerceIn(0f, 0.30f)
                                val now = clock.nowMs()
                                if (now - lastDownloadPersist >= 150 || p >= 0.30f) {
                                    lastDownloadPersist = now
                                    job = job.copy(progress = p)
                                    _jobs.value = _jobs.value.map { if (it.id == id) job else it }
                                }
                            }
                        }
                    when (prep) {
                        is RemotePrepareResult.Cancelled -> {
                            finishCancelled(job, logTail)
                            return
                        }
                        is RemotePrepareResult.Failed -> {
                            failJob(job, prep.code, prep.message, logTail)
                            return
                        }
                        is RemotePrepareResult.Ok -> {
                            inputFile = prep.inputs.videoFile.absolutePath
                            audioInput = prep.inputs.audioFile?.absolutePath
                            probe = prep.inputs.probe ?: probeRunner.probe(inputFile).summary
                            remoteWeight = 0.30f
                        }
                    }
                }
                if (cancel.get()) {
                    finishCancelled(job, logTail)
                    return
                }
            } else {
                val path = job.stagedPath
                if (path == null || !File(path).exists()) {
                    failJob(job, "invalid_source", "Input file is missing", logTail)
                    return
                }
                inputFile = path
                audioInput = null
                probe = job.probeJson?.let { ProbeParser.parse(it) }
                if (probe == null) {
                    probe = probeRunner.probe(inputFile).summary
                    if (probe != null) {
                        job = job.copy(probeJson = probe.rawJson)
                        persist(job)
                    }
                }
                remoteWeight = 0f
            }
            if (probe == null || !probe.hasVideo) {
                failJob(job, "invalid_source", "No video stream / cannot probe input", logTail)
                return
            }
            val effectiveInput = resolveEffectiveInput(job, probe)
            val effectivePreset = preset.withSourceDimensions(probe)
            val out3d = resolveOutput3d(effectivePreset.meta.requiresSbs, effectiveInput, job.output3dEnum)
            val assWork = File(cacheDir, "ass/${job.id}_${System.nanoTime()}")
            assWork.mkdirs()
            workDir = assWork
            val subs =
                subtitlePipeline.prepare(
                    job = job,
                    preset = effectivePreset,
                    inputFile = inputFile,
                    output3d = out3d,
                    workDir = assWork,
                    customStyles = settings.state.value.customSubtitleStyles,
                    logTail = logTail,
                )
            job = job.copy(seekSecs = job.seekSecs, durationSecs = job.durationSecs)
            val stagingDir = if (job.demo) File(cacheDir, "demo") else File(cacheDir, "staging")
            stagingDir.mkdirs()
            val outFile =
                if (job.demo) {
                    File(stagingDir, "${job.id}.${effectivePreset.container.extension}")
                } else {
                    File(stagingDir, "${job.id}.${effectivePreset.container.extension}.part")
                }
            if (outFile.exists()) outFile.delete()
            staging = outFile
            val spec =
                ConvertSpec(
                    input = inputFile,
                    audioInput = audioInput,
                    output = outFile.absolutePath,
                    preset = effectivePreset,
                    audioTrack = job.audioTrackIndex,
                    input3d = effectiveInput,
                    output3d = out3d,
                    seekSecs = job.seekSecs,
                    durationSecs = job.durationSecs,
                    subtitles = subs.options,
                    burnAssFile = subs.burnAssFile,
                    muxAssFile = subs.muxAssFile,
                    finalStyle = subs.style,
                    overwriteOk = job.demo,
                    inputWidth = probe.width,
                    inputHeight = probe.height,
                    inputRotation = probe.rotation,
                    inputInterlaced = probe.interlaced,
                )
            val args = CommandBuilder.buildArgs(spec)
            val durOverride = job.durationSecs
            val totalDuration: Double =
                if (durOverride != null) {
                    durOverride
                } else {
                    val baseDur = if (probe.durationSecs > 0) probe.durationSecs else (job.remoteDurationSecs ?: 0).toDouble()
                    max(0.001, baseDur - (job.seekSecs ?: 0.0))
                }
            log.info("convert", "job=${job.id} preset=${effectivePreset.id} args=${args.joinToString(" ")}")
            var acc =
                com.terry2010.retrovid.engine.command
                    .ProgressEvent()
            var lastPersist = 0L
            val result =
                supervisor.run(
                    SpawnSpec(ffmpegPath, args, workDir.absolutePath, env),
                    timeoutMs = 0,
                    cancel = cancel,
                    progress = true,
                ) { line ->
                    val ev = ProgressParser.parseLine(line) ?: return@run
                    acc = ProgressParser.merge(acc, ev)
                    val outTime = acc.outTimeSecs ?: return@run
                    val raw = if (totalDuration > 0.0001) (outTime / totalDuration).coerceIn(0.0, 1.0) else 0.0
                    val mapped = (remoteWeight + raw.toFloat() * (1f - remoteWeight)).coerceIn(0f, 1f)
                    val now = clock.nowMs()
                    if (now - lastPersist >= 100 || ev.end || mapped >= 1f) {
                        lastPersist = now
                        job = job.copy(progress = mapped)
                        _jobs.value = _jobs.value.map { if (it.id == id) job else it }
                    }
                }
            if (result.cancelled || cancel.get()) {
                finishCancelled(job, logTail)
                return
            }
            val stderrTail =
                result.stderrTail
                    .lines()
                    .takeLast(30)
                    .joinToString("\n")
            if (result.exitCode == 0 && outFile.exists() && outFile.length() > 0) {
                if (job.demo) {
                    job =
                        job.copy(
                            status = JobStatus.DONE,
                            progress = 1f,
                            outputUri = "file://${outFile.absolutePath}",
                            outputDisplayName = outFile.name,
                            outputRelPath = "demo",
                            finishedAt = clock.nowMs(),
                            logTail = (logTail + result.stderrTail.lines().takeLast(5)).joinToString("\n").takeLast(4000),
                        )
                    persist(job)
                    log.info("convert", "demo job=${job.id} done -> ${outFile.absolutePath}")
                } else {
                    val desired = OutputNaming.outputFileName(OutputNaming.stemOf(job.displayName), effectivePreset)
                    val subdir = OutputNaming.relativeSubdir(effectivePreset)
                    val mime = OutputNaming.mimeTypeForExtension(effectivePreset.container.extension)
                    val published =
                        try {
                            publisher.publish(outFile, subdir, desired, mime, overwrite = false)
                        } catch (e: Exception) {
                            logTail.add("publish failed: ${e.message}")
                            failJob(job, "publish_failed", "Cannot publish output: ${e.message}", logTail, stderrTail)
                            return
                        }
                    outFile.delete()
                    job =
                        job.copy(
                            status = JobStatus.DONE,
                            progress = 1f,
                            outputUri = published.uri,
                            outputDisplayName = published.displayName,
                            outputRelPath =
                                if (published.relPath.startsWith("Movies/")) {
                                    published.relPath
                                } else {
                                    "Movies/RetroVid/${published.relPath}"
                                },
                            finishedAt = clock.nowMs(),
                            errorCode = null,
                            errorMessage = null,
                            logTail = (logTail + result.stderrTail.lines().takeLast(5)).joinToString("\n").takeLast(4000),
                        )
                    persist(job)
                    deleteStagedIfUnreferenced(job)
                    log.info("convert", "job=${job.id} done -> ${published.relPath}")
                }
            } else {
                failJob(
                    job,
                    "ffmpeg_failed",
                    "Conversion failed (exit ${result.exitCode})",
                    logTail,
                    stderrTail,
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            try {
                failJob(job, "conversion_error", e.message ?: "Conversion error", logTail)
            } catch (_: Exception) {
            }
        } finally {
            try {
                staging?.let { if (it.exists() && job.status != JobStatus.DONE) it.delete() }
                streamCleanup?.invoke()
                workDir?.deleteRecursively()
                remoteDir?.deleteRecursively()
                if (currentJobId == id) {
                    currentJobId = null
                    currentCancel = null
                }
            } catch (e: Exception) {
                log.warn("convert", "cleanup failed: ${e.message}")
            }
        }
    }

    private suspend fun finishCancelled(
        job: Job,
        logTail: List<String>,
    ) {
        if (interruptedByTimeout.getAndSet(false)) {
            val updated =
                job.copy(
                    status = JobStatus.QUEUED,
                    interrupted = true,
                    progress = 0f,
                    errorCode = null,
                    errorMessage = null,
                    logTail = logTail.joinToString("\n").takeLast(2000),
                    finishedAt = null,
                )
            persist(updated)
            log.info("convert", "job=${job.id} interrupted by FGS timeout")
            return
        }
        val updated =
            job.copy(
                status = JobStatus.CANCELLED,
                progress = 0f,
                errorCode = null,
                errorMessage = null,
                logTail = logTail.joinToString("\n").takeLast(2000),
                finishedAt = clock.nowMs(),
            )
        persist(updated)
        log.info("convert", "job=${job.id} cancelled")
    }

    private suspend fun failJob(
        job: Job,
        code: String,
        message: String,
        logTail: List<String>,
        stderrTail: String = "",
    ) {
        val tail = (logTail + stderrTail.lines()).filter { it.isNotBlank() }.joinToString("\n").takeLast(4000)
        persist(
            job.copy(
                status = JobStatus.FAILED,
                progress = 0f,
                errorCode = code,
                errorMessage = message,
                logTail = tail,
                finishedAt = clock.nowMs(),
            ),
        )
        log.warn("convert", "job=${job.id} failed code=$code msg=$message")
    }

    /** Quick Test 10s: enqueue a demo copy of an existing job running from 61% (clamped). */
    suspend fun enqueueDemo(
        sourceJobId: Long,
        durationSecs: Double = 10.0,
    ): Long? {
        val src = store.get(sourceJobId) ?: return null
        val probe = src.probeJson?.let { ProbeParser.parse(it) }
        val total = probe?.durationSecs?.takeIf { it > 0 } ?: src.remoteDurationSecs?.toDouble() ?: 0.0
        val chosenDuration = durationSecs.coerceIn(1.0, 600.0)
        val maxSeek = max(0.0, total - chosenDuration - 1.0)
        val seek = if (total > 0) min(total * 0.61, maxSeek).coerceAtLeast(0.0) else 0.0
        val demo =
            src.copy(
                id = 0,
                demo = true,
                displayName = "[DEMO] ${src.displayName}",
                sourceKey = "demo:${src.id}:${UUID.randomUUID()}",
                presetId = src.presetId,
                status = JobStatus.QUEUED,
                progress = 0f,
                outputUri = null,
                outputDisplayName = null,
                outputRelPath = null,
                errorCode = null,
                errorMessage = null,
                logTail = null,
                interrupted = false,
                finishedAt = null,
                createdAt = clock.nowMs(),
                orderKey = nextOrderKey(),
                seekSecs = seek,
                durationSecs = chosenDuration,
            )
        val id =
            ioMutex.withLock {
                val newId = store.insert(demo)
                _jobs.value = store.list()
                newId
            }
        startJob(id)
        return id
    }

    fun cancelPreview() {
        previewCancel?.set(true)
    }

    /**
     * Test conversion page: independent single preview conversion (can run
     * alongside queue worker; at most one preview at a time). Output goes to
     * cache/test/preview_<jobId>.<ext>; never published to MediaStore unless
     * the user explicitly saves it.
     */
    suspend fun runTestConversion(
        jobId: Long,
        seekSecs: Double,
        durationSecs: Double,
        onProgress: (Float) -> Unit = {},
    ): PreviewResult {
        if (!previewRunning.compareAndSet(false, true)) {
            return PreviewResult.Failed("Another test conversion is running", "")
        }
        val cancel = AtomicBoolean(false)
        previewCancel = cancel
        var remoteDir: File? = null
        var workDir: File? = null
        var streamCleanup: (() -> Unit)? = null
        try {
            val baseJob = store.get(jobId) ?: return PreviewResult.Failed("Job not found", "")
            val preset =
                presets.get(baseJob.presetId) ?: presets.get("3ds-sbs")
                    ?: return PreviewResult.Failed("Preset not found", "")
            val logTail = ArrayList<String>()
            val remoteWeight: Float
            val inputFile: String
            val audioInput: String?
            var probe: ProbeSummary?
            if (baseJob.kind == JobKind.REMOTE) {
                val preparer = remotePreparer ?: return PreviewResult.Failed("Online resolver unavailable", "")
                val stream = preparer.prepareStream(baseJob, cancel)
                if (stream != null) {
                    when (stream) {
                        is RemoteStreamResult.Cancelled -> return PreviewResult.Cancelled
                        is RemoteStreamResult.Failed -> return PreviewResult.Failed(stream.message, "")
                        is RemoteStreamResult.Ok -> {
                            streamCleanup = stream.inputs.cleanup
                            inputFile = stream.inputs.videoUrl
                            audioInput = stream.inputs.audioUrl
                            probe = stream.inputs.probe ?: probeRunner.probe(inputFile).summary
                            remoteWeight = 0f
                        }
                    }
                } else {
                    val dir = File(cacheDir, "relay-dl/preview_$jobId")
                    dir.deleteRecursively()
                    dir.mkdirs()
                    remoteDir = dir
                    val prep =
                        preparer.prepare(baseJob, dir, cancel) { done, total ->
                            if (total != null && total > 0) {
                                onProgress((done.toDouble() / total * 0.30).toFloat().coerceIn(0f, 0.30f))
                            }
                        }
                    when (prep) {
                        is RemotePrepareResult.Cancelled -> return PreviewResult.Cancelled
                        is RemotePrepareResult.Failed -> return PreviewResult.Failed(prep.message, "")
                        is RemotePrepareResult.Ok -> {
                            inputFile = prep.inputs.videoFile.absolutePath
                            audioInput = prep.inputs.audioFile?.absolutePath
                            probe = prep.inputs.probe ?: probeRunner.probe(inputFile).summary
                            remoteWeight = 0.30f
                        }
                    }
                }
            } else {
                inputFile = baseJob.stagedPath ?: return PreviewResult.Failed("Input file missing", "")
                if (!File(inputFile).exists()) return PreviewResult.Failed("Input file missing", "")
                audioInput = null
                probe = baseJob.probeJson?.let { ProbeParser.parse(it) } ?: probeRunner.probe(inputFile).summary
                remoteWeight = 0f
            }
            if (probe == null || !probe.hasVideo) return PreviewResult.Failed("No video stream", "")
            val dur = durationSecs.coerceIn(1.0, 600.0)
            val seek = seekSecs.coerceAtLeast(0.0)
            val effectiveInput = resolveEffectiveInput(baseJob, probe)
            val effectivePreset = preset.withSourceDimensions(probe)
            val out3d = resolveOutput3d(effectivePreset.meta.requiresSbs, effectiveInput, baseJob.output3dEnum)
            val assWork = File(cacheDir, "ass/preview_${jobId}_${System.nanoTime()}")
            assWork.mkdirs()
            workDir = assWork
            val jobForSub = baseJob.copy(seekSecs = seek, durationSecs = dur)
            val subs =
                subtitlePipeline.prepare(
                    jobForSub,
                    effectivePreset,
                    inputFile,
                    out3d,
                    assWork,
                    settings.state.value.customSubtitleStyles,
                    logTail,
                )
            val testDir = File(cacheDir, "test")
            testDir.mkdirs()
            val outFile = File(testDir, "preview_$jobId.${effectivePreset.container.extension}")
            if (outFile.exists()) outFile.delete()
            val spec =
                ConvertSpec(
                    input = inputFile,
                    audioInput = audioInput,
                    output = outFile.absolutePath,
                    preset = effectivePreset,
                    audioTrack = baseJob.audioTrackIndex,
                    input3d = effectiveInput,
                    output3d = out3d,
                    seekSecs = seek,
                    durationSecs = dur,
                    subtitles = subs.options,
                    burnAssFile = subs.burnAssFile,
                    muxAssFile = subs.muxAssFile,
                    finalStyle = subs.style,
                    overwriteOk = true,
                    inputWidth = probe.width,
                    inputHeight = probe.height,
                    inputRotation = probe.rotation,
                    inputInterlaced = probe.interlaced,
                )
            val args = CommandBuilder.buildArgs(spec)
            log.info("test", "preview job=$jobId args=${args.joinToString(" ")}")
            var acc =
                com.terry2010.retrovid.engine.command
                    .ProgressEvent()
            var lastPush = 0L
            val result =
                supervisor.run(
                    SpawnSpec(ffmpegPath, args, workDir.absolutePath, env),
                    timeoutMs = 0,
                    cancel = cancel,
                    progress = true,
                ) { line ->
                    val ev = ProgressParser.parseLine(line) ?: return@run
                    acc = ProgressParser.merge(acc, ev)
                    val t = acc.outTimeSecs ?: return@run
                    val p = (remoteWeight + (t / dur).coerceIn(0.0, 1.0).toFloat() * (1f - remoteWeight)).coerceIn(0f, 1f)
                    val now = clock.nowMs()
                    if (now - lastPush >= 100 || ev.end) {
                        lastPush = now
                        onProgress(p)
                    }
                }
            if (result.cancelled || cancel.get()) return PreviewResult.Cancelled
            if (result.exitCode != 0 || !outFile.exists() || outFile.length() == 0L) {
                return PreviewResult.Failed(
                    "Test conversion failed (exit ${result.exitCode})",
                    (logTail + result.stderrTail.lines()).joinToString("\n").takeLast(4000),
                )
            }
            onProgress(1f)
            return PreviewResult.Ok(outFile, outFile.name)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return PreviewResult.Failed(e.message ?: "Test conversion failed", "")
        } finally {
            previewRunning.set(false)
            if (previewCancel === cancel) previewCancel = null
            try {
                streamCleanup?.invoke()
                workDir?.deleteRecursively()
                remoteDir?.deleteRecursively()
            } catch (_: Exception) {
            }
        }
    }

    /** Save a test preview product to MediaStore via publisher (A-13/D-07). */
    suspend fun savePreviewToLibrary(
        jobId: Long,
        file: File,
        presetId: String,
    ): PublishedFile? {
        val preset = presets.get(presetId) ?: return null
        if (!file.exists()) return null
        val source = store.get(jobId)
        val stem = source?.let { OutputNaming.stemOf(it.displayName) } ?: "preview_$jobId"
        val name = OutputNaming.outputFileName("${stem}_test", preset)
        val subdir = "Test"
        return try {
            val published =
                publisher.publish(
                    file,
                    subdir,
                    name,
                    OutputNaming.mimeTypeForExtension(preset.container.extension),
                    overwrite = false,
                )
            published
        } catch (e: Exception) {
            null
        }
    }
}
