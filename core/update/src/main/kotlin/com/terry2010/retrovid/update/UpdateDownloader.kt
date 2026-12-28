package com.terry2010.retrovid.update

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

sealed interface DownloadResult {
    data class Ok(val file: File, val sha256: String) : DownloadResult
    data object Cancelled : DownloadResult
    data class Failed(val reason: String) : DownloadResult
}

object UpdateDownloader {
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Pick the self-updating Android APK asset for arm64. Play-flavor APKs
     * ("-play-android.apk") are excluded: they are built with SELF_UPDATE=false
     * and must only be distributed via the store/browser download.
     */
    fun pickAndroidAsset(info: UpdateInfo): Pair<String, String>? {
        val candidates = info.assets.filter { (name, _) ->
            name.endsWith(".apk", ignoreCase = true) &&
                name.contains("android", ignoreCase = true) &&
                !name.contains("play", ignoreCase = true)
        }
        return candidates.firstOrNull { it.first.contains("arm64", ignoreCase = true) }
            ?: candidates.firstOrNull()
    }

    /**
     * GitHub release asset URL contract: the tag is a mandatory path component,
     * `releases/tag/<tag>` → `releases/download/<tag>/<asset>`.
     */
    fun assetUrl(info: UpdateInfo, assetName: String): String? {
        val base = info.url ?: return null
        val marker = "/releases/tag/"
        val idx = base.indexOf(marker)
        if (idx < 0) return null
        val repoBase = base.substring(0, idx)
        val tag = base.substring(idx + marker.length)
        if (tag.isEmpty() || tag.contains('/') || tag.contains('?')) return null
        return "$repoBase/releases/download/$tag/$assetName"
    }

    fun download(
        url: String,
        dest: File,
        expectedSha256: String,
        client: OkHttpClient,
        cancel: AtomicBoolean,
        onProgress: (downloaded: Long, total: Long?) -> Unit = { _, _ -> },
    ): DownloadResult {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        try {
            val req = Request.Builder().url(url).header("User-Agent", "retrovid-android").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return DownloadResult.Failed("HTTP ${resp.code}")
                val body = resp.body ?: return DownloadResult.Failed("empty body")
                val total = body.contentLength().takeIf { it > 0 }
                var downloaded = 0L
                FileOutputStream(tmp).use { out ->
                    body.byteStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            if (cancel.get()) {
                                tmp.delete()
                                return DownloadResult.Cancelled
                            }
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            downloaded += n
                            if (downloaded > 1024L * 1024 * 1024) {
                                tmp.delete()
                                return DownloadResult.Failed("download exceeds 1 GiB")
                            }
                            onProgress(downloaded, total)
                        }
                    }
                }
                if (cancel.get()) {
                    tmp.delete()
                    return DownloadResult.Cancelled
                }
                val sha = sha256Hex(tmp)
                if (!sha.equals(expectedSha256, ignoreCase = true)) {
                    tmp.delete()
                    return DownloadResult.Failed("sha256 mismatch")
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                return DownloadResult.Ok(dest, sha)
            }
        } catch (e: Exception) {
            tmp.delete()
            return DownloadResult.Failed(e.message ?: "download failed")
        }
    }
}
