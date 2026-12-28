package com.terry2010.retrovid.data.log

import com.terry2010.retrovid.model.AppLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** In-memory ring buffer + rotating file log; shareable, never auto-uploaded. */
class AppLog(
    private val logFile: File? = null,
    private val maxLines: Int = 1000,
    private val maxFileBytes: Long = 1_000_000,
) : AppLogger {
    private val ring = ArrayDeque<String>()
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> get() = _lines
    private val ts = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    @Synchronized
    override fun line(entry: String) {
        val formatted = "${ts.format(Date())} $entry"
        if (ring.size >= maxLines) ring.removeFirst()
        ring.addLast(formatted)
        _lines.value = ring.toList()
        val f = logFile
        if (f != null) {
            try {
                f.parentFile?.mkdirs()
                if (f.exists() && f.length() > maxFileBytes) {
                    val prev = File(f.parentFile, f.name + ".1")
                    if (prev.exists()) prev.delete()
                    f.renameTo(prev)
                }
                f.appendText(formatted + "\n")
            } catch (e: Exception) {
                // Logging must never crash the app.
            }
        }
    }

    fun info(
        tag: String,
        msg: String,
    ) = line("[$tag] $msg")

    fun warn(
        tag: String,
        msg: String,
    ) = line("[WARN][$tag] $msg")

    fun error(
        tag: String,
        msg: String,
    ) = line("[ERROR][$tag] $msg")

    @Synchronized
    fun tail(n: Int): String = ring.toList().takeLast(n).joinToString("\n")

    @Synchronized
    fun clear() {
        ring.clear()
        _lines.value = emptyList()
    }

    fun file(): File? = logFile
}
