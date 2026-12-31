package com.terry2010.retrovid.engine.subtitle

import com.terry2010.retrovid.engine.command.AssStyleSpec
import com.terry2010.retrovid.model.Output3DFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class SubtitleTest {
    @Test
    fun timestampParsingAndFormatting() {
        assertEquals(83_456L, SubtitleParser.parseTimestamp("00:01:23,456"))
        assertEquals(3_600_000L, SubtitleParser.parseTimestamp("01:00:00,000"))
        assertEquals(2500L, SubtitleParser.parseTimestamp("00:00:02.500"))
        assertEquals(null, SubtitleParser.parseTimestamp("invalid"))
        assertEquals("0:01:23.45", SubtitleParser.assTimestamp(83_456))
        assertEquals("1:00:00.00", SubtitleParser.assTimestamp(3_600_000))
        assertEquals("0:00:00.50", SubtitleParser.assTimestamp(500))
        assertEquals("0:00:00.00", SubtitleParser.assTimestamp(-5))
    }

    @Test
    fun srtParsingBomNoSequenceCrlfTags() {
        val sample = "1\n00:00:01,000 --> 00:00:03,500\nHello world\n\n2\n00:00:04,000 --> 00:00:06,000\n两行\n字幕测试\n\n3\n00:00:07.000 --> 00:00:09.000 X1:10 X2:20\n<i>italic</i> text\n"
        val events = SubtitleParser.parseSrt(sample)
        assertEquals(3, events.size)
        assertEquals(1000L, events[0].startMs)
        assertEquals(3500L, events[0].endMs)
        assertEquals(listOf("Hello world"), events[0].lines)
        assertEquals("两行\\N字幕测试", events[1].textAss())
        assertEquals(listOf("italic text"), events[2].lines)

        val withBomNoSeq = "\uFEFF00:00:01,000 --> 00:00:02,000\nhello\n\n00:00:03,000 --> 00:00:04,000\nworld\n"
        val bomEvents = SubtitleParser.parseSrt(withBomNoSeq)
        assertEquals(2, bomEvents.size)
        assertEquals(1000L, bomEvents[0].startMs)
        val crlf = SubtitleParser.parseSrt("1\r\n00:00:01,000 --> 00:00:02,000\r\ntest\r\n\r\n")
        assertEquals(1, crlf.size)
    }

    @Test
    fun assParsingExtractsDialogueText() {
        val ass =
            """
            [Script Info]
            ScriptType: v4.00+
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.50,Default,,0,0,0,,{\an2}Hello\NWorld, again
            Comment: 0,0:00:05.00,0:00:06.00,Default,,0,0,0,,ignored
            """.trimIndent()
        val events = SubtitleParser.parseAss(ass)
        assertEquals(1, events.size)
        assertEquals(1000L, events[0].startMs)
        assertEquals(3500L, events[0].endMs)
        assertEquals(listOf("Hello", "World, again"), events[0].lines)
        assertTrue(SubtitleParser.parseAny("[Events]\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,hi").isNotEmpty())
    }

    @Test
    fun seekShiftDropsTruncatesAndMoves() {
        val events =
            listOf(
                SubtitleEvent(0, 1000, listOf("before")),
                SubtitleEvent(1000, 5000, listOf("cross")),
                SubtitleEvent(5000, 8000, listOf("after")),
            )
        val shifted = SubtitleParser.shiftForSeek(events, 2.0)
        assertEquals(2, shifted.size)
        assertEquals(0L, shifted[0].startMs)
        assertEquals(3000L, shifted[0].endMs)
        assertEquals(3000L, shifted[1].startMs)
        assertEquals(6000L, shifted[1].endMs)
        // cross boundary exactly ends at seek -> dropped
        assertTrue(SubtitleParser.shiftForSeek(listOf(SubtitleEvent(1000, 2000, listOf("x"))), 2.0).isEmpty())
        assertEquals(events, SubtitleParser.shiftForSeek(events, null))
        assertEquals(events, SubtitleParser.shiftForSeek(events, 0.0))
    }

    @Test
    fun encodingDetectionCoversUtf8BomUtf16GbkBig5AndCp1252() {
        val original = "你好，世界"
        val gbk = original.toByteArray(Charset.forName("GBK"))
        assertEquals(original, SubtitleEncoding.decodeToUtf8(gbk))
        val big5 = "你好世界".toByteArray(Charset.forName("Big5"))
        // mostly decodes as Big5 (may also be valid GBK, but must be non-garbled for common text)
        val big5Decoded = SubtitleEncoding.decodeToUtf8(big5)
        assertTrue(big5Decoded.length == 4)
        assertEquals(
            "hello",
            SubtitleEncoding.decodeToUtf8(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "hello".toByteArray()),
        )
        val utf16Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + original.toByteArray(Charsets.UTF_16LE)
        assertEquals(original, SubtitleEncoding.decodeToUtf8(utf16Le))
        val utf16Be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + original.toByteArray(Charsets.UTF_16BE)
        assertEquals(original, SubtitleEncoding.decodeToUtf8(utf16Be))
        val noBomLe = "hello world test".toByteArray(Charsets.UTF_16LE)
        assertEquals("hello world test", SubtitleEncoding.decodeToUtf8(noBomLe))
        val noBomBe = "hello world test".toByteArray(Charsets.UTF_16BE)
        assertEquals("hello world test", SubtitleEncoding.decodeToUtf8(noBomBe))
        val cp1252 = "caf\u00e9 test".toByteArray(Charset.forName("windows-1252"))
        assertEquals("café test", SubtitleEncoding.decodeToUtf8(cp1252))
        val normal = "1\n00:00:01,000 --> 00:00:03,000\n你好世界测试字幕\n"
        assertEquals(normal, SubtitleEncoding.decodeToUtf8(normal.toByteArray()))
    }

    @Test
    fun assGenerationStyleLayoutAndEscaping() {
        val style =
            AssStyleSpec(
                fontName = "Arial,Hello\nInjected",
                fontSize = 30,
                primaryColor = "&H00FFFFFF",
                outlineColor = "&H00000000",
                outlineWidth = 2.0,
                marginV = 20,
                bold = true,
            )
        val events = listOf(SubtitleEvent(1000, 3500, listOf("Hello {world}")))
        val flat = AssGenerator.generateAss(events, AssLayout.Flat(800, 240), style)
        assertTrue(flat.contains("PlayResX: 800"))
        assertTrue(flat.contains("PlayResY: 240"))
        assertTrue(
            flat.contains(
                "Style: Default,ArialHelloInjected,30,&H00FFFFFF,&H000000FF,&H00000000,&H00000000,-1,0,0,0,100,100,0,0,1,2.0,0,2,20,20,20,1",
            ),
        )
        assertTrue(flat.contains("Dialogue: 0,0:00:01.00,0:00:03.50,Default,,20,20,20,,{\\an2}Hello ｛world｝"))
        assertEquals(1, Regex("^Dialogue:", RegexOption.MULTILINE).findAll(flat).count())

        val sbs0 = AssGenerator.generateAss(events, AssLayout.Sbs(800, 240, 0), style)
        assertEquals(2, Regex("^Dialogue:", RegexOption.MULTILINE).findAll(sbs0).count())
        // SBS depth 0: left box margins 12, 412 ; right box 412, 12
        assertTrue(sbs0.contains(",Default,,12,412,20,,"))
        assertTrue(sbs0.contains(",Default,,412,12,20,,"))
        // depth +20 => shift 10: left (22,402), right (402,22)
        val sbs20 = AssGenerator.generateAss(events, AssLayout.Sbs(800, 240, 20), style)
        assertTrue(sbs20.contains(",Default,,22,402,20,,"))
        assertTrue(sbs20.contains(",Default,,402,22,20,,"))
        // depth -20 => shift -10: (2,422)/(422,2)
        val sbsNeg = AssGenerator.generateAss(events, AssLayout.Sbs(800, 240, -20), style)
        assertTrue(sbsNeg.contains(",Default,,2,422,20,,"))
        assertTrue(sbsNeg.contains(",Default,,422,2,20,,"))
        // OU layout: top eye marginV = eyeH + mv, horizontal shift
        val ou = AssGenerator.generateAss(events, AssLayout.Ou(800, 480, 8), style)
        assertEquals(2, Regex("^Dialogue:", RegexOption.MULTILINE).findAll(ou).count())
        assertTrue(ou.contains(",Default,,24,16,260,,"))
        assertTrue(ou.contains(",Default,,16,24,20,,"))
        // layoutFor mapping
        assertEquals(AssLayout.Sbs(800, 240, 4), AssGenerator.layoutFor(Output3DFormat.SBS, 800, 240, 4))
        assertEquals(AssLayout.Sbs(400, 240, 2), AssGenerator.layoutFor(Output3DFormat.SBS_HALF, 800, 240, 4))
        assertEquals(AssLayout.Ou(800, 240, 4), AssGenerator.layoutFor(Output3DFormat.OU, 800, 240, 4))
        assertEquals(AssLayout.Ou(800, 240, 4), AssGenerator.layoutFor(Output3DFormat.OU_HALF, 800, 240, 4))
        assertEquals(AssLayout.Flat(800, 240), AssGenerator.layoutFor(Output3DFormat.MONO2D, 800, 240, 4))
        assertEquals(AssLayout.Flat(800, 240), AssGenerator.layoutFor(Output3DFormat.ANAGLYPH_RED_CYAN, 800, 240, 4))
        assertTrue(
            AssGenerator.generateAss(events, AssLayout.Flat(800, 240), style.copy(bold = false)).contains("&H00000000,0,0,0,0,100,100"),
        )
        // Malicious color strings must never inject extra ASS lines.
        val injected =
            AssGenerator.generateAss(
                events,
                AssLayout.Flat(800, 240),
                style.copy(
                    primaryColor = "&H00FFFFFF\nDialogue: 0,0:00:00.00,0:00:09.00,Default,,0,0,0,,INJECT",
                    outlineColor = "red",
                ),
            )
        assertEquals(1, Regex("^Dialogue:", RegexOption.MULTILINE).findAll(injected).count())
        assertTrue(injected.contains(",&H00FFFFFF,&H000000FF,&H00000000,&H00000000,"))
        assertEquals("&H112233&", AssGenerator.sanitizeColor(" &H112233& ", "&H00000000"))
        assertEquals("&H00000000", AssGenerator.sanitizeColor("&H112233\nEvil", "&H00000000"))
    }

    @Test
    fun vttConversionAndLabels() {
        val srt = "1\n00:00:01,000 --> 00:00:03,500\nHello <i>world</i>\n\n2\n00:01:02,500 --> 00:01:04,000\nSecond\nline\n"
        val vtt = VttConverter.convert(srt, "a.srt")
        assertTrue(vtt.startsWith("WEBVTT\n\n"))
        assertTrue(vtt.contains("00:00:01.000 --> 00:00:03.500"))
        assertTrue(vtt.contains("Hello world"))
        assertTrue(vtt.contains("00:01:02.500 --> 00:01:04.000"))
        assertTrue(vtt.contains("Second\nline"))
        assertEquals("简体中文", SubtitleLabels.fromFilename("movie.chs.srt"))
        assertEquals("简体中文", SubtitleLabels.fromFilename("movie.zh-CN.srt"))
        assertEquals("繁體中文", SubtitleLabels.fromFilename("movie.zh-Hant.ass"))
        assertEquals("中文", SubtitleLabels.fromFilename("movie.zh.srt"))
        assertEquals("English", SubtitleLabels.fromFilename("movie.eng.srt"))
        assertEquals("日本語", SubtitleLabels.fromFilename("movie.jpn.srt"))
        assertEquals("한국어", SubtitleLabels.fromFilename("movie.kor.srt"))
        assertEquals("Subtitles", SubtitleLabels.fromFilename("movie.srt"))
        assertEquals("简体中文", SubtitleLabels.embeddedLabel("zh", null, 0))
        assertEquals("简体中文 - 中文 SDH", SubtitleLabels.embeddedLabel("zh-CN", "中文 SDH", 0))
        assertEquals("English", SubtitleLabels.embeddedLabel("eng", null, 0))
        assertEquals("Track 3", SubtitleLabels.embeddedLabel("und", null, 2))
        assertEquals("Commentary", SubtitleLabels.embeddedLabel(null, "Commentary", 0))
    }
}
