package com.terry2010.retrovid

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.data.settings.SettingsRepository
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.platform.update.ApkInstaller
import com.terry2010.retrovid.platform.update.InstallOutcome
import com.terry2010.retrovid.update.Announcement
import com.terry2010.retrovid.update.DownloadResult
import com.terry2010.retrovid.update.UpdateDownloader
import com.terry2010.retrovid.update.UpdateInfo
import com.terry2010.retrovid.update.UpdateProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

sealed interface UpdateUiState {
    data object Idle : UpdateUiState

    data object Checking : UpdateUiState

    data object UpToDate : UpdateUiState

    data class Available(
        val info: UpdateInfo,
        val announcement: String?,
    ) : UpdateUiState

    data class Downloading(
        val progress: Float,
        val indeterminate: Boolean,
    ) : UpdateUiState

    data class Installing(
        val info: UpdateInfo,
    ) : UpdateUiState

    data class NeedsPermission(
        val info: UpdateInfo,
    ) : UpdateUiState

    data class Failed(
        val message: String,
        val info: UpdateInfo?,
    ) : UpdateUiState
}

class UpdateController(
    private val context: Context,
    private val settings: SettingsRepository,
    private val log: AppLog,
    private val installer: ApkInstaller?,
    private val scope: CoroutineScope,
    private val versionName: String,
    private val endpoint: String,
    private val selfUpdateEnabled: Boolean,
    private val notifier: NotificationHelper,
    private val currentLang: () -> String,
    private val systemLang: () -> String,
) {
    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state
    private var currentInfo: UpdateInfo? = null
    private var downloadCancel: AtomicBoolean? = null
    private var downloadJob: Job? = null
    private val http: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()

    suspend fun maybeAutoCheckOnStart() {
        val s = settings.state.value
        if (!s.updateAutoCheck) return
        val day = UpdateProtocol.currentUtcDay()
        if (s.updateLastAttemptDay == day) return
        settings.update { it.copy(updateLastAttemptDay = day) }
        runCheck(auto = true)
    }

    suspend fun checkNow() {
        runCheck(auto = false)
    }

    private suspend fun runCheck(auto: Boolean) {
        if (_state.value is UpdateUiState.Checking || _state.value is UpdateUiState.Downloading) return
        _state.value = UpdateUiState.Checking
        val s = settings.state.value
        val iid = settings.ensureInstallId()
        val uiLang = currentLang()
        val reportLang = I18n.hostLang(systemLang())
        val info =
            withContext(Dispatchers.IO) {
                UpdateProtocol.checkOnce(
                    version = versionName,
                    lang = reportLang,
                    iid = iid,
                    day = UpdateProtocol.currentUtcDay(),
                    endpoint = endpoint,
                    client = http,
                )
            }
        if (info == null) {
            if (!auto) {
                // Manual failures are silent per desktop semantics (treated as no update).
                _state.value = UpdateUiState.UpToDate
            } else {
                _state.value = UpdateUiState.Idle
            }
            return
        }
        val cmp = UpdateProtocol.compareSemver(info.latest, versionName) ?: 0
        if (cmp > 0 && (info.latest != s.updateSkipVersion || !auto)) {
            currentInfo = info
            val raw = UpdateProtocol.pickAnnouncement(info, uiLang)
            val announcement = raw?.let { Announcement.mdToPlain(it) }
            _state.value = UpdateUiState.Available(info, announcement)
        } else {
            _state.value = if (auto) UpdateUiState.Idle else UpdateUiState.UpToDate
        }
    }

    fun dismiss() {
        if (_state.value is UpdateUiState.Available || _state.value is UpdateUiState.Failed || _state.value is UpdateUiState.UpToDate) {
            _state.value = UpdateUiState.Idle
        }
    }

    fun skipCurrent() {
        val info = (currentInfo ?: (pendingAvailable()?.info)) ?: return
        scope.launch {
            settings.update { it.copy(updateSkipVersion = info.latest) }
            _state.value = UpdateUiState.Idle
        }
    }

    private fun pendingAvailable(): UpdateUiState.Available? = _state.value as? UpdateUiState.Available

    val activeUpdateInfo: UpdateInfo? get() = currentInfo

    fun startDownload() {
        val info = currentInfo ?: return
        if (!selfUpdateEnabled) {
            _state.value = UpdateUiState.Failed("app_store_channel", info)
            return
        }
        val asset =
            UpdateDownloader.pickAndroidAsset(info) ?: run {
                _state.value = UpdateUiState.Failed("No Android APK asset in update response", info)
                return
            }
        val (name, sha) = asset
        val url =
            UpdateDownloader.assetUrl(info, name) ?: run {
                _state.value = UpdateUiState.Failed("No release URL for APK asset", info)
                return
            }
        val dest = File(File(File(context.cacheDir, "update"), info.latest), name)
        dest.parentFile?.mkdirs()
        val cancel = AtomicBoolean(false)
        downloadCancel = cancel
        _state.value = UpdateUiState.Downloading(0f, false)
        log.info("update", "start download ${info.latest} asset=$name")
        downloadJob =
            scope.launch(Dispatchers.IO) {
                var lastNotif = 0L
                val res =
                    UpdateDownloader.download(url, dest, sha, http, cancel) { done, total ->
                        val p = if (total != null && total > 0) done.toFloat() / total else -1f
                        _state.value = UpdateUiState.Downloading(p, total == null)
                        val now = System.currentTimeMillis()
                        if (now - lastNotif >= 1000) {
                            lastNotif = now
                            val pct = if (p >= 0) (p * 100).toInt() else 0
                            notifier.notify(
                                NotificationHelper.ID_UPDATE,
                                notifier.updateNotification(
                                    "RetroVid update ${info.latest}",
                                    if (p >= 0) "Downloading… $pct%" else "Downloading…",
                                    pct,
                                    p < 0,
                                ),
                            )
                        }
                    }
                when (res) {
                    is DownloadResult.Cancelled -> {
                        _state.value = UpdateUiState.Idle
                        notifier.cancel(NotificationHelper.ID_UPDATE)
                    }
                    is DownloadResult.Failed -> {
                        log.warn("update", "download failed: ${res.reason}")
                        _state.value = UpdateUiState.Failed(res.reason, info)
                        notifier.cancel(NotificationHelper.ID_UPDATE)
                    }
                    is DownloadResult.Ok -> {
                        _state.value = UpdateUiState.Installing(info)
                        notifier.notify(
                            NotificationHelper.ID_UPDATE,
                            notifier.updateNotification("RetroVid update ${info.latest}", "Preparing installer…", -1, true),
                        )
                        val inst = installer
                        if (inst == null) {
                            _state.value = UpdateUiState.Failed("Installer unavailable", info)
                        } else {
                            when (val outcome = withContext(Dispatchers.Main) { inst.install(res.file) }) {
                                InstallOutcome.Started -> {
                                    notifier.cancel(NotificationHelper.ID_UPDATE)
                                    _state.value = UpdateUiState.Idle
                                }
                                InstallOutcome.NeedsPermission -> {
                                    notifier.cancel(NotificationHelper.ID_UPDATE)
                                    _state.value = UpdateUiState.NeedsPermission(info)
                                    // Jump straight to the per-app "install unknown apps"
                                    // settings page; returning after granting auto-retries.
                                    withContext(Dispatchers.Main) { openInstallPermissionSettings() }
                                }
                                is InstallOutcome.Failed -> {
                                    notifier.cancel(NotificationHelper.ID_UPDATE)
                                    _state.value = UpdateUiState.Failed(outcome.reason, info)
                                }
                            }
                        }
                    }
                }
            }
    }

    fun cancelDownload() {
        downloadCancel?.set(true)
        downloadJob?.cancel()
        _state.value = UpdateUiState.Idle
        notifier.cancel(NotificationHelper.ID_UPDATE)
    }

    fun openInstallPermissionSettings() {
        val inst = installer ?: return
        try {
            context.startActivity(inst.unknownSourcesSettingsIntent())
        } catch (_: Exception) {
            try {
                context.startActivity(inst.appDetailsSettingsIntent())
            } catch (_: Exception) {
            }
        }
    }

    /** Resume hook: after the user grants install permission in system settings, retry automatically. */
    fun onAppForeground() {
        val st = _state.value
        if (st is UpdateUiState.NeedsPermission && installer?.canInstallPackages() == true) {
            retryInstall()
        }
    }

    fun openReleaseInBrowser(info: UpdateInfo? = null) {
        val url = info?.url ?: currentInfo?.url ?: "https://github.com/terry2010/retrovid-android/releases"
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    fun retryInstall() {
        val info = currentInfo
        if (info == null) {
            startDownload()
            return
        }
        val asset = UpdateDownloader.pickAndroidAsset(info)
        val name = asset?.first
        val expectedSha = asset?.second
        val file = if (name != null) File(File(File(context.cacheDir, "update"), info.latest), name) else null
        val inst = installer
        if (file != null && file.exists() && inst != null) {
            _state.value = UpdateUiState.Installing(info)
            scope.launch(Dispatchers.IO) {
                // Re-verify the cached APK before installing after a permission round-trip.
                val shaOk =
                    expectedSha != null &&
                        try {
                            UpdateDownloader.sha256Hex(file).equals(expectedSha, ignoreCase = true)
                        } catch (_: Exception) {
                            false
                        }
                if (!shaOk) {
                    try {
                        file.delete()
                    } catch (_: Exception) {
                    }
                    _state.value = UpdateUiState.Idle
                    startDownload()
                    return@launch
                }
                when (val o = inst.install(file)) {
                    InstallOutcome.Started -> _state.value = UpdateUiState.Idle
                    InstallOutcome.NeedsPermission -> {
                        _state.value = UpdateUiState.NeedsPermission(info)
                        withContext(Dispatchers.Main) { openInstallPermissionSettings() }
                    }
                    is InstallOutcome.Failed -> _state.value = UpdateUiState.Failed(o.reason, info)
                }
            }
        } else {
            startDownload()
        }
    }

    fun errorMessage(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(currentLang(), key, *args)
}
