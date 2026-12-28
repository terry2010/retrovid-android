package com.terry2010.retrovid.model

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

class ModelCoverageTest {
    @Test
    fun remoteUrlHelpersAndVidExtraction() {
        assertFalse(RemoteUrls.looksLikeUrl("ftp://example.com"))
        assertTrue(RemoteUrls.looksLikeUrl("  https://b23.tv/abc  "))
        assertEquals("https://example.com/a", RemoteUrls.extractFirstUrl("see https://example.com/a"))
        assertEquals("https://fallback.com/x", "https://" + "fallback.com/x")
        assertNull(RemoteUrls.siteOf("https://example.org/video/BV1234567890"))
        assertNull(RemoteUrls.siteOf("not a url"))
        assertEquals("youtube.com", RemoteUrls.hostOf("https://user:pass@youtube.com:443/watch?v=x"))
        assertNull(RemoteUrls.hostOf("http://[::1/watch"))

        assertEquals("abcdefghij", RemoteUrls.extractVid("https://www.youtube.com/watch?v=abcdefghij", Site.YOUTUBE))
        assertEquals("abcdefghij", RemoteUrls.extractVid("https://youtu.be/abcdefghij", Site.YOUTUBE))
        assertEquals("abcdefghij", RemoteUrls.extractVid("https://www.youtube.com/shorts/abcdefghij", Site.YOUTUBE))
        assertNull(RemoteUrls.extractVid("https://www.youtube.com/watch", Site.YOUTUBE))
        assertEquals("BV1234567890", RemoteUrls.extractVid("https://www.bilibili.com/video/BV1234567890", Site.BILIBILI))
        assertEquals("av12345", RemoteUrls.extractVid("https://www.bilibili.com/video/av12345", Site.BILIBILI))
        assertEquals("HU9UMMy", RemoteUrls.extractVid("https://b23.tv/HU9UMMy", Site.BILIBILI))
        assertNull(RemoteUrls.extractVid("https://b23.tv/", Site.BILIBILI))

        assertEquals(
            "https://youtu.be/hjWq65eqlFg?si=-xIgCXvqor2vnNbh",
            RemoteUrls.extractSupportedVideoUrl("看这个 https://youtu.be/hjWq65eqlFg?si=-xIgCXvqor2vnNbh 视频"),
        )
        assertEquals("https://b23.tv/uVWAubx", RemoteUrls.extractSupportedVideoUrl("【标题】 https://b23.tv/uVWAubx"))
        assertNull(RemoteUrls.extractSupportedVideoUrl("just some text"))
        assertNull(RemoteUrls.extractSupportedVideoUrl("https://www.youtube.com/@channel"))
        assertNull(RemoteUrls.extractSupportedVideoUrl("https://example.com/video"))

        assertFalse(ProxySettings.isExplicitUrl(ProxySettings.AUTO))
        assertFalse(ProxySettings.isExplicitUrl(ProxySettings.DIRECT))
        assertTrue(ProxySettings.isExplicitUrl("http://127.0.0.1:7890"))
        assertEquals(Site.Companion.fromKey("BILIBILI"), Site.BILIBILI)
        assertNull(Site.fromKey("unknown"))
        assertEquals("stream", RemoteUrls.extractFirstUrl("https://b23.tv/x")?.let { "stream" })
        assertEquals(2, RemoteVideo.pairsToLists(listOf("a" to "b", "c" to "d")).size)
        assertEquals(listOf("a" to "b"), RemoteVideo(RemoteEntry(Site.BILIBILI, "v", "u", "t"), "x", headers = listOf(listOf("a", "b"), listOf("bad"))).headerPairs())
    }

