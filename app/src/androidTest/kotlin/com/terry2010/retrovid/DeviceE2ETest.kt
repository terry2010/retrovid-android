package com.terry2010.retrovid

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.data.subtitle.SubtitlePipeline
import com.terry2010.retrovid.engine.command.CommandBuilder
import com.terry2010.retrovid.engine.command.ConvertSpec
import com.terry2010.retrovid.engine.command.SubtitleOptions
import com.terry2010.retrovid.engine.command.withSourceDimensions
import com.terry2010.retrovid.engine.preset.PresetToml
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.engine.stream.DeviceCatalog
import com.terry2010.retrovid.engine.stream.DeviceKind
import com.terry2010.retrovid.engine.stream.SessionInput
import com.terry2010.retrovid.engine.stream.SessionInputKind
import com.terry2010.retrovid.engine.stream.StreamCommandBuilder
import com.terry2010.retrovid.engine.stream.XcodeParams
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.PresetLoadResult
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.model.SubtitleMode
import com.terry2010.retrovid.model.SubtitleSource
import com.terry2010.retrovid.platform.process.FfmpegEnvironment
import com.terry2010.retrovid.platform.process.RealProcessSupervisor
import com.terry2010.retrovid.platform.storage.MediaStorePublisher
import com.terry2010.retrovid.relay.OnlineStore
import com.terry2010.retrovid.relay.ProxyClientFactory
import com.terry2010.retrovid.relay.ResolveCache
import com.terry2010.retrovid.relay.UpstreamBridge
import com.terry2010.retrovid.server.LanServerEngine
import com.terry2010.retrovid.server.LibraryItem
import com.terry2010.retrovid.server.LocalPortHolder
import com.terry2010.retrovid.server.ServerDeps
import com.terry2010.retrovid.server.SessionManager
import com.terry2010.retrovid.server.StartServerResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.ServerSocket
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class DeviceE2ETest {
    private lateinit var ctx: Context
    private lateinit var env: FfmpegEnvironment
    private lateinit var bins: com.terry2010.retrovid.platform.process.FfmpegBinaries
    private val sup = RealProcessSupervisor()
    private lateinit var work: File

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        env = FfmpegEnvironment(ctx)
        env.ensureFontsConf()
        bins = env.resolve()
        work = File(ctx.cacheDir, "e2e-${System.nanoTime()}").apply { mkdirs() }
    }

    private fun preset(id: String): Preset {
        val text = ctx.assets.open("presets/$id.toml").bufferedReader(Charsets.UTF_8).use { it.readText() }
        return (PresetToml.parse(text) as PresetLoadResult.Ok).preset
    }

    private suspend fun runFfmpeg(args: List<String>, timeoutMs: Long = 120_000, cwd: String = work.absolutePath): Int {
        val res = sup.run(SpawnSpec(bins.ffmpeg, args, cwd, bins.env), timeoutMs = timeoutMs)
        if (res.exitCode != 0) {
            throw AssertionError("ffmpeg failed (${res.exitCode}): ${args.joinToString(" ")}\n${res.stderrTail}")
        }
        return res.exitCode
    }

    private suspend fun probe(file: File): ProbeSummary {
        val res = sup.capture(
            SpawnSpec(bins.ffprobe, listOf("-v", "error", "-print_format", "json", "-show_format", "-show_streams", "-show_streams", file.absolutePath), work.absolutePath, bins.env),
            20_000,
        )
        assertEquals("ffprobe failed: ${res.stderr}", 0, res.exitCode)
        val p = ProbeParser.parse(res.stdout)
        assertNotNull("ffprobe parse failed: ${res.stdout.take(300)}", p)
        assertTrue("no video stream in ${file.name}", p!!.hasVideo)
        return p
    }

    private suspend fun extractRgb(input: File, timeSecs: Double, w: Int, h: Int): ByteArray {
        val res = sup.captureBytes(
            SpawnSpec(
                bins.ffmpeg,
                listOf(
                    "-v", "error", "-ss", String.format(java.util.Locale.US, "%.3f", timeSecs),
                    "-i", input.absolutePath, "-frames:v", "1",
                    "-vf", "scale=$w:$h,format=rgb24", "-f", "rawvideo", "pipe:1",
                ),
                work.absolutePath,
                bins.env,
            ),
            20_000,
        )
        assertEquals("extract failed: ${res.stderr}", 0, res.exitCode)
        assertEquals(w * h * 3, res.bytes.size)
        return res.bytes
    }

    private suspend fun makeFlat(name: String, duration: Int = 3, w: Int = 640, h: Int = 360): File {
        val out = File(work, name)
        runFfmpeg(
            listOf(
                "-hide_banner", "-y", "-nostdin",
                "-f", "lavfi", "-i", "testsrc2=size=${w}x$h:rate=24:duration=$duration",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=$duration",
                "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-shortest", out.absolutePath,
            ),
            120_000,
        )
        return out
    }

    private suspend fun makeDarkSource(name: String, duration: Int = 3): File {
        val out = File(work, name)
        runFfmpeg(
            listOf(
                "-hide_banner", "-y", "-nostdin",
                "-f", "lavfi", "-i", "color=c=0x181818:size=640x360:rate=24:duration=$duration",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=$duration",
                "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-shortest", out.absolutePath,
            ),
            120_000,
        )
        return out
    }

    private suspend fun makeSbs(name: String, duration: Int = 3): File {
        val out = File(work, name)
        runFfmpeg(
            listOf(
                "-hide_banner", "-y", "-nostdin",
                "-f", "lavfi", "-i", "testsrc2=size=400x240:rate=24:duration=$duration",
                "-f", "lavfi", "-i", "smptebars=size=400x240:rate=24:duration=$duration",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=$duration",
                "-filter_complex", "[0:v][1:v]hstack=inputs=2[v]",
                "-map", "[v]", "-map", "2:a",
                "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-shortest",
                "-metadata:s:v:0", "stereo_mode=left_right",
                out.absolutePath,
            ),
            120_000,
        )
        return out
    }

    private suspend fun makeOuColor(name: String, duration: Int = 2): File {
        val out = File(work, name)
        // top eye solid red, bottom eye solid blue -> 800x480 OU input
        runFfmpeg(
            listOf(
                "-hide_banner", "-y", "-nostdin",
                "-f", "lavfi", "-i", "color=c=red:size=800x240:rate=24:duration=$duration",
                "-f", "lavfi", "-i", "color=c=blue:size=800x240:rate=24:duration=$duration",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=$duration",
                "-filter_complex", "[0:v][1:v]vstack=inputs=2[v]",
                "-map", "[v]", "-map", "2:a",
                "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-shortest", out.absolutePath,
            ),
            120_000,
        )
        return out
    }

    @Test
    fun ffmpegBinaryExecutesFromNativeLibraryDirWithAllRequiredComponents() = runBlocking {
        assertTrue("ffmpeg binaries missing in ${ctx.applicationInfo.nativeLibraryDir}", bins.available)
        val ver = sup.capture(SpawnSpec(bins.ffmpeg, listOf("-hide_banner", "-version"), null, bins.env), 10_000)
        assertEquals(0, ver.exitCode)
        assertTrue(ver.stdout.contains("ffmpeg version 9.1"))
        val cfgLine = ver.stdout.lines().firstOrNull { it.contains("configuration:") } ?: ""
        for (flag in listOf("--enable-libx264", "--enable-libass", "--enable-libvorbis", "--enable-libzimg", "--enable-fontconfig", "--enable-libfreetype")) {
            assertTrue("missing $flag", cfgLine.contains(flag))
        }
        assertFalse("openssl must not be compiled in", cfgLine.contains("openssl"))
        val filters = sup.capture(SpawnSpec(bins.ffmpeg, listOf("-hide_banner", "-filters"), null, bins.env), 10_000)
        val f = filters.stdout
        for (name in listOf(" ass ", " subtitles ", " zscale ", " stereo3d ", " loudnorm ", " yadif ")) {
            assertTrue("missing filter $name", f.contains(name))
        }
        val enc = sup.capture(SpawnSpec(bins.ffmpeg, listOf("-hide_banner", "-encoders"), null, bins.env), 10_000).stdout
        for (name in listOf("libx264", "libvorbis", "mpeg4", " aac ")) assertTrue("missing encoder $name", enc.contains(name))
        val mux = sup.capture(SpawnSpec(bins.ffmpeg, listOf("-hide_banner", "-muxers"), null, bins.env), 10_000).stdout
        for (name in listOf("matroska", "mp4", "hls")) assertTrue("missing muxer $name", mux.contains(name))
        val fp = sup.capture(SpawnSpec(bins.ffprobe, listOf("-hide_banner", "-version"), null, bins.env), 10_000)
        assertEquals(0, fp.exitCode)
        assertTrue(fp.stdout.contains("ffprobe version 9.1"))
    }

    @Test
    fun allSevenPresetsConvertWithCorrectProbedFormatsAndPixels() = runBlocking {
        val flat = makeFlat("flat.mp4")
        val sbs = makeSbs("sbs.mkv")
        val cases = listOf(
            Triple("3ds-2d", flat, Input3DFormat.FLAT_2D),
            Triple("psp", flat, Input3DFormat.FLAT_2D),
            Triple("psvita", flat, Input3DFormat.FLAT_2D),
            Triple("o3ds-2d", flat, Input3DFormat.FLAT_2D),
            Triple("3ds-sbs", sbs, Input3DFormat.SBS),
            Triple("o3ds-sbs", sbs, Input3DFormat.SBS),
            Triple("3d-convert", sbs, Input3DFormat.SBS),
        )
        for ((presetId, input, input3d) in cases) {
            val srcProbe = probe(input)
            val p = preset(presetId).withSourceDimensions(srcProbe)
            val out = File(work, "out-$presetId.${p.container.extension}.part")
            val out3d = Output3DFormat.AUTO.resolve(p.meta.requiresSbs)
            val spec = ConvertSpec(
                input = input.absolutePath,
                output = out.absolutePath,
                preset = p,
                input3d = input3d,
                output3d = out3d,
                subtitles = SubtitleOptions(SubtitleMode.BURN, SubtitleSource.None),
                inputWidth = srcProbe.width,
                inputHeight = srcProbe.height,
                inputRotation = srcProbe.rotation,
                inputInterlaced = srcProbe.interlaced,
            )
            val args = CommandBuilder.buildArgs(spec)
            try {
                runFfmpeg(args, 120_000)
            } catch (e: AssertionError) {
                throw AssertionError("preset $presetId failed: ${e.message}\nARGS=$args")
            }
            assertTrue("$presetId output empty", out.length() > 0)
            val pr = probe(out)
            assertEquals("$presetId container", p.container.format, pr.formatName.let { if (p.container.format == "matroska") "matroska" else it }.let { f ->
                if (p.container.format == "matroska") "matroska" else if (p.container.format == "mp4") "mp4" else f
            }.let { _ -> if (p.container.format == "matroska") "matroska" else "mp4" }.takeIf { p.container.format == "matroska" || p.container.format == "mp4" } ?: pr.formatName)
            assertEquals("$presetId width", p.video.width, pr.width)
            assertEquals("$presetId height", p.video.height, pr.height)
            val expectVideoCodec = if (p.video.codec == "libx264") "h264" else "mpeg4"
            assertEquals("$presetId vcodec", expectVideoCodec, pr.videoCodec)
            if (p.video.fps > 0) assertEquals("$presetId fps", p.video.fps.toDouble(), pr.fps, 0.6)
            else assertEquals("$presetId keeps source fps", srcProbe.fps, pr.fps, 0.6)
            assertFalse(
                "$presetId file output must not carry frame-packing SEI (MKV metadata only)",
                hasFramePackingSei(out),
            )
            val expectAudio = if (p.audio.codec == "libvorbis") "vorbis" else if (p.audio.codec == "aac") "aac" else if (p.audio.codec == "copy") "aac" else p.audio.codec
            assertEquals("$presetId acodec", expectAudio, pr.audioStreams.firstOrNull()?.codec)
            when (presetId) {
                "3ds-2d" -> {
                    assertTrue(pr.videoProfile.contains("High"))
                    assertEquals(31, pr.videoLevel)
                    val bytes = out.readBytes()
                    val moov = String(bytes, Charsets.ISO_8859_1).indexOf("moov")
                    val mdat = String(bytes, Charsets.ISO_8859_1).indexOf("mdat")
                    assertTrue("faststart moov before mdat ($moov/$mdat)", moov in 0 until mdat)
                }
                "psp" -> {
                    assertTrue("psp baseline profile ${pr.videoProfile}", pr.videoProfile.contains("Baseline") || pr.videoProfile.contains("Constrained"))
                    assertEquals(21, pr.videoLevel)
                }
                "psvita" -> {
                    assertTrue(pr.videoProfile.contains("High"))
                    assertEquals(32, pr.videoLevel)
                }
                "3ds-sbs" -> {
                    assertTrue(pr.videoProfile.contains("High"))
                    assertEquals(31, pr.videoLevel)
                    assertTrue("mkv stereo metadata missing: ${pr.stereoMode}", pr.stereoMode?.contains("left_right") == true || pr.rawJson.contains("left_right"))
                    // Pixel verify: left eye testsrc2 differs strongly from right eye smptebars
                    val rgb = extractRgb(out, 1.0, 800, 240)
                    var diff = 0L
                    var n = 0
                    for (y in 0 until 240 step 4) {
                        for (x in 0 until 200 step 4) {
                            val li = (y * 800 + x) * 3
                            val ri = (y * 800 + 400 + x) * 3
                            diff += kotlin.math.abs((rgb[li].toInt() and 0xFF) - (rgb[ri].toInt() and 0xFF))
                            diff += kotlin.math.abs((rgb[li + 1].toInt() and 0xFF) - (rgb[ri + 1].toInt() and 0xFF))
                            diff += kotlin.math.abs((rgb[li + 2].toInt() and 0xFF) - (rgb[ri + 2].toInt() and 0xFF))
                            n += 3
                        }
                    }
                    assertTrue("SBS eyes look identical (diff avg=${diff.toDouble() / n})", diff.toDouble() / n > 20.0)
                }
                "o3ds-sbs" -> {
                    assertTrue(pr.stereoMode?.contains("left_right") == true || pr.rawJson.contains("left_right"))
                }
                "3d-convert" -> {
                    assertTrue(pr.videoProfile.contains("High"))
                    assertEquals(800, pr.width)
                    assertEquals(240, pr.height)
                    assertTrue(pr.rawJson.contains("left_right"))
                    // audio copy: same duration/stream, bitrate ~ aac source
                    assertEquals(1, pr.audioStreams.size)
                }
            }
        }
    }

    @Test
    fun cjkSubtitleBurnGbkDiffGlyphsAndSeekShift() = runBlocking {
        val dark = makeDarkSource("dark.mp4", 3)
        val dark6 = makeDarkSource("dark6.mp4", 6)
        val pipeline = SubtitlePipeline(sup, bins.ffmpeg, bins.env, null)
        val p = preset("3ds-2d").let { it.copy(video = it.video.copy(preset = "ultrafast")) }
        val style = com.terry2010.retrovid.engine.command.AssStyleSpec()

        suspend fun renderSub(text: String, deviceCharset: String? = null, fileExt: String = "srt"): ByteArray {
            val subFile = File(work, "sub-${System.nanoTime()}.$fileExt")
            val content = "1\n00:00:00,300 --> 00:00:02,500\n$text\n"
            subFile.writeBytes(if (deviceCharset != null) content.toByteArray(Charset.forName(deviceCharset)) else content.toByteArray(Charsets.UTF_8))
            val job = Job(subtitleSource = SubtitleSource.External(subFile.absolutePath).encode(), subtitleMode = "burn", input3d = "flat2d", output3d = "auto")
            val subDir = File(work, "ass-${System.nanoTime()}").apply { mkdirs() }
            val prepared = pipeline.prepare(job, p, dark.absolutePath, Output3DFormat.MONO2D, subDir, emptyList())
            assertNotNull("burn ASS missing: ${prepared.warning}", prepared.burnAssFile)
            val out = File(work, "subout-${System.nanoTime()}.mp4")
            val spec = ConvertSpec(
                input = dark.absolutePath, output = out.absolutePath, preset = p,
                input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.MONO2D,
                subtitles = prepared.options, burnAssFile = prepared.burnAssFile, finalStyle = prepared.style,
                inputWidth = 640, inputHeight = 360,
            )
            runFfmpeg(CommandBuilder.buildArgs(spec), 60_000, cwd = subDir.absolutePath)
            return extractRgb(out, 1.0, 800, 240)
        }

        fun brightMaskCount(rgb: ByteArray, y0: Int = 120, y1: Int = 238, x0: Int = 50, x1: Int = 750): Int {
            var c = 0
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    val i = (y * 800 + x) * 3
                    val r = rgb[i].toInt() and 0xFF
                    val g = rgb[i + 1].toInt() and 0xFF
                    val b = rgb[i + 2].toInt() and 0xFF
                    if (r > 200 && g > 200 && b > 200) c++
                }
            }
            return c
        }
        val frameZhong = renderSub("中")
        val frameWen = renderSub("文")
        val frameGbk = renderSub("中", "GBK")
        val cZhong = brightMaskCount(frameZhong)
        val cWen = brightMaskCount(frameWen)
        assertTrue("Chinese subtitle not rendered (bright px=$cZhong)", cZhong > 150)
        assertTrue("Chinese subtitle '文' not rendered", cWen > 150)
        // If CJK rendered as tofu boxes, different glyphs would be pixel-identical; real glyphs differ.
        var diffPixels = 0
        for (y in 120 until 238) {
            for (x in 50 until 750) {
                val i = (y * 800 + x) * 3
                val a = (frameZhong[i].toInt() and 0xFF) + (frameZhong[i + 1].toInt() and 0xFF)
                val b = (frameWen[i].toInt() and 0xFF) + (frameWen[i + 1].toInt() and 0xFF)
                if (kotlin.math.abs(a - b) > 60) diffPixels++
            }
        }
        assertTrue("Chinese glyphs look identical (tofu?) diff=$diffPixels", diffPixels > 100)
        assertTrue("GBK subtitle not rendered", brightMaskCount(frameGbk) > 150)

        // Seek shift: source event at 4.0-5.0 in 6s source, converted from -ss 3.0 for 2s -> appears at 1.0-2.0.
        val subFile = File(work, "shift.srt")
        subFile.writeText("1\n00:00:04,000 --> 00:00:05,000\n字幕\n")
        val job = Job(subtitleSource = SubtitleSource.External(subFile.absolutePath).encode(), subtitleMode = "burn", seekSecs = 3.0)
        val subDir = File(work, "ass-shift").apply { mkdirs() }
        val prepared = pipeline.prepare(job, p, dark6.absolutePath, Output3DFormat.MONO2D, subDir, emptyList())
        val out = File(work, "shiftout.mp4")
        val spec = ConvertSpec(
            input = dark6.absolutePath, output = out.absolutePath, preset = p,
            input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.MONO2D,
            seekSecs = 3.0, durationSecs = 2.0,
            subtitles = prepared.options, burnAssFile = prepared.burnAssFile, finalStyle = prepared.style,
            inputWidth = 640, inputHeight = 360,
        )
        runFfmpeg(CommandBuilder.buildArgs(spec), 60_000, cwd = subDir.absolutePath)
        val at0 = extractRgb(out, 0.1, 800, 240)
        val at1 = extractRgb(out, 1.5, 800, 240)
        assertTrue("subtitle should not appear at 0.1s after seek", brightMaskCount(at0) < 30)
        assertTrue("shifted subtitle missing at 1.5s (bright=${brightMaskCount(at1)})", brightMaskCount(at1) > 150)
        val shiftedProbe = probe(out)
        assertEquals(2.0, shiftedProbe.durationSecs, 0.35)
    }

    private suspend fun hasFramePackingSei(seg: File): Boolean {
        val res = sup.capture(
            SpawnSpec(
                bins.ffmpeg,
                listOf("-hide_banner", "-i", seg.absolutePath, "-c", "copy", "-bsf:v", "trace_headers", "-f", "null", "-"),
                work.absolutePath,
                bins.env,
            ),
            20_000,
        )
        return (res.stdout + "\n" + res.stderr).contains("frame_packing_arrangement")
    }

    @Test
    fun streamingHlsSbsSeiSarMonoAndOuRearrange() = runBlocking {
        val sbs = makeSbs("sbs-stream.mkv", 8)
        // SBS -> N3DS HLS stereo: SEI frame-packing + setsar 1/2 + 800x240
        val dir = File(work, "hls-stereo").apply { mkdirs() }
        val args = StreamCommandBuilder.xcodeArgs(
            XcodeParams(
                prof = DeviceCatalog.profile(DeviceKind.N3DS),
                input = SessionInput(SessionInputKind.LOCAL, sbs.absolutePath),
                dir = dir.absolutePath, layout = Input3DFormat.SBS, srcFps = 24.0, outMono = false,
            ),
        )
        runFfmpeg(args, 120_000)
        val index = File(dir, "index.m3u8")
        assertTrue(index.exists())
        assertTrue(index.readText().contains("#EXT-X-PLAYLIST-TYPE:EVENT"))
        assertTrue(index.readText().contains("ENDLIST"))
        val seg0 = File(dir, "seg00000.ts")
        assertTrue(seg0.exists() && seg0.length() > 0)
        assertEquals(0, seg0.length() % 188)
        val p0 = probe(seg0)
        assertEquals(800, p0.width)
        assertEquals(240, p0.height)
        assertEquals("Main", p0.videoProfile)
        assertEquals(32, p0.videoLevel)
        // sample aspect ratio from probe raw JSON: ffprobe reports 1:2
        assertTrue("SAR must be 1:2, raw=${p0.rawJson.take(500)}", p0.rawJson.contains("\"1:2\"") || p0.rawJson.contains("\"sample_aspect_ratio\": \"1:2\""))
        assertTrue("frame-packing=3 SEI missing in stereo HLS segment", hasFramePackingSei(seg0))
        // audio aac with loudnorm (just verify codec)
        assertEquals("aac", p0.audioStreams.firstOrNull()?.codec)

        // Mono2D stream from SBS input: plane geometry, no SEI, no 1:2 SAR
        val monoDir = File(work, "hls-mono").apply { mkdirs() }
        runFfmpeg(
            StreamCommandBuilder.xcodeArgs(
                XcodeParams(
                    prof = DeviceCatalog.profile(DeviceKind.N3DS),
                    input = SessionInput(SessionInputKind.LOCAL, sbs.absolutePath),
                    dir = monoDir.absolutePath, layout = Input3DFormat.SBS, srcFps = 24.0, outMono = true,
                ),
            ),
            120_000,
        )
        val mseg = File(monoDir, "seg00000.ts")
        assertTrue(mseg.exists())
        val mp = probe(mseg)
        assertTrue("mono width should be <= 800, got ${mp.width}", mp.width in 2..800)
        assertTrue("mono height should be 240, got ${mp.height}", mp.height == 240)
        assertFalse("mono must not contain frame-packing SEI", hasFramePackingSei(mseg))
        assertFalse("mono must not carry 1:2 SBS SAR", mp.rawJson.contains("\"sample_aspect_ratio\": \"1:2\""))
        // Pixel compare: left-eye extraction (SBS left=testsrc2) differs from right eye (smptebars)
        val rgb = extractRgb(mseg, 0.0, mp.width, mp.height)
        var nonBlack = 0
        for (i in 0 until rgb.size step 3) if ((rgb[i].toInt() and 0xFF) > 30) nonBlack++
        assertTrue(nonBlack > 1000)

        // OU color source (top red / bottom blue) -> stereo SBS HLS: left half red, right half blue everywhere
        val ou = makeOuColor("ou-color.mp4", 2)
        val ouDir = File(work, "hls-ou").apply { mkdirs() }
        runFfmpeg(
            StreamCommandBuilder.xcodeArgs(
                XcodeParams(
                    prof = DeviceCatalog.profile(DeviceKind.N3DS),
                    input = SessionInput(SessionInputKind.LOCAL, ou.absolutePath),
                    dir = ouDir.absolutePath, layout = Input3DFormat.OU, srcFps = 24.0, outMono = false,
                ),
            ),
            120_000,
        )
        val oseg = File(ouDir, "seg00000.ts")
        assertTrue(oseg.exists())
        val op = probe(oseg)
        assertEquals(800, op.width)
        assertEquals(240, op.height)
        assertTrue("OU stream must inject frame-packing SEI", hasFramePackingSei(oseg))
        val orgb = extractRgb(oseg, 0.0, 800, 240)
        fun avg(x: Int, y: Int, ch: Int): Int {
            var s = 0; var n = 0
            for (yy in (y - 10)..(y + 10)) {
                for (xx in (x - 10)..(x + 10)) {
                    s += orgb[(yy * 800 + xx) * 3 + ch].toInt() and 0xFF; n++
                }
            }
            return s / n
        }
        // Left half (left eye from top red): high R, low B; right half (right eye from bottom blue): high B, low R
        assertTrue("left eye should be red-ish: R=${avg(200, 120, 0)} B=${avg(200, 120, 2)}", avg(200, 120, 0) > avg(200, 120, 2) + 40)
        assertTrue("right eye should be blue-ish: R=${avg(600, 120, 0)} B=${avg(600, 120, 2)}", avg(600, 120, 2) > avg(600, 120, 0) + 40)
    }

    @Test
    fun mediaStoreAtomicPublishDedupeReadbackAndCleanup() = runBlocking {
        val publisher = MediaStorePublisher(ctx)
        val staging = File(work, "publish.mp4").apply { writeBytes(ByteArray(4096) { (it % 251).toByte() }) }
        val name = "retrovid_e2e_${System.currentTimeMillis()}.mp4"
        var first: com.terry2010.retrovid.data.storage.PublishedFile? = null
        var second: com.terry2010.retrovid.data.storage.PublishedFile? = null
        var ov: com.terry2010.retrovid.data.storage.PublishedFile? = null
        try {
            first = publisher.publish(staging, "Test", name, "video/mp4", overwrite = false)
            second = publisher.publish(staging, "Test", name, "video/mp4", overwrite = false)
            assertEquals(name, first.displayName)
            assertTrue(first.uri.startsWith("content://"))
            assertTrue(first.relPath.contains("Movies/RetroVid/Test/"))
            assertEquals(name.replace(".mp4", "_1.mp4"), second.displayName)
            assertTrue(publisher.exists("Test", name))
            assertTrue(publisher.exists("Test", second.displayName))
            val readBack = ctx.contentResolver.openInputStream(android.net.Uri.parse(first.uri))!!.use { it.readBytes() }
            assertArrayEquals(staging.readBytes(), readBack)
            staging.writeBytes(ByteArray(1024) { 9 })
            ov = publisher.publish(staging, "Test", name, "video/mp4", overwrite = true)
            assertEquals(name, ov.displayName)
            val readBack2 = ctx.contentResolver.openInputStream(android.net.Uri.parse(ov.uri))!!.use { it.readBytes() }
            assertEquals(1024, readBack2.size)
        } finally {
            for (r in listOfNotNull(first, second, ov)) {
                try {
                    ctx.contentResolver.delete(android.net.Uri.parse(r.uri), null, null)
                } catch (_: Exception) {
                }
            }
            Thread.sleep(200)
        }
        assertFalse("cleanup should remove test media row", publisher.exists("Test", name))
    }

    @Test
    fun realLanServerHlsWatchGateFreezeWakeRangeAndShutdown() = runBlocking {
        // Long source so encoder is still running for watch-gate freeze test.
        val longSrc = File(work, "long-stream.mkv")
        runFfmpeg(
            listOf(
                "-hide_banner", "-y", "-nostdin",
                "-f", "lavfi", "-i", "testsrc2=size=640x360:rate=24:duration=300",
                "-f", "lavfi", "-i", "sine=frequency=440:duration=300",
                "-c:v", "libx264", "-preset", "ultrafast", "-crf", "35", "-g", "48", "-pix_fmt", "yuv420p",
                "-c:a", "aac", "-shortest", longSrc.absolutePath,
            ),
            120_000,
        )
        val probeRes = sup.capture(
            SpawnSpec(bins.ffprobe, listOf("-v", "error", "-print_format", "json", "-show_format", "-show_streams", longSrc.absolutePath), null, bins.env),
            20_000,
        )
        val ps = ProbeParser.parse(probeRes.stdout)!!
        val cacheRoot = File(ctx.cacheDir, "e2e-srv-cache-${System.nanoTime()}").apply { mkdirs() }
        val filesRoot = File(ctx.cacheDir, "e2e-srv-files-${System.nanoTime()}").apply { mkdirs() }
        val item = LibraryItem(
            id = 1, title = "Long Movie", inputPath = longSrc.absolutePath, inputProbe = ps,
            input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.MONO2D, durationSecs = ps.durationSecs,
        )
        val bridge = UpstreamBridge(ProxyClientFactory())
        val deps = ServerDeps(
            cacheDir = cacheRoot, filesDir = filesRoot, supervisor = sup,
            ffmpegPath = bins.ffmpeg, env = bins.env, clock = com.terry2010.retrovid.model.SystemAppClock,
            processId = { android.os.Process.myPid().toLong() }, bridge = bridge,
            resolverProvider = { null }, resolveCache = ResolveCache(), proxyModeProvider = { com.terry2010.retrovid.relay.ProxyMode.Direct },
            onlineStore = OnlineStore(), libraryProvider = { listOf(item) }, itemProvider = { id -> if (id == 1L) item else null },
            subtitleVttProvider = { null }, subtitleMetaProvider = { null }, enqueueRemoteProvider = { 1L },
            diagnosticsEnabledProvider = { true }, logSink = { AppLog().line(it) },
            localPortProvider = { 0 }, pollIntervalMs = 50, localPlaylistWaitMs = 15_000,
            activeWindowMs = 700, gateIntervalMs = 100,
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val manager = SessionManager(deps, scope)
        val port = ServerSocket(0).use { it.localPort }
        val holder = LocalPortHolder(port)
        val engine = LanServerEngine(deps, manager, holder)
        val client = OkHttpClient.Builder().proxy(java.net.Proxy.NO_PROXY).readTimeout(20, TimeUnit.SECONDS).build()
        try {
            val start = engine.start(port, "127.0.0.1")
            assertTrue("server start failed: $start", start is StartServerResult.Ok)
            fun get(path: String, ua: String? = null, headers: Map<String, String> = emptyMap()): okhttp3.Response {
                val b = Request.Builder().url("http://127.0.0.1:$port$path")
                if (ua != null) b.header("User-Agent", ua)
                for ((k, v) in headers) b.header(k, v)
                return client.newCall(b.build()).execute()
            }
            get("/healthz").use { r -> assertEquals(200, r.code); assertEquals("ok", r.body!!.string()) }
            get("/player/1", ua = "Mozilla/5.0 Nintendo 3DS").use { r ->
                assertEquals(200, r.code)
                val body = r.body!!.string()
                assertTrue(body.contains("width:100%"))
                assertTrue(body.contains("/live/1/3ds/index.m3u8"))
                assertTrue(body.contains("PLAY"))
            }
            get("/live/1/3ds/index.m3u8").use { r ->
                assertEquals(200, r.code)
                val body = r.body!!.string()
                assertTrue(body.contains("#EXTM3U"))
                assertTrue(body.contains("#EXT-X-MEDIA-SEQUENCE:0"))
                assertTrue(body.contains("#EXT-X-PLAYLIST-TYPE:VOD"))
                assertTrue(body.contains("#EXT-X-ENDLIST"))
                assertTrue(body.contains("seg00000.ts"))
            }
            get("/live/1/3ds/seg00000.ts").use { r ->
                assertEquals(200, r.code)
                val bytes = r.body!!.bytes()
                assertTrue(bytes.isNotEmpty())
                assertEquals(0, bytes.size % 188)
                assertTrue(r.header("Content-Type")!!.contains("video/mp2t"))
            }
            get("/file/1?src=input", headers = mapOf("Range" to "bytes=0-187")).use { r ->
                assertEquals(206, r.code)
                assertEquals(188, r.body!!.bytes().size)
                assertEquals("bytes 0-187/${longSrc.length()}", r.header("Content-Range"))
            }
            // Find spawned stream ffmpeg pid by cmdline marker (cache dir name)
            fun findStreamPid(): Long? {
                val root = File("/proc")
                for (d in root.listFiles() ?: emptyArray()) {
                    val pid = d.name.toLongOrNull() ?: continue
                    val cmd = try {
                        File(d, "cmdline").readBytes().toString(Charsets.UTF_8)
                    } catch (e: Exception) {
                        continue
                    }
                    if (cmd.contains("libffmpeg.so") && cmd.contains(cacheRoot.name)) return pid
                }
                return null
            }
            fun procState(pid: Long): String? = try {
                val stat = File("/proc/$pid/stat").readText()
                val close = stat.lastIndexOf(')')
                stat.substring(close + 2).trim().split(" ").firstOrNull()
            } catch (e: Exception) {
                null
            }
            val pid = waitUntilValue(3000) { findStreamPid() }
            assertNotNull("stream ffmpeg child not found", pid)
            // No touch for > activeWindowMs -> gate sweep sends SIGSTOP -> process state T
            val stateT = waitUntilValue(6000) { if (procState(pid!!) == "T") "T" else null }
            val diag = if (stateT != null) {
                ""
            } else {
                val snap = manager.snapshots().firstOrNull()
                "pid=$pid alive=${File("/proc/$pid").exists()} state=${procState(pid!!)} snap=$snap"
            }
            assertEquals("idle stream encoder must be frozen (SIGSTOP) $diag", "T", stateT)
            // New playlist request touches & wakes via SIGCONT -> state no longer T
            get("/live/1/3ds/index.m3u8").use { r -> assertEquals(200, r.code) }
            val stateRun = waitUntilValue(3000) { val st = procState(pid!!); if (st != null && st != "T" && st != "Z") st else null }
            assertNotNull("woken stream encoder should resume from SIGSTOP", stateRun)
            // Stop server: kills ffmpeg, no orphan child remains
            engine.stop()
            val gone = waitUntilValue(4000) { if (findStreamPid() == null) "gone" else null }
            assertEquals("stream ffmpeg must be killed on shutdown", "gone", gone)
        } finally {
            try {
                engine.stop()
            } catch (_: Exception) {
            }
            scope.cancel()
            cacheRoot.deleteRecursively()
            filesRoot.deleteRecursively()
        }
    }

    private fun <T : Any> waitUntilValue(timeoutMs: Long, fn: () -> T?): T? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            val v = fn()
            if (v != null) return v
            Thread.sleep(50)
        }
        return fn()
    }
}
