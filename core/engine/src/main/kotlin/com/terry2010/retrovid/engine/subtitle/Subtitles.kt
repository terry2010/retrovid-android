package com.terry2010.retrovid.engine.subtitle

import com.terry2010.retrovid.engine.command.AssStyleSpec
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

data class SubtitleEvent(
    val startMs: Long,
    val endMs: Long,
    val lines: List<String>,
) {
    fun textAss(): String = lines.joinToString("\\N")
}

/** Decode subtitle bytes to UTF-8: BOM → NUL heuristic → UTF-8 → CJK fallbacks. */
object SubtitleEncoding {
    private val candidates = listOf("GB18030", "GBK", "Big5", "Shift_JIS", "windows-1252")

    fun decodeToUtf8(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
                return decodeUtf16(bytes, 2, littleEndian = true)
            }
            if (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
                return decodeUtf16(bytes, 2, littleEndian = false)
            }
            val sampleLen = minOf(bytes.size, 200)
            if (sampleLen >= 8) {
                var oddNuls = 0
                var evenNuls = 0
                for (i in 0 until sampleLen) {
                    if (bytes[i] == 0.toByte()) {
                        if (i % 2 == 1) oddNuls++ else evenNuls++
                    }
                }
                val pairs = sampleLen / 2
                if (oddNuls * 5 > pairs && oddNuls > evenNuls * 4) return decodeUtf16(bytes, 0, true)
                if (evenNuls * 5 > pairs && evenNuls > oddNuls * 4) return decodeUtf16(bytes, 0, false)
            }
        }
        strictDecode(bytes, StandardCharsets.UTF_8)?.let { return it.removePrefix("\uFEFF") }
        for (name in candidates) {
            val cs =
                try {
                    Charset.forName(name)
                } catch (e: Exception) {
                    continue
                }
            strictDecode(bytes, cs)?.let { return it.removePrefix("\uFEFF") }
        }
        return String(bytes, StandardCharsets.UTF_8).removePrefix("\uFEFF")
    }

    private fun strictDecode(
        bytes: ByteArray,
        charset: Charset,
    ): String? =
        try {
            val dec =
                charset
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
            dec.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: Exception) {
            null
        }

    private fun decodeUtf16(
        bytes: ByteArray,
        offset: Int,
        littleEndian: Boolean,
    ): String {
        val n = (bytes.size - offset) / 2
        val chars = CharArray(n)
        for (i in 0 until n) {
            val b0 = bytes[offset + i * 2].toInt() and 0xFF
            val b1 = bytes[offset + i * 2 + 1].toInt() and 0xFF
            chars[i] = (if (littleEndian) (b1 shl 8) or b0 else (b0 shl 8) or b1).toChar()
        }
        return String(chars)
    }
}

object SubtitleParser {
    fun parseTimestamp(ts: String): Long? {
        val t = ts.trim()
        val sep = t.indexOf(',', 0).takeIf { it >= 0 } ?: t.indexOf('.')
        val hms = if (sep >= 0) t.substring(0, sep) else t
        val fracRaw = if (sep >= 0) t.substring(sep + 1).trim().takeWhile { it.isDigit() } else ""
        val frac = fracRaw.padEnd(3, '0').take(3).toLongOrNull() ?: 0
        val parts = hms.split(':')
        if (parts.size != 3) return null
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val s = parts[2].toLongOrNull() ?: return null
        return h * 3_600_000 + m * 60_000 + s * 1_000 + frac
    }

    fun assTimestamp(ms: Long): String {
        val clamped = maxOf(0L, ms)
        val cs = (clamped % 1000) / 10
        val totalSecs = clamped / 1000
        val s = totalSecs % 60
        val m = (totalSecs / 60) % 60
        val h = totalSecs / 3600
        return String.format(java.util.Locale.US, "%d:%02d:%02d.%02d", h, m, s, cs)
    }

    fun parseSrt(input: String): List<SubtitleEvent> {
        val text =
            input
                .removePrefix("\uFEFF")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
        if (text.contains("-->") && !text.contains("[Events]")) {
            return parseSrtBlocks(text)
        }
        return parseSrtBlocks(text)
    }

