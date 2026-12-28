package com.terry2010.retrovid.data

import com.terry2010.retrovid.data.subtitle.StyleMerger
import com.terry2010.retrovid.data.subtitle.SubtitlePipeline
import com.terry2010.retrovid.engine.command.AssStyleSpec
import com.terry2010.retrovid.engine.command.SubtitleOptions
import com.terry2010.retrovid.model.CaptureBytesResult
import com.terry2010.retrovid.model.CaptureResult
import com.terry2010.retrovid.model.CustomSubtitleStyle
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.ManagedProcess
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.PresetMeta
import com.terry2010.retrovid.model.ProcessSignal
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RunResult
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.model.SubtitleMode
import com.terry2010.retrovid.model.SubtitleSource
import com.terry2010.retrovid.model.SubtitleSpec
import com.terry2010.retrovid.model.SubtitleStyleOverride
import com.terry2010.retrovid.model.VideoSpec
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

class SubtitlePipelineTest {
    private lateinit var root: File
    private lateinit var workDir: File
    private lateinit var sup: FakeSup

    private class FakeSup : ProcessSupervisor {
        var captureHandler: (SpawnSpec) -> CaptureResult = { CaptureResult(0, "", "") }
        val specs = ArrayList<SpawnSpec>()

        override fun spawn(spec: SpawnSpec): ManagedProcess = throw UnsupportedOperationException()

        override suspend fun capture(
            spec: SpawnSpec,
            timeoutMs: Long,
            maxBytes: Int,
        ): CaptureResult {
            specs.add(spec)
            return captureHandler(spec)
        }

        override suspend fun captureBytes(
            spec: SpawnSpec,
            timeoutMs: Long,
            maxBytes: Int,
        ): CaptureBytesResult = CaptureBytesResult(1, ByteArray(0), "")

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

    private val sampleSrt =
        """
        1
        00:00:00,500 --> 00:00:02,000
        Hello

        2
        00:00:03,000 --> 00:00:04,000
        World
        """.trimIndent()

    private fun preset(
        defaultMode: String = "burn",
        width: Int = 800,
        height: Int = 240,
    ): Preset =
        Preset(
            meta = PresetMeta(id = "test"),
            video = VideoSpec(width = width, height = height),
            subtitle =
                SubtitleSpec(
                    defaultMode = defaultMode,
                    fontSize = 30,
                    fontName = "PresetFont",
                    primaryColor = "&H00112233",
                    outlineColor = "&H00445566",
                    outlineWidth = 3.5,
                    marginV = 24,
                    bold = false,
                ),
        )

    private fun pipeline(websubs: File? = null): SubtitlePipeline = SubtitlePipeline(sup, "/ffmpeg", mapOf("K" to "V"), websubs)

    private fun job(
        source: String = "none",
        mode: String = "default",
        style: String? = null,
        seek: Double? = null,
    ): Job = Job(subtitleSource = source, subtitleMode = mode, subtitleStyleJson = style, seekSecs = seek)

