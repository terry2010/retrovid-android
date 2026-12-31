package com.terry2010.retrovid.data.subtitle

import com.terry2010.retrovid.engine.command.AssStyleSpec
import com.terry2010.retrovid.engine.command.SubtitleOptions
import com.terry2010.retrovid.engine.command.resolveSubtitleMode
import com.terry2010.retrovid.engine.subtitle.AssGenerator
import com.terry2010.retrovid.engine.subtitle.SubtitleEncoding
import com.terry2010.retrovid.engine.subtitle.SubtitleEvent
import com.terry2010.retrovid.engine.subtitle.SubtitleParser
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.CustomSubtitleStyle
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.model.SubtitleMode
import com.terry2010.retrovid.model.SubtitleSource
import com.terry2010.retrovid.model.SubtitleStyleOverride
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.roundToInt

data class PreparedSubtitles(
    val options: SubtitleOptions,
    val burnAssFile: String? = null,
    val muxAssFile: String? = null,
    val assDir: String? = null,
    val style: AssStyleSpec = AssStyleSpec(),
    val warning: String? = null,
)

object StyleMerger {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun parseOverride(raw: String?): SubtitleStyleOverride? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString<SubtitleStyleOverride>(raw)
        } catch (e: Exception) {
            null
        }
    }

    fun encodeOverride(o: SubtitleStyleOverride): String = json.encodeToString(SubtitleStyleOverride.serializer(), o)

    fun finalStyle(
        job: Job,
        preset: Preset,
        customStyles: List<CustomSubtitleStyle> = emptyList(),
    ): AssStyleSpec {
        val spec = preset.subtitle
        val o = parseOverride(job.subtitleStyleJson) ?: SubtitleStyleOverride()
        val named = o.stylePresetName?.let { n -> customStyles.firstOrNull { it.name == n } }
        return AssStyleSpec(
            fontName = o.fontName ?: spec.fontName,
            fontSize = o.fontSize ?: spec.fontSize,
            primaryColor = o.primaryColor ?: named?.primaryColor ?: spec.primaryColor,
            outlineColor = o.outlineColor ?: named?.outlineColor ?: spec.outlineColor,
            outlineWidth = o.outlineWidth ?: spec.outlineWidth,
            marginV = o.marginV ?: spec.marginV,
            bold = o.bold ?: spec.bold,
        )
    }

    fun depthPx(job: Job): Int {
        val d = parseOverride(job.subtitleStyleJson)?.depth ?: 0.0
        return d.coerceIn(-8.0, 8.0).roundToInt()
    }
}

