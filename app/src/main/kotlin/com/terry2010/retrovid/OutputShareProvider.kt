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
import java.util.UUID

/**
 * Read-only wrapper provider used for Android sharesheets. The URI path ends
 * with the real display file name (so OEM sharesheets that ignore ClipData
 * labels still show the file name instead of a MediaStore numeric id) while
 * data is streamed from the underlying MediaStore/FileProvider URI.
 *
 * Security: the backing target/mime are stored only in this process, keyed by
 * an unguessable token in the path. Earlier versions carried the target URI in
 * query parameters, which a receiving app with a temporary URI grant could
 * rewrite to read other content/file URIs with RetroVid's identity (confused
 * deputy). The query string is now ignored entirely.
 */
class OutputShareProvider : ContentProvider() {
    private data class Entry(
        val target: Uri,
        val displayName: String,
        val mime: String,
    )

    companion object {
        private const val MAX_ENTRIES = 32
        private const val TOKEN_LENGTH = 32

        private val entries =
            object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
                    size > MAX_ENTRIES
            }
        private val lock = Any()

        internal fun uri(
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
                    .take(180)
            val token = UUID.randomUUID().toString().replace("-", "")
            synchronized(lock) { entries[token] = Entry(target, safe, mime) }
            return Uri
                .Builder()
                .scheme("content")
                .authority("${context.packageName}.outshare")
                .appendPath("v")
                .appendPath(token)
                .appendPath(safe)
                .build()
        }

        internal fun clearEntriesForTest() {
            synchronized(lock) { entries.clear() }
        }

        internal fun targetForTest(uri: Uri): Uri? = entryOf(uri)?.target

        private fun entryOf(uri: Uri): Entry? {
            val segments = uri.pathSegments
            if (segments.size != 3 || segments[0] != "v") return null
            val token = segments[1]
            if (token.length != TOKEN_LENGTH) return null
            val entry = synchronized(lock) { entries[token] } ?: return null
            // Path must still be the exact token + original display name.
            if (entry.displayName != segments[2]) return null
            return entry
        }
    }

    override fun onCreate(): Boolean = true

    private fun nameOf(uri: Uri): String =
        uri.lastPathSegment?.takeIf { it.isNotBlank() } ?: "video"

    override fun getType(uri: Uri): String? {
        val entry = entryOf(uri) ?: return null
        if (entry.mime.isNotBlank() && entry.mime != "*/*") return entry.mime
        val ctx = context ?: return "application/octet-stream"
        return try {
            ctx.contentResolver.getType(entry.target)
        } catch (_: Exception) {
            null
        } ?: "application/octet-stream"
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
        val entry = entryOf(uri)
        val size: Long? =
            entry?.let { e ->
                querySize(ctx, e.target)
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
        val entry = entryOf(uri) ?: throw FileNotFoundException("missing target")
        if (mode != "r") throw SecurityException("read only")
        return ctx.contentResolver.openFileDescriptor(entry.target, "r")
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