    @Before
    fun setUp() {
        root = Files.createTempDirectory("sub-pipeline-test").toFile()
        workDir = File(root, "work/nested")
        sup = FakeSup()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun styleMergerParsesOverridesAndResolvesCustomStyles() {
        assertNull(StyleMerger.parseOverride(null))
        assertNull(StyleMerger.parseOverride("  "))
        assertNull(StyleMerger.parseOverride("{bad"))
        val override =
            SubtitleStyleOverride(
                fontSize = 44,
                fontName = "OverrideFont",
                primaryColor = "&H00AAAAAA",
                outlineColor = "&H00BBBBBB",
                outlineWidth = 4.0,
                marginV = 12,
                bold = true,
                depth = 7.6,
                stylePresetName = "Warm",
            )
        val encoded = StyleMerger.encodeOverride(override)
        val parsed = StyleMerger.parseOverride(encoded)!!
        assertEquals(override, parsed)
        assertEquals(null, StyleMerger.parseOverride("""{"outlineColor":null}""")!!.outlineColor)
        val custom = listOf(CustomSubtitleStyle("Warm", "&H00111111", "&H00222222"))
        val style =
            StyleMerger.finalStyle(
                Job(subtitleStyleJson = """{"stylePresetName":"Warm","fontSize":40}"""),
                preset(),
                custom,
            )
        assertEquals("PresetFont", style.fontName)
        assertEquals(40, style.fontSize)
        assertEquals("&H00111111", style.primaryColor)
        assertEquals("&H00222222", style.outlineColor)
        assertEquals(3.5, style.outlineWidth, 0.001)
        assertEquals(24, style.marginV)
        assertFalse(style.bold)

        val explicit =
            StyleMerger.finalStyle(
                Job(
                    subtitleStyleJson =
                        """{"fontName":"F","fontSize":50,"primaryColor":"&H00000001","outlineColor":"&H00000002","outlineWidth":5.5,"marginV":6,"bold":true,"stylePresetName":"Missing"}""",
                ),
                preset(),
                custom,
            )
        assertEquals(AssStyleSpec("F", 50, "&H00000001", "&H00000002", 5.5, 6, true), explicit)

        val presetDefault = StyleMerger.finalStyle(Job(), preset())
        assertEquals(AssStyleSpec("PresetFont", 30, "&H00112233", "&H00445566", 3.5, 24, false), presetDefault)

        assertEquals(0, StyleMerger.depthPx(Job()))
        assertEquals(0, StyleMerger.depthPx(Job(subtitleStyleJson = "not json")))
        assertEquals(8, StyleMerger.depthPx(Job(subtitleStyleJson = """{"depth":99.0}""")))
        assertEquals(-8, StyleMerger.depthPx(Job(subtitleStyleJson = """{"depth":-99.0}""")))
        assertEquals(3, StyleMerger.depthPx(Job(subtitleStyleJson = """{"depth":2.6}""")))
        assertEquals(-2, StyleMerger.depthPx(Job(subtitleStyleJson = """{"depth":-1.6}""")))
    }

    @Test
    fun prepareNoneResolvesModeAndStyle() =
        runBlocking {
            val burn = pipeline().prepare(job(style = """{"fontSize":41}"""), preset("burn"), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals(SubtitleOptions(SubtitleMode.BURN, SubtitleSource.None), burn.options)
            assertEquals(41, burn.style.fontSize)
            assertNull(burn.burnAssFile)
            assertNull(burn.muxAssFile)
            assertNull(burn.assDir)
            assertNull(burn.warning)

            val mux = pipeline().prepare(job(mode = "mux"), preset("burn"), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals(SubtitleMode.MUX, mux.options.mode)
            val defaultMux = pipeline().prepare(job(), preset("mux"), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals(SubtitleMode.MUX, defaultMux.options.mode)
            val explicitBurn = pipeline().prepare(job(mode = "burn"), preset("mux"), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals(SubtitleMode.BURN, explicitBurn.options.mode)
            assertFalse(workDir.exists())
        }

    @Test
    fun preparePlatformResolutionWarningsAndSelection() =
        runBlocking {
            val log = ArrayList<String>()
            val missing = pipeline().prepare(job("platform:en", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList(), log)
            assertEquals(SubtitleSource.Platform("en"), missing.options.source)
            assertEquals("platform subtitle missing", missing.warning)
            assertEquals(listOf("warning: platform subtitle not downloaded"), log)

            val emptyDir = File(root, "websubs-empty").apply { mkdirs() }
            File(emptyDir, "notes.txt").writeText("ignored")
            val noFiles = pipeline(emptyDir).prepare(job("platform:en", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals("platform subtitle missing", noFiles.warning)

            val websubs = File(root, "websubs").apply { mkdirs() }
            File(websubs, "b.srt").writeText(sampleSrt)
            File(websubs, "a_en.srt").writeText(sampleSrt)
            val matched = pipeline(websubs).prepare(job("platform:en", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals(SubtitleSource.External(File(websubs, "a_en.srt").absolutePath), matched.options.source)
            assertNull(matched.warning)
            assertNotNull(matched.burnAssFile)
            assertTrue(File(matched.burnAssFile!!).readText().contains("Hello"))

            val fallback = pipeline(websubs).prepare(job("platform:fr", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals(SubtitleSource.External(File(websubs, "a_en.srt").absolutePath), fallback.options.source)
            assertNull(fallback.warning)
            assertNotNull(fallback.burnAssFile)

            val noLang = pipeline(websubs).prepare(job("platform:", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals(SubtitleSource.External(File(websubs, "a_en.srt").absolutePath), noLang.options.source)
        }

    @Test
    fun prepareEmbeddedCaptureBranches() =
        runBlocking {
            sup.captureHandler = { spec ->
                assertEquals("/ffmpeg", spec.executable)
                assertTrue(spec.args.first() == "-v" && spec.args.contains("-map"))
                assertEquals(mapOf("K" to "V"), spec.env)
                CaptureResult(0, sampleSrt, "")
            }
            val burn =
                pipeline().prepare(
                    job("embedded:2", "burn", seek = 0.25),
                    preset(),
                    "/in.mp4",
                    Output3DFormat.SBS,
                    workDir,
                    emptyList(),
                )
            assertEquals(SubtitleSource.Embedded(2), burn.options.source)
            assertNotNull(burn.burnAssFile)
            assertNull(burn.muxAssFile)
            assertNull(burn.warning)
            assertEquals(workDir.absolutePath, burn.assDir)
            val ass = File(burn.burnAssFile!!).readText()
            assertTrue(ass.contains("Hello"))
            assertEquals(1, sup.specs.size)
            assertEquals(listOf("-v", "error", "-i", "/in.mp4", "-map", "0:s:2", "-f", "srt", "-"), sup.specs[0].args)

            // Embedded MUX with shorts uses direct track (no mux ASS) and no warning when events exist.
            val mux =
                pipeline().prepare(job("embedded:0", "mux"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertNull(mux.burnAssFile)
            assertNull(mux.muxAssFile)
            assertNull(mux.warning)
            assertEquals(SubtitleSource.Embedded(0), mux.options.source)

            // Extraction failure warning includes stderr tail.
            sup.captureHandler = { CaptureResult(1, "", "boom-details") }
            val failedLog = ArrayList<String>()
            val failed = pipeline().prepare(job("embedded:1", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList(), failedLog)
            assertEquals("embedded subtitle extraction failed", failed.warning)
            assertNull(failed.burnAssFile)
            assertTrue(failedLog.single().contains("boom-details"))

            // Exit 0 but blank output under MUX sets empty warning.
            sup.captureHandler = { CaptureResult(0, "", "") }
            val empty = pipeline().prepare(job("embedded:0", "mux"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals("embedded subtitle empty", empty.warning)
            // Burn with blank output still creates an ASS artifact.
            val emptyBurn = pipeline().prepare(job("embedded:0", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertNotNull(emptyBurn.burnAssFile)
            assertEquals("embedded subtitle extraction failed", emptyBurn.warning)
        }

    @Test
    fun prepareEmbeddedParseFailureWarning() =
        runBlocking {
            // Trigger the parser catch by making the SRT parser hit an out-of-range block shape is
            // not reachable through its public contract; instead verify a non-SRT stdout is parsed as
            // empty events without crashing and keeps the warning semantics for MUX.
            sup.captureHandler = { CaptureResult(0, "not a subtitle", "") }
            val res = pipeline().prepare(job("embedded:0", "mux"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals("embedded subtitle empty", res.warning)
        }

    @Test
    fun prepareExternalVariantsAndWarnings() =
        runBlocking {
            val missingPath = File(root, "missing.srt").absolutePath
            val missingLog = ArrayList<String>()
            val missing =
                pipeline().prepare(job("external:$missingPath", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList(), missingLog)
            assertEquals("subtitle file missing", missing.warning)
            assertTrue(missingLog.single().contains("subtitle file missing"))

            val dirAsSubtitle = File(root, "dirsub").apply { mkdirs() }
            val readFail =
                pipeline().prepare(job("external:${dirAsSubtitle.absolutePath}", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList())
            assertEquals("subtitle read failed", readFail.warning)

            val srt = File(root, "sub.srt").apply { writeText(sampleSrt) }
            val burnLog = ArrayList<String>()
            val burn =
                pipeline().prepare(
                    job("external:${srt.absolutePath}", "burn", style = """{"depth":2.4}""", seek = 0.25),
                    preset(),
                    "/in.mp4",
                    Output3DFormat.SBS,
                    workDir,
                    listOf(CustomSubtitleStyle("Warm", "&H00112233", "&H00445566")),
                    burnLog,
                )
            assertEquals(SubtitleSource.External(srt.absolutePath), burn.options.source)
            assertNotNull(burn.burnAssFile)
            assertNull(burn.muxAssFile)
            assertNull(burn.warning)
            assertTrue(File(burn.burnAssFile!!).readText().contains("Hello"))

            val mux =
                pipeline().prepare(
                    job("external:${srt.absolutePath}", "mux"),
                    preset(width = 0, height = 0),
                    "/in.mp4",
                    Output3DFormat.MONO2D,
                    workDir,
                    emptyList(),
                )
            assertNull(mux.burnAssFile)
            assertNotNull(mux.muxAssFile)
            assertEquals(workDir.absolutePath, mux.assDir)
            assertTrue(File(mux.muxAssFile!!).readText().contains("[Script Info]"))

            val emptyFile = File(root, "empty.srt").apply { writeText("") }
            val emptyLog = ArrayList<String>()
            val empty =
                pipeline().prepare(job("external:${emptyFile.absolutePath}", "burn"), preset(), "/in.mp4", Output3DFormat.SBS, workDir, emptyList(), emptyLog)
            assertEquals("subtitle has no events", empty.warning)
            assertTrue(emptyLog.single().contains("subtitle has no events"))
            assertNotNull(empty.burnAssFile)
        }

    @Test
    fun toVttCoversAllSources() =
        runBlocking {
            val p = pipeline()
            assertNull(p.toVtt(job("none"), "/in.mp4"))

            val missingPath = File(root, "missing.srt").absolutePath
            assertNull(p.toVtt(job("external:$missingPath"), "/in.mp4"))

            val dirAsSubtitle = File(root, "dirsub").apply { mkdirs() }
            assertNull(p.toVtt(job("external:${dirAsSubtitle.absolutePath}"), "/in.mp4"))

            val srt = File(root, "sub.srt").apply { writeText(sampleSrt) }
            val external = p.toVtt(job("external:${srt.absolutePath}"), "/in.mp4")
            assertNotNull(external)
            assertTrue(external!!.startsWith("WEBVTT"))
            assertTrue(external.contains("00:00:00.500 --> 00:00:02.000"))
            assertTrue(external.contains("Hello"))

            val emptySrt = File(root, "empty.srt").apply { writeText("") }
            val emptyVtt = p.toVtt(job("external:${emptySrt.absolutePath}"), "/in.mp4")
            assertEquals("WEBVTT\n\n", emptyVtt)

            // Platform without directory or match.
            assertNull(p.toVtt(job("platform:en"), "/in.mp4"))
            val websubs = File(root, "websubs").apply { mkdirs() }
            val platformPipeline = pipeline(websubs)
            assertNull(platformPipeline.toVtt(job("platform:en"), "/in.mp4"))
            File(websubs, "movie.en.srt").writeText(sampleSrt)
            val platformVtt = platformPipeline.toVtt(job("platform:en"), "/in.mp4")
            assertTrue(platformVtt!!.startsWith("WEBVTT"))
            assertTrue(platformVtt.contains("Hello"))

            // Embedded: success, failure exit, blank stdout.
            sup.captureHandler = { CaptureResult(0, sampleSrt, "") }
            val embedded = p.toVtt(job("embedded:3"), "/in.mp4")
            assertTrue(embedded!!.startsWith("WEBVTT"))
            assertTrue(embedded.contains("World"))
            val spec = sup.specs.last()
            assertEquals(listOf("-v", "error", "-i", "/in.mp4", "-map", "0:s:3", "-f", "srt", "-"), spec.args)

            sup.captureHandler = { CaptureResult(1, sampleSrt, "err") }
            assertNull(p.toVtt(job("embedded:0"), "/in.mp4"))
            sup.captureHandler = { CaptureResult(0, "", "") }
            assertNull(p.toVtt(job("embedded:0"), "/in.mp4"))
        }
}
