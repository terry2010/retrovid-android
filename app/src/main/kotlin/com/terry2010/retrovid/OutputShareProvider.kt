package com.terry2010.retrovid

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.FileNotFoundException

/**
 * Read-only wrapper provider used for Android sharesheets. The URI path ends
 * with the real display file name (so OEM sharesheets that ignore ClipData
 * labels still show the file name instead of a MediaStore numeric id) while
 * data is streamed from the underlying MediaStore/FileProvider URI.
 */
class OutputShareProvider : ContentProvider() {
    companion object {
        fun uri(
            context: Context,
            target: Uri,
            displayName: String,
            mime: String,
        ): Uri {
            val safe =
                displayName
                    .replace('/', '_')
                    .replace('\\', '_')
                    .ifBlank { "video" }
            return Uri
                .Builder()
                .scheme("content")
                .authority("${context.packageName}.outshare")
                .appendPath("v")
                .appendPath(safe)
                .appendQueryParameter("target", target.toString())
                .appendQueryParameter("mime", mime)
                .build()
        }
    }

    override fun onCreate(): Boolean = true

    private fun targetOf(uri: Uri): Uri? {
        val raw = uri.getQueryParameter("target") ?: return null
        val target = Uri.parse(raw)
        if (target.scheme != "content" && target.scheme != "file") return null
        return target
    }

    private fun nameOf(uri: Uri): String =
        uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: "video"

    override fun getType(uri: Uri): String? {
        val mime = uri.getQueryParameter("mime")
        if (!mime.isNullOrBlank() && mime != "*/*") return mime
        val ctx = context ?: return "application/octet-stream"
        return targetOf(uri)?.let { ctx.contentResolver.getType(it) } ?: "application/octet-stream"
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val ctx = context
        val cols =
            projection?.takeIf { it.isNotEmpty() }
                ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val target = targetOf(uri)
        val size: Long? =
            target?.let { t ->
                querySize(ctx, t)
            }
        val row = arrayOfNulls<Any>(cols.size)
        for ((i, col) in cols.withIndex()) {
            when (col) {
                OpenableColumns.DISPLAY_NAME -> row[i] = nameOf(uri)
                OpenableColumns.SIZE -> row[i] = size ?: -1L
            }
        }
        cursor.addRow(row)
        return cursor
    }

    private fun querySize(
        ctx: Context?,
        target: Uri,
    ): Long? {
        if (ctx == null) return null
        try {
            ctx.contentResolver
                .query(target, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0 && !c.isNull(idx)) return c.getLong(idx)
                    }
                }
        } catch (_: Exception) {
        }
        return try {
            ctx.contentResolver.openFileDescriptor(target, "r")?.use { it.statSize }
        } catch (_: Exception) {
            null
        }
    }

    override fun openFile(
        uri: Uri,
        mode: String,
    ): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("no context")
        val target = targetOf(uri) ?: throw FileNotFoundException("missing target")
        if (!mode.startsWith("r")) throw SecurityException("read only")
        return ctx.contentResolver.openFileDescriptor(target, "r")
            ?: throw FileNotFoundException("cannot open target")
    }

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ): Uri? = throw UnsupportedOperationException("read only")

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