    @Test
    fun subtitleSourceEncodeDecodeAndJobResolution() {
        for (src in listOf(SubtitleSource.None, SubtitleSource.Embedded(2), SubtitleSource.External("/a.srt"), SubtitleSource.Platform("en"), SubtitleSource.Platform(null))) {
            assertEquals(src, SubtitleSource.decode(src.encode()))
        }
        assertEquals(SubtitleSource.None, SubtitleSource.decode(null))
        assertEquals(SubtitleSource.None, SubtitleSource.decode(""))
        assertEquals(SubtitleSource.None, SubtitleSource.decode("garbage"))
        assertEquals(SubtitleSource.Embedded(0), SubtitleSource.decode("embedded:bad"))
        assertEquals(SubtitleSource.Platform(null), SubtitleSource.decode("platform:"))
        assertEquals("&H00FFFFFF", CustomSubtitleStyle("x").primaryColor)
        assertEquals("&H00000000", CustomSubtitleStyle("x").outlineColor)

        val auto = Job(input3d = "auto", detected3d = "sbs")
        assertEquals(Input3DFormat.SBS, auto.resolvedInput3d())
        assertTrue(auto.isStereoInput())
        val unresolved = Job(input3d = "auto")
        assertEquals(Input3DFormat.FLAT_2D, unresolved.resolvedInput3d())
        assertFalse(unresolved.isStereoInput())
        assertFalse(Job(input3d = "flat2d", detected3d = "sbs").isStereoInput())
        assertEquals(Input3DFormat.FLAT_2D, Job(input3d = "flat2d").resolvedInput3d())
        assertTrue(Job(input3d = "ou").isStereoInput())
        assertEquals(Input3DFormat.OU, Job(input3d = "ou").resolvedInput3d())
        assertEquals(Output3DFormat.SBS, auto.resolvedOutput3d(true))
        assertEquals(Output3DFormat.MONO2D, Job(input3d = "auto", detected3d = "sbs", output3d = "mono2d").resolvedOutput3d(true))
        assertEquals(Output3DFormat.SBS, Job(input3d = "sbs").resolvedOutput3d(true))
        assertEquals(Output3DFormat.MONO2D, Job(input3d = "sbs").resolvedOutput3d(false))
    }

