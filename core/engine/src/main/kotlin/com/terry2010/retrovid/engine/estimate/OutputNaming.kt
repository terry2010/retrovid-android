package com.terry2010.retrovid.engine.estimate

import com.terry2010.retrovid.model.Preset
import kotlin.math.pow

object OutputNaming {
    private val forbidden = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')

    fun sanitizeFileName(raw: String): String {
        val sb = StringBuilder()
        for (c in raw) {
            when {
                c in forbidden -> sb.append('_')
                c.code < 0x20 || c.code == 0x7F -> sb.append('_')
                else -> sb.append(c)
            }
        }
        var s = sb.toString().trim().trim('.', ' ')
        if (s.isEmpty()) s = "video"
        if (s.length > 120) s = s.substring(0, 120).trim().trimEnd('.', ' ')
        return s.ifEmpty { "video" }
    }

    fun stemOf(displayName: String): String {
        val base = displayName.substringAfterLast('/')
        val dot = base.lastIndexOf('.')
        val stem = if (dot > 0) base.substring(0, dot) else base
        return sanitizeFileName(stem)
    }

    fun outputFileName(
        stem: String,
        preset: Preset,
        dedupeIndex: Int = 0,
    ): String {
        val suffix = if (dedupeIndex > 0) "_$dedupeIndex" else ""
        return "$stem$suffix.${preset.container.extension}"
    }

    /** Relative path under Movies/RetroVid (no leading/trailing slashes). */
    fun relativeSubdir(preset: Preset): String =
        preset.output.subdir
            .split('/')
            .filter { it.isNotEmpty() }
            .joinToString("/")

    fun mimeTypeForExtension(ext: String): String =
        when (ext.lowercase()) {
            "mkv" -> "video/x-matroska"
            "mp4" -> "video/mp4"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            else -> "video/*"
        }

    fun parseAudioBitrateKbps(bitrate: String?): Double {
        if (bitrate == null) return 0.0
        val t = bitrate.trim().lowercase()
        val num = t.takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull() ?: return 0.0
        return when {
            t.endsWith("k") -> num
            t.endsWith("m") -> num * 1000.0
            else -> num / 1000.0
        }
    }

    /** Rough output size estimate in bytes (same spirit as desktop estimate). */
    fun estimateOutputSizeBytes(
        durationSecs: Double,
        preset: Preset,
    ): Long? {
        if (durationSecs <= 0.0 || !durationSecs.isFinite()) return null
        val v = preset.video
        val pixelRate =
            (if (v.width > 0) v.width else 1280).toDouble() *
                (if (v.height > 0) v.height else 720).toDouble() *
                (if (v.fps > 0) v.fps else 30).toDouble()
        val baseBpp =
            when {
                v.bitrate != null -> 0.0
                v.codec == "mpeg4" -> 0.10
                else -> 0.055
            }
        val crf = v.crf ?: 23
        val qualityScale = 2.0.pow((23 - crf) / 6.0)
        val videoBitsPerSec =
            when {
                v.bitrate != null -> parseAudioBitrateKbps(v.bitrate) * 1000.0
                else -> pixelRate * baseBpp * qualityScale
            }
        val audioBitsPerSec =
            if (preset.audio.codec == "copy") {
                192_000.0
            } else {
                parseAudioBitrateKbps(preset.audio.bitrate) * 1000.0
            }
        val bytes = (videoBitsPerSec + audioBitsPerSec) * durationSecs / 8.0
        return bytes.toLong().coerceAtLeast(0L)
    }
}
