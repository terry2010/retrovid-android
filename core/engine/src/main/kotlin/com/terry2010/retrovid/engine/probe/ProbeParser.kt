package com.terry2010.retrovid.engine.probe

import com.terry2010.retrovid.model.Input3DFormat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

data class AudioStreamInfo(
    val index: Int,
    val absIndex: Int = 0,
    val codec: String = "",
    val channels: Int = 0,
    val language: String? = null,
    val title: String? = null,
) {
    fun label(): String {
        val lang = language ?: "und"
        val t = if (title != null) " $title" else ""
        return "$index: $codec ${channels}ch $lang$t"
    }
}

data class SubtitleStreamInfo(
    val index: Int,
    val codec: String = "",
    val language: String? = null,
    val title: String? = null,
    val isImage: Boolean = false,
) {
    fun label(): String {
        val lang = language ?: "und"
        return "$index: $codec [${if (isImage) "image" else "text"}] $lang"
    }
}

data class ProbeSummary(
    val durationSecs: Double = 0.0,
    val sizeBytes: Long = 0,
    val formatName: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val fps: Double = 0.0,
    val videoCodec: String = "",
    val videoPixFmt: String = "",
    val videoProfile: String = "",
    val videoLevel: Int = 0,
    val stereoMode: String? = null,
    val stereoHint: Input3DFormat? = null,
    val rotation: Int = 0,
    val interlaced: Boolean = false,
    val fieldOrder: String? = null,
    val hasAttachedPic: Boolean = false,
    val audioStreams: List<AudioStreamInfo> = emptyList(),
    val subtitleStreams: List<SubtitleStreamInfo> = emptyList(),
    val rawJson: String = "",
) {
    val videoLabel: String
        get() = "$width×$height · ${formatFps(fps)}fps · $videoCodec · $videoPixFmt"

    val hasVideo: Boolean get() = width > 0 && height > 0 && videoCodec.isNotEmpty()

    companion object {
        fun formatFps(fps: Double): String = if (fps <= 0.0) "?" else String.format(java.util.Locale.US, "%.2f", fps)
    }
}

object ProbeParser {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    private val imageSubtitleCodecs =
        setOf(
            "hdmv_pgs_subtitle",
            "dvd_subtitle",
            "dvb_subtitle",
            "xsub",
        )

    fun parseFps(rate: String?): Double {
        if (rate.isNullOrBlank()) return 0.0
        val parts = rate.split('/')
        val num = parts.getOrNull(0)?.toDoubleOrNull() ?: return 0.0
        val den = if (parts.size > 1) parts[1].toDoubleOrNull() ?: 1.0 else 1.0
        if (den == 0.0) return 0.0
        return num / den
    }

