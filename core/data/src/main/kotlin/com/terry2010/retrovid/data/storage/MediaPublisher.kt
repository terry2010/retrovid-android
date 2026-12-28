package com.terry2010.retrovid.data.storage

import java.io.File

data class PublishedFile(
    val uri: String,
    val relPath: String,
    val displayName: String,
)

/** Output publication boundary (MediaStore on Android; fake inunit tests). */
interface MediaPublisher {
    /** True when a file with this name already exists in Movies/RetroVid/<relSubdir>. */
    suspend fun exists(
        relSubdir: String,
        displayName: String,
    ): Boolean

    /** Publish staging file atomically; publisher handles _1.._n dedupe when overwrite=false. */
    suspend fun publish(
        staging: File,
        relSubdir: String,
        desiredName: String,
        mime: String,
        overwrite: Boolean,
    ): PublishedFile
}

/** In-memory/path fake used by JVM tests and preview publishing helpers. */
class DirectoryPublisher(
    private val root: File,
) : MediaPublisher {
    override suspend fun exists(
        relSubdir: String,
        displayName: String,
    ): Boolean {
        val dir = if (relSubdir.isEmpty()) root else File(root, relSubdir)
        return File(dir, displayName).exists()
    }

    override suspend fun publish(
        staging: File,
        relSubdir: String,
        desiredName: String,
        mime: String,
        overwrite: Boolean,
    ): PublishedFile {
        val dir = if (relSubdir.isEmpty()) root else File(root, relSubdir)
        dir.mkdirs()
        var name = desiredName
        if (!overwrite) {
            val dot = desiredName.lastIndexOf('.')
            val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
            val ext = if (dot > 0) desiredName.substring(dot) else ""
            var i = 1
            while (File(dir, name).exists()) {
                name = "${stem}_${i}$ext"
                i++
            }
        }
        val target = File(dir, name)
        staging.copyTo(target, overwrite = true)
        val rel = if (relSubdir.isEmpty()) name else "$relSubdir/$name"
        return PublishedFile("file://${target.absolutePath}", rel, name)
    }
}
