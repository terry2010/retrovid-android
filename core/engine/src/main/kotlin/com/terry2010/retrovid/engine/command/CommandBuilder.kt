package com.terry2010.retrovid.engine.command

import com.terry2010.retrovid.engine.geometry.legacyPostChain
import com.terry2010.retrovid.engine.geometry.zimgPostChain
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.engine.stereo.monoEyeFilter
import com.terry2010.retrovid.engine.stereo.splitFilterChainSized
import com.terry2010.retrovid.engine.stereo.stackFilter
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.SubtitleMode
import com.terry2010.retrovid.model.SubtitleSource
import java.util.Locale

data class SubtitleOptions(
    val mode: SubtitleMode,
    val source: SubtitleSource,
) {
    fun needsBurn(): Boolean = mode == SubtitleMode.BURN

    fun needsMux(): Boolean = mode == SubtitleMode.MUX

    fun hasSubtitles(): Boolean = source != SubtitleSource.None
}

fun resolveSubtitleMode(
    selected: SubtitleMode,
    preset: Preset,
): SubtitleMode =
    if (selected == SubtitleMode.DEFAULT) {
        if (preset.subtitle.defaultMode.equals("mux", ignoreCase = true)) SubtitleMode.MUX else SubtitleMode.BURN
    } else {
        selected
    }

/** Escape a filtergraph path value exactly once (desktop escape_filter_path). */
fun escapeFilterPath(path: String): String {
    val sb = StringBuilder(path.length + 8)
    for (c in path) {
        if (c == '\\' || c == ':' || c == '\'' || c == '%' || c == ',' || c == '[' || c == ']' || c == ';') {
            sb.append('\\')
        }
        sb.append(c)
    }
    return sb.toString()
}

data class AssStyleSpec(
    val fontName: String = "sans-serif",
    val fontSize: Int = 32,
    val primaryColor: String = "&H00FFFFFF",
    val outlineColor: String = "&H00000000",
    val outlineWidth: Double = 2.0,
    val marginV: Int = 20,
    val bold: Boolean = true,
)

data class ConvertSpec(
    val input: String,
    val inputHeaders: String? = null,
    val audioInput: String? = null,
    val output: String,
    val preset: Preset,
    val audioTrack: Int? = null,
    val input3d: Input3DFormat = Input3DFormat.FLAT_2D,
    val output3d: Output3DFormat = Output3DFormat.MONO2D,
    val seekSecs: Double? = null,
    val durationSecs: Double? = null,
    val subtitles: SubtitleOptions = SubtitleOptions(SubtitleMode.BURN, SubtitleSource.None),
    val burnAssFile: String? = null,
    val muxAssFile: String? = null,
    val finalStyle: AssStyleSpec = AssStyleSpec(),
    val overwriteOk: Boolean = false,
    val inputWidth: Int = 0,
    val inputHeight: Int = 0,
    val inputRotation: Int = 0,
    val inputInterlaced: Boolean = false,
)

/** 3d-convert style presets with width/height 0 follow source dimensions (single resolution point). */
fun Preset.withSourceDimensions(probe: ProbeSummary?): Preset {
    if (probe == null) return this
    val w = video.width
    val h = video.height
    if (w == 0 || h == 0) {
        return copy(
            video = video.copy(
                width = if (w == 0) maxOf(probe.width, 2) else w,
                height = if (h == 0) maxOf(probe.height, 2) else h,
            ),
        )
    }
    return this
}

object CommandBuilder {
    private const val SIDEDATA_STRIP = "sidedata=mode=delete:type=STEREO3D"

    private fun stripStereo3dSideData(fc: String): String =
        if (fc.endsWith("[v]")) {
            fc.dropLast(3) + ",$SIDEDATA_STRIP[v]"
        } else {
            "$fc,$SIDEDATA_STRIP"
        }

    private fun fmtSecs(v: Double): String = String.format(Locale.US, "%.3f", v)

