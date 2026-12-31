package com.terry2010.retrovid.data

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.terry2010.retrovid.data.db.AppDatabase
import com.terry2010.retrovid.data.db.JobEntity
import com.terry2010.retrovid.data.db.RoomJobStore
import com.terry2010.retrovid.data.detect.LocalStereoDetector
import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.data.presets.PresetRegistry
import com.terry2010.retrovid.data.settings.SettingsRepository
import com.terry2010.retrovid.data.storage.DirectoryPublisher
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.model.CaptureBytesResult
import com.terry2010.retrovid.model.CaptureResult
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.ManagedProcess
import com.terry2010.retrovid.model.PresetLoadResult
import com.terry2010.retrovid.model.ProcessSignal
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RunResult
import com.terry2010.retrovid.model.Settings
import com.terry2010.retrovid.model.SpawnSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class DataSupportTest {
    private val tempDirs = ArrayList<File>()
    private val scopes = ArrayList<CoroutineScope>()

    @After
    fun tearDown() {
        scopes.forEach { it.cancel() }
        tempDirs.forEach { it.deleteRecursively() }
    }

    private fun tempDir(prefix: String): File = Files.createTempDirectory(prefix).toFile().also { tempDirs.add(it) }

    @Test
    fun jobEntityDefaultsInvalidEnumsAndStoreExtras() =
        runBlocking {
            val defaults = JobEntity().toModel()
            assertEquals(0L, defaults.id)
            assertEquals(JobKind.LOCAL, defaults.kind)
            assertEquals(JobStatus.QUEUED, defaults.status)
            assertEquals("3ds-sbs", defaults.presetId)
            assertEquals("auto", defaults.input3d)
            assertEquals("auto", defaults.output3d)
            assertFalse(defaults.demo)
            assertNull(defaults.seekSecs)

            val bogus = JobEntity(kind = "BOGUS", status = "NOPE", displayName = "Bad enums").toModel()
            assertEquals(JobKind.LOCAL, bogus.kind)
            assertEquals(JobStatus.QUEUED, bogus.status)
            assertEquals("Bad enums", bogus.displayName)

            val full =
                JobEntity.fromModel(
                    Job(
                        kind = JobKind.REMOTE,
                        displayName = "Remote",
                        status = JobStatus.FAILED,
                        outputUri = "file:///x",
                        outputDisplayName = "x.mp4",
                        outputRelPath = "Movies/x.mp4",
                        errorCode = "E",
                        errorMessage = "msg",
                        logTail = "tail",
                        probeJson = "{}",
                        remoteHeadersJson = "[]",
                        finishedAt = 123L,
                    ),
                )
            val model = full.toModel()
            assertEquals(JobKind.REMOTE, model.kind)
            assertEquals(JobStatus.FAILED, model.status)
            assertEquals("file:///x", model.outputUri)
            assertEquals("x.mp4", model.outputDisplayName)
            assertEquals("Movies/x.mp4", model.outputRelPath)
            assertEquals("E", model.errorCode)
            assertEquals("msg", model.errorMessage)
            assertEquals("tail", model.logTail)
            assertEquals("{}", model.probeJson)
            assertEquals("[]", model.remoteHeadersJson)
            assertEquals(123L, model.finishedAt)

            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val db = AppDatabase.inMemory(ctx)
            try {
                val store = RoomJobStore(db.jobDao())
                val id = store.insert(Job(displayName = "One", status = JobStatus.RUNNING, kind = JobKind.REMOTE))
                store.update(store.get(id)!!.copy(displayName = "Updated"))
                assertEquals("Updated", store.get(id)!!.displayName)
                store.updateStatus(id, JobStatus.DONE, 1f)
                assertEquals(JobStatus.DONE, store.get(id)!!.status)
                assertEquals(1f, store.get(id)!!.progress, 0.001f)
                assertEquals(listOf("Updated"), store.observe().first().map { it.displayName })
                assertEquals(1, store.listRemote().size)
                val doneId = store.insert(Job(displayName = "Done", status = JobStatus.DONE))
                store.deleteFinished()
                assertNull(store.get(doneId))
                store.updateStatus(999L, JobStatus.QUEUED, null)
                assertNull(store.get(999L))
                store.delete(id)
                assertTrue(store.list().isEmpty())
            } finally {
                db.close()
            }
        }

    @Test
    fun appLogRingFileRotationTailClearAndFailureSafety() {
        val root = tempDir("applog")
        val logFile = File(root, "nested/app.log")
        val log = AppLog(logFile, maxLines = 2, maxFileBytes = 60)
        log.info("T", "first")
        log.warn("T", "second")
        assertEquals(2, log.lines.value.size)
        assertEquals(log.lines.value, log.lines.value)
        log.error("T", "third-message-that-rotates")
        assertEquals(2, log.lines.value.size)
        assertTrue(log.lines.value.last().contains("[ERROR][T] third"))
        assertTrue(logFile.exists())
        assertTrue(File(root, "nested/app.log.1").exists())
        assertTrue(log.tail(1).contains("third"))
        assertTrue(log.tail(10).contains("second"))
        assertEquals(logFile, log.file())
        log.clear()
        assertTrue(log.lines.value.isEmpty())
        assertEquals("", log.tail(5))

        // Destination is a directory -> append throws; logging must never crash.
        val directoryAsLog = File(root, "as-dir").apply { mkdirs() }
        val failing = AppLog(directoryAsLog, maxLines = 1)
        failing.line("kept in ring despite io failure")
        assertEquals(1, failing.lines.value.size)
        assertTrue(failing.tail(1).contains("kept in ring"))
        val noFile = AppLog(null)
        noFile.line("memory only")
        assertEquals(1, noFile.lines.value.size)
    }

    @Test
    fun presetRegistryWarningsDuplicateImportDeleteAndRawFallback() =
        runBlocking {
            val root = tempDir("presets")
            val userDir = File(root, "user")
            val reg = PresetRegistry(userDir)
            val builtIn =
                """
                [meta]
                id = "user"
                name = "Builtin User"
                """.trimIndent()
            reg.loadBuiltIns(listOf("good" to builtIn, "bad" to "not valid toml"))
            assertEquals(1, reg.warnings.size)
            assertTrue(reg.warnings.single().startsWith("bad:"))
            assertNotNull(reg.get("user"))

            val duplicate = reg.importToml(builtIn, replaceExisting = false)
            assertTrue(duplicate is PresetLoadResult.Err)
            assertTrue((duplicate as PresetLoadResult.Err).reason.contains("already exists"))

            assertTrue(reg.importToml("id = [") is PresetLoadResult.Err)

            val userToml =
                """
                [meta]
                id = "user"
                name = "User Override"
                """.trimIndent()
            val imported = reg.importToml("\uFEFF$userToml")
            assertTrue(imported is PresetLoadResult.Ok)
            assertEquals("User Override", reg.get("user")!!.meta.name)
            assertTrue(reg.isUserPreset("user"))
            // Duplicate against existing user preset also rejected when replacement disabled.
            assertTrue(reg.importToml(userToml, replaceExisting = false) is PresetLoadResult.Err)
            assertEquals(userToml, reg.rawText("user")!!.trim())

            userDir.mkdirs()
            File(userDir, "broken.toml").writeText("not valid toml")
            val sortedToml =
                """
                [meta]
                id = "sorted"
                name = "Sorted"
                """.trimIndent()
            File(userDir, "sorted.toml").writeText("\uFEFF$sortedToml")
            reg.loadUser()
            assertNotNull(reg.get("sorted"))
            assertTrue(reg.warnings.any { it.startsWith("broken.toml:") })

            // Delete user preset removes file and returns false on second call.
            assertTrue(reg.deleteUser("user"))
            assertFalse(reg.deleteUser("user"))
            assertFalse(reg.isUserPreset("user"))
            assertEquals("Builtin User", reg.get("user")!!.meta.name)
            assertTrue(reg.rawText("user")!!.contains("Builtin User"))

            // User preset whose backing file disappeared falls back to built-in raw text.
            assertTrue(reg.importToml(userToml) is PresetLoadResult.Ok)
            File(userDir, "user.toml").delete()
            assertTrue(reg.rawText("user")!!.contains("Builtin User"))
            assertNull(reg.rawText("missing"))
        }

    private class FakeBytesSup : ProcessSupervisor {
        var handler: (SpawnSpec) -> CaptureBytesResult = { CaptureBytesResult(1, ByteArray(0), "") }
        val specs = ArrayList<SpawnSpec>()

        override fun spawn(spec: SpawnSpec): ManagedProcess = throw UnsupportedOperationException()

        override suspend fun capture(
            spec: SpawnSpec,
            timeoutMs: Long,
            maxBytes: Int,
        ): CaptureResult = CaptureResult(1, "", "")

        override suspend fun captureBytes(
            spec: SpawnSpec,
            timeoutMs: Long,
            maxBytes: Int,
        ): CaptureBytesResult {
            specs.add(spec)
            return handler(spec)
        }

        override suspend fun run(
            spec: SpawnSpec,
            timeoutMs: Long,
            cancel: AtomicBoolean?,
            progress: Boolean,
            onLine: (String) -> Unit,
        ): RunResult = RunResult(0)

        override fun signal(
            pid: Long,
            signal: ProcessSignal,
        ) = Unit
    }

    private fun prng(seed: Long): Long {
        var s = seed
        s = s * 6364136223846793005L + 1442695040888963407L
        return s ushr 33
    }

    private fun texturedBase(
        width: Int,
        height: Int,
        seed: Long,
    ): ByteArray {
        var s = seed
        var img = FloatArray(width * height)
        for (i in img.indices) {
            s = s * 6364136223846793005L + 1442695040888963407L
            img[i] = (s ushr 33 and 0xFF).toFloat()
        }
        repeat(2) {
            val next = FloatArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    var acc = 0f
                    var n = 0
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            val xx = x + dx
                            val yy = y + dy
                            if (xx in 0 until width && yy in 0 until height) {
                                acc += img[yy * width + xx]
                                n++
                            }
                        }
                    }
                    next[y * width + x] = acc / n
                }
            }
            img = next
        }
        val out = ByteArray(width * height)
        for (i in out.indices) {
            s = s * 6364136223846793005L + 1442695040888963407L
            val noise = ((s ushr 33) % 24).toFloat() - 12f
            out[i] = (img[i] + noise).coerceIn(0f, 255f).toInt().toByte()
        }
        return out
    }

    private fun sbsFrame(): ByteArray {
        val w = 320
        val h = 180
        val half = w / 2
        val base = texturedBase(half, h, 7L)
        val frame = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until half) {
                frame[y * w + x] = base[y * half + x]
                val sx = x + 4
                frame[y * w + half + x] = if (sx < half) base[y * half + sx] else base[y * half + half - 1]
            }
        }
        return frame
    }

    @Test
    fun localStereoDetectorMetadataFilenameEligibilityAndPixelVotes() =
        runBlocking {
            val sup = FakeBytesSup()
            val detector = LocalStereoDetector(sup, "/ffmpeg", mapOf("K" to "V"))
            val eligible = ProbeSummary(width = 640, height = 360, durationSecs = 5.0)

            val metadata = detector.detect("movie.mp4", eligible.copy(stereoHint = Input3DFormat.OU), "/in.mp4")
            assertEquals(Input3DFormat.OU, metadata!!.format)
            assertEquals("metadata", metadata.source)
            assertTrue(sup.specs.isEmpty())

            val filename = detector.detect("Movie.HSBS.mp4", eligible, "/in.mp4")
            assertEquals(Input3DFormat.SBS_HALF, filename!!.format)
            assertEquals("filename", filename.source)
            assertTrue(sup.specs.isEmpty())

            assertNull(detector.detect("plain.mp4", eligible.copy(width = 320, height = 180), "/in.mp4"))
            assertNull(detector.detect("plain.mp4", eligible.copy(durationSecs = 0.5), "/in.mp4"))
            assertTrue(sup.specs.isEmpty())

            // Invalid captures are skipped, then valid stereo frames vote to a result.
            val frames = ArrayDeque<CaptureBytesResult>()
            frames.add(CaptureBytesResult(1, ByteArray(10), "err"))
            frames.add(CaptureBytesResult(0, ByteArray(0), ""))
            frames.add(CaptureBytesResult(0, ByteArray(100), ""))
            val sbs = sbsFrame()
            repeat(3) { frames.add(CaptureBytesResult(0, sbs, "")) }
            sup.handler = { if (frames.isEmpty()) CaptureBytesResult(1, ByteArray(0), "") else frames.removeFirst() }
            val pixel = detector.detect("plain.mp4", eligible, "/in.mp4")
            assertNotNull(pixel)
            assertEquals("pixel", pixel!!.source)
            assertTrue(pixel.format == Input3DFormat.SBS || pixel.format == Input3DFormat.SBS_HALF)
            assertTrue(sup.specs.size >= 6)
            val spec = sup.specs.first()
            assertEquals("/ffmpeg", spec.executable)
            assertEquals("-ss", spec.args[2])
            assertEquals("1.500", spec.args[3])
            assertEquals("-i", spec.args[4])
            assertEquals("/in.mp4", spec.args[5])
            assertEquals(mapOf("K" to "V"), spec.env)

            // Mono frames vote FLAT_2D with pixel source (normal 2D source resolves).
            val mono = texturedBase(320, 180, 42L)
            val monoFrames = ArrayDeque<CaptureBytesResult>()
            repeat(3) { monoFrames.add(CaptureBytesResult(0, mono, "")) }
            sup.handler = { if (monoFrames.isEmpty()) CaptureBytesResult(1, ByteArray(0), "") else monoFrames.removeFirst() }
            val monoRes = detector.detect("plain.mp4", eligible, "/in.mp4")
            assertNotNull(monoRes)
            assertEquals(Input3DFormat.FLAT_2D, monoRes!!.format)
            assertEquals("pixel", monoRes.source)

            // All captures unusable -> null result, and client gets no bogus format.
            val badSup = FakeBytesSup()
            val nullable = LocalStereoDetector(badSup, "/ffmpeg", emptyMap()).detect("plain.mp4", eligible, "/in.mp4")
            assertNull(nullable)
        }

    @Test
    fun presetImportRejectsOversizedPayloadAndSanitizeSettingsClamps() =
        runBlocking {
            val root = tempDir("preset-cap")
            val reg = PresetRegistry(File(root, "user"))
            val oversized =
                "[meta]\nid = \"big\"\nname = \"" + "x".repeat(com.terry2010.retrovid.model.Constants.MAX_PRESET_FILE_BYTES + 10) + "\"\n"
            val res = reg.importToml(oversized)
            assertTrue(res is PresetLoadResult.Err)
            assertTrue((res as PresetLoadResult.Err).reason.contains("too large"))
            assertFalse(File(root, "user/big.toml").exists())

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes.add(it) }
            val repo = SettingsRepository.forFile(File(root, "settings.preferences_pb"), scope)
            repo.save(Settings(lanPort = 70000, streamCacheCapBytes = -5))
            assertEquals(8741, repo.state.value.lanPort)
            assertEquals(64L * 1024 * 1024, repo.state.value.streamCacheCapBytes)
            repo.update { it.copy(lanPort = 0, streamCacheCapBytes = Long.MAX_VALUE) }
            assertEquals(8741, repo.state.value.lanPort)
            assertEquals(64L * 1024 * 1024 * 1024, repo.state.value.streamCacheCapBytes)
        }

    @Test
    fun settingsRepositorySaveCorruptStylesLaunchAndObserve() =
        runBlocking {
            val root = tempDir("settings")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes.add(it) }
            val repo = SettingsRepository.forFile(File(root, "settings.preferences_pb"), scope)
            val saved =
                Settings(
                    language = "ja",
                    theme = "dark",
                    defaultPreset = "psp",
                    lanPort = 9999,
                    lanServer = true,
                    quickTermsYoutube = listOf("a", "b"),
                    installId = "iid-existing",
                )
            repo.save(saved)
            assertEquals(saved, repo.state.value)
            assertEquals("ja", repo.observe().first().language)
            repo.update { it.copy(language = "zh", diagnosticsEnabled = true) }
            assertEquals("zh", repo.state.value.language)
            assertTrue(repo.state.value.diagnosticsEnabled)
            assertEquals("iid-existing", repo.ensureInstallId())
            repo.load()

            val dsFile = File(root, "corrupt.preferences_pb")
            val ds =
                PreferenceDataStoreFactory.create(scope = scope) { dsFile }
            ds.edit { prefs ->
                prefs[stringPreferencesKey("custom_subtitle_styles")] = "{not valid json"
                prefs[stringPreferencesKey("language")] = "en"
            }
            val corrupt = SettingsRepository(ds, scope)
            val loaded = corrupt.load()
            assertTrue(loaded.customSubtitleStyles.isEmpty())
            assertEquals("en", loaded.language)
            corrupt.launchInitialLoad()
            withTimeout(3_000) {
                while (corrupt.state.value.language != "en") delay(10)
            }
            assertEquals("en", corrupt.state.value.language)
        }

    @Test
    fun directoryPublisherExistsEmptySubdirDedupeAndOverwrite() =
        runBlocking {
            val root = tempDir("publisher")
            val pub = DirectoryPublisher(root)
            val staging = File(root, "staging.bin").apply { writeText("data") }
            assertFalse(pub.exists("", "a.mp4"))
            assertFalse(pub.exists("Movies", "a.mp4"))
            val first = pub.publish(staging, "", "movie.mp4", "video/mp4", overwrite = false)
            assertEquals("movie.mp4", first.displayName)
            assertEquals("movie.mp4", first.relPath)
            assertTrue(File(root, "movie.mp4").exists())
            assertTrue(pub.exists("", "movie.mp4"))
            val second = pub.publish(staging, "Movies/RetroVid", "movie.mp4", "video/mp4", overwrite = false)
            assertEquals("Movies/RetroVid/movie.mp4", second.relPath)
            assertEquals("movie.mp4", second.displayName)
            val dup = pub.publish(staging, "Movies/RetroVid", "movie.mp4", "video/mp4", overwrite = false)
            assertEquals("movie_1.mp4", dup.displayName)
            assertEquals("Movies/RetroVid/movie_1.mp4", dup.relPath)
            val noExt = pub.publish(staging, "sub", "README", "text/plain", overwrite = false)
            assertEquals("README", noExt.displayName)
            val noExtDup = pub.publish(staging, "sub", "README", "text/plain", overwrite = false)
            assertEquals("README_1", noExtDup.displayName)
            File(root, "sub/README").writeText("old")
            val overwrite = pub.publish(staging, "sub", "README", "text/plain", overwrite = true)
            assertEquals("README", overwrite.displayName)
            assertEquals("data", File(root, "sub/README").readText())
        }
}
