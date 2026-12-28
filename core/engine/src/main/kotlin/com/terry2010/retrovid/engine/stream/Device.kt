package com.terry2010.retrovid.engine.stream

import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.Input3DFormat
import kotlin.math.ceil
import kotlin.math.floor

enum class DeviceKind(
    val key: String,
    val label: String,
) {
    N3DS("3ds", "3DS"),
    VITA("vita", "PS Vita"),
    PSP("psp", "PSP"),
    PC("pc", "PC"),
    ;

    companion object {
        fun sniff(ua: String): DeviceKind {
            val u = ua.lowercase()
            return when {
                u.contains("tilefinch") -> PSP
                u.contains("playstation vita") || u.contains("psvita") -> VITA
                u.contains("nintendo 3ds") -> N3DS
                else -> PC
            }
        }

        fun fromKey(key: String?): DeviceKind? = entries.firstOrNull { it.key == key?.lowercase() }
    }
}

data class DeviceProfile(
    val maxW: Int,
    val maxH: Int,
    val vprofile: String,
    val level: String,
    val x264Params: String,
    val audioBitrate: String,
    val preset: String,
    val crf: Int,
    val maxMbRate: Long,
    val fpsCapStereo: Int,
    val fpsCapFlat: Int,
) {
    fun key(): String = "${maxW}x$maxH-$vprofile-$level-$preset-$crf"
}

object DeviceCatalog {
    fun profile(dev: DeviceKind): DeviceProfile =
        when (dev) {
            DeviceKind.PSP ->
                DeviceProfile(
                    maxW = 480,
                    maxH = 272,
                    vprofile = "baseline",
                    level = "2.1",
                    x264Params = "ref=3:bframes=0",
                    audioBitrate = "96k",
                    preset = "superfast",
                    crf = 23,
                    maxMbRate = 15300,
                    fpsCapStereo = 30,
                    fpsCapFlat = 30,
                )
            DeviceKind.N3DS ->
                DeviceProfile(
                    maxW = 800,
                    maxH = 240,
                    vprofile = "main",
                    level = "3.2",
                    x264Params = "ref=3",
                    audioBitrate = "128k",
                    preset = "veryfast",
                    crf = 19,
                    maxMbRate = 18000,
                    fpsCapStereo = 24,
                    fpsCapFlat = 30,
                )
            DeviceKind.VITA ->
                DeviceProfile(
                    maxW = 960,
                    maxH = 544,
                    vprofile = "high",
                    level = "3.1",
                    x264Params = "",
                    audioBitrate = "128k",
                    preset = "superfast",
                    crf = 22,
                    maxMbRate = 61200,
                    fpsCapStereo = 30,
                    fpsCapFlat = 30,
                )
            DeviceKind.PC ->
                DeviceProfile(
                    maxW = 1280,
                    maxH = 720,
                    vprofile = "high",
                    level = "4.0",
                    x264Params = "",
                    audioBitrate = "128k",
                    preset = "superfast",
                    crf = 21,
                    maxMbRate = Long.MAX_VALUE,
                    fpsCapStereo = 0,
                    fpsCapFlat = 0,
                )
        }

    fun is8BitPixfmt(pixFmt: String): Boolean = pixFmt == "yuv420p" || pixFmt == "yuvj420p"

    fun mbRate(
        w: Int,
        h: Int,
        fps: Double,
    ): Long? {
        if (fps <= 0.0) return null
        val mbs = ceil(w / 16.0).toLong() * ceil(h / 16.0).toLong()
        return floor(mbs * fps).toLong()
    }

    fun directPlayOk(
        dev: DeviceKind,
        container: String,
        vcodec: String,
        width: Int,
        height: Int,
        acodec: String,
        pixFmt: String,
        fps: Double,
    ): Boolean {
        val vok = vcodec == "h264" && is8BitPixfmt(pixFmt)
        val aok = acodec == "aac" || acodec == "mp3" || acodec.isEmpty()
        val prof = profile(dev)
        val sizeOk = width <= prof.maxW && height <= prof.maxH
        val rateOk = mbRate(width, height, fps)?.let { it <= prof.maxMbRate } ?: true
        val cok = container.contains("mp4") || container.contains("mov")
        return vok && aok && cok && sizeOk && rateOk
    }

    fun remuxOk(
        dev: DeviceKind,
        vcodec: String,
        width: Int,
        height: Int,
        pixFmt: String,
        fps: Double,
    ): Boolean {
        val prof = profile(dev)
        val rateOk = mbRate(width, height, fps)?.let { it <= prof.maxMbRate } ?: true
        return vcodec == "h264" &&
            is8BitPixfmt(pixFmt) &&
            width <= prof.maxW &&
            height <= prof.maxH &&
            rateOk
    }
}

