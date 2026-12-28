package com.terry2010.retrovid.engine.command

data class ProgressEvent(
    val outTimeSecs: Double? = null,
    val end: Boolean = false,
    val speed: Double? = null,
    val fps: Double? = null,
    val bitrate: String? = null,
    val totalSize: Long? = null,
)

/** Parses ffmpeg `-progress pipe:1` key=value lines. */
object ProgressParser {
    fun parseLine(line: String): ProgressEvent? {
        val idx = line.indexOf('=')
        if (idx <= 0) return null
        val key = line.substring(0, idx).trim()
        val value = line.substring(idx + 1).trim()
        return when (key) {
            "out_time_us", "out_time_ms" -> {
                val us = value.toLongOrNull() ?: return ProgressEvent()
                ProgressEvent(outTimeSecs = us / 1_000_000.0)
            }
            "out_time" -> ProgressEvent(outTimeSecs = parseClock(value))
            "progress" -> ProgressEvent(end = value == "end")
            "speed" -> ProgressEvent(speed = value.removeSuffix("x").toDoubleOrNull())
            "fps" -> ProgressEvent(fps = value.toDoubleOrNull())
            "bitrate" -> ProgressEvent(bitrate = value)
            "total_size" -> ProgressEvent(totalSize = value.toLongOrNull())
            else -> ProgressEvent()
        }
    }

    private fun parseClock(value: String): Double? {
        val parts = value.split(':')
        if (parts.size != 3) return null
        val h = parts[0].toDoubleOrNull() ?: return null
        val m = parts[1].toDoubleOrNull() ?: return null
        val s = parts[2].toDoubleOrNull() ?: return null
        return h * 3600 + m * 60 + s
    }

    fun merge(
        acc: ProgressEvent,
        next: ProgressEvent,
    ): ProgressEvent =
        ProgressEvent(
            outTimeSecs = next.outTimeSecs ?: acc.outTimeSecs,
            end = acc.end || next.end,
            speed = next.speed ?: acc.speed,
            fps = next.fps ?: acc.fps,
            bitrate = next.bitrate ?: acc.bitrate,
            totalSize = next.totalSize ?: acc.totalSize,
        )
}
