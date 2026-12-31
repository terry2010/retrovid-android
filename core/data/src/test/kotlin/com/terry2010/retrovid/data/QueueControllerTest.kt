package com.terry2010.retrovid.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.terry2010.retrovid.data.db.AppDatabase
import com.terry2010.retrovid.data.db.RoomJobStore
import com.terry2010.retrovid.data.detect.LocalStereoDetector
import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.data.presets.PresetRegistry
import com.terry2010.retrovid.data.probe.ProbeRunner
import com.terry2010.retrovid.data.queue.PreviewResult
import com.terry2010.retrovid.data.queue.QueueController
import com.terry2010.retrovid.data.queue.RemoteJobPreparer
import com.terry2010.retrovid.data.queue.RemotePrepareResult
import com.terry2010.retrovid.data.queue.RemoteStreamInputs
import com.terry2010.retrovid.data.queue.RemoteStreamResult
import com.terry2010.retrovid.data.settings.SettingsRepository
import com.terry2010.retrovid.data.storage.DirectoryPublisher
import com.terry2010.retrovid.data.subtitle.SubtitlePipeline
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.model.CaptureBytesResult
import com.terry2010.retrovid.model.CaptureResult
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.ProcessSignal
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RunResult
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.model.SpawnSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class QueueControllerTest {
    private val probeJson =
        """
        {"format":{"duration":"100.0","size":"2048","format_name":"mov,mp4,m4a"},
         "streams":[
           {"index":0,"codec_type":"video","codec_name":"h264","profile":"High","width":640,"height":360,
            "pix_fmt":"yuv420p","avg_frame_rate":"30/1","r_frame_rate":"30/1","field_order":"progressive"},
           {"index":1,"codec_type":"audio","codec_name":"aac","channels":2,"tags":{"language":"eng"}}
         ]}
        """.trimIndent()

    private inner class FakeSup : ProcessSupervisor {
        var probeOk = true
        var runHandler: suspend (SpawnSpec, AtomicBoolean?, (String) -> Unit) -> RunResult =
            { spec, _, onLine ->
                val out = File(spec.args.last())
                out.parentFile?.mkdirs()
                out.writeBytes(ByteArray(256) { 3 })
                onLine("out_time_us=30000000")
                onLine("out_time_us=90000000")
                onLine("progress=end")
                RunResult(0)
            }
        val runArgs = ArrayList<List<String>>()
        val runSpecs = ArrayList<SpawnSpec>()

        override fun spawn(spec: SpawnSpec): com.terry2010.retrovid.model.ManagedProcess = throw UnsupportedOperationException()

        override suspend fun capture(
            spec: SpawnSpec,
            timeoutMs: Long,
            maxBytes: Int,
        ): CaptureResult {
            if (spec.args.contains("-print_format")) {
                return if (probeOk) CaptureResult(0, probeJson, "") else CaptureResult(1, "", "probe failed")
            }
            return CaptureResult(0, "", "")
        }

        override suspend fun captureBytes(
            spec: SpawnSpec,
            timeoutMs: Long,
            maxBytes: Int,
        ): CaptureBytesResult = CaptureBytesResult(0, ByteArray(0), "")

        override suspend fun run(
            spec: SpawnSpec,
            timeoutMs: Long,
            cancel: AtomicBoolean?,
            progress: Boolean,
            onLine: (String) -> Unit,
        ): RunResult {
            runSpecs.add(spec)
            runArgs.add(spec.args)
            return runHandler(spec, cancel, onLine)
        }

        override fun signal(
            pid: Long,
            signal: ProcessSignal,
        ) {}
    }

    private lateinit var root: File
    private lateinit var cacheDir: File
    private lateinit var filesDir: File
    private lateinit var settings: SettingsRepository
    private lateinit var presets: PresetRegistry
    private lateinit var store: RoomJobStore
    private lateinit var db: AppDatabase
    private lateinit var publisher: DirectoryPublisher
    private lateinit var sup: FakeSup
    private lateinit var scope: CoroutineScope
    private lateinit var settingsScope: CoroutineScope
    private lateinit var controller: QueueController
    private lateinit var log: AppLog

    @Before
    fun setUp() =
        runBlocking {
            root = Files.createTempDirectory("queue-test").toFile()
            cacheDir = File(root, "cache").apply { mkdirs() }
            filesDir = File(root, "files").apply { mkdirs() }
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            db = AppDatabase.inMemory(ctx)
            store = RoomJobStore(db.jobDao())
            settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            settings = SettingsRepository.forFile(File(root, "settings.preferences_pb"), settingsScope)
            settings.load()
            settings.update { it.copy(defaultPreset = "3ds-2d") }
            presets = PresetRegistry(File(root, "presets"))
            presets.loadBuiltIns(
                File("../../app/src/main/assets/presets")
                    .listFiles { f -> f.name.endsWith(".toml") }!!
                    .sortedBy { it.name }
                    .map { it.name to it.readText() },
            )
            publisher = DirectoryPublisher(File(root, "library"))
            sup = FakeSup()
            log = AppLog(File(root, "log.txt"))
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            controller = buildController()
        }

    private fun buildController(
        s: RoomJobStore = store,
        remotePreparer: RemoteJobPreparer? = null,
    ): QueueController {
        val probeRunner = ProbeRunner(sup, "/ffprobe", emptyMap())
        val subPipeline = SubtitlePipeline(sup, "/ffmpeg", emptyMap())
        return QueueController(
            store = s,
            settings = settings,
            presets = presets,
            supervisor = sup,
            probeRunner = probeRunner,
            subtitlePipeline = subPipeline,
            publisher = publisher,
            detector = LocalStereoDetector(sup, "/ffmpeg", emptyMap()),
            remotePreparer = remotePreparer,
            ffmpegPath = "/ffmpeg",
            env = emptyMap(),
            cacheDir = cacheDir,
            filesDir = filesDir,
            log = log,
            scope = scope,
            autoProbe = false,
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        settingsScope.cancel()
        db.close()
        root.deleteRecursively()
    }

    private suspend fun stageInput(name: String = "movie.mp4"): Pair<File, String> {
        val dir = File(filesDir, "inbox/${System.nanoTime()}")
        dir.mkdirs()
        val f = File(dir, name)
        f.writeBytes(ByteArray(2048) { 9 })
        return dir to f.absolutePath
    }

    private suspend fun enqueueProbed(name: String = "movie.mp4"): Long {
        val (_, path) = stageInput(name)
        val id = controller.enqueueLocal(name, path, "content://x/$name", 2048)
        controller.probeJob(id)
        return id
    }

    private fun job(id: Long): Job = controller.jobs.value.first { it.id == id }

    private fun dirsEmpty(dir: File): Boolean = !dir.exists() || (dir.listFiles()?.isEmpty() == true)

    @Test
    fun conversionSuccessPublishesDedupesAndCleansInbox() =
        runBlocking {
            val id = enqueueProbed("movie.mp4")
            assertNotNull(job(id).probeJson)
            assertNull(job(id).errorCode)
            controller.startJob(id)
            assertTrue(controller.awaitIdle(5000))
            val done = job(id)
            assertEquals(JobStatus.DONE, done.status)
            assertEquals(1f, done.progress, 0.001f)
            assertEquals("movie.mp4", done.outputDisplayName)
            assertEquals("Movies/RetroVid/3DS/movie.mp4", done.outputRelPath)
            assertTrue(done.outputUri!!.startsWith("file://"))
            assertTrue(File(root, "library/3DS/movie.mp4").exists())
            assertTrue(dirsEmpty(File(cacheDir, "staging")))
            assertFalse(File(filesDir, "inbox").walkTopDown().any { it.isFile })
            // args assertions
            val args = sup.runArgs.last()
            assertTrue(args.contains("-progress"))
            assertEquals("pipe:1", args[args.indexOf("-progress") + 1])
            assertTrue(args.contains("0:V:0"))
            assertTrue(args.last().endsWith(".part"))
            assertTrue(args.contains("-f"))
            assertEquals("mp4", args[args.indexOf("-f") + 1])
            val runSpec = sup.runSpecs.last()
            assertEquals("/ffmpeg", runSpec.executable)
            assertTrue(runSpec.args.contains("-y"))

            // Second job same name dedupes to _1 and preserves first
            val id2 = enqueueProbed("movie.mp4")
            controller.startJob(id2)
            assertTrue(controller.awaitIdle(5000))
            assertEquals("movie_1.mp4", job(id2).outputDisplayName)
            assertTrue(File(root, "library/3DS/movie.mp4").exists())
            assertTrue(File(root, "library/3DS/movie_1.mp4").exists())
        }

    @Test
    fun probeFailureAndConversionFailureCleaning() =
        runBlocking {
            sup.probeOk = false
            val (inboxDir, path) = stageInput("bad.mp4")
            val id = controller.enqueueLocal("bad.mp4", path)
            controller.probeJob(id)
            assertEquals("probe_failed", job(id).errorCode)
            assertNull(job(id).probeJson)
            // Conversion still probes and fails cleanly
            controller.startJob(id)
            assertTrue(controller.awaitIdle(5000))
            val failed = job(id)
            assertEquals(JobStatus.FAILED, failed.status)
            assertEquals("invalid_source", failed.errorCode)
            // Inbox kept on failure so it can be retried
            assertTrue(File(path).exists())
            controller.removeJob(id)
            assertFalse(inboxDir.exists())
            assertNull(store.get(id))

            // ffmpeg failure path: partial file deleted, stderr in log tail
            sup.probeOk = true
            sup.runHandler = { spec, _, onLine ->
                val out = File(spec.args.last())
                out.parentFile?.mkdirs()
                out.writeBytes(ByteArray(10))
                onLine("out_time_us=10000000")
                RunResult(1, stderrTail = "boom error line")
            }
            val id2 = enqueueProbed("fail.mp4")
            controller.startJob(id2)
            assertTrue(controller.awaitIdle(5000))
            val f2 = job(id2)
            assertEquals(JobStatus.FAILED, f2.status)
            assertEquals("ffmpeg_failed", f2.errorCode)
            assertTrue(f2.errorMessage!!.contains("exit 1"))
            assertTrue(f2.logTail!!.contains("boom error line"))
            assertTrue(dirsEmpty(File(cacheDir, "staging")))
            assertFalse(File(root, "library/3DS/fail.mp4").exists())
        }

    @Test
    fun cancelMidRunReturnsCancelledThenRetrySucceeds() =
        runBlocking {
            sup.runHandler = { _, cancel, _ ->
                while (cancel?.get() != true) delay(10)
                RunResult(-1, cancelled = true)
            }
            val id = enqueueProbed("cancel.mp4")
            controller.startJob(id)
            assertTrue(waitUntil { job(id).status == JobStatus.RUNNING })
            controller.cancelRunning()
            assertTrue(controller.awaitIdle(5000))
            val c = job(id)
            assertEquals(JobStatus.CANCELLED, c.status)
            assertNull(c.errorCode)
            assertTrue(dirsEmpty(File(cacheDir, "staging")))

            sup.runHandler = { spec, _, onLine ->
                val out = File(spec.args.last())
                out.parentFile?.mkdirs()
                out.writeBytes(ByteArray(64))
                onLine("progress=end")
                RunResult(0)
            }
            controller.startJob(id)
            assertTrue(controller.awaitIdle(5000))
            assertEquals(JobStatus.DONE, job(id).status)
            assertEquals("cancel.mp4", job(id).outputDisplayName)
        }

    @Test
    fun fgsTimeoutMovesRunningJobBackToQueuedInterrupted() =
        runBlocking {
            sup.runHandler = { _, cancel, _ ->
                while (cancel?.get() != true) delay(10)
                RunResult(-1, cancelled = true)
            }
            val id = enqueueProbed("timeout.mp4")
            controller.startJob(id)
            assertTrue(waitUntil { job(id).status == JobStatus.RUNNING })
            controller.handleServiceTimeout()
            assertTrue(controller.awaitIdle(5000))
            val j = job(id)
            assertEquals(JobStatus.QUEUED, j.status)
            assertTrue(j.interrupted)
            assertEquals(0f, j.progress, 0.001f)
            assertNull(j.finishedAt)
            assertNull(j.errorCode)
            // No automatic restart
            delay(100)
            assertEquals(JobStatus.QUEUED, job(id).status)
            assertFalse(controller.isWorking())
            // User can start again from zero
            sup.runHandler = { spec, _, onLine ->
                val out = File(spec.args.last())
                out.writeBytes(ByteArray(32))
                onLine("progress=end")
                RunResult(0)
            }
            controller.startJob(id)
            assertTrue(controller.awaitIdle(5000))
            assertEquals(JobStatus.DONE, job(id).status)
            assertFalse(job(id).interrupted)
        }

    @Test
    fun demoTest10sIsIsolatedOverwrittenAndInboxShared() =
        runBlocking {
            val (inboxDir, path) = stageInput("demo_src.mp4")
            val srcId = controller.enqueueLocal("demo_src.mp4", path)
            controller.probeJob(srcId)
            val demoId = controller.enqueueDemo(srcId, 10.0)!!
            assertTrue(controller.awaitIdle(5000))
            val demo = job(demoId)
            assertTrue(demo.demo)
            assertEquals(JobStatus.DONE, demo.status)
            assertEquals(61.0, demo.seekSecs!!, 0.001) // 61% of 100s
            assertEquals(10.0, demo.durationSecs!!, 0.001)
            assertEquals("demo", demo.outputRelPath)
            assertTrue(demo.outputDisplayName!!.endsWith(".mp4"))
            val out = File(File(cacheDir, "demo"), demo.outputDisplayName!!)
            assertTrue(out.exists())
            assertTrue(dirsEmpty(File(root, "library"))) // never published to MediaStore dir
            val args = sup.runArgs.last()
            assertEquals("61.000", args[args.indexOf("-ss") + 1])
            assertEquals("10.000", args[args.indexOf("-t") + 1])
            // removing source keeps shared inbox because demo references it
            controller.removeJob(srcId)
            assertTrue(File(path).exists())
            controller.removeJob(demoId)
            assertFalse(inboxDir.exists())
            assertFalse(out.exists())
        }

    @Test
    fun testConversionPreviewAndSaveShare() =
        runBlocking {
            sup.runHandler = { spec, _, onLine ->
                val out = File(spec.args.last())
                out.parentFile?.mkdirs()
                out.writeBytes(ByteArray(128) { 5 })
                onLine("out_time_us=1000000")
                RunResult(0)
            }
            val id = enqueueProbed("preview.mp4")
            val progresses = ArrayList<Float>()
            val res = controller.runTestConversion(id, 5.0, 3.0) { p -> progresses.add(p) }
            assertTrue("preview should succeed: $res", res is PreviewResult.Ok)
            res as PreviewResult.Ok
            assertTrue(res.file.exists())
            assertTrue(res.file.name.startsWith("preview_$id"))
            assertTrue(File(cacheDir, "test").listFiles()!!.any { it.name == res.file.name })
            assertTrue(dirsEmpty(File(root, "library")))
            val args = sup.runArgs.last()
            assertEquals("5.000", args[args.indexOf("-ss") + 1])
            assertEquals("3.000", args[args.indexOf("-t") + 1])
            assertTrue(progresses.isNotEmpty())
            assertEquals(1f, progresses.last(), 0.001f)
            // Save to MediaStore Test dir
            val uri = controller.savePreviewToLibrary(id, res.file, job(id).presetId)
            assertNotNull(uri)
            assertTrue(File(root, "library/Test").listFiles()!!.any { it.name.endsWith(".mp4") })

            // Cancel path
            sup.runHandler = { _, cancel, _ ->
                while (cancel?.get() != true) delay(10)
                RunResult(-1, cancelled = true)
            }
            val jobScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val deferred = jobScope.launch { }
            deferred.cancel()
            val resultHolder = arrayOfNulls<PreviewResult>(1)
            val t =
                Thread {
                    resultHolder[0] = runBlocking { controller.runTestConversion(id, 0.0, 5.0) }
                }
            t.start()
            delay(100)
            controller.cancelPreview()
            t.join(3000)
            assertTrue(resultHolder[0] is PreviewResult.Cancelled)
            jobScope.cancel()
        }

    @Test
    fun restartRecoversRunningJobsAsQueuedInterrupted() =
        runBlocking {
            val id = enqueueProbed("restart.mp4")
            store.update(job(id).copy(status = JobStatus.RUNNING, progress = 0.4f))
            val c2 = buildController()
            c2.initialize()
            val recovered = c2.jobs.value.first { it.id == id }
            assertEquals(JobStatus.QUEUED, recovered.status)
            assertTrue(recovered.interrupted)
            assertEquals(0f, recovered.progress, 0.001f)
            // orphan inbox not referenced by any job is cleaned on startup
            val orphan = File(filesDir, "inbox/orphan-dir").apply { mkdirs() }
            File(orphan, "x.mp4").writeBytes(ByteArray(4))
            val c3 = buildController()
            c3.initialize()
            assertFalse(orphan.exists())
            assertTrue(File(job(id).stagedPath!!).exists())
        }

    @Test
    fun transientCancelledAndFailedResetOnStartupAndClear() =
        runBlocking {
            val cancelledId =
                store.insert(
                    Job(
                        displayName = "cancelled",
                        status = JobStatus.CANCELLED,
                        errorMessage = "x",
                        finishedAt = 111,
                        orderKey = 10,
                    ),
                )
            val failedId =
                store.insert(
                    Job(
                        displayName = "failed",
                        status = JobStatus.FAILED,
                        errorCode = "conversion_error",
                        errorMessage = "boom",
                        finishedAt = 222,
                        orderKey = 11,
                    ),
                )
            val doneId = store.insert(Job(displayName = "done", status = JobStatus.DONE, orderKey = 12))
            val c2 = buildController()
            c2.initialize()
            for (id in listOf(cancelledId, failedId)) {
                val j = c2.jobs.value.first { it.id == id }
                assertEquals(JobStatus.QUEUED, j.status)
                assertEquals(0f, j.progress, 0.001f)
                assertNull(j.errorCode)
                assertNull(j.errorMessage)
                assertNull(j.finishedAt)
                assertFalse(j.interrupted)
            }
            assertEquals(JobStatus.DONE, c2.jobs.value.first { it.id == doneId }.status)

            store.update(store.get(cancelledId)!!.copy(status = JobStatus.CANCELLED, errorMessage = "again"))
            store.update(store.get(failedId)!!.copy(status = JobStatus.FAILED, errorMessage = "boom2"))
            c2.clearTransientStatuses()
            assertEquals(JobStatus.QUEUED, c2.jobs.value.first { it.id == cancelledId }.status)
            assertEquals(JobStatus.QUEUED, c2.jobs.value.first { it.id == failedId }.status)
            assertEquals(JobStatus.DONE, c2.jobs.value.first { it.id == doneId }.status)
            assertNull(c2.jobs.value.first { it.id == failedId }.errorMessage)
        }

    @Test
    fun timeoutWhileIdleDoesNotMisclassifyNextManualCancel() =
        runBlocking {
            val id = enqueueProbed("timeout-idle.mp4")
            // Service timeout arrives while no job is running (must not leave a sticky flag).
            controller.handleServiceTimeout()
            sup.runHandler = { _, cancel, _ ->
                while (cancel?.get() != true) delay(10)
                RunResult(-1, cancelled = true)
            }
            controller.startJob(id)
            assertTrue(waitUntil { job(id).status == JobStatus.RUNNING })
            controller.cancelRunning()
            assertTrue(controller.awaitIdle(5000))
            val j = job(id)
            assertEquals(JobStatus.CANCELLED, j.status)
            assertFalse(j.interrupted)
        }

    @Test
    fun probeJobFallsBackToFlat2dWhenPixelDetectionInconclusive() =
        runBlocking {
            val id = enqueueProbed("inconclusive.mp4")
            val j = job(id)
            assertEquals("flat2d", j.detected3d)
            assertEquals("auto", j.detectSource)
        }

    @Test
    fun flat2dInputOnSbsPresetStays2dWithoutStereoMetadata() =
        runBlocking {
            settings.update { it.copy(defaultPreset = "3ds-sbs") }
            val id = enqueueProbed("flat2d.mp4")
            controller.startJob(id)
            assertTrue(controller.awaitIdle(5000))
            val done = job(id)
            assertEquals(JobStatus.DONE, done.status)
            val args = sup.runArgs.last()
            val fc = args[args.indexOf("-filter_complex") + 1]
            assertTrue("flat input must use plain resize chain: $fc", fc.startsWith("[0:V]"))
            assertFalse("flat input must not split into stereo eyes: $fc", fc.contains("split=2"))
            assertFalse("flat input must not stack eyes: $fc", fc.contains("hstack"))
            assertTrue("flat input still fits the preset frame: $fc", fc.contains("pad=800:240"))
            assertFalse("flat input must not carry stereo_mode metadata: $args", args.contains("-metadata:s:v:0"))
            assertFalse("flat input must not carry stereo_mode tag: $args", args.toString().contains("stereo_mode="))
        }

    @Test
    fun stereoInputOnSbsPresetStillWritesStereoMetadata() =
        runBlocking {
            settings.update { it.copy(defaultPreset = "3ds-sbs") }
            val id = enqueueProbed("stereo.mkv")
            controller.updateJob(id) { it.copy(input3d = "sbs", output3d = "auto") }
            controller.startJob(id)
            assertTrue(controller.awaitIdle(5000))
            val done = job(id)
            assertEquals(JobStatus.DONE, done.status)
            val args = sup.runArgs.last()
            val fc = args[args.indexOf("-filter_complex") + 1]
            assertTrue("stereo SBS input must split eyes: $fc", fc.contains("split=2"))
            assertTrue("stereo SBS output must stack eyes: $fc", fc.contains("hstack"))
            val metaIdx = args.indexOf("-metadata:s:v:0")
            assertTrue("stereo SBS output must carry stereo metadata: $args", metaIdx >= 0)
            assertEquals("stereo_mode=left_right", args[metaIdx + 1])
        }

    private suspend fun waitUntil(
        timeoutMs: Long = 3000,
        cond: () -> Boolean,
    ): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            if (cond()) return true
            delay(10)
        }
        return cond()
    }

    @Test
    fun startupCleanupFinishedFilteringAndEdgeBranches() =
        runBlocking {
            val stagingDir = File(cacheDir, "staging").apply { mkdirs() }
            val oldStaging = File(stagingDir, "old.part").apply { writeText("x") }
            val dirsToClean = listOf("test/one", "ass/one", "relay-sessions/one", "relay-dl/one")
            dirsToClean.forEach { rel ->
                File(cacheDir, rel).apply { mkdirs(); File(this, "x").writeText("x") }
            }
            val demoDir = File(cacheDir, "demo").apply { mkdirs() }
            val demoOld = File(demoDir, "old.mp4").apply { writeText("x") }
            val demoKeep = File(demoDir, "keep.mp4").apply { writeText("keep") }
            val unrefInbox = File(filesDir, "inbox/unref").apply { mkdirs() }
            File(unrefInbox, "a.mp4").writeText("a")
            val refDir = File(filesDir, "inbox/ref").apply { mkdirs() }
            val refFile = File(refDir, "keep.mp4").apply { writeText("keep") }
            val demoJobId =
                store.insert(
                    Job(
                        kind = JobKind.LOCAL,
                        displayName = "demo",
                        stagedPath = refFile.absolutePath,
                        demo = true,
                        outputUri = "file://${demoKeep.absolutePath}",
                        status = JobStatus.DONE,
                    ),
                )
            controller.initialize()
            assertFalse(oldStaging.exists())
            assertTrue(dirsToClean.none { File(cacheDir, it).exists() })
            assertFalse(demoOld.exists())
            assertTrue(demoKeep.exists())
            assertFalse(unrefInbox.exists())
            assertTrue(refFile.exists())
            assertEquals(demoJobId, job(demoJobId).id)

            // Missing/remote probe paths, reDetect, no-op update and no-op preview branches.
            controller.updateJob(9999L) { it.copy(displayName = "nope") }
            val missingLocal = controller.enqueueLocal("missing.mp4", File(root, "missing.mp4").absolutePath)
            controller.probeJob(missingLocal)
            val remote =
                controller.enqueueRemote(
                    RemoteEntry(Site.BILIBILI, "BVcleanup0001", "https://www.bilibili.com/video/BVcleanup0001", "R", 10, "U"),
                )
            assertEquals(remote, controller.enqueueRemote(RemoteEntry(Site.BILIBILI, "BVcleanup0001", "https://x", "dup", 1, "U")))
            controller.probeJob(remote)
            controller.reDetect(missingLocal)
            controller.reload()
            controller.cancelPreview()
            val badPreview = controller.runTestConversion(9999L, 0.0, 10.0)
            assertTrue(badPreview is PreviewResult.Failed)
            assertNull(controller.savePreviewToLibrary(9999L, File(root, "nope"), "missing-preset"))
            assertNull(controller.savePreviewToLibrary(missingLocal, File(root, "nope"), "3ds-sbs"))

            // clearFinished removes finished rows and their demo / inbox artifacts, retains active rows.
            val doneDemoFile = File(demoDir, "done-demo.mp4").apply { writeText("d") }
            store.insert(
                Job(
                    displayName = "done-demo",
                    status = JobStatus.DONE,
                    demo = true,
                    outputUri = "file://${doneDemoFile.absolutePath}",
                ),
            )
            val doneDir = File(filesDir, "inbox/done-unique").apply { mkdirs() }
            val doneFile = File(doneDir, "done.mp4").apply { writeText("d") }
            store.insert(Job(displayName = "done-local", status = JobStatus.FAILED, stagedPath = doneFile.absolutePath, orderKey = 900))
            val queuedDir = File(filesDir, "inbox/queued-shared").apply { mkdirs() }
            val queuedFile = File(queuedDir, "q.mp4").apply { writeText("q") }
            store.insert(Job(displayName = "queued", status = JobStatus.QUEUED, stagedPath = queuedFile.absolutePath, orderKey = 901))
            store.insert(Job(displayName = "failed-shared", status = JobStatus.CANCELLED, stagedPath = queuedFile.absolutePath, orderKey = 902))
            controller.clearFinished()
            assertFalse(doneDemoFile.exists())
            assertFalse(doneFile.exists())
            assertTrue(queuedFile.exists())
            assertTrue(queuedDir.exists())
            assertTrue(controller.jobs.value.any { it.displayName == "queued" })
            assertTrue(controller.jobs.value.none { it.displayName == "done-local" || it.displayName == "failed-shared" })

            // enqueueLocal subtitle path encodes an External source.
            val sub = File(root, "sub.srt").apply { writeText("1\n00:00:00,000 --> 00:00:01,000\nx\n") }
            val (_, subInput) = stageInput("sub.mp4")
            val subJob = controller.enqueueLocal("sub.mp4", subInput, subtitleExternalPath = sub.absolutePath)
            assertTrue(job(subJob).subtitleSource.startsWith("external:"))
            assertTrue(controller.defaultPresetId() == "3ds-2d")
        }

    @Test
    fun onlineTestConversionStreamsLoopbackWithoutFullDownload() =
        runBlocking {
            var cleanupCount = 0
            var downloadCount = 0
            val probe = ProbeParser.parse(probeJson)!!
            val preparer =
                object : RemoteJobPreparer {
                    override suspend fun prepare(
                        job: Job,
                        destDir: File,
                        cancel: AtomicBoolean,
                        onProgress: (Long, Long?) -> Unit,
                    ): RemotePrepareResult {
                        downloadCount++
                        return RemotePrepareResult.Failed("unexpected_download", "should stream")
                    }

                    override suspend fun prepareStream(
                        job: Job,
                        cancel: AtomicBoolean,
                    ): RemoteStreamResult =
                        RemoteStreamResult.Ok(
                            RemoteStreamInputs(
                                videoUrl = "http://127.0.0.1:19999/relay/up/v1",
                                audioUrl = "http://127.0.0.1:19999/relay/up/a1",
                                probe = probe,
                                cleanup = { cleanupCount++ },
                            ),
                        )
                }
            val c = buildController(remotePreparer = preparer)
            sup.runHandler = { spec, _, onLine ->
                val out = File(spec.args.last())
                out.parentFile?.mkdirs()
                out.writeBytes(ByteArray(64) { 7 })
                onLine("out_time_us=5000000")
                onLine("out_time_us=10000000")
                onLine("progress=end")
                RunResult(0)
            }
            val id =
                c.enqueueRemote(
                    RemoteEntry(Site.BILIBILI, "BVstream", "https://www.bilibili.com/video/BVstream", "Online", 100, "UP"),
                )
            val progresses = ArrayList<Float>()
            val res = c.runTestConversion(id, 30.0, 10.0) { p -> progresses.add(p) }
            assertTrue("streaming preview should succeed: $res", res is PreviewResult.Ok)
            assertEquals(0, downloadCount)
            val args = sup.runArgs.last()
            assertEquals("http://127.0.0.1:19999/relay/up/v1", args[args.indexOf("-i") + 1])
            assertEquals("http://127.0.0.1:19999/relay/up/a1", args[args.lastIndexOf("-i") + 1])
            assertEquals("30.000", args[args.indexOf("-ss") + 1])
            assertEquals("10.000", args[args.indexOf("-t") + 1])
            assertEquals(1, cleanupCount)
            assertEquals(1f, progresses.last(), 0.001f)
            assertTrue(progresses.size >= 2)
            assertTrue(dirsEmpty(File(cacheDir, "relay-dl")))
        }

    @Test
    fun onlineDemoTest10sStreamsLoopbackWithoutFullDownload() =
        runBlocking {
            var cleanupCount = 0
            var downloadCount = 0
            val probe = ProbeParser.parse(probeJson)!!
            val preparer =
                object : RemoteJobPreparer {
                    override suspend fun prepare(
                        job: Job,
                        destDir: File,
                        cancel: AtomicBoolean,
                        onProgress: (Long, Long?) -> Unit,
                    ): RemotePrepareResult {
                        downloadCount++
                        return RemotePrepareResult.Failed("unexpected_download", "should stream")
                    }

                    override suspend fun prepareStream(
                        job: Job,
                        cancel: AtomicBoolean,
                    ): RemoteStreamResult =
                        RemoteStreamResult.Ok(
                            RemoteStreamInputs(
                                videoUrl = "http://127.0.0.1:19999/relay/up/v2",
                                audioUrl = null,
                                probe = probe,
                                cleanup = { cleanupCount++ },
                            ),
                        )
                }
            val c = buildController(remotePreparer = preparer)
            sup.runHandler = { spec, _, onLine ->
                val out = File(spec.args.last())
                out.parentFile?.mkdirs()
                out.writeBytes(ByteArray(32) { 4 })
                onLine("progress=end")
                RunResult(0)
            }
            val srcId =
                c.enqueueRemote(
                    RemoteEntry(Site.BILIBILI, "BVdemo", "https://www.bilibili.com/video/BVdemo", "Online Demo", 100, "UP"),
                )
            val demoId = c.enqueueDemo(srcId, 10.0)!!
            assertTrue(c.awaitIdle(5000))
            val demo = c.jobs.value.first { it.id == demoId }
            assertEquals(JobStatus.DONE, demo.status)
            assertEquals(0, downloadCount)
            val args = sup.runArgs.last()
            assertEquals("http://127.0.0.1:19999/relay/up/v2", args[args.indexOf("-i") + 1])
            assertEquals("61.000", args[args.indexOf("-ss") + 1])
            assertEquals("10.000", args[args.indexOf("-t") + 1])
            assertEquals(1, cleanupCount)
            assertTrue(dirsEmpty(File(cacheDir, "relay-dl")))
        }
}