enum class SessionInputKind { LOCAL, REMOTE }

data class SessionInput(
    val kind: SessionInputKind,
    val video: String,
    val audio: String? = null,
    val headers: String? = null,
)

data class XcodeParams(
    val prof: DeviceProfile,
    val input: SessionInput,
    val dir: String,
    val resume: Pair<Int, Double>? = null,
    val limitSecs: Double? = null,
    val layout: Input3DFormat = Input3DFormat.FLAT_2D,
    val interlaced: Boolean = false,
    val srcFps: Double = 0.0,
    val outMono: Boolean = false,
    /** Measured active picture rectangle (letterbox bars already excluded). */
    val letterboxCrop: ActiveArea? = null,
)

/** Even-aligned source crop rectangle produced by actual black-bar sampling. */
data class ActiveArea(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
) {
    companion object {
        fun fromLetterbox(
            bars: com.terry2010.retrovid.engine.detect.LetterboxBars?,
            width: Int,
            height: Int,
        ): ActiveArea? {
            if (bars == null || width < 16 || height < 16) return null
            var top = (bars.topFrac * height).toInt()
            top -= top % 2
            var bottom = (bars.bottomFrac * height).toInt()
            bottom -= bottom % 2
            val w = width - width % 2
            val h = (height - top - bottom).let { it - it % 2 }
            if (w < 16 || h < 16 || h >= height) return null
            return ActiveArea(0, top, w, h)
        }
    }
}

object StreamCommandBuilder {
    private fun fmt3(v: Double): String = String.format(java.util.Locale.US, "%.3f", v)

    /** Streaming xcode args (always libx264, HLS event playlist, copyts). */
    fun xcodeArgs(p: XcodeParams): List<String> {
        val prof = p.prof
        val maxw = prof.maxW
        val maxh = prof.maxH
        val force = "scale=$maxw:$maxh:force_divisible_by=2,setsar=1/2"
        val monoFit = "scale='min($maxw,iw)':'min($maxh,ih)':force_original_aspect_ratio=decrease:force_divisible_by=2"
        val fullSbsCrop =
            if (p.layout == Input3DFormat.SBS || p.layout == Input3DFormat.SBS_REVERSED) {
                p.letterboxCrop?.let { "crop=${it.width}:${it.height}:${it.x}:${it.y}," } ?: ""
            } else {
                ""
            }
        val vf =
            if (p.outMono) {
                when (p.layout) {
                    Input3DFormat.SBS, Input3DFormat.SBS_REVERSED -> "${fullSbsCrop}crop=iw/2:ih:0:0,$monoFit"
                    Input3DFormat.SBS_HALF, Input3DFormat.SBS_HALF_REVERSED ->
                        "crop=iw/2:ih:0:0,scale=iw*2:ih:force_divisible_by=2,$monoFit"
                    Input3DFormat.OU, Input3DFormat.OU_REVERSED -> "crop=iw:ih/2:0:0,$monoFit"
                    Input3DFormat.OU_HALF, Input3DFormat.OU_HALF_REVERSED ->
                        "crop=iw:ih/2:0:0,scale=iw:ih*2:force_divisible_by=2,$monoFit"
                    else -> monoFit
                }
            } else {
                when (p.layout) {
                    Input3DFormat.OU -> "stereo3d=abl:sbsl,$force"
                    Input3DFormat.OU_REVERSED -> "stereo3d=abr:sbsl,$force"
                    Input3DFormat.OU_HALF -> "stereo3d=abl:sbsl,scale=iw:ih*2:force_divisible_by=2,$force"
                    Input3DFormat.OU_HALF_REVERSED -> "stereo3d=abr:sbsl,scale=iw:ih*2:force_divisible_by=2,$force"
                    Input3DFormat.SBS, Input3DFormat.SBS_REVERSED -> "${fullSbsCrop}$force"
                    Input3DFormat.SBS_HALF, Input3DFormat.SBS_HALF_REVERSED -> force
                    else -> monoFit
                }
            }
        val args = ArrayList<String>()
        args += listOf("-hide_banner", "-nostdin")
        args += listOf("-copyts", "-hwaccel", "auto")
        when (p.input.kind) {
            SessionInputKind.LOCAL -> {
                if (p.resume != null) {
                    args += "-ss"
                    args += fmt3(p.resume.second)
                }
                args += listOf("-i", p.input.video)
                args += listOf("-map", "0:V:0", "-map", "0:a:0?")
            }
            SessionInputKind.REMOTE -> {
                fun emitInputOpts() {
                    args +=
                        listOf(
                            "-reconnect",
                            "1",
                            "-reconnect_streamed",
                            "1",
                            "-reconnect_delay_max",
                            "5",
                        )
                    if (!p.input.headers.isNullOrEmpty()) {
                        args += "-headers"
                        args += p.input.headers
                    }
                    if (p.resume != null) {
                        args += "-ss"
                        args += fmt3(p.resume.second)
                    }
                }
                emitInputOpts()
                args += listOf("-i", p.input.video)
                if (p.input.audio != null) {
                    emitInputOpts()
                    args += listOf("-i", p.input.audio)
                    args += listOf("-map", "0:V:0", "-map", "1:a:0?")
                } else {
                    args += listOf("-map", "0:V:0", "-map", "0:a:0?")
                }
            }
        }
        args +=
            listOf(
                "-c:v",
                "libx264",
                "-preset",
                prof.preset,
                "-profile:v",
                prof.vprofile,
                "-level",
                prof.level,
                "-crf",
                prof.crf.toString(),
                "-pix_fmt",
                "yuv420p",
            )
        var xp = prof.x264Params
        if (p.layout.isPackedStereo && !p.outMono) {
            if (xp.isNotEmpty()) xp += ":"
            xp += "frame-packing=3"
        }
        if (xp.isNotEmpty()) {
            args += "-x264-params"
            args += xp
        }
        val cap = if (p.layout.isPackedStereo && !p.outMono) prof.fpsCapStereo else prof.fpsCapFlat
        if (cap > 0 && p.srcFps > cap + 0.01) {
            args += "-r"
            args += cap.toString()
        }
        val vfBase = if (p.interlaced) "yadif,$vf" else vf
        // Strip propagated stereo3d frame side data so libx264 never inherits
        // input container stereo metadata; only explicit frame-packing=3 emits SEI.
        val vfFinal = "$vfBase,sidedata=mode=delete:type=STEREO3D"
        args += "-vf"
        args += vfFinal
        args += "-force_key_frames"
        args += "expr:gte(t,n_forced*${Constants.SEG_SECS})"
        args +=
            listOf(
                "-c:a",
                "aac",
                "-b:a",
                prof.audioBitrate,
                "-ac",
                "2",
                "-af",
                "aformat=channel_layouts=stereo:sample_rates=48000,loudnorm=I=-14:TP=-1.5:LRA=11",
                "-ar",
                "48000",
                "-f",
                "hls",
                "-hls_time",
                Constants.SEG_SECS.toString(),
                "-hls_list_size",
                "0",
                "-hls_playlist_type",
                "event",
                "-hls_flags",
                "independent_segments+temp_file",
            )
        args += "-hls_segment_filename"
        args += "${p.dir.trimEnd('/')}/seg%05d.ts"
        if (p.resume != null) {
            args += "-start_number"
            args += p.resume.first.toString()
        }
        if (p.limitSecs != null) {
            args += "-t"
            args += fmt3(p.limitSecs)
        }
        args += "${p.dir.trimEnd('/')}/index.m3u8"
        return args
    }

