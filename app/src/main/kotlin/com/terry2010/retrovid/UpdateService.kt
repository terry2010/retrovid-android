package com.terry2010.retrovid

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class UpdateService : Service() {
    companion object {
        const val ACTION_START = "com.terry2010.retrovid.action.UPDATE_START"
        const val ACTION_CANCEL = "com.terry2010.retrovid.action.UPDATE_CANCEL"

        fun start(context: Context) {
            val i = Intent(context, UpdateService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (_: Exception) {
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private lateinit var container: AppContainer

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NotificationHelper.ID_UPDATE,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NotificationHelper.ID_UPDATE, notification)
        }
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        container = (application as RetroVidApp).container
        val notifier = container.notificationHelper
        if (intent?.action == ACTION_CANCEL) {
            container.updateController.cancelDownload()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForegroundCompat(
                notifier.updateNotification("RetroVid update", "Starting download…", 0, true),
            )
        } catch (e: Exception) {
            container.appLog.error("update", "update service foreground failed: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        job?.cancel()
        job =
            scope.launch {
                container.updateController.startDownload()
                // Stay foreground while download/install preparation is in progress.
                val deadline = System.currentTimeMillis() + 30 * 60_000L
                while (System.currentTimeMillis() < deadline) {
                    val st = container.updateController.state.value
                    if (st is UpdateUiState.Downloading || st is UpdateUiState.Installing) {
                        kotlinx.coroutines.delay(400)
                    } else {
                        break
                    }
                }
                try {
                    notifier.cancel(NotificationHelper.ID_UPDATE)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {
                }
                stopSelf()
            }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) {
        container.updateController.cancelDownload()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        container.updateController.cancelDownload()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
