package com.terry2010.retrovid.engine.probe

import com.terry2010.retrovid.engine.estimate.OutputNaming
import com.terry2010.retrovid.model.ContainerSpec
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.OutputSpec
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.PresetMeta
import com.terry2010.retrovid.model.VideoSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProbeNamingTest {
    private val json =
        """
        {
          "format": {"duration": "24.160000", "size": "1234567890", "format_name": "matroska,webm"},
          "streams": [
            {"index": 0, "codec_type": "video", "codec_name": "mjpeg", "width": 400, "height": 300,
             "disposition": {"attached_pic": 1}},
            {"index": 1, "codec_type": "video", "codec_name": "h264", "profile": "High 10", "level": 41,
             "pix_fmt": "yuv420p10le", "width": 1920, "height": 1080, "avg_frame_rate": "24000/1001",
             "r_frame_rate": "24/1", "field_order": "tt",
             "tags": {"rotate": "90", "stereo_mode": "left_right"},
             "side_data_list": [{"side_data_type": "Stereo 3D", "stereo_mode": "left_right"}, {"side_data_type": "Display Matrix", "rotation": -90}]},
            {"index": 2, "codec_type": "audio", "codec_name": "aac", "channels": 2, "tags": {"language": "jpn", "title": "Stereo"}},
            {"index": 3, "codec_type": "audio", "codec_name": "ac3", "channels": 6, "tags": {}},
            {"index": 4, "codec_type": "subtitle", "codec_name": "ass", "tags": {"language": "zh", "title": "中文"}},
            {"index": 5, "codec_type": "subtitle", "codec_name": "hdmv_pgs_subtitle", "tags": {"language": "eng"}},
            {"index": 6, "codec_type": "subtitle", "codec_name": "subrip"}
          ]
        }
        """.trimIndent()

    @Test
    fun parseProbeJsonSkipsAttachedPicAndExtractsStreams() {
        val p = ProbeParser.parse(json)!!
        assertNotNull(p)
        assertEquals(24.16, p.durationSecs, 0.0001)
        assertEquals(1234567890L, p.sizeBytes)
        assertEquals("matroska,webm", p.formatName)
        assertEquals(1920, p.width)
        assertEquals(1080, p.height)
        assertEquals("h264", p.videoCodec)
        assertEquals("yuv420p10le", p.videoPixFmt)
        assertEquals("High 10", p.videoProfile)
        assertEquals(41, p.videoLevel)
        assertEquals(23.976, p.fps, 0.001)
        assertEquals("tt", p.fieldOrder)
        assertTrue(p.interlaced)
        assertTrue(p.hasAttachedPic)
        assertEquals(270, p.rotation)
        assertEquals("left_right", p.stereoMode)
        assertEquals(Input3DFormat.SBS, p.stereoHint)
        assertEquals(2, p.audioStreams.size)
        assertEquals(0, p.audioStreams[0].index)
        assertEquals("aac", p.audioStreams[0].codec)
        assertEquals("jpn", p.audioStreams[0].language)
        assertEquals(6, p.audioStreams[1].channels)
        assertEquals(3, p.subtitleStreams.size)
        assertEquals("ass", p.subtitleStreams[0].codec)
        assertFalse(p.subtitleStreams[0].isImage)
        assertTrue(p.subtitleStreams[1].isImage)
        assertEquals("eng", p.subtitleStreams[1].language)
        assertFalse(p.subtitleStreams[2].isImage)
        assertTrue(p.audioStreams[0].label().contains("aac"))
        assertTrue(p.subtitleStreams[1].label().contains("image"))
        assertNotNull(p.rawJson)
    }

    @Test
    fun parseHandlesMissingVideoMalformedJsonAndFps() {
        assertNull(ProbeParser.parse("not json"))
        assertNull(ProbeParser.parse("[1,2]"))
        val audioOnly = """{"format":{"duration":"5"},"streams":[{"index":0,"codec_type":"audio","codec_name":"aac"}]}"""
        val p = ProbeParser.parse(audioOnly)!!
        assertFalse(p.hasVideo)
        assertEquals(5.0, p.durationSecs, 0.001)
        assertEquals(0.0, ProbeParser.parseFps("0/0"), 0.0001)
        assertEquals(0.0, ProbeParser.parseFps("abc"), 0.0001)
        assertEquals(30.0, ProbeParser.parseFps("30/1"), 0.0001)
        assertEquals(0.0, ProbeParser.parseFps(null), 0.0001)
    }

    @Test
    fun outputNamingSanitizationAndDedupeNames() {
        assertEquals("My_Movie__2024_", OutputNaming.sanitizeFileName("My:Movie?*2024/"))
        assertEquals("中文 片名", OutputNaming.sanitizeFileName("  中文 片名. "))
        assertEquals("video", OutputNaming.sanitizeFileName("..."))
        assertEquals("video", OutputNaming.sanitizeFileName(""))
        assertTrue(OutputNaming.sanitizeFileName("a".repeat(200)).length <= 120)
        assertEquals("movie", OutputNaming.stemOf("/x/y/movie.mkv"))
        val preset =
            Preset(
                meta = PresetMeta(id = "x"),
                container = ContainerSpec(format = "matroska", extension = "mkv"),
                output = OutputSpec(subdir = "3DS/"),
            )
        assertEquals("movie.mkv", OutputNaming.outputFileName("movie", preset, 0))
        assertEquals("movie_2.mkv", OutputNaming.outputFileName("movie", preset, 2))
        assertEquals("3DS", OutputNaming.relativeSubdir(preset))
        assertEquals("", OutputNaming.relativeSubdir(preset.copy(output = OutputSpec(subdir = "/"))))
        assertEquals("video/mp4", OutputNaming.mimeTypeForExtension("MP4"))
        assertEquals("video/x-matroska", OutputNaming.mimeTypeForExtension("mkv"))
        assertEquals(128.0, OutputNaming.parseAudioBitrateKbps("128k"), 0.001)
        assertEquals(0.0, OutputNaming.parseAudioBitrateKbps("copy"), 0.001)
        val estimate =
            OutputNaming.estimateOutputSizeBytes(
                60.0,
                preset.copy(video = VideoSpec(width = 800, height = 240, fps = 24, crf = 23)),
            )
        assertNotNull(estimate)
        assertTrue(estimate!! > 0)
        val estimate2 =
            OutputNaming.estimateOutputSizeBytes(
                120.0,
                preset.copy(video = VideoSpec(width = 800, height = 240, fps = 24, crf = 23)),
            )
        assertTrue(estimate2!! > estimate)
        assertNull(OutputNaming.estimateOutputSizeBytes(0.0, preset))
        assertNull(OutputNaming.estimateOutputSizeBytes(Double.NaN, preset))
    }

    @Test
    fun parseStereoModeMapsFfprobeHumanReadableSideDataNames() {
        val sideBySide =
            """
            {"format":{"duration":"60"},"streams":[{"index":0,"codec_type":"video","codec_name":"h264",
             "width":800,"height":240,
             "tags":{"stereo_mode":"left_right"},
             "side_data_list":[{"side_data_type":"Stereo 3D","type":"side by side","inverted":0,"view":"packed"}]}]}
            """.trimIndent()
        val p1 = ProbeParser.parse(sideBySide)!!
        assertEquals("left_right", p1.stereoMode)
        assertEquals(Input3DFormat.SBS, p1.stereoHint)

        val invertedTopBottom =
            """
            {"format":{"duration":"60"},"streams":[{"index":0,"codec_type":"video","codec_name":"h264",
             "width":1920,"height":1080,
             "side_data_list":[{"side_data_type":"Stereo 3D","type":"top and bottom","inverted":1}]}]}
            """.trimIndent()
        val p2 = ProbeParser.parse(invertedTopBottom)!!
        assertEquals("bottom_top", p2.stereoMode)
        assertEquals(Input3DFormat.OU_REVERSED, p2.stereoHint)

        val sideBySideNoTags =
            """
            {"format":{"duration":"60"},"streams":[{"index":0,"codec_type":"video","codec_name":"h264",
             "width":1920,"height":1080,
             "side_data_list":[{"side_data_type":"Stereo 3D","type":"side by side","inverted":1}]}]}
            """.trimIndent()
        assertEquals(Input3DFormat.SBS_REVERSED, ProbeParser.parse(sideBySideNoTags)!!.stereoHint)
    }
}
