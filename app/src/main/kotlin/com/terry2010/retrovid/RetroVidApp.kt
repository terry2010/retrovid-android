package com.terry2010.retrovid

import android.app.Application
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RetroVidApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        installCrashHandler()
        container = AppContainer(this)
        container.notificationHelper.createChannels()
    }

    private fun installCrashHandler() {
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                writeCrashLog(thread, error)
            } catch (_: Throwable) {
            }
            try {
                if (::container.isInitialized) container.appLog.line("[CRASH] ${error.javaClass.name}: ${error.message}")
            } catch (_: Throwable) {
            }
            try {
                android.os.Process.killProcess(android.os.Process.myPid())
            } catch (_: Throwable) {
            }
            Runtime.getRuntime().halt(10)
        }
    }

    private fun writeCrashLog(
        thread: Thread,
        error: Throwable,
    ) {
        val dir = File(filesDir, "logs")
        dir.mkdirs()
        val ts = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val target = File(dir, "crash-$ts.log")
        val tmp = File(dir, "crash-$ts.log.tmp")
        val sw = StringWriter()
        PrintWriter(sw).use { pw ->
            pw.println("time=${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())}")
            pw.println("version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            pw.println("android=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT}")
            pw.println("device=${Build.MANUFACTURER} ${Build.MODEL}")
            pw.println("thread=${thread.name}")
            error.printStackTrace(pw)
        }
        tmp.writeText(sw.toString())
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(sw.toString())
            tmp.delete()
        }
    }
}
