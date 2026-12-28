package com.terry2010.retrovid.model

data class Settings(
    val language: String = "auto",
    val theme: String = "system",
    val defaultPreset: String = "3ds-sbs",
    val lanPort: Int = 8741,
    val lanServer: Boolean = false,
    val lanAutostartOnAppStart: Boolean = false,
    val proxyYoutube: String = "auto",
    val proxyBilibili: String = "direct",
    val quickTermsYoutube: List<String> = emptyList(),
    val quickTermsBilibili: List<String> = emptyList(),
    val customSubtitleStyles: List<CustomSubtitleStyle> = emptyList(),
    val installId: String? = null,
    val updateLastAttemptDay: String = "",
    val updateSkipVersion: String = "",
    val updateAutoCheck: Boolean = true,
    val notifPrompted: Boolean = false,
    val batteryGuideShown: Boolean = false,
    val diagnosticsEnabled: Boolean = false,
    val streamCacheCapBytes: Long = 8L * 1024 * 1024 * 1024,
    val schemaVersion: Int = 1,
) {
    companion object {
        const val MIN_PORT = 1024
        const val MAX_PORT = 65535

        fun validPort(port: Int): Boolean = port in MIN_PORT..MAX_PORT
    }
}
