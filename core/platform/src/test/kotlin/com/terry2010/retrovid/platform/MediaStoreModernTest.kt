package com.terry2010.retrovid.platform

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.terry2010.retrovid.platform.storage.MediaStorePublisher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class MediaStoreModernTest {
    data class Row(
        val id: Long,
        val rel: String,
        val displayName: String,
        var assignedName: String = displayName,
        var pending: Int = 1,
        val mime: String = "",
    )

    class FakeMediaProvider : ContentProvider() {
        val rows = LinkedHashMap<Long, Row>()
        var nextId = 1L
        var failInsert = false
        var throwOnCollectionQuery = false
        var throwOnNameQuery = false
        var throwOnDelete = false
        var returnEmptyAssigned = false
        var collisionForId: Long? = null
        var collisionAssignedName: String? = null
        var insertCount = 0
        var deleteCount = 0

        fun reset() {
            rows.clear()
            nextId = 1L
            failInsert = false
            throwOnCollectionQuery = false
            throwOnNameQuery = false
            throwOnDelete = false
            returnEmptyAssigned = false
            collisionForId = null
            collisionAssignedName = null
            insertCount = 0
            deleteCount = 0
        }

        fun seed(
            rel: String,
            name: String,
        ): Long {
            val id = nextId++
            rows[id] = Row(id, rel, name, name, 0)
            return id
        }

        override fun onCreate(): Boolean = true

        override fun getType(uri: Uri): String? = null

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cols = projection ?: arrayOf(MediaStore.Video.Media._ID)
            val idSeg = uri.lastPathSegment?.toLongOrNull()
            if (idSeg != null && uri.pathSegments.size >= 2) {
                if (throwOnNameQuery) throw RuntimeException("name query failed")
                val row = rows[idSeg] ?: return MatrixCursor(cols)
                val cursor = MatrixCursor(cols)
                if (returnEmptyAssigned) return cursor
                val vals: Array<Any?> =
                    Array(cols.size) { i ->
                        val c = cols[i]
                        when {
                            c.equals(MediaStore.Video.Media._ID, ignoreCase = true) -> row.id
                            c.equals(MediaStore.Video.Media.DISPLAY_NAME, ignoreCase = true) -> row.assignedName
                            else -> null
                        }
                    }
                cursor.addRow(vals)
                return cursor
            }
            if (throwOnCollectionQuery) throw RuntimeException("collection query failed")
            val rel = selectionArgs?.getOrNull(0)
            val name = selectionArgs?.getOrNull(1)
            val matches = rows.values.filter { it.rel == rel && it.displayName == name }
            val cursor = MatrixCursor(cols)
            for (row in matches) {
                val vals: Array<Any?> =
                    Array(cols.size) { i ->
                        val c = cols[i]
                        when {
                            c.equals(MediaStore.Video.Media._ID, ignoreCase = true) -> row.id
                            c.equals(MediaStore.Video.Media.DISPLAY_NAME, ignoreCase = true) -> row.displayName
                            else -> null
                        }
                    }
                cursor.addRow(vals)
            }
            return cursor
        }

        override fun insert(
            uri: Uri,
            values: ContentValues?,
        ): Uri? {
            insertCount++
            if (failInsert) return null
            val id = nextId++
            val row =
                Row(
                    id = id,
                    rel = values?.getAsString(MediaStore.Video.Media.RELATIVE_PATH) ?: "",
                    displayName = values?.getAsString(MediaStore.Video.Media.DISPLAY_NAME) ?: "",
                    mime = values?.getAsString(MediaStore.Video.Media.MIME_TYPE) ?: "",
                    pending = values?.getAsInteger(MediaStore.Video.Media.IS_PENDING) ?: 1,
                )
            rows[id] = row
            return ContentUris.withAppendedId(uri, id)
        }

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            val id = uri.lastPathSegment?.toLongOrNull() ?: return 0
            val row = rows[id] ?: return 0
            val pending = values?.getAsInteger(MediaStore.Video.Media.IS_PENDING)
            if (pending != null) row.pending = pending
            if (pending == 0 && collisionForId == id) {
                row.assignedName = collisionAssignedName ?: row.displayName
            } else if (pending == 0) {
                row.assignedName = row.displayName
            }
            return 1
        }

        override fun delete(
            uri: Uri,
            selection: String?,
            selectionArgs: Array<out String>?,
        ): Int {
            deleteCount++
            if (throwOnDelete) throw RuntimeException("delete failed")
            val id = uri.lastPathSegment?.toLongOrNull() ?: return 0
            return if (rows.remove(id) != null) 1 else 0
        }
    }

    private lateinit var ctx: Context
    private lateinit var provider: FakeMediaProvider
    private val outputs = LinkedHashMap<Long, ByteArrayOutputStream>()

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        provider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, MediaStore.AUTHORITY)
        provider.reset()
        val shadow = shadowOf(ctx.contentResolver)
        for (id in 1L..40L) {
            val stream = ByteArrayOutputStream()
            outputs[id] = stream
            shadow.registerOutputStream(ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id), stream)
        }
    }

    private fun staging(root: File): File = File(root, "staging.mp4").apply { writeBytes(ByteArray(100) { 7 }) }

    private fun breakStream(id: Long) {
        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
        shadowOf(ctx.contentResolver).registerOutputStreamSupplier(uri) { throw IOException("stream boom") }
    }

    @Test
    @Config(sdk = [28])
    fun legacyPublishRenameFailureThrowsAndCleansPartFile() =
        runBlocking {
            val root = Files.createTempDirectory("media-legacy-fail").toFile()
            val movies = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES)
            val blocked = File(movies, "RetroVid/3DS/blocked.mp4")
            try {
                blocked.mkdirs()
                File(blocked, "keep").writeText("keep")
                val publisher = MediaStorePublisher(ctx)
                val staging = staging(root)
                try {
                    publisher.publish(staging, "3DS", "blocked.mp4", "video/mp4", overwrite = true)
                    fail("rename onto non-empty directory must fail")
                } catch (e: IOException) {
                    assertTrue(e.message!!.contains("rename failed"))
                }
                assertFalse(File(blocked.parentFile, "blocked.mp4.part").exists())
                assertTrue(File(blocked, "keep").exists())
            } finally {
                blocked.deleteRecursively()
                root.deleteRecursively()
            }
        }

    @Test
    fun modernExistsNormalizesRelativePathAndHandlesQueryFailure() =
        runBlocking {
            val root = Files.createTempDirectory("media-exists").toFile()
            try {
                val publisher = MediaStorePublisher(ctx)
                provider.seed("Movies/RetroVid/3DS/", "movie.mp4")
                provider.seed("Movies/RetroVid/", "root.mp4")
                assertTrue(publisher.exists("3DS", "movie.mp4"))
                assertTrue(publisher.exists("/3DS/", "movie.mp4"))
                assertTrue(publisher.exists("", "root.mp4"))
                assertFalse(publisher.exists("3DS", "missing.mp4"))
                provider.throwOnCollectionQuery = true
                assertFalse(publisher.exists("3DS", "movie.mp4"))
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun modernPublishDedupeAssignedCollisionAndContentCopy() =
        runBlocking {
            val root = Files.createTempDirectory("media-publish").toFile()
            try {
                val publisher = MediaStorePublisher(ctx)
                val src = staging(root)
                // Existing movie_1 triggers the exists() loop; first insert gets disambiguated by MediaStore,
                // forcing delete + retry to our own movie_2 name.
                provider.seed("Movies/RetroVid/3DS/", "movie.mp4")
                provider.seed("Movies/RetroVid/3DS/", "movie_1.mp4")
                val collisionId = provider.nextId
                provider.collisionForId = collisionId
                provider.collisionAssignedName = "movie (1).mp4"
                val first = publisher.publish(src, "3DS", "movie.mp4", "video/mp4", overwrite = false)
                val finalId = collisionId + 1
                assertEquals("movie_3.mp4", first.displayName)
                assertEquals("Movies/RetroVid/3DS/movie_3.mp4", first.relPath)
                assertEquals("content://media/external/video/media/$finalId", first.uri)
                assertEquals(100, outputs[finalId]!!.size())
                assertEquals(7, outputs[finalId]!!.toByteArray()[0].toInt())
                assertEquals(1, provider.deleteCount)
                assertEquals(2, provider.insertCount)
                assertFalse(provider.rows.containsKey(collisionId))

                // Existing extensionless name forces the no-dot dedupe branch.
                provider.seed("Movies/RetroVid/", "README")
                val noExtId = provider.nextId
                val noExt = publisher.publish(src, "", "README", "text/plain", overwrite = false)
                assertEquals("README_1", noExt.displayName)
                assertEquals("Movies/RetroVid/README_1", noExt.relPath)
                assertEquals(100, outputs[noExtId]!!.size())
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun modernOverwriteMissingStreamAndInsertFailures() =
        runBlocking {
            val root = Files.createTempDirectory("media-errors").toFile()
            try {
                val publisher = MediaStorePublisher(ctx)
                val src = staging(root)
                val oldId = provider.seed("Movies/RetroVid/3DS/", "movie.mp4")
                val overwritten = publisher.publish(src, "3DS", "movie.mp4", "video/mp4", overwrite = true)
                assertEquals("movie.mp4", overwritten.displayName)
                assertEquals("Movies/RetroVid/3DS/movie.mp4", overwritten.relPath)
                assertFalse(provider.rows.containsKey(oldId))
                assertTrue(provider.rows.values.any { it.displayName == "movie.mp4" })

                provider.failInsert = true
                try {
                    publisher.publish(src, "3DS", "next.mp4", "video/mp4", overwrite = false)
                    fail("insert failure must throw")
                } catch (e: IOException) {
                    assertTrue(e.message!!.contains("insert failed"))
                }
                provider.failInsert = false

                // No registered output stream for this insert -> inner/outer failure cleans up row.
                val unregisteredId = provider.nextId
                breakStream(unregisteredId)
                try {
                    publisher.publish(src, "3DS", "streamless.mp4", "video/mp4", overwrite = false)
                    fail("stream failure must throw")
                } catch (e: IOException) {
                    assertTrue(e.message!!.contains("publish failed"))
                }
            } finally {
                root.deleteRecursively()
            }
        }

    @Test
    fun modernAssignedQueryFallbackAndDeleteFailureTolerance() =
        runBlocking {
            val root = Files.createTempDirectory("media-assigned").toFile()
            try {
                val publisher = MediaStorePublisher(ctx)
                val src = staging(root)
                // Assigned-name query throws -> fall back to chosen name and keep row.
                provider.throwOnNameQuery = true
                val fallback = publisher.publish(src, "3DS", "fallback.mp4", "video/mp4", overwrite = false)
                assertEquals("fallback.mp4", fallback.displayName)
                assertEquals("Movies/RetroVid/3DS/fallback.mp4", fallback.relPath)
                provider.throwOnNameQuery = false

                // Assigned-name query returns no rows -> fall back to chosen name.
                provider.returnEmptyAssigned = true
                val emptyRow = publisher.publish(src, "3DS", "empty.mp4", "video/mp4", overwrite = false)
                assertEquals("empty.mp4", emptyRow.displayName)
                provider.returnEmptyAssigned = false

                // Collision delete throws -> swallowed, retry continues and succeeds.
                val nextCollisionId = provider.nextId
                provider.collisionForId = nextCollisionId
                provider.collisionAssignedName = "afteroh (1).mp4"
                provider.throwOnDelete = true
                val retried = publisher.publish(src, "3DS", "afteroh.mp4", "video/mp4", overwrite = false)
                assertEquals("afteroh_1.mp4", retried.displayName)
                provider.throwOnDelete = false

                // Overwrite old-row query throws -> swallowed and insert still succeeds.
                provider.throwOnCollectionQuery = true
                val queryFail = publisher.publish(src, "3DS", "overwrite-query.mp4", "video/mp4", overwrite = true)
                assertEquals("overwrite-query.mp4", queryFail.displayName)
                provider.throwOnCollectionQuery = false

                // Outer failure path with delete also throwing is swallowed and wrapped as IOException.
                provider.throwOnDelete = true
                val failId = provider.nextId
                breakStream(failId)
                try {
                    publisher.publish(src, "3DS", "outer-fail.mp4", "video/mp4", overwrite = false)
                    fail("expected IOException")
                } catch (e: IOException) {
                    assertTrue(e.message!!.contains("MediaStore publish failed"))
                }
            } finally {
                root.deleteRecursively()
            }
        }
}
