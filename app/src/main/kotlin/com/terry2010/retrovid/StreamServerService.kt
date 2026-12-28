package com.terry2010.retrovid

import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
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

class StreamServerService : Service() {
    companion object {
        const val ACTION_START = "com.terry2010.retrovid.action.STREAM_START"
        const val ACTION_STOP = "com.terry2010.retrovid.action.STREAM_STOP"
        const val ACTION_COPY_ADDRESS = "com.terry2010.retrovid.action.STREAM_COPY"

        fun start(context: Context) {
            val i = Intent(context, StreamServerService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(context, i)
            } catch (_: Exception) {
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, StreamServerService::class.java))
            } catch (_: Exception) {
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null
    private lateinit var container: AppContainer
    private var lastNotificationUrl: String? = null
    private var foregrounded = false

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: android.app.Notification): Boolean =
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    NotificationHelper.ID_STREAM,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NotificationHelper.ID_STREAM, notification)
            }
            foregrounded = true
            true
        } catch (e: Exception) {
            container.appLog.warn("stream", "startForeground refused: ${e.javaClass.simpleName}: ${e.message}")
            false
        }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        container = (application as RetroVidApp).container
        val action = intent?.action
        val notifier = container.notificationHelper
        if (action == ACTION_STOP) {
            stopServerAndSelf()
            return START_NOT_STICKY
        }
        if (action == ACTION_COPY_ADDRESS) {
            copyAddressToClipboard()
            return START_NOT_STICKY
        }
        // ACTION_START or sticky restart (null intent). Ensure persisted settings are
        // loaded before reading the lan_server expectation after a process restart.
        if (!container.ready.value) {
            try {
                kotlinx.coroutines.runBlocking { container.settingsRepo.load() }
            } catch (_: Exception) {
            }
        }
        if (action == null) {
            // Never auto-resume streaming from a sticky/system restart.
            stopSelf()
            return START_NOT_STICKY
        }
        // Immediately enter foreground (<5s) with a placeholder notification.
        val initial = notifier.streamNotification(container.serverStatus.value.primaryUrl ?: "starting…", running = false)
        val fgOk = startForegroundCompat(initial)
        if (!fgOk) {
            // Degraded sticky restart path: keep lan_server=true, post a resumable normal notification.
            try {
                notifier.notify(NotificationHelper.ID_STREAM_PAUSED, notifier.streamPausedNotification())
            } catch (_: Exception) {
            }
            stopSelf()
            return START_NOT_STICKY
        }
        container.refreshAddresses()
        scope.launch { startAndObserve() }
        return START_NOT_STICKY
    }

    private suspend fun startAndObserve() {
        val ok = container.startServerInternal()
        if (!ok) {
            val err = container.serverStatus.value.error ?: "bind failed"
            container.notificationHelper.notify(
                NotificationHelper.ID_RESULT,
                container.notificationHelper.permissionNotification("RetroVid server failed", err),
            )
            container.notificationHelper.cancel(NotificationHelper.ID_STREAM)
            try {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } catch (_: Exception) {
            }
            foregrounded = false
            stopSelf()
            return
        }
        val url = container.serverStatus.value.primaryUrl ?: "0.0.0.0:${container.serverStatus.value.port}"
        container.notificationHelper.notify(
            NotificationHelper.ID_STREAM,
            container.notificationHelper.streamNotification(url, running = true),
        )
        lastNotificationUrl = url
        observeJob?.cancel()
        observeJob =
            scope.launch {
                container.serverStatus.collect { st ->
                    if (!st.running) return@collect
                    val u = st.primaryUrl ?: return@collect
                    if (u != lastNotificationUrl) {
                        lastNotificationUrl = u
                        container.notificationHelper.notify(
                            NotificationHelper.ID_STREAM,
                            container.notificationHelper.streamNotification(u, running = true),
                        )
                    }
                }
            }
    }

    private fun copyAddressToClipboard() {
        val url = container.serverStatus.value.primaryUrl ?: return
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("RetroVid address", url))
        } catch (_: Exception) {
        }
    }

    private fun stopServerAndSelf() {
        observeJob?.cancel()
        if (::container.isInitialized) {
            try {
                container.stopServerInternal()
            } catch (_: Exception) {
            }
            try {
                container.notificationHelper.cancel(NotificationHelper.ID_STREAM)
            } catch (_: Exception) {
            }
        }
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
        }
        foregrounded = false
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (::container.isInitialized) {
            stopServerAndSelf()
        } else {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        observeJob?.cancel()
        scope.cancel()
        if (::container.isInitialized) {
            try {
                if (container.serverStatus.value.running) {
                    container.stopServerInternal()
                }
                container.notificationHelper.cancel(NotificationHelper.ID_STREAM)
                container.powerLocks.releaseAll()
            } catch (_: Exception) {
            }
        }
        super.onDestroy()
    }
}