class SubtitlePipeline(
    private val supervisor: ProcessSupervisor,
    private val ffmpegPath: String,
    private val env: Map<String, String>,
    private val websubsDir: File? = null,
) {
    private fun resolvePlatformSource(source: SubtitleSource.Platform): File? {
        val dir = websubsDir ?: return null
        if (!dir.exists()) return null
        val files =
            dir
                .listFiles { f -> f.isFile && (f.name.endsWith(".srt") || f.name.endsWith(".ass")) }
                ?.sortedBy { it.name } ?: return null
        val lang = source.lang
        if (!lang.isNullOrBlank()) {
            files.firstOrNull { it.name.contains(lang, ignoreCase = true) }?.let { return it }
        }
        return files.firstOrNull()
    }

    /**
     * Prepare subtitle artifacts for one conversion. Never throws: subtitle
     * failures downgrade to a warning and conversion continues without subtitles.
     */
    suspend fun prepare(
        job: Job,
        preset: Preset,
        inputFile: String,
        output3d: Output3DFormat,
        workDir: File,
        customStyles: List<CustomSubtitleStyle>,
        logTail: MutableList<String> = ArrayList(),
    ): PreparedSubtitles {
        val source = SubtitleSource.decode(job.subtitleSource)
        val mode = resolveSubtitleMode(SubtitleMode.fromKey(job.subtitleMode), preset)
        val style = StyleMerger.finalStyle(job, preset, customStyles)
        if (source == SubtitleSource.None) {
            return PreparedSubtitles(SubtitleOptions(mode, SubtitleSource.None), style = style)
        }
        val effectiveSource: SubtitleSource =
            when (source) {
                is SubtitleSource.Platform ->
                    resolvePlatformSource(source)?.let { SubtitleSource.External(it.absolutePath) }
                        ?: source
                else -> source
            }
        val options = SubtitleOptions(mode, effectiveSource)
        if (effectiveSource is SubtitleSource.Platform) {
            logTail.add("warning: platform subtitle not downloaded")
            return PreparedSubtitles(options, style = style, warning = "platform subtitle missing")
        }
        workDir.mkdirs()
        val burnNeeded = mode == SubtitleMode.BURN
        val muxNeeded = mode == SubtitleMode.MUX
        var burnFile: String? = null
        var muxFile: String? = null
        var warning: String? = null

        if (effectiveSource is SubtitleSource.Embedded) {
            val track = effectiveSource.track
            val probe =
                supervisor.capture(
                    SpawnSpec(
                        ffmpegPath,
                        listOf("-v", "error", "-i", inputFile, "-map", "0:s:$track", "-f", "srt", "-"),
                        null,
                        env,
                    ),
                    15_000,
                )
            val events =
                if (probe.exitCode == 0 && probe.stdout.isNotBlank()) {
                    try {
                        SubtitleParser.parseSrt(probe.stdout)
                    } catch (e: Exception) {
                        logTail.add("warning: embedded subtitle parse failed: ${e.message}")
                        warning = "embedded subtitle parse failed"
                        emptyList()
                    }
                } else {
                    logTail.add("warning: embedded subtitle extraction failed: ${probe.stderr.take(200)}")
                    warning = "embedded subtitle extraction failed"
                    emptyList()
                }
            if (probe.exitCode == 0) {
                if (burnNeeded) {
                    val shifted = SubtitleParser.shiftForSeek(events, job.seekSecs)
                    val ass = generateLayoutAss(shifted, output3d, preset, style, job)
                    val f = File(workDir, "burn_${System.nanoTime()}.ass")
                    f.writeText(ass, Charsets.UTF_8)
                    burnFile = f.absolutePath
                }
                // Embedded mux uses the original track directly (no second input needed).
                if (!burnNeeded && muxNeeded && events.isEmpty()) warning = "embedded subtitle empty"
            }
        } else if (effectiveSource is SubtitleSource.External) {
            val src = File(effectiveSource.path)
            if (!src.exists()) {
                logTail.add("warning: subtitle file missing: ${effectiveSource.path}")
                return PreparedSubtitles(options, style = style, warning = "subtitle file missing")
            }
            if (src.length() > Constants.MAX_SUBTITLE_FILE_BYTES) {
                logTail.add("warning: subtitle file too large")
                return PreparedSubtitles(options, style = style, warning = "subtitle file too large")
            }
            val bytes =
                try {
                    readBounded(src)
                } catch (e: Exception) {
                    logTail.add("warning: subtitle read failed: ${e.message}")
                    null
                }
            if (bytes == null) {
                return PreparedSubtitles(options, style = style, warning = "subtitle read failed")
            }
            val text = SubtitleEncoding.decodeToUtf8(bytes)
            val events =
                try {
                    SubtitleParser.parseAny(text, src.name)
                } catch (e: Exception) {
                    logTail.add("warning: subtitle parse failed: ${e.message}")
                    emptyList()
                }
            if (events.isEmpty()) {
                logTail.add("warning: subtitle has no events")
                warning = "subtitle has no events"
            }
            val shifted = SubtitleParser.shiftForSeek(events, job.seekSecs)
            if (burnNeeded) {
                val ass = generateLayoutAss(shifted, output3d, preset, style, job)
                val f = File(workDir, "burn_${System.nanoTime()}.ass")
                f.writeText(ass, Charsets.UTF_8)
                burnFile = f.absolutePath
            }
            if (muxNeeded) {
                // Flat single-copy styled ASS track for soft mux.
                val ass =
                    AssGenerator.generateAss(
                        shifted,
                        com.terry2010.retrovid.engine.subtitle.AssLayout.Flat(
                            maxOf(preset.video.width, 2),
                            maxOf(preset.video.height, 2),
                        ),
                        style,
                    )
                val f = File(workDir, "mux_${System.nanoTime()}.ass")
                f.writeText(ass, Charsets.UTF_8)
                muxFile = f.absolutePath
            }
        }
        return PreparedSubtitles(
            options = options,
            burnAssFile = burnFile,
            muxAssFile = muxFile,
            assDir = workDir.absolutePath,
            style = style,
            warning = warning,
        )
    }

    private fun generateLayoutAss(
        events: List<SubtitleEvent>,
        output3d: Output3DFormat,
        preset: Preset,
        style: AssStyleSpec,
        job: Job,
    ): String {
        val layout =
            AssGenerator.layoutFor(
                output3d,
                preset.video.width,
                preset.video.height,
                StyleMerger.depthPx(job),
            )
        return AssGenerator.generateAss(events, layout, style)
    }

    private fun readBounded(file: File): ByteArray? {
        if (!file.isFile || file.length() > Constants.MAX_SUBTITLE_FILE_BYTES) return null
        return file.inputStream().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                if (out.size() + n > Constants.MAX_SUBTITLE_FILE_BYTES) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    /** Stream subtitle source → WebVTT bytes (for /sub/{id}); null if unavailable. */
    suspend fun toVtt(
        job: Job,
        inputFile: String,
    ): String? {
        val source = SubtitleSource.decode(job.subtitleSource)
        return when (source) {
            is SubtitleSource.External -> {
                val f = File(source.path)
                if (!f.exists()) return null
                try {
                    val text = SubtitleEncoding.decodeToUtf8(readBounded(f) ?: return null)
                    com.terry2010.retrovid.engine.subtitle.VttConverter
                        .convert(text, f.name)
                } catch (e: Exception) {
                    null
                }
            }
            is SubtitleSource.Platform -> {
                val f = resolvePlatformSource(source) ?: return null
                try {
                    val text = SubtitleEncoding.decodeToUtf8(readBounded(f) ?: return null)
                    com.terry2010.retrovid.engine.subtitle.VttConverter
                        .convert(text, f.name)
                } catch (e: Exception) {
                    null
                }
            }
            is SubtitleSource.Embedded -> {
                val res =
                    supervisor.capture(
                        SpawnSpec(
                            ffmpegPath,
                            listOf("-v", "error", "-i", inputFile, "-map", "0:s:${source.track}", "-f", "srt", "-"),
                            null,
                            env,
                        ),
                        15_000,
                    )
                if (res.exitCode != 0 || res.stdout.isBlank()) return null
                try {
                    com.terry2010.retrovid.engine.subtitle.VttConverter
                        .convert(res.stdout, "x.srt")
                } catch (e: Exception) {
                    null
                }
            }
            SubtitleSource.None -> null
        }
    }
}
