package com.terry2010.retrovid.platform.process

import android.system.Os
import android.system.OsConstants
import java.io.File

object OrphanSweeper {
    /**
     * A process is an orphaned RetroVid stream producer when its parent is init
     * (ppid == 1) AND its command line carries our stream marker. Surviving
     * instances' children have a non-1 ppid and are never matched.
     */
    fun isOrphanStreamProc(
        ppid: Int,
        cmdline: String,
    ): Boolean {
        if (ppid != 1) return false
        val c = cmdline.lowercase()
        if (c.isEmpty()) return false
        return c.contains("retrovid-hls") ||
            (c.contains("libffmpeg.so") && c.contains("retrovid")) ||
            (c.contains("ffmpeg") && c.contains("retrovid"))
    }

    fun parseProcStat(stat: String): Int? {
        val close = stat.lastIndexOf(')')
        if (close < 0 || close + 2 >= stat.length) return null
        val rest = stat.substring(close + 2).trim().split(Regex("\\s+"))
        // fields after comm: state(0) ppid(1) ...
        if (rest.size < 2) return null
        return rest[1].toIntOrNull()
    }

    fun sweep(): List<Long> {
        val killed = ArrayList<Long>()
        val proc = File("/proc")
        val entries = proc.listFiles() ?: return killed
        val self =
            android.os.Process
                .myPid()
                .toLong()
        for (e in entries) {
            val pid = e.name.toLongOrNull() ?: continue
            if (pid == self) continue
            val stat =
                try {
                    File(e, "stat").readText()
                } catch (ex: Exception) {
                    continue
                }
            val ppid = parseProcStat(stat) ?: continue
            val cmd =
                try {
                    File(e, "cmdline")
                        .readBytes()
                        .toString(Charsets.UTF_8)
                        .replace('\u0000', ' ')
                        .trim()
                } catch (ex: Exception) {
                    continue
                }
            if (isOrphanStreamProc(ppid, cmd)) {
                try {
                    Os.kill(pid.toInt(), OsConstants.SIGTERM)
                    killed.add(pid)
                } catch (_: Throwable) {
                }
            }
        }
        return killed
    }
}