    /** Returns null when the JSON is invalid; a valid JSON with no video stream yields summary but hasVideo=false. */
    fun parse(input: String): ProbeSummary? {
        val root =
            try {
                json.parseToJsonElement(input) as? JsonObject
            } catch (e: Exception) {
                return null
            } ?: return null
        val format = root["format"] as? JsonObject
        val streams = (root["streams"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

        val duration =
            format?.str("duration")?.toDoubleOrNull()
                ?: streams.firstNotNullOfOrNull { it.str("duration")?.toDoubleOrNull() } ?: 0.0
        val size = format?.str("size")?.toLongOrNull() ?: 0L
        val formatName = format?.str("format_name") ?: ""

        val videoStreams = streams.filter { it.str("codec_type") == "video" }
        val attached = videoStreams.filter { isAttachedPic(it) }
        val mainVideo = videoStreams.firstOrNull { !isAttachedPic(it) }
        val audio = streams.filter { it.str("codec_type") == "audio" }
        val subs = streams.filter { it.str("codec_type") == "subtitle" }

        if (mainVideo == null) {
            return ProbeSummary(
                durationSecs = duration,
                sizeBytes = size,
                formatName = formatName,
                hasAttachedPic = attached.isNotEmpty(),
                rawJson = input,
            )
        }

        val fieldOrder = mainVideo.str("field_order")?.lowercase()
        val rotation = parseRotation(mainVideo)
        val fps = parseFps(mainVideo.str("avg_frame_rate")).let { if (it > 0) it else parseFps(mainVideo.str("r_frame_rate")) }
        val stereoMode = parseStereoMode(mainVideo)

        var absIdx = 0
        val audios =
            audio.mapIndexed { rel, s ->
                AudioStreamInfo(
                    index = rel,
                    absIndex = s.int("index") ?: absIdx,
                    codec = s.str("codec_name") ?: "",
                    channels = s.int("channels") ?: 0,
                    language = s.tagsStr("language"),
                    title = s.tagsStr("title"),
                )
            }
        val subtitles =
            subs.mapIndexed { rel, s ->
                val codec = s.str("codec_name") ?: ""
                SubtitleStreamInfo(
                    index = rel,
                    codec = codec,
                    language = s.tagsStr("language"),
                    title = s.tagsStr("title"),
                    isImage = codec in imageSubtitleCodecs,
                )
            }
        absIdx++

        return ProbeSummary(
            durationSecs = duration,
            sizeBytes = size,
            formatName = formatName,
            width = mainVideo.int("width") ?: 0,
            height = mainVideo.int("height") ?: 0,
            fps = fps,
            videoCodec = mainVideo.str("codec_name") ?: "",
            videoPixFmt = mainVideo.str("pix_fmt") ?: "",
            videoProfile = mainVideo.str("profile") ?: "",
            videoLevel = mainVideo.int("level") ?: 0,
            stereoMode = stereoMode,
            stereoHint = Input3DFormat.fromStereoMode(stereoMode),
            rotation = rotation,
            interlaced = fieldOrder in setOf("tt", "bb", "tb", "bt"),
            fieldOrder = fieldOrder,
            hasAttachedPic = attached.isNotEmpty(),
            audioStreams = audios,
            subtitleStreams = subtitles,
            rawJson = input,
        )
    }

    private fun isAttachedPic(s: JsonObject): Boolean {
        val disp = s["disposition"] as? JsonObject ?: return false
        val v = (disp["attached_pic"] as? JsonPrimitive)?.intOrNull
        return v != null && v != 0
    }

    private fun parseRotation(s: JsonObject): Int {
        val side = s["side_data_list"] as? JsonArray
        side?.forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val r = (o["rotation"] as? JsonPrimitive)?.intOrNull
            if (r != null) return normalizeDegrees(r)
        }
        val tagRotate = s.tagsStr("rotate")?.toIntOrNull()
        if (tagRotate != null) return normalizeDegrees(tagRotate)
        return 0
    }

    private fun normalizeDegrees(deg: Int): Int {
        val d = ((deg % 360) + 360) % 360
        return when (d) {
            90, 180, 270 -> d
            else -> 0
        }
    }

    private fun parseStereoMode(s: JsonObject): String? {
        val side = s["side_data_list"] as? JsonArray
        side?.forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val sm = o.str("stereo_mode")
            if (!sm.isNullOrBlank()) return sm
            val typeField = o.str("type")
            if (typeField != null && o.str("side_data_type")?.contains("Stereo", ignoreCase = true) == true) {
                // ffprobe prints human-readable stereo3d type names (see
                // libavutil/stereo3d.c stereo3d_type_names); normalize them to
                // the canonical stereo_mode tokens that Input3DFormat understands.
                val inverted = o.int("inverted") == 1
                val canonical =
                    when (typeField.lowercase()) {
                        "side by side" -> if (inverted) "right_left" else "left_right"
                        "top and bottom" -> if (inverted) "bottom_top" else "top_bottom"
                        "2d" -> "flat2d"
                        else -> null
                    }
                if (canonical != null) return canonical
            }
        }
        return s.tagsStr("stereo_mode")
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.tagsStr(key: String): String? = ((this["tags"] as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
}
