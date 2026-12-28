package com.terry2010.retrovid.engine.preset

import com.terry2010.retrovid.model.AudioSpec
import com.terry2010.retrovid.model.ContainerSpec
import com.terry2010.retrovid.model.OutputSpec
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.PresetLoadResult
import com.terry2010.retrovid.model.PresetMeta
import com.terry2010.retrovid.model.SubtitleSpec
import com.terry2010.retrovid.model.VideoSpec

/** Parses desktop-compatible preset TOML into Preset (unknown fields ignored, type errors reject). */
object PresetToml {
    fun parse(text: String): PresetLoadResult {
        val root =
            try {
                TomlLite.parse(text)
            } catch (e: TomlLite.TomlException) {
                return PresetLoadResult.Err(e.message ?: "invalid TOML")
            } catch (e: Exception) {
                return PresetLoadResult.Err(e.message ?: "invalid TOML")
            }
        return try {
            val meta = root["meta"] ?: emptyMap()
            val video = root["video"] ?: emptyMap()
            val audio = root["audio"] ?: emptyMap()
            val container = root["container"] ?: emptyMap()
            val output = root["output"] ?: emptyMap()
            val subtitle = root["subtitle"] ?: emptyMap()

            val preset =
                Preset(
                    meta =
                        PresetMeta(
                            id = meta.str("id", "") ?: "",
                            name = meta.str("name", "") ?: "",
                            description = meta.str("description", "") ?: "",
                            category = meta.str("category", "") ?: "",
                            requiresSbs = meta.bool("requires_sbs", false),
                        ),
                    video =
                        VideoSpec(
                            codec = video.str("codec", "libx264") ?: "libx264",
                            preset = video.str("preset", null),
                            crf = video.int("crf", null),
                            bitrate = video.str("bitrate", null),
                            profile = video.str("profile", null),
                            level = video.str("level", null),
                            pixFmt = video.str("pix_fmt", null),
                            fps = video.int("fps", 0) ?: 0,
                            width = video.int("width", 0) ?: 0,
                            height = video.int("height", 0) ?: 0,
                            filterComplex = video.str("filter_complex", null),
                            vf = video.str("vf", null),
                            x264Params = video.str("x264_params", null),
                            colorPrimaries = video.str("color_primaries", null),
                            colorTrc = video.str("color_trc", null),
                            colorspace = video.str("colorspace", null),
                            stereoMode = video.str("stereo_mode", null),
                        ),
                    audio =
                        AudioSpec(
                            codec = audio.str("codec", "aac") ?: "aac",
                            bitrate = audio.str("bitrate", "128k") ?: "128k",
                            sampleRate = audio.int("sample_rate", 48000) ?: 48000,
                            channels = audio.int("channels", 2) ?: 2,
                            loudnorm = audio.bool("loudnorm", true),
                        ),
                    container =
                        ContainerSpec(
                            format = container.str("format", "mp4") ?: "mp4",
                            movflags = container.str("movflags", null),
                            extension = container.str("extension", "mp4") ?: "mp4",
                        ),
                    output = OutputSpec(subdir = output.str("subdir", "") ?: ""),
                    subtitle =
                        SubtitleSpec(
                            defaultMode = subtitle.str("default_mode", "burn") ?: "burn",
                            fontSize = subtitle.int("font_size", 32) ?: 32,
                            fontName = subtitle.str("font_name", "sans-serif") ?: "sans-serif",
                            primaryColor = subtitle.str("primary_color", "&H00FFFFFF") ?: "&H00FFFFFF",
                            outlineColor = subtitle.str("outline_color", "&H00000000") ?: "&H00000000",
                            outlineWidth = subtitle.float("outline_width", 2.0),
                            marginV = subtitle.int("margin_v", 20) ?: 20,
                            bold = subtitle.bool("bold", true),
                        ),
                )
            if (preset.meta.id.isEmpty()) return PresetLoadResult.Err("missing meta.id")
            PresetValidator.validatePathFields(preset)?.let { return PresetLoadResult.Err(it) }
            PresetLoadResult.Ok(preset)
        } catch (e: PresetFieldException) {
            PresetLoadResult.Err(e.message ?: "invalid field type")
        }
    }

    private class PresetFieldException(
        message: String,
    ) : Exception(message)

    private fun Map<String, TomlLite.Value>.str(
        key: String,
        default: String?,
    ): String? {
        val v = this[key] ?: return default
        return (v as? TomlLite.Value.Str)?.value ?: throw PresetFieldException("field '$key' must be string")
    }

    private fun Map<String, TomlLite.Value>.bool(
        key: String,
        default: Boolean,
    ): Boolean {
        val v = this[key] ?: return default
        return (v as? TomlLite.Value.BoolVal)?.value ?: throw PresetFieldException("field '$key' must be bool")
    }

    private fun Map<String, TomlLite.Value>.int(
        key: String,
        default: Int?,
    ): Int? {
        val v = this[key] ?: return default
        val l = (v as? TomlLite.Value.IntVal)?.value ?: throw PresetFieldException("field '$key' must be integer")
        if (l > Int.MAX_VALUE || l < Int.MIN_VALUE) throw PresetFieldException("field '$key' out of range")
        return l.toInt()
    }

    private fun Map<String, TomlLite.Value>.float(
        key: String,
        default: Double,
    ): Double {
        val v = this[key] ?: return default
        return when (v) {
            is TomlLite.Value.FloatVal -> v.value
            is TomlLite.Value.IntVal -> v.value.toDouble()
            else -> throw PresetFieldException("field '$key' must be number")
        }
    }
}