    fun buildArgs(spec: ConvertSpec): List<String> {
        val args = ArrayList<String>()
        args += listOf("-hide_banner", "-y", "-nostats", "-progress", "pipe:1")

        if (spec.seekSecs != null && spec.seekSecs > 0.0) {
            args += "-ss"
            args += fmtSecs(spec.seekSecs)
        }
        // Remote HTTP headers are only valid on http(s) inputs. On Android all
        // remote inputs go through the loopback bridge, so headers are normally null.
        if (spec.inputHeaders != null && isHttpUrl(spec.input)) {
            args += "-headers"
            args += spec.inputHeaders
            args += "-reconnect"
            args += "1"
            args += "-reconnect_streamed"
            args += "1"
            args += "-reconnect_delay_max"
            args += "5"
        }
        args += "-i"
        args += spec.input

        if (spec.audioInput != null) {
            if (spec.seekSecs != null && spec.seekSecs > 0.0) {
                args += "-ss"
                args += fmtSecs(spec.seekSecs)
            }
            if (spec.inputHeaders != null && isHttpUrl(spec.audioInput)) {
                args += "-headers"
                args += spec.inputHeaders
                args += "-reconnect"
                args += "1"
                args += "-reconnect_streamed"
                args += "1"
                args += "-reconnect_delay_max"
                args += "5"
            }
            args += "-i"
            args += spec.audioInput
        }

        val muxExternal =
            spec.muxAssFile != null ||
                (spec.subtitles.needsMux() && spec.subtitles.source is SubtitleSource.External)
        var subtitleInputIndex = 0
        if (muxExternal) {
            val subPath =
                spec.muxAssFile
                    ?: (spec.subtitles.source as SubtitleSource.External).path
            subtitleInputIndex = if (spec.audioInput == null) 1 else 2
            args += "-i"
            args += subPath
        }

        if (spec.durationSecs != null) {
            args += "-t"
            args += fmtSecs(spec.durationSecs)
        }

        val v = spec.preset.video
        val burnActive =
            spec.subtitles.needsBurn() &&
                spec.subtitles.hasSubtitles() &&
                spec.burnAssFile != null
        val subsSuffix =
            if (burnActive) {
                val bare = spec.burnAssFile!!.substringAfterLast('/')
                ",subtitles='${escapeFilterPath(bare)}'"
            } else {
                ""
            }
        val fw = maxOf(v.width, 2)
        val fh = maxOf(v.height, 2)
        val inFlat = spec.input3d.isFlat
        // A flat 2D source must never be tagged/forced as 3D even if a caller
        // supplied an SBS output format or the preset requires SBS.
        val out3d = if (inFlat) Output3DFormat.MONO2D else spec.output3d
        val rotSwap =
            ((spec.inputRotation % 360) + 360) % 360 == 90 ||
                ((spec.inputRotation % 360) + 360) % 360 == 270
        val rfw: Int
        val rfh: Int
        if (spec.inputWidth == 0 || spec.inputHeight == 0) {
            rfw = 0
            rfh = 0
        } else if (rotSwap) {
            rfw = spec.inputHeight
            rfh = spec.inputWidth
        } else {
            rfw = spec.inputWidth
            rfh = spec.inputHeight
        }

        fun post(
            w: Int,
            h: Int,
            inDims: Pair<Int, Int>,
        ): String =
            if (inDims.first > 0) {
                zimgPostChain(inDims.first, inDims.second, w, h) ?: legacyPostChain(w, h)
            } else {
                legacyPostChain(w, h)
            }

        fun buildFc(): String {
            if (inFlat) {
                return "[0:V]${post(fw, fh, rfw to rfh)}$subsSuffix[v]"
            }
            if (out3d.isMono) {
                val eyeDims = spec.input3d.eyeFrameDims(rfw, rfh)
                return "[0:V]${monoEyeFilter(spec.input3d)},${post(fw, fh, eyeDims)}$subsSuffix[v]"
            }
            val (ew, eh) = if (out3d.eyeIsFullFrame()) fw to fh else (fw / 2) to fh
            val eyeIn = spec.input3d.eyeFrameDims(rfw, rfh)
            val eyeGeom = if (rfw > 0) eyeIn else null
            val split = splitFilterChainSized(spec.input3d, ew, eh, eyeGeom)
            return "[0:V]$split;${stackFilter(out3d)},format=yuv420p,setsar=1$subsSuffix[v]"
        }

        val fcTemplate: String? = v.filterComplex
        val useComplex = fcTemplate != null || !inFlat
        if (useComplex) {
            var fc =
                if (fcTemplate != null) {
                    val normalized = fcTemplate.replace("[0:v]", "[0:V]")
                    if (inFlat || out3d.isMono) {
                        buildFc()
                    } else {
                        val (tew, teh) = if (out3d.eyeIsFullFrame()) fw to fh else (fw / 2) to fh
                        val eyeIn = spec.input3d.eyeFrameDims(rfw, rfh)
                        val eyeGeom = if (rfw > 0) eyeIn else null
                        val split = splitFilterChainSized(spec.input3d, tew, teh, eyeGeom)
                        var expanded =
                            normalized
                                .replace("{SPLIT_TO_EYES}", split)
                                .replace("{SUBS}", subsSuffix)
                        expanded =
                            if (expanded.contains("{STACK}")) {
                                expanded.replace("{STACK}", stackFilter(out3d))
                            } else {
                                expanded.replace("[Leye_raw][Reye_raw]hstack", stackFilter(out3d))
                            }
                        expanded
                    }
                } else {
                    buildFc()
                }
            fc = stripStereo3dSideData(fc)
            if (spec.inputInterlaced && fc.startsWith("[0:V]")) {
                fc = "[0:V]yadif[deint];" + fc.replaceFirst("[0:V]", "[deint]")
            }
            args += "-filter_complex"
            args += fc
            args += "-map"
            args += "[v]"
        } else {
            args += "-map"
            args += "0:V:0"
            var vf = v.vf ?: ""
            if (spec.inputInterlaced) {
                vf = if (vf.isEmpty()) "yadif" else "yadif,$vf"
            }
            val scalePat =
                "scale=$fw:$fh:force_original_aspect_ratio=decrease:force_divisible_by=2"
            if (rfw > 0 && fh % 2 == 0 && vf.contains(scalePat)) {
                val cw = rfw - rfw % 2
                val ch = rfh - rfh % 2
                val (sw, sh) =
                    com.terry2010.retrovid.engine.geometry
                        .decreaseFitDims(cw, ch, fw, fh)
                if (sw > 0 && cw >= 2 && ch >= 2) {
                    val pre = if (cw != rfw || ch != rfh) "crop=w=$cw:h=$ch," else ""
                    val zimgStep =
                        "${pre}format=yuv420p16le,zscale=w=$sw:h=$sh:filter=spline36:" +
                            "dither=error_diffusion:min=bt709:m=bt709,format=yuv420p"
                    vf = vf.replace(scalePat, zimgStep)
                }
            }
            if (burnActive) {
                val bare = spec.burnAssFile!!.substringAfterLast('/')
                val subFilter = "subtitles='${escapeFilterPath(bare)}'"
                vf = if (vf.isEmpty()) subFilter else "$vf,$subFilter"
            }
            vf = if (vf.isEmpty()) SIDEDATA_STRIP else "$vf,$SIDEDATA_STRIP"
            args += "-vf"
            args += vf
        }

        args += "-map"
        if (spec.audioInput != null) {
            args += "1:a?"
        } else if (spec.audioTrack != null) {
            args += "0:a:${spec.audioTrack}"
        } else {
            args += "0:a?"
        }

        val muxEmbeddedTrack =
            if (spec.subtitles.needsMux()) {
                (spec.subtitles.source as? SubtitleSource.Embedded)?.track
            } else {
                null
            }
        if (spec.muxAssFile != null || muxExternal) {
            args += "-map"
            args += "$subtitleInputIndex:s:0"
        } else if (muxEmbeddedTrack != null) {
            args += "-map"
            args += "0:s:$muxEmbeddedTrack"
        } else {
            args += "-map"
            args += "-0:s"
        }

        args += "-c:v"
        args += v.codec
        val vPreset = v.preset
        if (vPreset != null && (v.codec.contains("264") || v.codec.contains("265") || v.codec == "libx264")) {
            args += "-preset"
            args += vPreset
        }
        if (v.crf != null) {
            if (v.codec == "libx264" || v.codec == "libx265") {
                args += "-crf"
                args += v.crf.toString()
            } else {
                args += "-q:v"
                args += v.crf.toString()
            }
        } else if (v.bitrate != null) {
            args += "-b:v"
            args += v.bitrate.toString()
        }
        val vProfile = v.profile
        if (vProfile != null && (v.codec == "libx264" || v.codec == "libx265")) {
            args += "-profile:v"
            args += vProfile
        }
        val vLevel = v.level
        if (vLevel != null && (v.codec == "libx264" || v.codec == "libx265")) {
            args += "-level"
            args += vLevel
        }
        val vPix = v.pixFmt
        if (vPix != null) {
            args += "-pix_fmt"
            args += vPix
        }
        if (v.fps > 0) {
            args += "-r"
            args += v.fps.toString()
        }
        val vPrim = v.colorPrimaries
        if (vPrim != null) {
            args += "-color_primaries"
            args += vPrim
        }
        val vTrc = v.colorTrc
        if (vTrc != null) {
            args += "-color_trc"
            args += vTrc
        }
        val vCs = v.colorspace
        if (vCs != null) {
            args += "-colorspace"
            args += vCs
        }
        val vX264 = v.x264Params
        if (vX264 != null && v.codec == "libx264") {
            args += "-x264-params"
            args += vX264
        }

        val a = spec.preset.audio
        if (a.codec == "copy") {
            args += "-c:a"
            args += "copy"
        } else {
            if (a.loudnorm) {
                val layout =
                    when (a.channels) {
                        1 -> "mono"
                        2 -> "stereo"
                        6 -> "5.1"
                        8 -> "7.1"
                        else -> "stereo"
                    }
                args += "-af"
                args += "aformat=channel_layouts=$layout:sample_rates=${a.sampleRate}," +
                    "loudnorm=I=-14:TP=-1.5:LRA=11"
            }
            args += "-c:a"
            args += a.codec
            args += "-b:a"
            args += a.bitrate
            args += "-ar"
            args += a.sampleRate.toString()
            args += "-ac"
            args += a.channels.toString()
        }

        if (muxEmbeddedTrack != null || muxExternal) {
            val inputIsAss = spec.muxAssFile != null
            val subCodec =
                when (spec.preset.container.format) {
                    "mp4" -> "mov_text"
                    "matroska", "mkv" ->
                        when {
                            inputIsAss -> "ass"
                            spec.subtitles.source is SubtitleSource.External -> {
                                val src = spec.subtitles.source as SubtitleSource.External
                                val ext = src.path.substringAfterLast('.', "").lowercase()
                                if (ext == "ass" || ext == "ssa") "ass" else "srt"
                            }
                            spec.subtitles.source is SubtitleSource.Embedded -> "ass"
                            else -> "srt"
                        }
                    else -> "srt"
                }
            args += "-c:s"
            args += subCodec
        }

        val movflags = spec.preset.container.movflags
        if (movflags != null) {
            args += "-movflags"
            args += movflags
        }
        val stereoMeta = out3d.stereoModeMetadata()
        if (stereoMeta != null) {
            args += "-metadata:s:v:0"
            args += "stereo_mode=$stereoMeta"
        }
        args += "-f"
        args += spec.preset.container.format
        args += spec.output
        return args
    }

    private fun isHttpUrl(s: String): Boolean = s.startsWith("http://") || s.startsWith("https://")
}
