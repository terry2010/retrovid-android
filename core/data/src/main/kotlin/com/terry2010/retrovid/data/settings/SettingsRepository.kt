package com.terry2010.retrovid.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.terry2010.retrovid.model.CustomSubtitleStyle
import com.terry2010.retrovid.model.Settings
import com.terry2010.retrovid.model.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val installIdFile: File? = null,
    private val deviceSeed: String? = null,
) : SettingsStore {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    private val mutex = Mutex()
    private val _state = MutableStateFlow(Settings())
    val state: StateFlow<Settings> get() = _state

    private object Keys {
        val language = stringPreferencesKey("language")
        val theme = stringPreferencesKey("theme")
        val defaultPreset = stringPreferencesKey("default_preset")
        val lanPort = intPreferencesKey("lan_port")
        val lanServer = booleanPreferencesKey("lan_server")
        val lanAutostart = booleanPreferencesKey("lan_autostart_on_app_start")
        val proxyYoutube = stringPreferencesKey("proxy_youtube")
        val proxyBilibili = stringPreferencesKey("proxy_bilibili")
        val quickTermsYoutube = stringPreferencesKey("quick_terms_youtube")
        val quickTermsBilibili = stringPreferencesKey("quick_terms_bilibili")
        val customStyles = stringPreferencesKey("custom_subtitle_styles")
        val installId = stringPreferencesKey("install_id")
        val updateLastAttemptDay = stringPreferencesKey("update_last_attempt_day")
        val updateSkipVersion = stringPreferencesKey("update_skip_version")
        val updateAutoCheck = booleanPreferencesKey("update_auto_check")
        val notifPrompted = booleanPreferencesKey("notif_prompted")
        val batteryGuideShown = booleanPreferencesKey("battery_guide_shown")
        val diagnosticsEnabled = booleanPreferencesKey("diagnostics_enabled")
        val streamCacheCapBytes = longPreferencesKey("stream_cache_cap_bytes")
        val schemaVersion = intPreferencesKey("schema_version")
    }

    private fun sanitizeSettings(s: Settings): Settings {
        val d = Settings()
        return s.copy(
            lanPort = if (Settings.validPort(s.lanPort)) s.lanPort else d.lanPort,
            streamCacheCapBytes =
                s.streamCacheCapBytes.coerceIn(
                    64L * 1024 * 1024,
                    64L * 1024 * 1024 * 1024,
                ),
        )
    }

    private fun decode(prefs: Preferences): Settings {
        val d = Settings()
        val styles =
            prefs[Keys.customStyles]?.let { raw ->
                try {
                    json.decodeFromString<List<CustomSubtitleStyle>>(raw)
                } catch (e: Exception) {
                    emptyList()
                }
            } ?: d.customSubtitleStyles
        return sanitizeSettings(
            Settings(
                language = prefs[Keys.language] ?: d.language,
                theme = prefs[Keys.theme] ?: d.theme,
                defaultPreset = prefs[Keys.defaultPreset] ?: d.defaultPreset,
                lanPort = prefs[Keys.lanPort] ?: d.lanPort,
                lanServer = prefs[Keys.lanServer] ?: d.lanServer,
                lanAutostartOnAppStart = prefs[Keys.lanAutostart] ?: d.lanAutostartOnAppStart,
                proxyYoutube = prefs[Keys.proxyYoutube] ?: d.proxyYoutube,
                proxyBilibili = prefs[Keys.proxyBilibili] ?: d.proxyBilibili,
                quickTermsYoutube = prefs[Keys.quickTermsYoutube]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
                quickTermsBilibili = prefs[Keys.quickTermsBilibili]?.split('\n')?.filter { it.isNotBlank() } ?: emptyList(),
                customSubtitleStyles = styles,
                installId = prefs[Keys.installId],
                updateLastAttemptDay = prefs[Keys.updateLastAttemptDay] ?: d.updateLastAttemptDay,
                updateSkipVersion = prefs[Keys.updateSkipVersion] ?: d.updateSkipVersion,
                updateAutoCheck = prefs[Keys.updateAutoCheck] ?: d.updateAutoCheck,
                notifPrompted = prefs[Keys.notifPrompted] ?: d.notifPrompted,
                batteryGuideShown = prefs[Keys.batteryGuideShown] ?: d.batteryGuideShown,
                diagnosticsEnabled = prefs[Keys.diagnosticsEnabled] ?: d.diagnosticsEnabled,
                streamCacheCapBytes = prefs[Keys.streamCacheCapBytes] ?: d.streamCacheCapBytes,
                schemaVersion = prefs[Keys.schemaVersion] ?: d.schemaVersion,
            ),
        )
    }

    private suspend fun write(
        prefs: MutablePreferences,
        s: Settings,
    ) {
        prefs[Keys.language] = s.language
        prefs[Keys.theme] = s.theme
        prefs[Keys.defaultPreset] = s.defaultPreset
        prefs[Keys.lanPort] = s.lanPort
        prefs[Keys.lanServer] = s.lanServer
        prefs[Keys.lanAutostart] = s.lanAutostartOnAppStart
        prefs[Keys.proxyYoutube] = s.proxyYoutube
        prefs[Keys.proxyBilibili] = s.proxyBilibili
        prefs[Keys.quickTermsYoutube] = s.quickTermsYoutube.joinToString("\n")
        prefs[Keys.quickTermsBilibili] = s.quickTermsBilibili.joinToString("\n")
        prefs[Keys.customStyles] = json.encodeToString(s.customSubtitleStyles)
        s.installId?.let { prefs[Keys.installId] = it }
        prefs[Keys.updateLastAttemptDay] = s.updateLastAttemptDay
        prefs[Keys.updateSkipVersion] = s.updateSkipVersion
        prefs[Keys.updateAutoCheck] = s.updateAutoCheck
        prefs[Keys.notifPrompted] = s.notifPrompted
        prefs[Keys.batteryGuideShown] = s.batteryGuideShown
        prefs[Keys.diagnosticsEnabled] = s.diagnosticsEnabled
        prefs[Keys.streamCacheCapBytes] = s.streamCacheCapBytes
        prefs[Keys.schemaVersion] = s.schemaVersion
    }

    /** Stable pseudonymous install id derived from device seed (Android ID) via SHA-256. */
    private fun stableInstallId(): String? =
        deviceSeed?.trim()?.takeIf { it.isNotEmpty() }?.let { deriveInstallId(it) }

    private fun effectiveInstallId(current: String?): String? =
        stableInstallId() ?: readInstallIdFile() ?: current

    override suspend fun load(): Settings =
        mutex.withLock {
            val s = decode(dataStore.data.first())
            val effective = s.copy(installId = effectiveInstallId(s.installId))
            _state.value = effective
            effective
        }

    override suspend fun save(settings: Settings) =
        mutex.withLock {
            val effective = sanitizeSettings(settings.copy(installId = effectiveInstallId(settings.installId)))
            dataStore.edit { prefs -> write(prefs, effective) }
            syncInstallIdFile(effective.installId)
            _state.value = effective.copy(installId = effectiveInstallId(effective.installId))
        }

    override suspend fun update(transform: (Settings) -> Settings) =
        mutex.withLock {
            var result = Settings()
            dataStore.edit { prefs ->
                val current = decode(prefs)
                result = sanitizeSettings(transform(current.copy(installId = effectiveInstallId(current.installId))))
                stableInstallId()?.let { result = result.copy(installId = it) }
                write(prefs, result)
            }
            syncInstallIdFile(result.installId)
            _state.value = result.copy(installId = effectiveInstallId(result.installId))
        }

    /**
     * Install id for update statistics only.
     *
     * Primary: a stable pseudonymous UUID derived by SHA-256 from Android ID + a
     * fixed app salt, so uninstall/reinstall on the same device yields the same id
     * without sending or storing the raw Android ID. The deterministic id is stored
     * locally (settings + dedicated file) and migrated on first launch of this version.
     * Fallback only when Android ID is unavailable: previous file/DataStore id, then random.
     */
    suspend fun ensureInstallId(): String =
        mutex.withLock {
            val prefs = dataStore.data.first()
            val stored = decode(prefs)
            val fileId = readInstallIdFile()
            val id =
                stableInstallId()
                    ?: fileId
                    ?: stored.installId?.takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString()
            if (fileId != id) writeInstallIdFile(id)
            if (stored.installId != id) {
                dataStore.edit { p -> p[Keys.installId] = id }
            }
            _state.value = stored.copy(installId = id)
            id
        }

    suspend fun resetInstallId(): String =
        mutex.withLock {
            // Deterministic device-bound ids cannot be rotated without breaking
            // uninstall/reinstall stability; return the same stable id as a no-op.
            val stable = stableInstallId()
            if (stable != null) {
                writeInstallIdFile(stable)
                dataStore.edit { p -> p[Keys.installId] = stable }
                _state.value = _state.value.copy(installId = stable)
                return stable
            }
            val id = UUID.randomUUID().toString()
            writeInstallIdFile(id)
            dataStore.edit { p -> p[Keys.installId] = id }
            _state.value = _state.value.copy(installId = id)
            id
        }

    private fun readInstallIdFile(): String? =
        try {
            installIdFile?.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }

    private fun writeInstallIdFile(id: String) {
        val file = installIdFile ?: return
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(id.trim().take(48))
            if (!tmp.renameTo(file)) {
                file.writeText(id.trim().take(48))
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun syncInstallIdFile(id: String?) {
        val clean = id?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (readInstallIdFile() != clean) writeInstallIdFile(clean)
    }

    fun launchInitialLoad() {
        scope.launch { load() }
    }

    fun observe(): Flow<Settings> = dataStore.data.map { decode(it) }

    companion object {
        fun create(
            context: android.content.Context,
            name: String = "settings",
        ): SettingsRepository {
            val app = context.applicationContext
            val file = app.preferencesDataStoreFile(name)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val ds = PreferenceDataStoreFactory.create(scope = scope) { file }
            val androidId =
                try {
                    @Suppress("HardwareIds")
                    android.provider.Settings.Secure.getString(
                        app.contentResolver,
                        android.provider.Settings.Secure.ANDROID_ID,
                    )
                } catch (_: Exception) {
                    null
                }
            return SettingsRepository(ds, scope, File(app.filesDir, "install_id.txt"), androidId)
        }

        fun forFile(
            file: File,
            scope: CoroutineScope,
            deviceSeed: String? = null,
        ): SettingsRepository {
            val ds = PreferenceDataStoreFactory.create(scope = scope) { file }
            val iidFile = File(file.parentFile ?: file, "install_id.txt")
            return SettingsRepository(ds, scope, iidFile, deviceSeed)
        }

        /** SHA-256("retrovid-install-id-v1|" + seed) → UUID-formatted pseudonymous id. */
        fun deriveInstallId(seed: String): String {
            val digest =
                MessageDigest
                    .getInstance("SHA-256")
                    .digest("retrovid-install-id-v1|$seed".toByteArray(Charsets.UTF_8))
            val bytes = digest.copyOf(16)
            bytes[6] = ((bytes[6].toInt() and 0x0f) or 0x40).toByte()
            bytes[8] = ((bytes[8].toInt() and 0x3f) or 0x80).toByte()
            val hex = bytes.joinToString("") { "%02x".format(it) }
            return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20, 32)}"
        }
    }
}
