package com.terry2010.retrovid.engine.command

import com.terry2010.retrovid.engine.preset.PresetToml
import com.terry2010.retrovid.model.AudioSpec
import com.terry2010.retrovid.model.ContainerSpec
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.PresetLoadResult
import com.terry2010.retrovid.model.SubtitleMode
import com.terry2010.retrovid.model.SubtitleSource
import com.terry2010.retrovid.model.SubtitleSpec
import com.terry2010.retrovid.model.VideoSpec
import com.terry2010.retrovid.model.allowedOutput3dFormats
import com.terry2010.retrovid.model.resolveOutput3d
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CommandBuilderTest {
    private fun preset(id: String): Preset {
        val f = File("../../app/src/main/assets/presets/$id.toml")
        return (PresetToml.parse(f.readText()) as PresetLoadResult.Ok).preset
    }

    private fun argsOf(
        presetId: String,
        input3d: Input3DFormat = Input3DFormat.FLAT_2D,
        output3d: Output3DFormat = Output3DFormat.AUTO,
        input: String = "/tmp/in.mkv",
        audioInput: String? = null,
        seek: Double? = null,
        duration: Double? = null,
        subtitles: SubtitleOptions = SubtitleOptions(SubtitleMode.BURN, SubtitleSource.None),
        burnAss: String? = null,
        muxAss: String? = null,
        audioTrack: Int? = null,
        width: Int = 0,
        height: Int = 0,
        rotation: Int = 0,
        interlaced: Boolean = false,
        output: String = "/tmp/out.part",
    ): List<String> {
        val p = preset(presetId)
        val out = output3d.resolve(p.meta.requiresSbs)
        val spec =
            ConvertSpec(
                input = input,
                audioInput = audioInput,
                output = output,
                preset = p,
                audioTrack = audioTrack,
                input3d = input3d,
                output3d = out,
                seekSecs = seek,
                durationSecs = duration,
                subtitles = subtitles,
                burnAssFile = burnAss,
                muxAssFile = muxAss,
                inputWidth = width,
                inputHeight = height,
                inputRotation = rotation,
                inputInterlaced = interlaced,
            )
        return CommandBuilder.buildArgs(spec)
    }

    private fun List<String>.valueAfter(flag: String): String? {
        val i = indexOf(flag)
        return if (i >= 0 && i + 1 < size) this[i + 1] else null
    }

    private fun List<String>.indexAfter(flag: String): Int = indexOf(flag)

    @Test
    fun threeDsSbsStereoChainGoldens() {
        val args =
            argsOf(
                "3ds-sbs",
                input3d = Input3DFormat.SBS,
                output3d = Output3DFormat.SBS,
                width = 1920,
                height = 1080,
            )
        assertEquals("-progress", args[args.indexOf("-progress")])
        assertEquals("pipe:1", args.valueAfter("-progress"))
        assertTrue(args.containsAll(listOf("-hide_banner", "-y", "-nostats")))
        val fc = args.valueAfter("-filter_complex")!!
        assertTrue(fc.startsWith("[0:V]split=2[l0][r0];"))
        assertTrue(fc.contains("pad=400:240"))
        assertTrue(fc.contains("format=yuv420p,setsar=1"))
        assertTrue(fc.contains("[Leye_raw][Reye_raw]hstack,format=yuv420p,setsar=1,sidedata=mode=delete:type=STEREO3D[v]"))
        assertTrue(fc.contains("zscale=w="))
        assertTrue(fc.contains("min=bt709:m=bt709"))
        assertFalse(fc.contains("setsar=1/2"))
        assertFalse(args.toString().contains("frame-packing"))
        assertFalse(args.any { it == "-stereo_mode" })
        assertEquals("[v]", args.valueAfter("-map"))
        val maps = args.indices.filter { args[it] == "-map" }.map { args[it + 1] }
        assertEquals(listOf("[v]", "0:a?", "-0:s"), maps)
        assertEquals("libx264", args.valueAfter("-c:v"))
        assertEquals("slow", args.valueAfter("-preset"))
        assertEquals("16", args.valueAfter("-crf"))
        assertEquals("high", args.valueAfter("-profile:v"))
        assertEquals("3.1", args.valueAfter("-level"))
        assertEquals("yuv420p", args.valueAfter("-pix_fmt"))
        assertEquals("24", args.valueAfter("-r"))
        assertEquals("bt709", args.valueAfter("-color_primaries"))
        assertEquals("bt709", args.valueAfter("-color_trc"))
        assertEquals("bt709", args.valueAfter("-colorspace"))
        assertEquals("aq-mode=3:aq-strength=1.0:qcomp=0.65:ref=4:bframes=4:no-fast-pskip=1", args.valueAfter("-x264-params"))
        assertEquals("aformat=channel_layouts=stereo:sample_rates=48000,loudnorm=I=-14:TP=-1.5:LRA=11", args.valueAfter("-af"))
        assertEquals("libvorbis", args.valueAfter("-c:a"))
        assertEquals("128k", args.valueAfter("-b:a"))
        assertEquals("48000", args.valueAfter("-ar"))
        assertEquals("2", args.valueAfter("-ac"))
        assertEquals("stereo_mode=left_right", args.valueAfter("-metadata:s:v:0"))
        assertEquals("matroska", args.valueAfter("-f"))
        assertEquals("/tmp/out.part", args.last())
    }

    @Test
    fun threeDs2dSimpleVfAndZimgReplacement() {
        val args = argsOf("3ds-2d", width = 1920, height = 1080)
        assertFalse(args.contains("-filter_complex"))
        val maps = args.indices.filter { args[it] == "-map" }.map { args[it + 1] }
        assertEquals(listOf("0:V:0", "0:a?", "-0:s"), maps)
        val vf = args.valueAfter("-vf")!!
        assertFalse(vf.contains("scale=800:240:force_original_aspect_ratio"))
        assertTrue(vf.contains("zscale=w=426:h=240:filter=spline36"))
        assertTrue(vf.contains("min=bt709:m=bt709"))
        assertTrue(vf.contains("pad=800:240"))
        assertEquals("faststart", args.valueAfter("-movflags"))
        assertEquals("mp4", args.valueAfter("-f"))

        // Unknown input dims -> legacy swscale chain
        val legacy = argsOf("3ds-2d")
        assertTrue(
            legacy.valueAfter("-vf")!!.contains("scale=800:240:force_original_aspect_ratio=decrease:force_divisible_by=2,pad=800:240"),
        )
        // Odd input dims cropped even before zimg
        val odd = argsOf("3ds-2d", width = 1919, height = 1079)
        assertTrue(odd.valueAfter("-vf")!!.startsWith("crop=w=1918:h=1078,"))
        // Rotation 90 swaps dims for budget
        val rot = argsOf("3ds-2d", width = 1080, height = 1920, rotation = 90)
        assertTrue(rot.valueAfter("-vf")!!.contains("min=bt709:m=bt709"))
    }

    @Test
    fun mpeg4UsesQscaleAndNoPreset() {
        val args = argsOf("o3ds-sbs", input3d = Input3DFormat.SBS, output3d = Output3DFormat.SBS, width = 1280, height = 720)
        assertEquals("mpeg4", args.valueAfter("-c:v"))
        assertEquals("5", args.valueAfter("-q:v"))
        assertFalse(args.contains("-crf"))
        assertFalse(args.contains("-preset"))
        assertEquals("24", args.valueAfter("-r"))
        assertEquals("libvorbis", args.valueAfter("-c:a"))
        val fc = args.valueAfter("-filter_complex")!!
        assertTrue(fc.contains("pad=200:240"))
        assertEquals("stereo_mode=left_right", args.valueAfter("-metadata:s:v:0"))
    }

    @Test
    fun converterPresetCopiesAudioAndKeepsResolution() {
        val args =
            argsOf("3d-convert", input3d = Input3DFormat.SBS, output3d = Output3DFormat.SBS, audioTrack = 1, width = 1920, height = 1080)
        assertEquals("copy", args.valueAfter("-c:a"))
        assertFalse(args.contains("-af"))
        assertFalse(args.contains("-b:a"))
        assertFalse(args.contains("-ar"))
        assertFalse(args.contains("-ac"))
        assertFalse(args.contains("-r"))
        val maps = args.indices.filter { args[it] == "-map" }.map { args[it + 1] }
        assertEquals(listOf("[v]", "0:a:1", "-0:s"), maps)
        assertEquals("matroska", args.valueAfter("-f"))
    }

    @Test
    fun seekAppliesPerInputAndDualAudioMap() {
        val single = argsOf("3ds-2d", seek = 12.5, audioTrack = 2)
        val ssIdx = single.indexOf("-ss")
        assertEquals("12.500", single[ssIdx + 1])
        assertEquals("-i", single[ssIdx + 2])
        assertEquals(1, single.count { it == "-ss" })
        val singleMaps = single.indices.filter { single[it] == "-map" }.map { single[it + 1] }
        assertEquals(listOf("0:V:0", "0:a:2", "-0:s"), singleMaps)
        assertFalse(singleMaps.any { it == "0:a:2?" })

        val dual = argsOf("3ds-2d", audioInput = "/tmp/a.m4a", seek = 30.0, duration = 10.0)
        assertEquals(2, dual.count { it == "-ss" })
        val firstSs = dual.indexOf("-ss")
        val secondSs = dual.indices.first { dual[it] == "-ss" && it > firstSs }
        val i1 = dual.indexOf("-i")
        val i2 = dual.indices.first { dual[it] == "-i" && it > i1 }
        assertTrue(firstSs < i1 && i1 < secondSs && secondSs < i2)
        assertEquals("30.000", dual[firstSs + 1])
        assertEquals("30.000", dual[secondSs + 1])
        val dualMaps = dual.indices.filter { dual[it] == "-map" }.map { dual[it + 1] }
        assertTrue(dualMaps.contains("1:a?"))
        val tIdx = dual.indexOf("-t")
        assertTrue(tIdx > i2)
        assertEquals("10.000", dual[tIdx + 1])
    }

    @Test
    fun externalMuxSubtitleIndexHandlesDualInput() {
        val withAudio =
            argsOf(
                "3ds-2d",
                audioInput = "/tmp/a.m4a",
                subtitles = SubtitleOptions(SubtitleMode.MUX, SubtitleSource.External("/tmp/sub.srt")),
                muxAss = "/tmp/mux_1.ass",
            )
        val maps = withAudio.indices.filter { withAudio[it] == "-map" }.map { withAudio[it + 1] }
        assertEquals(listOf("0:V:0", "1:a?", "2:s:0"), maps)
        assertEquals("mov_text", withAudio.valueAfter("-c:s"))
        val iCount = withAudio.count { it == "-i" }
        assertEquals(3, iCount)

        val noAudio =
            argsOf(
                "3ds-2d",
                subtitles = SubtitleOptions(SubtitleMode.MUX, SubtitleSource.External("/tmp/sub.srt")),
            )
        val maps2 = noAudio.indices.filter { noAudio[it] == "-map" }.map { noAudio[it + 1] }
        assertEquals(listOf("0:V:0", "0:a?", "1:s:0"), maps2)
        val noAudioSecondInput = noAudio.indices.filter { noAudio[it] == "-i" }[1] + 1
        assertEquals("/tmp/sub.srt", noAudio[noAudioSecondInput])
        // mp4 container always maps external mux to mov_text
        assertEquals("mov_text", noAudio.valueAfter("-c:s"))
        val mkvRaw =
            argsOf(
                "psvita",
                subtitles = SubtitleOptions(SubtitleMode.MUX, SubtitleSource.External("/tmp/sub.srt")),
            )
        assertEquals("srt", mkvRaw.valueAfter("-c:s"))
        val mkvRawAss =
            argsOf(
                "psvita",
                subtitles = SubtitleOptions(SubtitleMode.MUX, SubtitleSource.External("/tmp/sub.ass")),
            )
        assertEquals("ass", mkvRawAss.valueAfter("-c:s"))
    }

    @Test
    fun embeddedMuxMapsTrackAndNoSecondInput() {
        val mkv =
            argsOf(
                "psvita",
                subtitles = SubtitleOptions(SubtitleMode.MUX, SubtitleSource.Embedded(1)),
            )
        val maps = mkv.indices.filter { mkv[it] == "-map" }.map { mkv[it + 1] }
        assertEquals(listOf("0:V:0", "0:a?", "0:s:1"), maps)
        assertEquals("ass", mkv.valueAfter("-c:s"))
        assertEquals(1, mkv.count { it == "-i" })
        val mp4 =
            argsOf(
                "3ds-2d",
                subtitles = SubtitleOptions(SubtitleMode.MUX, SubtitleSource.External("/tmp/e.ass")),
                muxAss = "/tmp/mux_2.ass",
            )
        assertEquals("mov_text", mp4.valueAfter("-c:s"))
        val mkvAss =
            argsOf(
                "psvita",
                subtitles = SubtitleOptions(SubtitleMode.MUX, SubtitleSource.External("/tmp/e.srt")),
                muxAss = "/tmp/mux_3.ass",
            )
        assertEquals("ass", mkvAss.valueAfter("-c:s"))
    }

    @Test
    fun burnSubtitlesUsesBareEscapedFilename() {
        val args =
            argsOf(
                "3ds-2d",
                subtitles = SubtitleOptions(SubtitleMode.BURN, SubtitleSource.External("/tmp/sub.srt")),
                burnAss = "/tmp/work/burn_42.ass",
            )
        val vf = args.valueAfter("-vf")!!
        assertTrue(vf.contains(",subtitles='burn_42.ass'"))
        assertTrue(vf.endsWith(",sidedata=mode=delete:type=STEREO3D"))
        assertFalse(vf.contains("/tmp/work"))
        assertFalse(args.contains("-force_style"))
        // simple vf with no preset vf and burn only
        val emptyPreset =
            Preset(
                video = VideoSpec(vf = null),
                audio = AudioSpec(loudnorm = false),
                container = ContainerSpec(format = "mp4", extension = "mp4"),
                subtitle = SubtitleSpec(),
            )
        val a2 =
            CommandBuilder.buildArgs(
                ConvertSpec(
                    input = "/x",
                    output = "/o",
                    preset = emptyPreset,
                    subtitles = SubtitleOptions(SubtitleMode.BURN, SubtitleSource.External("/s.srt")),
                    burnAssFile = "/w/a:b.ass",
                ),
            )
        assertTrue(a2.valueAfter("-vf")!!.startsWith("subtitles='a\\:b.ass'"))
    }

    @Test
    fun templateNormalizesLowercasePadAndInterlacedPrefix() {
        val legacyPreset =
            preset("3ds-sbs").copy(
                video =
                    preset("3ds-sbs").video.copy(
                        filterComplex = "[0:v]{SPLIT_TO_EYES};[Leye_raw][Reye_raw]hstack,format=yuv420p,setsar=1{SUBS}[v]",
                        x264Params = null,
                    ),
            )
        val args =
            CommandBuilder.buildArgs(
                ConvertSpec(
                    input = "/tmp/in.mkv",
                    output = "/tmp/out.part",
                    preset = legacyPreset,
                    input3d = Input3DFormat.SBS,
                    output3d = Output3DFormat.SBS,
                    inputWidth = 1600,
                    inputHeight = 240,
                    inputInterlaced = true,
                ),
            )
        val fc = args.valueAfter("-filter_complex")!!
        assertTrue(fc.startsWith("[0:V]yadif[deint];[deint]"))
        assertFalse(fc.contains("[0:v]"))
        assertFalse(fc.contains("{SPLIT_TO_EYES}"))
        assertFalse(fc.contains("{SUBS}"))
        assertTrue(fc.contains("[Leye_raw][Reye_raw]hstack,format=yuv420p,setsar=1,sidedata=mode=delete:type=STEREO3D[v]"))
        // simple vf interlaced prefixes yadif
        val simple = argsOf("3ds-2d", interlaced = true)
        assertTrue(simple.valueAfter("-vf")!!.startsWith("yadif,"))
    }

    @Test
    fun threeDInputVariantsChainsAndMetadata() {
        val ou = argsOf("3ds-sbs", input3d = Input3DFormat.OU, output3d = Output3DFormat.SBS, width = 1280, height = 720)
        val fc = ou.valueAfter("-filter_complex")!!
        assertTrue(fc.contains("[t0]crop=iw:ih/2:0:0"))
        assertTrue(fc.contains("[b0]crop=iw:ih/2:0:ih/2"))
        assertTrue(fc.contains("pad=400:240"))

        val mono = argsOf("psp", input3d = Input3DFormat.SBS, output3d = Output3DFormat.MONO2D, width = 1280, height = 720)
        val mfc = mono.valueAfter("-filter_complex")!!
        assertTrue(mfc.startsWith("[0:V]crop=iw/2:ih:0:0,"))
        assertFalse(mfc.contains("hstack"))
        assertFalse(mono.toString().contains("stereo_mode="))
        assertTrue(mono.valueAfter("-vf") == null)
        val maps = mono.indices.filter { mono[it] == "-map" }.map { mono[it + 1] }
        assertEquals("[v]", maps[0])

        val hsbsMono = argsOf("psp", input3d = Input3DFormat.SBS_HALF, output3d = Output3DFormat.MONO2D)
        assertTrue(hsbsMono.valueAfter("-filter_complex")!!.startsWith("[0:V]crop=iw/2:ih:0:0,scale=iw*2:ih,"))

        val reversed = argsOf("3ds-sbs", input3d = Input3DFormat.SBS_REVERSED, output3d = Output3DFormat.SBS, width = 1600, height = 240)
        val rfc = reversed.valueAfter("-filter_complex")!!
        val lIdx = rfc.indexOf("[l0]crop=iw/2:ih:0:0")
        val rIdx = rfc.indexOf("[r0]crop=iw/2:ih:iw/2:0")
        assertTrue(lIdx < rfc.indexOf("[Reye_raw]"))
        assertTrue(rIdx < rfc.indexOf("[Leye_raw]"))
        assertEquals(
            "stereo_mode=right_left",
            argsOf(
                "3ds-sbs",
                input3d = Input3DFormat.SBS_REVERSED,
                output3d = Output3DFormat.SBS_REVERSED,
                width = 1600,
                height = 240,
            ).valueAfter("-metadata:s:v:0"),
        )

        val ana = argsOf("3ds-sbs", input3d = Input3DFormat.ANAGLYPH_RED_CYAN, output3d = Output3DFormat.SBS, width = 1600, height = 240)
        val afc = ana.valueAfter("-filter_complex")!!
        assertTrue(afc.contains("colorchannelmixer"))
        assertTrue(afc.contains("format=gray"))

        val inter = argsOf("3ds-sbs", input3d = Input3DFormat.INTERLEAVE_ROWS, output3d = Output3DFormat.SBS, width = 1600, height = 240)
        val ifc = inter.valueAfter("-filter_complex")!!
        assertTrue(ifc.startsWith("[0:V]stereo3d=irl:sbsl,split=2"))
        assertTrue(ifc.contains("scale=iw:ih*2"))

        val ouOut = argsOf("3ds-sbs", input3d = Input3DFormat.SBS, output3d = Output3DFormat.OU_HALF, width = 1600, height = 480)
        val ofc = ouOut.valueAfter("-filter_complex")!!
        assertTrue(ofc.contains("[Leye_raw][Reye_raw]vstack,scale=iw:ih/2:force_divisible_by=2"))
        assertEquals("stereo_mode=top_bottom", ouOut.valueAfter("-metadata:s:v:0"))

        val flatOnSbsPreset = argsOf("3ds-sbs", input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.SBS, width = 1920, height = 1080)
        val ffc = flatOnSbsPreset.valueAfter("-filter_complex")!!
        assertTrue(ffc.startsWith("[0:V]"))
        assertFalse(ffc.contains("split=2"))
        assertTrue(ffc.contains("pad=800:240"))
        assertFalse("flat 2D input must never carry 3D metadata", flatOnSbsPreset.contains("-metadata:s:v:0"))
    }

    @Test
    fun outputFormatOptionsAreLinkedAndDeduplicatedByPreset() {
        val sbsPreset = allowedOutput3dFormats(true, "3ds-sbs")
        assertEquals(listOf(Output3DFormat.SBS, Output3DFormat.MONO2D), sbsPreset)
        assertFalse(sbsPreset.contains(Output3DFormat.AUTO))
        assertEquals(listOf(Output3DFormat.MONO2D), allowedOutput3dFormats(false, "psp"))
        val convertPreset = allowedOutput3dFormats(true, "3d-convert")
        assertEquals(Output3DFormat.ALL.count { it != Output3DFormat.AUTO }, convertPreset.size)
        assertEquals(convertPreset.size, convertPreset.distinct().size)
        assertFalse(convertPreset.contains(Output3DFormat.AUTO))
    }

    @Test
    fun flat2dInputIsNeverForcedInto3dOutput() {
        assertEquals(Output3DFormat.MONO2D, resolveOutput3d(true, Input3DFormat.FLAT_2D, Output3DFormat.AUTO))
        assertEquals(Output3DFormat.MONO2D, resolveOutput3d(true, Input3DFormat.FLAT_2D, Output3DFormat.SBS))
        assertEquals(Output3DFormat.MONO2D, resolveOutput3d(false, Input3DFormat.FLAT_2D, Output3DFormat.AUTO))
        assertEquals(Output3DFormat.SBS, resolveOutput3d(true, Input3DFormat.SBS_HALF, Output3DFormat.AUTO))
        assertEquals(Output3DFormat.MONO2D, resolveOutput3d(false, Input3DFormat.SBS, Output3DFormat.AUTO))
    }

    @Test
    fun frameFlagValuePairsStayAdjacent() {
        val args = argsOf("3ds-sbs", input3d = Input3DFormat.SBS, output3d = Output3DFormat.SBS, width = 800, height = 240)
        val flagOnly = setOf("-hide_banner", "-y", "-nostats")
        for (i in args.indices) {
            val a = args[i]
            if (a.startsWith("-") && a !in flagOnly && a != "-0:s") {
                // every option-value pair must be adjacent
                assertTrue("dangling flag $a at $i", i + 1 < args.size)
                assertFalse(
                    "value looks like flag: $a -> ${args[i + 1]}",
                    args[i + 1].startsWith("-") && args[i + 1] != "-0:s" && a != "-map",
                )
            }
        }
        val tmp =
            CommandBuilder.buildArgs(
                ConvertSpec(
                    input = "/tmp/x",
                    output = "/tmp/y.part",
                    preset =
                        Preset(
                            video = VideoSpec(vf = ""),
                            audio = AudioSpec(loudnorm = false),
                            container = ContainerSpec(format = "mp4", extension = "mp4"),
                        ),
                    input3d = Input3DFormat.FLAT_2D,
                    output3d = Output3DFormat.MONO2D,
                ),
            )
        assertEquals("/tmp/y.part", tmp.last())
        assertEquals("mp4", tmp.valueAfter("-f"))
        // explicit -f adjacent to format before output
        val fIdx = tmp.indexOf("-f")
        assertEquals("/tmp/y.part", tmp[fIdx + 2])
    }

    @Test
    fun loudnormAformatLayoutsAndNoLoudnorm() {
        val preset =
            Preset(
                video = VideoSpec(vf = null),
                audio = AudioSpec(codec = "aac", bitrate = "96k", sampleRate = 44100, channels = 1, loudnorm = true),
                container = ContainerSpec(format = "mp4", extension = "mp4"),
            )
        val args =
            CommandBuilder.buildArgs(
                ConvertSpec(
                    input = "/i",
                    output = "/o",
                    preset = preset,
                    input3d = Input3DFormat.FLAT_2D,
                    output3d = Output3DFormat.MONO2D,
                ),
            )
        assertEquals("aformat=channel_layouts=mono:sample_rates=44100,loudnorm=I=-14:TP=-1.5:LRA=11", args.valueAfter("-af"))
        val off = preset.copy(audio = preset.audio.copy(loudnorm = false))
        val args2 =
            CommandBuilder.buildArgs(
                ConvertSpec(input = "/i", output = "/o", preset = off, input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.MONO2D),
            )
        assertFalse(args2.contains("-af"))
    }

    @Test
    fun presetResolutionAndSubtitleModeDefaults() {
        val psp = preset("psp")
        assertEquals(SubtitleMode.BURN, resolveSubtitleMode(SubtitleMode.DEFAULT, psp))
        val vita = preset("psvita")
        assertEquals(SubtitleMode.MUX, resolveSubtitleMode(SubtitleMode.DEFAULT, vita))
        assertEquals(SubtitleMode.BURN, resolveSubtitleMode(SubtitleMode.BURN, vita))
        assertEquals(Output3DFormat.SBS, Output3DFormat.AUTO.resolve(true))
        assertEquals(Output3DFormat.MONO2D, Output3DFormat.AUTO.resolve(false))
    }
}