    private fun parseSrtBlocks(normalized: String): List<SubtitleEvent> {
        val events = ArrayList<SubtitleEvent>()
        for (block in normalized.split("\n\n")) {
            val b = block.trim()
            if (b.isEmpty()) continue
            val lines = b.lines()
            var idx = 0
            if (!lines[idx].contains("-->")) idx++
            if (idx >= lines.size) continue
            val timeLine = lines[idx]
            val arrow = timeLine.indexOf("-->")
            if (arrow < 0) continue
            val start = parseTimestamp(timeLine.substring(0, arrow)) ?: continue
            val endPart =
                timeLine
                    .substring(arrow + 3)
                    .trim()
                    .split(Regex("\\s+"))
                    .firstOrNull() ?: continue
            val end = parseTimestamp(endPart) ?: continue
            val textLines = lines.drop(idx + 1).map { stripTags(it) }
            if (textLines.isNotEmpty()) events.add(SubtitleEvent(start, end, textLines))
        }
        return events
    }

    fun parseAss(input: String): List<SubtitleEvent> {
        val text = input.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val events = ArrayList<SubtitleEvent>()
        var inEvents = false
        var formatFields: List<String> = emptyList()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.startsWith("[") && line.endsWith("]")) {
                inEvents = line.equals("[Events]", ignoreCase = true)
                continue
            }
            if (!inEvents) continue
            if (line.startsWith("Format:", ignoreCase = true)) {
                formatFields = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                continue
            }
            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val body = line.substringAfter(':').trim()
            val parts = body.split(',', limit = maxOf(formatFields.size, 10))
            if (parts.size < 10) continue
            val fields =
                if (formatFields.size >= 10) {
                    formatFields
                } else {
                    listOf(
                        "layer",
                        "start",
                        "end",
                        "style",
                        "name",
                        "marginl",
                        "marginr",
                        "marginv",
                        "effect",
                        "text",
                    )
                }
            val startIdx = fields.indexOf("start").takeIf { it >= 0 } ?: 1
            val endIdx = fields.indexOf("end").takeIf { it >= 0 } ?: 2
            val textIdx = fields.indexOf("text").takeIf { it >= 0 } ?: 9
            if (parts.size <= maxOf(startIdx, endIdx)) continue
            val start = parseTimestamp(parts[startIdx]) ?: continue
            val end = parseTimestamp(parts[endIdx]) ?: continue
            val rawText = if (textIdx < parts.size) parts.subList(textIdx, parts.size).joinToString(",") else ""
            val cleaned = stripAssTags(rawText)
            val lines = cleaned.split("\\N", "\n").map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isNotEmpty()) events.add(SubtitleEvent(start, end, lines))
        }
        return events
    }

    fun parseAny(
        text: String,
        path: String? = null,
    ): List<SubtitleEvent> {
        val ext = path?.substringAfterLast('.', "")?.lowercase()
        if (ext == "ass" || ext == "ssa" || text.contains("[Events]")) return parseAss(text)
        return parseSrt(text)
    }

    fun shiftForSeek(
        events: List<SubtitleEvent>,
        seekSecs: Double?,
    ): List<SubtitleEvent> {
        if (seekSecs == null || seekSecs <= 0.0) return events
        val shiftMs = (seekSecs * 1000.0).toLong()
        return events.mapNotNull { ev ->
            val start = ev.startMs - shiftMs
            val end = ev.endMs - shiftMs
            if (end <= 0) return@mapNotNull null
            SubtitleEvent(maxOf(0L, start), end, ev.lines)
        }
    }

    private fun stripTags(line: String): String {
        val sb = StringBuilder()
        var inTag = false
        for (c in line) {
            when {
                c == '<' -> inTag = true
                c == '>' -> inTag = false
                !inTag -> sb.append(c)
            }
        }
        return sb.toString().trim()
    }

    private fun stripAssTags(text: String): String {
        val sb = StringBuilder()
        var depth = 0
        for (c in text) {
            when (c) {
                '{' -> depth++
                '}' -> if (depth > 0) depth--
                else -> if (depth == 0) sb.append(c)
            }
        }
        return sb.toString()
    }

    fun parse(
        path: String,
        bytes: ByteArray,
    ): List<SubtitleEvent> {
        val text = SubtitleEncoding.decodeToUtf8(bytes)
        return parseAny(text, path)
    }
}