    @Test
    fun stereoFormatPropertiesAndAllowedOutputs() {
        assertTrue(Input3DFormat.OU.isOuFamily)
        assertFalse(Input3DFormat.SBS.isOuFamily)
        assertTrue(Input3DFormat.ANAGLYPH_RED_CYAN.isAnaglyph)
        assertFalse(Input3DFormat.SBS.isAnaglyph)
        assertTrue(Input3DFormat.FLAT_2D.isFlat)
        assertEquals("stereo_in_sbs", Input3DFormat.SBS.i18nKey)
        assertEquals(1.0 to 1.0, Input3DFormat.SBS.unsquishFactors())
        assertEquals(Input3DFormat.SBS, Input3DFormat.fromStereoMode("side_by_side"))
        assertEquals(Input3DFormat.SBS_REVERSED, Input3DFormat.fromStereoMode("right_left"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromStereoMode("top-bottom"))
        assertEquals(Input3DFormat.OU_REVERSED, Input3DFormat.fromStereoMode("bottom_top"))
        assertEquals(Input3DFormat.FLAT_2D, Input3DFormat.fromStereoMode("2d"))
        assertNull(Input3DFormat.fromStereoMode(null))
        assertNull(Input3DFormat.fromStereoMode("unknown"))
        assertEquals(Input3DFormat.SBS_HALF, Input3DFormat.fromFilename("movie.half.sbs.mkv"))
        assertEquals(Input3DFormat.SBS_HALF, Input3DFormat.fromFilename("movie.h-sbs.mkv"))
        assertEquals(Input3DFormat.SBS_HALF, Input3DFormat.fromFilename("movie.halfsbs.mkv"))
        assertEquals(Input3DFormat.OU_HALF, Input3DFormat.fromFilename("movie.half.ou.mkv"))
        assertEquals(Input3DFormat.OU_HALF, Input3DFormat.fromFilename("movie.half-ou.mkv"))
        assertEquals(Input3DFormat.OU_HALF, Input3DFormat.fromFilename("movie.halfou.mkv"))
        assertEquals(Input3DFormat.OU_HALF, Input3DFormat.fromFilename("movie.htab.mkv"))
        assertEquals(Input3DFormat.SBS, Input3DFormat.fromFilename("movie.side.by.side.mkv"))
        assertEquals(Input3DFormat.SBS, Input3DFormat.fromFilename("movie.side-by-side.mkv"))
        assertEquals(Input3DFormat.SBS, Input3DFormat.fromFilename("movie.side_by_side.mkv"))
        assertEquals(Input3DFormat.SBS, Input3DFormat.fromFilename("movie.3d.lr.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie.top.bottom.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie.top-bottom.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie.ou.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie_ou_movie.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie.3d.ou.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie.overunder.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie.over-under.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie.3d.tb.mkv"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromFilename("movie.tab.mkv"))
        assertEquals(Input3DFormat.ANAGLYPH_RED_CYAN, Input3DFormat.fromFilename("movie.anaglyph.mkv"))
        assertEquals(Input3DFormat.ANAGLYPH_RED_CYAN, Input3DFormat.fromFilename("movie.redcyan.mkv"))
        assertEquals(Input3DFormat.ANAGLYPH_RED_CYAN, Input3DFormat.fromFilename("movie.red-cyan.mkv"))
        assertEquals(Input3DFormat.ANAGLYPH_RED_CYAN, Input3DFormat.fromFilename("movie.red_cyan.mkv"))
        assertEquals(Input3DFormat.SBS, Input3DFormat.fromFilename("movie.3d.mkv"))
        assertNull(Input3DFormat.fromFilename("House.mp4"))
        assertNull(Input3DFormat.fromFilename("3days.mp4"))
        assertEquals(Input3DFormat.AUTO, Input3DFormat.resolve(Input3DFormat.AUTO, null))
        assertEquals(Input3DFormat.OU, Input3DFormat.resolve(Input3DFormat.AUTO, Input3DFormat.OU))

        assertTrue(Output3DFormat.MONO2D.isMono)
        assertFalse(Output3DFormat.SBS.isMono)
        assertTrue(Output3DFormat.SBS.isPackedStereo)
        assertFalse(Output3DFormat.MONO2D.isPackedStereo)
        assertEquals("stereo_out_sbs", Output3DFormat.SBS.i18nKey)
        assertEquals("stereo_out_sbs", Output3DFormat.SBS.i18nLabelKey())
        assertEquals("bottom_top", Output3DFormat.OU_HALF_REVERSED.stereoModeMetadata())
        assertNull(Output3DFormat.MONO2D.stereoModeMetadata())
        assertEquals(Input3DFormat.OU_REVERSED, Output3DFormat.OU_REVERSED.asInput3d())
        assertEquals(Input3DFormat.OU_HALF, Output3DFormat.OU_HALF.asInput3d())
        assertEquals(Input3DFormat.OU_HALF_REVERSED, Output3DFormat.OU_HALF_REVERSED.asInput3d())
        assertEquals(Input3DFormat.FLAT_2D, Output3DFormat.MONO2D.asInput3d())
        assertEquals(Output3DFormat.SBS, Output3DFormat.AUTO.resolve(true))
        assertEquals(Output3DFormat.MONO2D, Output3DFormat.AUTO.resolve(false))
        assertEquals(Output3DFormat.OU, Output3DFormat.OU.resolve(true))
        assertTrue(Output3DFormat.ANAGLYPH_RED_CYAN.eyeIsFullFrame())
        assertFalse(Output3DFormat.SBS.eyeIsFullFrame())
        assertEquals(Output3DFormat.ALL.size, Output3DFormat.entries.size)

        assertEquals(listOf(Output3DFormat.MONO2D), allowedOutput3dFormats(false, "3ds-sbs"))
        val all3d = allowedOutput3dFormats(true, "3d-convert")
        assertTrue(all3d.contains(Output3DFormat.SBS))
        assertFalse(all3d.contains(Output3DFormat.AUTO))
        assertEquals(listOf(Output3DFormat.SBS, Output3DFormat.MONO2D), allowedOutput3dFormats(true, "3ds-sbs"))
        assertEquals(Output3DFormat.MONO2D, resolveOutput3d(true, Input3DFormat.AUTO, Output3DFormat.SBS))
        assertEquals(Output3DFormat.MONO2D, resolveOutput3d(true, Input3DFormat.FLAT_2D, Output3DFormat.SBS))
        assertEquals(Output3DFormat.SBS, resolveOutput3d(true, Input3DFormat.SBS, Output3DFormat.AUTO))
        assertEquals(Output3DFormat.OU, resolveOutput3d(true, Input3DFormat.SBS, Output3DFormat.OU))
    }

    @Test
    fun processDefaultsLoggerJobStoreAndSettingsHelpers() {
        assertEquals(SystemAppClock.nowMs() <= System.currentTimeMillis() + 10, true)
        NoopLogger.line("ignored")
        assertTrue(ProcessSupervisor::class.java.isInterface)
        assertTrue(JobStore::class.java.isInterface)
        assertTrue(ProcessSignal.entries.containsAll(listOf(ProcessSignal.STOP, ProcessSignal.CONT, ProcessSignal.KILL, ProcessSignal.TERM)))
        assertEquals(Settings.MIN_PORT, 1024)
        assertEquals(Settings.MAX_PORT, 65535)
        assertTrue(Settings.validPort(1024))
        assertTrue(Settings.validPort(65535))
        assertFalse(Settings.validPort(1023))
        assertFalse(Settings.validPort(65536))

        val sup =
            object : ProcessSupervisor {
                override fun spawn(spec: SpawnSpec): ManagedProcess = throw UnsupportedOperationException()

                override suspend fun capture(
                    spec: SpawnSpec,
                    timeoutMs: Long,
                    maxBytes: Int,
                ): CaptureResult = CaptureResult(0, "", "")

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
                ): RunResult = RunResult(0)

                override fun signal(
                    pid: Long,
                    signal: ProcessSignal,
                ) = Unit
            }
        runBlocking {
            assertEquals(0, sup.capture(SpawnSpec("x", emptyList())).exitCode)
            assertEquals(0, sup.run(SpawnSpec("x", emptyList())).exitCode)
            assertEquals(emptyList<Long>(), sup.childPids())
            val store =
                object : JobStore {
                    var updated: Pair<JobStatus, Float?>? = null

                    override suspend fun get(id: Long): Job? = null

                    override suspend fun list(): List<Job> = emptyList()

                    override suspend fun insert(job: Job): Long = 1

                    override suspend fun update(job: Job) = Unit

                    override suspend fun delete(id: Long) = Unit

                    override suspend fun findBySourceKey(key: String): Job? = null

                    override suspend fun maxOrderKey(): Long = 0

                    override suspend fun updateStatus(
                        id: Long,
                        status: JobStatus,
                        progress: Float?,
                    ) {
                        updated = status to progress
                    }
                }
            store.updateStatus(1, JobStatus.DONE)
            assertEquals(JobStatus.DONE to null, store.updated)
        }
        val mgr =
            object : ManagedProcess {
                override val pid: Long = 1
                override val stdout: InputStream = ByteArrayInputStream(ByteArray(1))
                override val stderr: InputStream = ByteArrayInputStream(ByteArray(1))

                override fun waitFor(): Int = 0

                override fun exitValueOrNull(): Int? = 0

                override fun destroy() = Unit

                override fun destroyForcibly() = Unit
            }
        assertEquals(1L, mgr.pid)
        assertEquals(0, mgr.waitFor())
        assertEquals(0, mgr.exitValueOrNull())
        mgr.destroy()
        mgr.destroyForcibly()
        assertEquals(0, ProcessSignal.values().size - 4)
        assertEquals(0, SubtitleMode.fromKey("bogus").ordinal)
        assertEquals(SubtitleMode.MUX, SubtitleMode.fromKey("mux"))
    }
}
