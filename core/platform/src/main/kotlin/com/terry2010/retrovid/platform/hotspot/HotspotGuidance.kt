package com.terry2010.retrovid.platform.hotspot

import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Opens the system Personal Hotspot settings page. RetroVid does not create
 * or control hotspots itself; the user manages the system hotspot and connects
 * their handheld to it.
 */
object HotspotGuidance {
    const val ACTION_WIFI_TETHER_SETTINGS = "com.android.settings.WIFI_TETHER_SETTINGS"
    const val ACTION_TETHER_SETTINGS = "android.settings.TETHER_SETTINGS"

    /** Ordered candidates: direct Wi-Fi hotspot page -> hotspot & tethering -> network settings. */
    fun settingsIntents(): List<Intent> =
        listOf(
            Intent(ACTION_WIFI_TETHER_SETTINGS),
            Intent(ACTION_TETHER_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_WIFI_SETTINGS),
        ).onEach {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

    fun settingsIntent(): Intent = settingsIntents().first()

    /** Try each candidate in order; returns false only if none can be started. */
    fun openHotspotSettings(context: Context): Boolean {
        for (intent in settingsIntents()) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }
}