sealed interface AssLayout {
    data class Flat(
        val width: Int,
        val height: Int,
    ) : AssLayout

    data class Sbs(
        val width: Int,
        val height: Int,
        val depthPx: Int,
    ) : AssLayout

    data class Ou(
        val width: Int,
        val height: Int,
        val depthPx: Int,
    ) : AssLayout
}

object AssGenerator {
    private val ASS_COLOR_REGEX = Regex("^&H[0-9A-Fa-f]{1,8}&?$")

    fun sanitizeFontName(name: String): String =
        name.filter {
            it != ',' && it != '\n' && it != '\r' && it != ':' && it != ';' && it != '=' &&
                it.code >= 0x20 && it.code != 0x7F
        }

    fun sanitizeColor(
        value: String,
        fallback: String,
    ): String {
        val t = value.trim()
        return if (ASS_COLOR_REGEX.matches(t)) t else fallback
    }

    fun escapeAssText(text: String): String = text.replace('{', '｛').replace('}', '｝')

    fun dialogueMargins(
        layout: AssLayout,
        marginV: Int,
    ): List<Triple<Int, Int, Int>> =
        when (layout) {
            is AssLayout.Flat -> listOf(Triple(20, 20, marginV))
            is AssLayout.Sbs -> {
                val eyeW = layout.width / 2
                val side = 12
                val shift = layout.depthPx / 2
                listOf(
                    Triple(side + shift, eyeW + side - shift, marginV),
                    Triple(eyeW + side - shift, side + shift, marginV),
                )
            }
            is AssLayout.Ou -> {
                val side = 20
                val shift = layout.depthPx / 2
                val eyeH = layout.height / 2
                listOf(
                    Triple(side + shift, side - shift, eyeH + marginV),
                    Triple(side - shift, side + shift, marginV),
                )
            }
        }

