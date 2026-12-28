package com.terry2010.retrovid.platform.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.terry2010.retrovid.data.storage.MediaPublisher
import com.terry2010.retrovid.data.storage.PublishedFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Publishes completed conversions to MediaStore Movies/RetroVid/<subdir>/ on
 * API 29+ using IS_PENDING atomic publish; API 26-28 falls back to public dir
 * + MediaScanner. Never deletes user files.
 */
class MediaStorePublisher(
    private val context: Context,
) : MediaPublisher {
    private val resolver get() = context.contentResolver
    private val baseRelative = "Movies/RetroVid"

    private fun relativePath(relSubdir: String): String {
        val clean = relSubdir.trim('/')
        return if (clean.isEmpty()) "$baseRelative/" else "$baseRelative/$clean/"
    }

    private fun legacyDir(relSubdir: String): File {
        val clean = relSubdir.trim('/')
        val base = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "RetroVid")
        return if (clean.isEmpty()) base else File(base, clean)
    }

    override suspend fun exists(
        relSubdir: String,
        displayName: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= 29) {
                val rel = relativePath(relSubdir)
                val uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                try {
                    resolver
                        .query(
                            uri,
                            arrayOf(MediaStore.Video.Media._ID),
                            "${MediaStore.Video.Media.RELATIVE_PATH}=? AND ${MediaStore.Video.Media.DISPLAY_NAME}=?",
                            arrayOf(rel, displayName),
                            null,
                        )?.use { c -> c.moveToFirst() } ?: false
                } catch (e: Exception) {
                    false
                }
            } else {
                File(legacyDir(relSubdir), displayName).exists()
            }
        }

    override suspend fun publish(
        staging: File,
        relSubdir: String,
        desiredName: String,
        mime: String,
        overwrite: Boolean,
    ): PublishedFile =
        withContext(Dispatchers.IO) {
            if (!staging.exists()) throw IOException("staging file missing")
            if (Build.VERSION.SDK_INT >= 29) {
                publishModern(staging, relSubdir, desiredName, mime, overwrite)
            } else {
                publishLegacy(staging, relSubdir, desiredName, overwrite)
            }
        }

    private fun dedupeCandidate(
        desiredName: String,
        index: Int,
    ): String {
        if (index == 0) return desiredName
        val dot = desiredName.lastIndexOf('.')
        return if (dot > 0) {
            "${desiredName.substring(0, dot)}_$index${desiredName.substring(dot)}"
        } else {
            "${desiredName}_$index"
        }
    }

    private suspend fun publishModern(
        staging: File,
        relSubdir: String,
        desiredName: String,
        mime: String,
        overwrite: Boolean,
    ): PublishedFile {
        val rel = relativePath(relSubdir)
        var i = 0
        if (!overwrite) {
            while (exists(relSubdir, dedupeCandidate(desiredName, i))) i++
        }
        val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        // Without READ_MEDIA_VIDEO the app cannot see files created by a previous
        // install/data generation, so exists() may miss a collision; MediaStore then
        // silently renames the insert to "name (1).ext". Detect that after insert and
        // retry with our own _1/_2 naming until the assigned name matches.
        val maxAttempts = 10_000
        while (true) {
            val chosen = if (overwrite) desiredName else dedupeCandidate(desiredName, i)
            if (overwrite) {
                // Overwrite existing same-name pending entry is forbidden; overwrite means
                // reuse/replace: delete previous owned row first if present.
                try {
                    val old =
                        resolver
                            .query(
                                collection,
                                arrayOf(MediaStore.Video.Media._ID),
                                "${MediaStore.Video.Media.RELATIVE_PATH}=? AND ${MediaStore.Video.Media.DISPLAY_NAME}=?",
                                arrayOf(rel, chosen),
                                null,
                            )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                    if (old != null) {
                        val oldUri = Uri.withAppendedPath(collection, old.toString())
                        resolver.delete(oldUri, null, null)
                    }
                } catch (_: Exception) {
                }
            }
            val values =
                ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, chosen)
                    put(MediaStore.Video.Media.MIME_TYPE, mime)
                    put(MediaStore.Video.Media.RELATIVE_PATH, rel)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore insert failed")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    staging.inputStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                        out.flush()
                    }
                } ?: throw IOException("MediaStore openOutputStream failed")
                val finish = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, finish, null, null)
                // Query the final display name only after IS_PENDING=0: while pending
                // the provider still reports the requested name even if the commit
                // disambiguated it to "name (n).ext" for a pre-existing file.
                val assigned =
                    try {
                        resolver
                            .query(uri, arrayOf(MediaStore.Video.Media.DISPLAY_NAME), null, null, null)
                            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: chosen
                    } catch (_: Exception) {
                        chosen
                    }
                if (!overwrite && assigned != chosen && i < maxAttempts) {
                    try {
                        resolver.delete(uri, null, null)
                    } catch (_: Exception) {
                    }
                    i++
                    continue
                }
                val relPath = rel.trimEnd('/') + "/" + assigned
                return PublishedFile(uri.toString(), relPath, assigned)
            } catch (e: Exception) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
                throw IOException("MediaStore publish failed: ${e.message}", e)
            }
        }
    }

    private suspend fun publishLegacy(
        staging: File,
        relSubdir: String,
        desiredName: String,
        overwrite: Boolean,
    ): PublishedFile {
        val dir = legacyDir(relSubdir)
        if (!dir.exists() && !dir.mkdirs()) throw IOException("cannot create output dir")
        var chosen = desiredName
        if (!overwrite) {
            var i = 0
            while (File(dir, dedupeCandidate(desiredName, i)).exists()) i++
            chosen = dedupeCandidate(desiredName, i)
        }
        val target = File(dir, chosen)
        val part = File(dir, chosen + ".part")
        staging.inputStream().use { input ->
            part.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
            }
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) {
            part.delete()
            throw IOException("legacy publish rename failed")
        }
        try {
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null, null)
        } catch (_: Exception) {
        }
        val clean = relSubdir.trim('/')
        val relPath = if (clean.isEmpty()) "Movies/RetroVid/$chosen" else "Movies/RetroVid/$clean/$chosen"
        return PublishedFile(Uri.fromFile(target).toString(), relPath, chosen)
    }
}
