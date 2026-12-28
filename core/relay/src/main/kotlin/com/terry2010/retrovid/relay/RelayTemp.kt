package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.Constants
import java.io.File

/**
 * Ephemeral storage for online relay (compliant evaporation red line).
 * relay-sessions/ and relay-dl/ are NEVER merged into persistent stream-cache.
 * TTL constants are compliance parameters: never increase them.
 */
object RelayTemp {
    fun relaySessionsRoot(cacheDir: File): File = File(cacheDir, "relay-sessions")

    fun relayDlRoot(cacheDir: File): File = File(cacheDir, "relay-dl")

    /** Startup sweep: all relay-sessions and relay-dl content is disposable. */
    fun sweepAtStartup(cacheDir: File): Int {
        var removed = 0
        for (root in listOf(relaySessionsRoot(cacheDir), relayDlRoot(cacheDir))) {
            if (root.exists()) {
                root.listFiles()?.forEach { f ->
                    if (deleteRecursively(f)) removed++
                }
            }
        }
        return removed
    }

    fun deleteJobDownloads(
        cacheDir: File,
        jobId: Long,
    ): Boolean {
        val dir = File(relayDlRoot(cacheDir), jobId.toString())
        return deleteRecursively(dir)
    }

    fun deleteSessionDir(
        cacheDir: File,
        key: String,
    ): Boolean {
        val dir = File(relaySessionsRoot(cacheDir), key)
        return deleteRecursively(dir)
    }

    /**
     * Remove ephemeral session directories whose last touch exceeds TTL
     * (default 15 minutes; do NOT raise policy limit).
     */
    fun sweepEphemeral(
        cacheDir: File,
        nowMs: Long,
        ttlMs: Long = Constants.RELAY_SESSION_IDLE_TTL_MS,
    ): Int {
        val root = relaySessionsRoot(cacheDir)
        if (!root.exists()) return 0
        var removed = 0
        root.listFiles()?.forEach { f ->
            val mtime = f.lastModified()
            if (nowMs - mtime > ttlMs) {
                if (deleteRecursively(f)) removed++
            }
        }
        return removed
    }

    fun touchSessionDir(
        dir: File,
        nowMs: Long,
    ): Boolean {
        if (!dir.exists()) return false
        return dir.setLastModified(nowMs)
    }

    fun deleteRecursively(f: File): Boolean {
        if (!f.exists()) return false
        if (f.isDirectory) {
            f.listFiles()?.forEach { deleteRecursively(it) }
        }
        return f.delete()
    }
}
