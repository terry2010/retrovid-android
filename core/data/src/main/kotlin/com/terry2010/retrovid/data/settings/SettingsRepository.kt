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
import java.util.UUID

class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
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
        return Settings(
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

    override suspend fun load(): Settings =
        mutex.withLock {
            val s = decode(dataStore.data.first())
            _state.value = s
            s
        }

    override suspend fun save(settings: Settings) =
        mutex.withLock {
            dataStore.edit { prefs -> write(prefs, settings) }
            _state.value = settings
        }

    override suspend fun update(transform: (Settings) -> Settings) =
        mutex.withLock {
            var result = Settings()
            dataStore.edit { prefs ->
                result = transform(decode(prefs))
                write(prefs, result)
            }
            _state.value = result
        }

    /** Generate install id on first launch (random UUID only; no device identifiers). */
    suspend fun ensureInstallId(): String {
        val cur = load()
        val existing = cur.installId
        if (!existing.isNullOrEmpty()) return existing
        val id = UUID.randomUUID().toString()
        update { it.copy(installId = id) }
        return id
    }

    suspend fun resetInstallId(): String {
        val id = UUID.randomUUID().toString()
        update { it.copy(installId = id) }
        return id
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
            val file = context.applicationContext.preferencesDataStoreFile(name)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val ds = PreferenceDataStoreFactory.create(scope = scope) { file }
            return SettingsRepository(ds, scope)
        }

        fun forFile(
            file: File,
            scope: CoroutineScope,
        ): SettingsRepository {
            val ds = PreferenceDataStoreFactory.create(scope = scope) { file }
            return SettingsRepository(ds, scope)
        }
    }
}
