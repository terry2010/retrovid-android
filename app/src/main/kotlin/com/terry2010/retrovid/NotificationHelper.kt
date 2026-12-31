package com.terry2010.retrovid

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.terry2010.retrovid.i18n.I18n

class NotificationHelper(
    private val context: Context,
) {
    companion object {
        const val CH_CONVERSION = "conversion_progress"
        const val CH_RESULT = "conversion_result"
        const val CH_STREAM = "stream_server"
        const val CH_UPDATES = "updates"
        const val CH_PERMISSION = "permission_help"

        const val ID_CONVERSION = 1001
        const val ID_STREAM = 1002
        const val ID_UPDATE = 1003
        const val ID_STREAM_PAUSED = 1004
        const val ID_RESULT = 1100
    }

    fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        val chans =
            listOf(
                Triple(CH_CONVERSION, context.getString(R.string.channel_conversion_progress), NotificationManager.IMPORTANCE_LOW),
                Triple(CH_RESULT, context.getString(R.string.channel_conversion_result), NotificationManager.IMPORTANCE_DEFAULT),
                Triple(CH_STREAM, context.getString(R.string.channel_stream_server), NotificationManager.IMPORTANCE_LOW),
                Triple(CH_UPDATES, context.getString(R.string.channel_updates), NotificationManager.IMPORTANCE_DEFAULT),
                Triple(CH_PERMISSION, context.getString(R.string.channel_permission_help), NotificationManager.IMPORTANCE_DEFAULT),
            )
        for ((id, name, imp) in chans) {
            nm.createNotificationChannel(NotificationChannel(id, name, imp))
        }
    }

    private fun contentIntent(): PendingIntent {
        val i = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context,
            1,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceIntent(
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val i = Intent(context, ConversionService::class.java).setAction(action)
        return PendingIntent.getService(
            context,
            requestCode,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun streamServiceIntent(
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val i = Intent(context, StreamServerService::class.java).setAction(action)
        return PendingIntent.getService(
            context,
            requestCode,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun conversionProgress(
        title: String,
        text: String,
        progress: Int,
        indeterminate: Boolean,
    ): Notification {
        val b =
            NotificationCompat
                .Builder(context, CH_CONVERSION)
                .setSmallIcon(R.drawable.ic_stat_retrovid)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(contentIntent())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .addAction(0, I18n.translate("en", "cancel"), serviceIntent(ConversionService.ACTION_CANCEL, 11))
        if (indeterminate) {
            b.setProgress(0, 0, true)
        } else {
            b.setProgress(100, progress.coerceIn(0, 100), false)
        }
        return b.build()
    }

    fun conversionResult(
        title: String,
        text: String,
    ): Notification =
        NotificationCompat
            .Builder(context, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_retrovid)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent())
            .setAutoCancel(true)
            .build()

    fun streamNotification(
        address: String,
        running: Boolean,
        error: String? = null,
    ): Notification {
        val b =
            NotificationCompat
                .Builder(context, CH_STREAM)
                .setSmallIcon(R.drawable.ic_stat_retrovid)
                .setContentTitle(if (running) "RetroVid streaming" else "RetroVid stream starting")
                .setContentText(error ?: address)
                .setContentIntent(contentIntent())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
        if (running) {
            b.addAction(0, "Stop", streamServiceIntent(StreamServerService.ACTION_STOP, 21))
            b.addAction(0, "Copy", streamServiceIntent(StreamServerService.ACTION_COPY_ADDRESS, 22))
        } else {
            b.addAction(0, "Stop", streamServiceIntent(StreamServerService.ACTION_STOP, 21))
        }
        return b.build()
    }

    fun streamPausedNotification(): Notification {
        val i = Intent(context, StreamServerService::class.java).setAction(StreamServerService.ACTION_START)
        val pi =
            PendingIntent.getService(
                context,
                23,
                i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return NotificationCompat
            .Builder(context, CH_PERMISSION)
            .setSmallIcon(R.drawable.ic_stat_retrovid)
            .setContentTitle("RetroVid streaming paused")
            .setContentText("Tap to resume the streaming server")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
    }

    fun updateNotification(
        title: String,
        text: String,
        progress: Int = -1,
        indeterminate: Boolean = false,
    ): Notification {
        val b =
            NotificationCompat
                .Builder(context, CH_UPDATES)
                .setSmallIcon(R.drawable.ic_stat_retrovid)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(contentIntent())
                .setOnlyAlertOnce(true)
                .setOngoing(progress >= 0 || indeterminate)
        if (indeterminate) {
            b.setProgress(0, 0, true)
        } else if (progress >= 0) {
            b.setProgress(100, progress.coerceIn(0, 100), false)
        }
        return b.build()
    }

    fun permissionNotification(
        title: String,
        text: String,
    ): Notification =
        NotificationCompat
            .Builder(context, CH_PERMISSION)
            .setSmallIcon(R.drawable.ic_stat_retrovid)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(contentIntent())
            .setAutoCancel(true)
            .build()

    fun notify(
        id: Int,
        notification: Notification,
    ) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    fun cancel(id: Int) {
        try {
            NotificationManagerCompat.from(context).cancel(id)
        } catch (_: Exception) {
        }
    }
}
