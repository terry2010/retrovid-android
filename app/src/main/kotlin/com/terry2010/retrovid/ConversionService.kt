package com.terry2010.retrovid

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.terry2010.retrovid.model.JobStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

class ConversionService : Service() {
    companion object {
        const val ACTION_START = "com.terry2010.retrovid.action.CONVERT_START"
        const val ACTION_CANCEL = "com.terry2010.retrovid.action.CONVERT_CANCEL"

        fun start(context: Context) {
            val i = Intent(context, ConversionService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (_: Exception) {
            }
        }

        fun cancel(context: Context) {
            val i = Intent(context, ConversionService::class.java).setAction(ACTION_CANCEL)
            try {
                context.startService(i)
            } catch (_: Exception) {
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null
    private lateinit var container: AppContainer

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: android.app.Notification) {
        // NOTE: do NOT route through ServiceCompat here. core 1.17.0's Api34Impl masks
        // the type with 0x40000FFF, which strips FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
        // (0x2000) to 0 ("none"); Android 16 / targetSdk 36 prohibits starting an FGS
        // with type none and throws SecurityException. Call the platform API directly.
        if (Build.VERSION.SDK_INT >= 35) {
            startForeground(
                NotificationHelper.ID_CONVERSION,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING,
            )
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NotificationHelper.ID_CONVERSION,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NotificationHelper.ID_CONVERSION, notification)
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        container = (application as RetroVidApp).container
        val action = intent?.action
        val notifier = container.notificationHelper
        if (action == ACTION_CANCEL) {
            container.queueController.cancelRunning()
        }
        val initial =
            notifier.conversionProgress(
                "RetroVid ${container.tr("status_running")}",
                container.tr("probe_loading"),
                0,
                true,
            )
        try {
            startForegroundCompat(initial)
        } catch (e: Exception) {
            container.appLog.error("convert", "startForeground failed: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        startMonitor()
        return START_NOT_STICKY
    }

    private fun startMonitor() {
        if (monitorJob?.isActive == true) return
        monitorJob =
            scope.launch {
                val startedAt = System.currentTimeMillis()
                while (true) {
                    val jobs = container.queueController.jobs.value
                    val running =
                        jobs.firstOrNull { it.status == JobStatus.RUNNING && !it.demo }
                            ?: jobs.firstOrNull { it.status == JobStatus.RUNNING }
                    if (running != null) {
                        val pct = (running.progress * 100).toInt().coerceIn(0, 100)
                        val notif =
                            container.notificationHelper.conversionProgress(
                                "RetroVid ${container.tr("status_running")}",
                                "${running.displayName} · $pct%",
                                pct,
                                false,
                            )
                        container.notificationHelper.notify(NotificationHelper.ID_CONVERSION, notif)
                    } else {
                        val working = container.queueController.isWorking()
                        if (!working && System.currentTimeMillis() - startedAt > 700) {
                            val lastDone = jobs.lastOrNull { it.status == JobStatus.DONE && !it.demo }
                            val lastFailed = jobs.lastOrNull { it.status == JobStatus.FAILED }
                            if (lastFailed != null && (lastDone == null || lastFailed.finishedAt ?: 0 > lastDone.finishedAt ?: 0)) {
                                container.notificationHelper.notify(
                                    NotificationHelper.ID_RESULT,
                                    container.notificationHelper.conversionResult(
                                        "RetroVid ${container.tr("status_failed")}",
                                        "${lastFailed.displayName}: ${lastFailed.errorMessage ?: ""}",
                                    ),
                                )
                            } else if (lastDone != null) {
                                container.notificationHelper.notify(
                                    NotificationHelper.ID_RESULT,
                                    container.notificationHelper.conversionResult(
                                        "RetroVid ${container.tr("status_done")}",
                                        lastDone.displayName,
                                    ),
                                )
                            }
                            break
                        }
                        val notif =
                            container.notificationHelper.conversionProgress(
                                "RetroVid ${container.tr("status_running")}",
                                container.tr("status_queued"),
                                0,
                                true,
                            )
                        container.notificationHelper.notify(NotificationHelper.ID_CONVERSION, notif)
                    }
                    kotlinx.coroutines.delay(500)
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
    }

    private fun handleTimeout() {
        try {
            runBlocking {
                withTimeoutOrNull(1500) { container.queueController.handleServiceTimeout() }
            }
        } catch (_: Exception) {
        }
        container.notificationHelper.notify(
            NotificationHelper.ID_RESULT,
            container.notificationHelper.conversionResult(
                "RetroVid conversion paused",
                "Reopen RetroVid and tap Start to continue",
            ),
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(startId: Int) {
        handleTimeout()
    }

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        handleTimeout()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        try {
            if (::container.isInitialized && container.queueController.isWorking()) {
                container.queueController.cancelRunning()
            }
        } catch (_: Exception) {
        }
        scope.cancel()
        super.onDestroy()
    }
}
