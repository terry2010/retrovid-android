package com.terry2010.retrovid.platform.process

import android.content.Context
import com.terry2010.retrovid.model.SpawnSpec
import java.io.File

data class FfmpegBinaries(
    val ffmpeg: String,
    val ffprobe: String,
    val available: Boolean,
    val env: Map<String, String>,
)

class FfmpegEnvironment(
    private val context: Context,
) {
    private val filesDir: File get() = context.filesDir
    private val cacheDir: File get() = context.cacheDir

    fun resolve(): FfmpegBinaries {
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val ffmpeg = File(nativeDir, "libffmpeg.so").absolutePath
        val ffprobe = File(nativeDir, "libffprobe.so").absolutePath
        val available =
            File(ffmpeg).exists() &&
                File(ffmpeg).canExecute() &&
                File(ffprobe).exists() &&
                File(ffprobe).canExecute()
        return FfmpegBinaries(ffmpeg, ffprobe, available, buildEnv())
    }

    fun buildEnv(): Map<String, String> {
        val fftmp = File(cacheDir, "fftmp")
        val fontCache = File(cacheDir, "fontconfig")
        fftmp.mkdirs()
        fontCache.mkdirs()
        val fontConf = ensureFontsConf()
        return mapOf(
            "HOME" to filesDir.absolutePath,
            "TMPDIR" to fftmp.absolutePath,
            "FONTCONFIG_FILE" to fontConf.absolutePath,
            "XDG_CACHE_HOME" to cacheDir.absolutePath,
            "PATH" to "/system/bin:/system/xbin",
            "LC_ALL" to "C.UTF-8",
            "LANG" to "C.UTF-8",
        )
    }

    fun ensureFontsConf(): File {
        val dir = File(filesDir, "fonts")
        dir.mkdirs()
        val f = File(dir, "fonts.conf")
        val cache = File(cacheDir, "fontconfig").absolutePath
        val content =
            """
            <?xml version="1.0"?>
            <!DOCTYPE fontconfig SYSTEM "urn:fontconfig:fonts.dtd">
            <fontconfig>
              <dir>/system/fonts</dir>
              <dir>/system/font</dir>
              <dir>/product/fonts</dir>
              <dir>/product/font</dir>
              <dir>/vendor/fonts</dir>
              <cachedir>$cache</cachedir>
              <alias>
                <family>sans-serif</family>
                <prefer>
                  <family>Noto Sans CJK SC</family>
                  <family>Noto Sans CJK JP</family>
                  <family>Noto Sans</family>
                  <family>Roboto</family>
                  <family>Droid Sans Fallback</family>
                  <family>Droid Sans</family>
                </prefer>
              </alias>
              <alias>
                <family>monospace</family>
                <prefer><family>Droid Sans Mono</family><family>Noto Sans Mono</family></prefer>
              </alias>
            </fontconfig>
            """.trimIndent()
        try {
            if (!f.exists() || f.readText() != content) f.writeText(content)
        } catch (_: Exception) {
        }
        return f
    }

    suspend fun versionString(supervisor: com.terry2010.retrovid.model.ProcessSupervisor): String {
        val bins = resolve()
        if (!bins.available) return "unavailable"
        val res =
            supervisor.capture(
                SpawnSpec(bins.ffmpeg, listOf("-hide_banner", "-version"), null, bins.env),
                8000,
            )
        if (res.exitCode != 0) return "unavailable"
        val first = res.stdout.lineSequence().firstOrNull() ?: ""
        val conf =
            res.stdout
                .lines()
                .firstOrNull { it.contains("--enable-libass") }
                ?.trim() ?: ""
        return if (conf.isNotEmpty()) "$first ($conf)" else first
    }
}