    fun generateAss(
        events: List<SubtitleEvent>,
        layout: AssLayout,
        style: AssStyleSpec,
    ): String {
        val width: Int
        val height: Int
        when (layout) {
            is AssLayout.Flat -> {
                width = layout.width
                height = layout.height
            }
            is AssLayout.Sbs -> {
                width = layout.width
                height = layout.height
            }
            is AssLayout.Ou -> {
                width = layout.width
                height = layout.height
            }
        }
        val bold = if (style.bold) -1 else 0
        val primary = sanitizeColor(style.primaryColor, "&H00FFFFFF")
        val outline = sanitizeColor(style.outlineColor, "&H00000000")
        val sb = StringBuilder()
        sb.append("[Script Info]\n")
        sb.append("Title: RetroVid generated\n")
        sb.append("ScriptType: v4.00+\n")
        sb.append("PlayResX: $width\n")
        sb.append("PlayResY: $height\n")
        sb.append("ScaledBorderAndShadow: yes\n\n")
        sb.append("[V4+ Styles]\n")
        sb.append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, ")
        sb.append("Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, ")
        sb.append("Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
        sb.append(
            "Style: Default,${sanitizeFontName(style.fontName)},${style.fontSize.coerceIn(1, 512)},$primary," +
                "&H000000FF,$outline,&H00000000,$bold,0,0,0,100,100,0,0,1," +
                String.format(java.util.Locale.US, "%.1f", style.outlineWidth.coerceIn(0.0, 100.0)) +
                ",0,2,20,20,${style.marginV.coerceIn(0, 4096)},1\n\n",
        )
        sb.append("[Events]\n")
        sb.append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
        for (ev in events) {
            val text = escapeAssText(ev.textAss())
            for ((ml, mr, mv) in dialogueMargins(layout, style.marginV)) {
                sb.append("Dialogue: 0,")
                sb.append(SubtitleParser.assTimestamp(ev.startMs))
                sb.append(',')
                sb.append(SubtitleParser.assTimestamp(ev.endMs))
                sb.append(",Default,,$ml,$mr,$mv,,{\\an2}$text\n")
            }
        }
        return sb.toString()
    }

    /** Compute layout from output format and preset dims (ass_layout). */
    fun layoutFor(
        output3d: com.terry2010.retrovid.model.Output3DFormat,
        fw: Int,
        fh: Int,
        depthPx: Int,
    ): AssLayout {
        val w = maxOf(fw, 2)
        val h = maxOf(fh, 2)
        return when (output3d) {
            com.terry2010.retrovid.model.Output3DFormat.SBS -> AssLayout.Sbs(w, h, depthPx)
            com.terry2010.retrovid.model.Output3DFormat.SBS_HALF -> AssLayout.Sbs(maxOf(w / 2, 2), h, depthPx / 2)
            com.terry2010.retrovid.model.Output3DFormat.OU -> AssLayout.Ou(w, h, depthPx)
            com.terry2010.retrovid.model.Output3DFormat.OU_HALF -> AssLayout.Ou(w, h, depthPx)
            else -> AssLayout.Flat(w, h)
        }
    }
}

/** SRT/ASS text → WebVTT (browser subtitles; always UTF-8). */
object VttConverter {
    fun convert(
        text: String,
        path: String? = null,
    ): String {
        val events = SubtitleParser.parseAny(text.removePrefix("\uFEFF"), path)
        val sb = StringBuilder("WEBVTT\n\n")
        for ((i, ev) in events.withIndex()) {
            val lineText = vttTs(ev.startMs)
            val endText = vttTs(ev.endMs)
            sb.append("${i + 1}\n")
            sb.append("$lineText --> $endText\n")
            for (line in ev.lines) sb.append(line.replace("-->", "->")).append('\n')
            sb.append('\n')
        }
        return sb.toString()
    }

    fun vttTs(ms: Long): String {
        val total = ms / 1000
        val s = total % 60
        val m = (total / 60) % 60
        val h = total / 3600
        val millis = ms % 1000
        return String.format(java.util.Locale.US, "%02d:%02d:%02d.%03d", h, m, s, millis)
    }
}

/** Friendly subtitle track language labels (desktop sub_label / embedded_track_label parity). */
object SubtitleLabels {
    fun fromFilename(filename: String): String {
        val base = filename.substringBeforeLast('.').lowercase()
        val tokens = base.split(Regex("[._\\-\\s\\[\\]()]+")).toSet()

        fun has(vararg vals: String) =
            vals.any { it in tokens } ||
                vals.any { base.contains(".$it.") || base.endsWith(".$it") }
        return when {
            has("chs", "zh-cn", "zh-hans", "chi", "zho", "sc", "gb") -> "简体中文"
            has("cht", "zh-tw", "zh-hant", "tc", "big5") -> "繁體中文"
            has("zh", "chinese", "cn") -> "中文"
            has("eng", "en", "english") -> "English"
            has("jpn", "ja", "jp", "japanese") -> "日本語"
            has("kor", "ko", "kr", "korean") -> "한국어"
            else -> "Subtitles"
        }
    }

    fun embeddedLabel(
        language: String?,
        title: String?,
        trackIndex: Int,
    ): String {
        val lang = language?.lowercase()
        val base =
            when (lang) {
                "zh", "zho", "chi", "zh-cn", "zh-hans", "chs" -> "简体中文"
                "zh-tw", "zh-hk", "zh-hant", "cht" -> "繁體中文"
                "en", "eng" -> "English"
                "ja", "jpn" -> "日本語"
                "ko", "kor" -> "한국어"
                null, "", "und" -> null
                else -> language
            }
        return when {
            !title.isNullOrBlank() && base != null -> "$base - $title"
            !title.isNullOrBlank() -> title
            base != null -> base
            else -> "Track ${trackIndex + 1}"
        }
    }
}