    /** Remux (video copy) HLS session args. */
    fun remuxArgs(
        prof: DeviceProfile,
        input: SessionInput,
        dir: String,
        resume: Pair<Int, Double>? = null,
        limitSecs: Double? = null,
    ): List<String> {
        val args = ArrayList<String>()
        args += listOf("-hide_banner", "-nostdin", "-copyts", "-hwaccel", "auto")
        if (input.kind == SessionInputKind.LOCAL) {
            if (resume != null) {
                args += "-ss"
                args += fmt3(resume.second)
            }
            args += listOf("-i", input.video)
            args += listOf("-map", "0:V:0", "-map", "0:a:0?")
        } else {
            if (resume != null) {
                args += "-ss"
                args += fmt3(resume.second)
            }
            args += listOf("-i", input.video)
            args += listOf("-map", "0:V:0", "-map", "0:a:0?")
        }
        args += listOf("-c:v", "copy")
        args +=
            listOf(
                "-c:a",
                "aac",
                "-b:a",
                prof.audioBitrate,
                "-ac",
                "2",
                "-af",
                "aformat=channel_layouts=stereo:sample_rates=48000,loudnorm=I=-14:TP=-1.5:LRA=11",
                "-ar",
                "48000",
                "-f",
                "hls",
                "-hls_time",
                Constants.SEG_SECS.toString(),
                "-hls_list_size",
                "0",
                "-hls_playlist_type",
                "event",
                "-hls_flags",
                "independent_segments+temp_file",
            )
        args += "-hls_segment_filename"
        args += "${dir.trimEnd('/')}/seg%05d.ts"
        if (resume != null) {
            args += "-start_number"
            args += resume.first.toString()
        }
        if (limitSecs != null) {
            args += "-t"
            args += fmt3(limitSecs)
        }
        args += "${dir.trimEnd('/')}/index.m3u8"
        return args
    }
}
