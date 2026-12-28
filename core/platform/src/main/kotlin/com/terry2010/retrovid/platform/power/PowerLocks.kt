package com.terry2010.retrovid.platform.power

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager

/** Holds partial WakeLock + WifiLock only while streaming; released in finally. */
class PowerLocks(
    private val context: Context,
) {
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Synchronized
    fun acquireStreamLocks() {
        if (wakeLock?.isHeld != true) {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "retrovid:stream")
            wl?.setReferenceCounted(false)
            wl?.acquire()
            wakeLock = wl
        }
        if (wifiLock?.isHeld != true) {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null) {
                val mode =
                    if (Build.VERSION.SDK_INT >= 29) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                try {
                    @Suppress("WIFI_MODE_FULL_LOW_LATENCY")
                    val lock = wm.createWifiLock(mode, "retrovid:stream")
                    lock.setReferenceCounted(false)
                    lock.acquire()
                    wifiLock = lock
                } catch (_: Throwable) {
                }
            }
        }
    }

    @Synchronized
    fun acquireConversionLock() {
        if (wakeLock?.isHeld == true) return
        val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wl = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "retrovid:convert")
        wl?.setReferenceCounted(false)
        wl?.acquire()
        wakeLock = wl
    }

    @Synchronized
    fun releaseAll() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
        try {
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wifiLock = null
    }

    @Synchronized
    fun wakeHeld(): Boolean = wakeLock?.isHeld == true

    @Synchronized
    fun wifiHeld(): Boolean = wifiLock?.isHeld == true
}
