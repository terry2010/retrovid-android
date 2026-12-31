package com.terry2010.retrovid

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.provider.OpenableColumns
import com.terry2010.retrovid.data.db.AppDatabase
import com.terry2010.retrovid.data.db.RoomJobStore
import com.terry2010.retrovid.data.detect.LocalStereoDetector
import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.data.presets.PresetRegistry
import com.terry2010.retrovid.data.probe.ProbeRunner
import com.terry2010.retrovid.data.queue.QueueController
import com.terry2010.retrovid.data.settings.SettingsRepository
import com.terry2010.retrovid.data.storage.MediaPublisher
import com.terry2010.retrovid.data.subtitle.SubtitlePipeline
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.engine.subtitle.SubtitleLabels
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RemoteErrorKind
import com.terry2010.retrovid.model.RemoteException
import com.terry2010.retrovid.model.RemoteUrls
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.model.SubtitleSource
import com.terry2010.retrovid.model.SystemAppClock
import com.terry2010.retrovid.platform.net.AddressReport
import com.terry2010.retrovid.platform.net.IfaceAddress
import com.terry2010.retrovid.platform.net.NetworkAddresses
import com.terry2010.retrovid.platform.power.PowerLocks
import com.terry2010.retrovid.platform.process.FfmpegEnvironment
import com.terry2010.retrovid.platform.process.OrphanSweeper
import com.terry2010.retrovid.platform.process.RealProcessSupervisor
import com.terry2010.retrovid.platform.storage.MediaStorePublisher
import com.terry2010.retrovid.platform.update.ApkInstaller
import com.terry2010.retrovid.relay.KotlinResolver
import com.terry2010.retrovid.relay.OnlineStore
import com.terry2010.retrovid.relay.ProxyClientFactory
import com.terry2010.retrovid.relay.ProxyPolicy
import com.terry2010.retrovid.relay.RemoteResolver
import com.terry2010.retrovid.relay.ResolveCache
import com.terry2010.retrovid.relay.UpstreamBridge
import com.terry2010.retrovid.relay.UpstreamTarget
import com.terry2010.retrovid.server.LanServerEngine
import com.terry2010.retrovid.server.LibraryItem
import com.terry2010.retrovid.server.LocalPortHolder
import com.terry2010.retrovid.server.ServerDeps
import com.terry2010.retrovid.server.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val DISK_GUARD_STEP_BYTES = 8L * 1024 * 1024

private fun readStreamLimited(
    input: InputStream,
    maxBytes: Int,
): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n <= 0) break
        if (out.size() + n > maxBytes) return null
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

private fun copyStreamLimited(
    input: InputStream,
    out: OutputStream,
    maxBytes: Long,
    diskDir: File? = null,
    reserveBytes: Long = 8L * 1024 * 1024,
): Long {
    val buf = ByteArray(64 * 1024)
    var total = 0L
    var nextCheck = DISK_GUARD_STEP_BYTES
    while (true) {
        val n = input.read(buf)
        if (n <= 0) break
        if (total + n > maxBytes) throw IOException("file too large")
        if (diskDir != null && total + n >= nextCheck) {
            val free = android.os.StatFs(diskDir.absolutePath).availableBytes
            if (free < reserveBytes + n) throw IOException("not enough storage")
            nextCheck = total + DISK_GUARD_STEP_BYTES
        }
        out.write(buf, 0, n)
        total += n
    }
    return total
}

data class ServerUiStatus(
    val running: Boolean = false,
    val port: Int = 0,
    val error: String? = null,
    val addresses: List<IfaceAddress> = emptyList(),
    val hasVpn: Boolean = false,
    val hotspotCandidates: List<IfaceAddress> = emptyList(),
    val selectedIp: String? = null,
) {
    val primaryAddress: IfaceAddress?
        get() = selectedIp?.let { ip -> addresses.firstOrNull { it.ip == ip } } ?: addresses.firstOrNull()
    val primaryUrl: String?
        get() = primaryAddress?.let { "http://${it.ip}:$port/" }

    /** Personal-hotspot/Wi-Fi AP addresses (shown separately from station Wi-Fi). */
    val hotspotAddresses: List<IfaceAddress>
        get() = addresses.filter { it.isHotspotCandidate }

    /** Station Wi-Fi addresses (wlan0 etc., excluding hotspot/AP interfaces). */
    val wifiAddresses: List<IfaceAddress>
        get() = addresses.filter { !it.isHotspotCandidate && it.interfaceName.lowercase().startsWith("wlan") }

    /** Non-Wi-Fi/non-hotspot interfaces (e.g. ethernet or cellular fallback). */
    val otherAddresses: List<IfaceAddress>
        get() = addresses.filter { !it.isHotspotCandidate && !it.interfaceName.lowercase().startsWith("wlan") }
}

/**
 * Project a local queue job into the stream library. The inbox input may be
 * gone after a successful conversion; a published output copy still keeps the
 * entry available for LAN playback.
 */
internal fun buildLocalLibraryItem(
    job: Job,
    inputPath: String?,
    inputProbe: ProbeSummary?,
    outputPath: String?,
    outputProbe: ProbeSummary?,
    input3d: Input3DFormat,
    output3d: Output3DFormat,
): LibraryItem? {
    val hasInput = inputPath != null && File(inputPath).exists()
    val hasOutput = outputPath != null && File(outputPath).exists()
    if (!hasInput && !hasOutput) return null
    val duration =
        inputProbe?.durationSecs?.takeIf { it > 0.0 }
            ?: outputProbe?.durationSecs?.takeIf { it > 0.0 }
            ?: 0.0
    return LibraryItem(
        id = job.id,
        title = job.displayName,
        inputPath = inputPath?.takeIf { hasInput },
        inputProbe = inputProbe?.takeIf { hasInput },
        outputPath = outputPath?.takeIf { hasOutput },
        outputProbe = outputProbe?.takeIf { hasOutput },
        remote = null,
        input3d = input3d,
        output3d = output3d,
        durationSecs = duration,
        subtitleTrackId = job.id,
    )
}

data class RemotePreviewSource(
    val videoUrl: String,
    val audioUrl: String?,
    val keys: List<String>,
)

class AppContainer(
    val app: Application,
) {
    val context: Context = app.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val clock = SystemAppClock
    val appLog = AppLog(File(context.filesDir, "logs/retrovid.log"))
    val settingsRepo = SettingsRepository.create(context)
    private val database = AppDatabase.build(context)
    val jobStore = RoomJobStore(database.jobDao())
    val presets = PresetRegistry(File(context.filesDir, "presets"))
    val ffmpegEnv = FfmpegEnvironment(context)
    val binaries = ffmpegEnv.resolve()
    val supervisor = RealProcessSupervisor()
    val proxyClients = ProxyClientFactory()
    val resolver: RemoteResolver = KotlinResolver({ settingsRepo.state.value }, proxyClients)
    val resolveCache = ResolveCache()
    val bridge = UpstreamBridge(proxyClients)
    val onlineStore = OnlineStore()
    val loopbackBridge = LoopbackBridgeServer(bridge)
    val publisher: MediaPublisher = MediaStorePublisher(context)
    private val websubsDir = File(context.filesDir, "websubs")
    val subtitlePipeline = SubtitlePipeline(supervisor, binaries.ffmpeg, binaries.env, websubsDir)
    val probeRunner = ProbeRunner(supervisor, binaries.ffprobe, binaries.env)
    val localDetector = LocalStereoDetector(supervisor, binaries.ffmpeg, binaries.env)
    val remotePreparer = AppRemotePreparer({ resolver }, settingsRepo, bridge, probeRunner, loopbackBridge, appLog)
    val queueController =
        QueueController(
            store = jobStore,
            settings = settingsRepo,
            presets = presets,
            supervisor = supervisor,
            probeRunner = probeRunner,
            subtitlePipeline = subtitlePipeline,
            publisher = publisher,
            detector = localDetector,
            remotePreparer = remotePreparer,
            ffmpegPath = binaries.ffmpeg,
            env = binaries.env,
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
            clock = clock,
            log = appLog,
            scope = scope,
        )
    val portHolder = LocalPortHolder()
    val remoteDetect =
        RemoteDetectCoordinator(
            jobStore = jobStore,
            resolverProvider = { resolver },
            settingsProvider = { settingsRepo.state.value },
            proxyModeProvider = { s, site -> ProxyPolicy.forSite(s, site) },
            bridge = bridge,
            loopback = loopbackBridge,
            supervisor = supervisor,
            ffmpegPath = binaries.ffmpeg,
            env = binaries.env,
            scope = scope,
            log = appLog,
            probeUrl = { url -> withContext(Dispatchers.IO) { probeRunner.probe(url).summary } },
            onJobUpdated = { queueController.reload() },
        )

    val serverDeps =
        ServerDeps(
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
            supervisor = supervisor,
            ffmpegPath = binaries.ffmpeg,
            env = binaries.env,
            clock = clock,
            processId = {
                android.os.Process
                    .myPid()
                    .toLong()
            },
            bridge = bridge,
            resolverProvider = { resolver },
            resolveCache = resolveCache,
            proxyModeProvider = { site -> ProxyPolicy.forSite(settingsRepo.state.value, site) },
            onlineStore = onlineStore,
            libraryProvider = { buildLibrary() },
            itemProvider = { id -> buildLibrary().firstOrNull { it.id == id } },
            subtitleVttProvider = { id -> subtitleVtt(id) },
            subtitleMetaProvider = { id -> subtitleMeta(id) },
            enqueueRemoteProvider = { entry ->
                val id = enqueueRemoteAndDetect(entry)
                id
            },
            quickTermsProvider = { site ->
                val s = settingsRepo.state.value
                if (site == Site.YOUTUBE) s.quickTermsYoutube else s.quickTermsBilibili
            },
            diagnosticsEnabledProvider = { settingsRepo.state.value.diagnosticsEnabled },
            logSink = { entry -> appLog.line(entry) },
            localPortProvider = { portHolder.value },
            probeProvider = { path -> probeRunner.probe(path).summary },
        )
    val sessionManager = SessionManager(serverDeps, scope)
    val serverEngine = LanServerEngine(serverDeps, sessionManager, portHolder)
    val powerLocks = PowerLocks(context)
    val apkInstaller = ApkInstaller(context)
    val notificationHelper = NotificationHelper(context)
    val updateController =
        UpdateController(
            context = context,
            settings = settingsRepo,
            log = appLog,
            installer = apkInstaller,
            scope = scope,
            versionName = BuildConfig.VERSION_NAME,
            endpoint = BuildConfig.UPDATE_ENDPOINT,
            selfUpdateEnabled = BuildConfig.SELF_UPDATE,
            notifier = notificationHelper,
            currentLang = { currentLang() },
            systemLang = { systemLang() },
        )

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready
    private val _serverStatus = MutableStateFlow(ServerUiStatus())
    val serverStatus: StateFlow<ServerUiStatus> = _serverStatus
    private val _latestCrash = MutableStateFlow<File?>(null)
    val latestCrash: StateFlow<File?> = _latestCrash
    private val _ffmpegVersion = MutableStateFlow<String>("…")
    val ffmpegVersion: StateFlow<String> = _ffmpegVersion
    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast
    private val _resolvingUrl = MutableStateFlow(false)
    val resolvingUrl: StateFlow<Boolean> = _resolvingUrl
    private val _urlError = MutableStateFlow<String?>(null)
    val urlError: StateFlow<String?> = _urlError
    private val _pendingSharedUrl = MutableStateFlow<String?>(null)
    val pendingSharedUrl: StateFlow<String?> = _pendingSharedUrl

    fun clearUrlError() {
        _urlError.value = null
    }

    /** Shared/action-view online link to prefill the Home paste dialog. */
    fun setPendingSharedUrl(url: String) {
        _pendingSharedUrl.value = url
    }

    /** Parse shared text and queue a supported link for the Home paste dialog. */
    fun handleSharedText(text: String): Boolean {
        val url = RemoteUrls.extractSupportedVideoUrl(text) ?: return false
        setPendingSharedUrl(url)
        return true
    }

    fun consumePendingSharedUrl() {
        _pendingSharedUrl.value = null
    }

    private val bootstrapMutex = Mutex()

    @Volatile
    private var bootstrapped = false

    private data class OutputCacheEntry(
        val path: String?,
        val probe: ProbeSummary?,
    )

    private val outputCache = ConcurrentHashMap<Long, OutputCacheEntry>()
    private val libraryCache = ConcurrentHashMap<Long, LibraryItem>()
    private val probeCache = ConcurrentHashMap<String, ProbeSummary>()

    init {
        scope.launch {
            try {
                bootstrap()
                _ready.value = true
            } catch (e: Exception) {
                appLog.error("boot", "bootstrap failed: ${e.message}")
                _ready.value = true
            }
        }
    }

    private suspend fun bootstrap() {
        bootstrapMutex.withLock {
            if (bootstrapped) return
            ffmpegEnv.ensureFontsConf()
            settingsRepo.load()
            val s = settingsRepo.state.value
            portHolder.value = s.lanPort
            // Load built-in presets from assets and user presets from filesDir.
            val builtIns = ArrayList<Pair<String, String>>()
            try {
                val names = context.assets.list("presets") ?: emptyArray()
                for (name in names.filter { it.endsWith(".toml") }.sorted()) {
                    val text =
                        context.assets
                            .open("presets/$name")
                            .bufferedReader(Charsets.UTF_8)
                            .use { it.readText() }
                    builtIns.add(name to text)
                }
            } catch (e: Exception) {
                appLog.warn("boot", "load presets failed: ${e.message}")
            }
            presets.loadBuiltIns(builtIns)
            presets.loadUser()
            for (w in presets.warnings) appLog.warn("presets", w)
            settingsRepo.ensureInstallId()
            cleanupUpdateDir()
            queueController.initialize()
            // Startup orphan sweep for stream producers (ppid==1 + marker) and relay temp dirs.
            try {
                val killed = OrphanSweeper.sweep()
                if (killed.isNotEmpty()) appLog.info("tempclean", "swept orphan stream procs: $killed")
            } catch (e: Exception) {
                appLog.warn("tempclean", "orphan sweep failed: ${e.message}")
            }
            appLog.info(
                "boot",
                "RetroVid ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ready, ffmpeg available=${binaries.available}",
            )
            // Remote Auto detection for restored bookmarks.
            scope.launch {
                try {
                    val jobs = jobStore.list().filter { it.kind == JobKind.REMOTE }
                    for (j in jobs) {
                        if (j.remoteRvJson == null || (j.input3dEnum == Input3DFormat.AUTO && j.detected3d == null)) {
                            remoteDetect.requestDetect(j.id)
                        }
                    }
                } catch (_: Exception) {
                }
            }
            scope.launch {
                _ffmpegVersion.value = ffmpegEnv.versionString(supervisor)
            }
            registerNetworkCallback()
            _latestCrash.value = listCrashFiles().firstOrNull()
            // Automatic update check (once per UTC day, silent on failure).
            // Unit tests boot this container under Robolectric with a fresh
            // install id per test; keep their traffic out of production stats.
            // Debug builds (including instrumented UI tests on emulators) must
            // never report to the production update stats either.
            if (!BuildConfig.DEBUG && System.getProperty("retrovid.disableUpdateCheck") != "true") {
                scope.launch {
                    try {
                        updateController.maybeAutoCheckOnStart()
                    } catch (_: Exception) {
                    }
                }
            }
            bootstrapped = true
        }
    }

    private fun cleanupUpdateDir() {
        try {
            val dir = File(context.cacheDir, "update")
            if (!dir.exists()) return
            dir.walkBottomUp().forEach { f ->
                // Keep interrupted .part files so a retry can resume via HTTP Range;
                // completed APKs are re-downloadable cache and can be cleared.
                if (f.isFile && !f.name.endsWith(".part")) f.delete()
            }
        } catch (_: Exception) {
        }
    }

    private fun registerNetworkCallback() {
        try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            cm.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        resolveCache.clearAll()
                        scope.launch { refreshAddresses() }
                    }

                    override fun onLost(network: Network) {
                        resolveCache.clearAll()
                        scope.launch { refreshAddresses() }
                    }
                },
            )
        } catch (_: Exception) {
        }
    }

    fun currentLang(): String {
        val setting = settingsRepo.state.value.language
        return I18n.resolveLang(
            setting,
            java.util.Locale
                .getDefault()
                .language,
        )
    }

    /** Host system language for stats reporting (ignores in-app UI language setting). */
    fun systemLang(): String =
        I18n.hostLang(
            java.util.Locale
                .getDefault()
                .language,
        )

    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(currentLang(), key, *args)

    fun showToast(msg: String) {
        _toast.value = msg
    }

    fun consumeToast() {
        _toast.value = null
    }

    // ---- library projection ----
    private suspend fun ensureOutputCopy(job: Job): OutputCacheEntry {
        outputCache[job.id]?.let { cached ->
            if (cached.path == null || File(cached.path).exists()) return cached
        }
        val uri = job.outputUri ?: return OutputCacheEntry(null, null).also { outputCache[job.id] = it }
        val entry =
            withContext(Dispatchers.IO) {
                try {
                    if (uri.startsWith("file://")) {
                        val f = File(Uri.parse(uri).path ?: return@withContext OutputCacheEntry(null, null))
                        if (!f.exists()) return@withContext OutputCacheEntry(null, null)
                        val probe =
                            probeCache
                                .getOrPut("${f.absolutePath}:${f.length()}:${f.lastModified()}") {
                                    probeRunner.probe(f.absolutePath).summary ?: ProbeSummary()
                                }.takeIf { it.hasVideo }
                        OutputCacheEntry(f.absolutePath, probe)
                    } else if (uri.startsWith("content://")) {
                        val ext =
                            job.outputDisplayName
                                ?.substringAfterLast('.', "mp4")
                                ?.takeIf { it.matches(Regex("[A-Za-z0-9]{1,8}")) }
                                ?: "mp4"
                        val dir = File(context.cacheDir, "library")
                        dir.mkdirs()
                        val target = File(dir, "${job.id}.$ext")
                        if (!target.exists() || target.length() == 0L) {
                            context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                                val part = File(dir, "${job.id}.$ext.part")
                                try {
                                    part.outputStream().use { out ->
                                        copyStreamLimited(
                                            input,
                                            out,
                                            4L * 1024 * 1024 * 1024,
                                            context.cacheDir,
                                            64L * 1024 * 1024,
                                        )
                                    }
                                    if (target.exists()) target.delete()
                                    if (!part.renameTo(target)) {
                                        part.copyTo(target, overwrite = true)
                                        part.delete()
                                    }
                                } catch (e: Exception) {
                                    part.delete()
                                    throw e
                                }
                            }
                        }
                        if (!target.exists() || target.length() == 0L) return@withContext OutputCacheEntry(null, null)
                        val probe =
                            probeCache
                                .getOrPut("${target.absolutePath}:${target.length()}:${target.lastModified()}") {
                                    probeRunner.probe(target.absolutePath).summary ?: ProbeSummary()
                                }.takeIf { it.hasVideo }
                        OutputCacheEntry(target.absolutePath, probe)
                    } else {
                        OutputCacheEntry(null, null)
                    }
                } catch (e: Exception) {
                    appLog.warn("library", "output copy failed job=${job.id}: ${e.message}")
                    OutputCacheEntry(null, null)
                }
            }
        outputCache[job.id] = entry
        return entry
    }

    private suspend fun probeLocalJob(job: Job): ProbeSummary? {
        val path = job.stagedPath ?: return null
        if (!File(path).exists()) return null
        val parsed = job.probeJson?.let { ProbeParser.parse(it) }
        if (parsed != null && parsed.hasVideo) return parsed
        return probeCache[path] ?: probeRunner.probe(path).summary?.also {
            probeCache[path] = it
            try {
                jobStore.update(job.copy(probeJson = it.rawJson))
            } catch (_: Exception) {
            }
        }
    }

    suspend fun buildLibrary(): List<LibraryItem> =
        withContext(Dispatchers.IO) {
            val jobs = jobStore.list()
            val out = ArrayList<LibraryItem>()
            for (job in jobs) {
                val preset = presets.get(job.presetId) ?: presets.get("3ds-sbs")
                val input3d = job.resolvedInput3d()
                val out3d = job.resolvedOutput3d(preset?.meta?.requiresSbs ?: false)
                if (job.kind == JobKind.REMOTE) {
                    val site = Site.fromKey(job.remoteSite)
                    val vid = job.remoteVid
                    val url = job.remotePageUrl
                    if (site != null && vid != null && url != null) {
                        val entry =
                            RemoteEntry(
                                site = site,
                                vid = vid,
                                url = url,
                                title = job.displayName,
                                durationSecs = job.remoteDurationSecs ?: 0,
                                uploader = job.remoteUploader ?: "",
                            )
                        out.add(
                            LibraryItem(
                                id = job.id,
                                title = job.displayName,
                                inputPath = null,
                                inputProbe = job.probeJson?.let { ProbeParser.parse(it) },
                                outputPath = null,
                                outputProbe = null,
                                remote = entry,
                                remoteVideo = RemoteJson.decode(job.remoteRvJson),
                                input3d = input3d,
                                output3d = out3d,
                                durationSecs = job.remoteDurationSecs?.toDouble() ?: 0.0,
                                subtitleTrackId = job.id,
                            ),
                        )
                    }
                } else {
                    val path = job.stagedPath
                    val inputExists = path != null && File(path).exists()
                    // Conversion success deletes the inbox source copy; keep the
                    // job visible/playable in the stream library from its published
                    // output copy instead of silently dropping the local entry.
                    val outputEntry =
                        if (!job.demo && job.status == JobStatus.DONE && job.outputUri != null) {
                            ensureOutputCopy(job)
                        } else {
                            OutputCacheEntry(null, null)
                        }
                    if (!inputExists && outputEntry.path == null) continue
                    val inputProbe = if (inputExists) probeLocalJob(job) else null
                    val item =
                        buildLocalLibraryItem(
                            job = job,
                            inputPath = path,
                            inputProbe = inputProbe,
                            outputPath = outputEntry.path,
                            outputProbe = outputEntry.probe,
                            input3d = input3d,
                            output3d = out3d,
                        ) ?: continue
                    out.add(item)
                }
            }
            out
        }

    private suspend fun subtitleVtt(jobId: Long): String? {
        val job = jobStore.get(jobId) ?: return null
        val source = SubtitleSource.decode(job.subtitleSource)
        if (source == SubtitleSource.None) return null
        val input = if (job.kind == JobKind.LOCAL) job.stagedPath else null
        if (source is SubtitleSource.Embedded && input == null) return null
        return subtitlePipeline.toVtt(job, input ?: "")
    }

    private suspend fun subtitleMeta(jobId: Long): Pair<String, String>? {
        val job = jobStore.get(jobId) ?: return null
        val source = SubtitleSource.decode(job.subtitleSource)
        return when (source) {
            SubtitleSource.None -> null
            is SubtitleSource.External -> {
                val name = source.path.substringAfterLast('/')
                val label = SubtitleLabels.fromFilename(name)
                val langCode =
                    when (label) {
                        "简体中文" -> "zh-CN"
                        "繁體中文" -> "zh-TW"
                        "中文" -> "zh"
                        "English" -> "en"
                        "日本語" -> "ja"
                        "한국어" -> "ko"
                        else -> "und"
                    }
                label to langCode
            }
            is SubtitleSource.Embedded -> {
                val probe = job.probeJson?.let { ProbeParser.parse(it) }
                val track = probe?.subtitleStreams?.getOrNull(source.track)
                val label = SubtitleLabels.embeddedLabel(track?.language, track?.title, source.track)
                val lang = track?.language?.takeIf { it.isNotBlank() && it != "und" } ?: "und"
                label to lang
            }
            is SubtitleSource.Platform -> {
                val lang = source.lang ?: "und"
                SubtitleLabels.embeddedLabel(lang, null, 0) to lang
            }
        }
    }

    // ---- enqueue / import ----
    private val videoExts =
        setOf("mkv", "mp4", "avi", "mov", "wmv", "flv", "ts", "m2ts", "mts", "webm", "mpg", "mpeg", "m4v", "3gp", "ogv", "rmvb")
    private val subtitleExts = setOf("srt", "ass", "ssa")

    suspend fun importUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        var added = 0
        val errors = ArrayList<String>()
        withContext(Dispatchers.IO) {
            data class Picked(
                val uri: Uri,
                val name: String,
                val size: Long,
                val ext: String,
                val mime: String,
            )
            val picked = ArrayList<Picked>()
            for (uri in uris) {
                var name: String? = null
                var size = -1L
                try {
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (nIdx >= 0) name = c.getString(nIdx)
                            val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                            if (sIdx >= 0 && !c.isNull(sIdx)) size = c.getLong(sIdx)
                        }
                    }
                } catch (_: Exception) {
                }
                val displayName = name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
                val ext = displayName.substringAfterLast('.', "").lowercase()
                val mime =
                    try {
                        context.contentResolver.getType(uri) ?: ""
                    } catch (e: Exception) {
                        ""
                    }
                picked.add(Picked(uri, displayName, size, ext, mime))
            }
            val videos = picked.filter { it.ext in videoExts || it.mime.startsWith("video/") }
            val subtitles = picked.filter { it.ext in subtitleExts }
            if (videos.isEmpty()) {
                if (subtitles.isNotEmpty()) errors.add("Please select a video together with subtitles")
                return@withContext
            }
            for (v in videos) {
                var inboxDir: File? = null
                var enqueued = false
                try {
                    val dir = File(File(context.filesDir, "inbox"), UUID.randomUUID().toString())
                    inboxDir = dir
                    dir.mkdirs()
                    val safeName = v.name.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "_").ifBlank { "video.${v.ext.ifEmpty { "mp4" }}" }
                    val dest = File(dir, safeName)
                    val stat = android.os.StatFs(context.filesDir.absolutePath)
                    val free = stat.availableBytes
                    if (v.size > 0 && free < v.size + 8L * 1024 * 1024) {
                        errors.add(tr("error_space"))
                        dir.deleteRecursively()
                        continue
                    }
                    context.contentResolver.openInputStream(v.uri)?.use { input ->
                        dest.outputStream().use { out ->
                            copyStreamLimited(input, out, Long.MAX_VALUE, context.filesDir)
                        }
                    } ?: throw IllegalStateException("cannot open input stream")
                    var subtitlePath: String? = null
                    val videoStem = safeName.substringBeforeLast('.', safeName).lowercase()
                    val matched =
                        subtitles.firstOrNull { s ->
                            val subStem = s.name.substringBeforeLast('.', s.name).lowercase()
                            subStem.startsWith(videoStem) ||
                                videoStem.startsWith(subStem) ||
                                s.name.lowercase().contains(videoStem)
                        }
                    if (matched != null) {
                        try {
                            val subName = "sub_" + matched.name.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "_")
                            val subDest = File(dir, subName)
                            context.contentResolver.openInputStream(matched.uri)?.use { input ->
                                subDest.outputStream().use { out ->
                                    copyStreamLimited(
                                        input,
                                        out,
                                        com.terry2010.retrovid.model.Constants.MAX_SUBTITLE_FILE_BYTES.toLong(),
                                    )
                                }
                            }
                            if (subDest.exists()) subtitlePath = subDest.absolutePath
                        } catch (_: Exception) {
                        }
                    }
                    queueController.enqueueLocal(
                        displayName = v.name,
                        stagedPath = dest.absolutePath,
                        originalUri = v.uri.toString(),
                        sizeBytes = dest.length(),
                        subtitleExternalPath = subtitlePath,
                    )
                    enqueued = true
                    added++
                } catch (e: Exception) {
                    if (!enqueued) inboxDir?.deleteRecursively()
                    errors.add(e.message ?: "import failed")
                }
            }
        }
        if (added > 0) showToast(tr("added_jobs", added))
        if (errors.isNotEmpty()) showToast(tr("import_failed", errors.first()))
    }

    suspend fun importSubtitleFile(uri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                var name: String? = null
                try {
                    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                        if (c.moveToFirst()) {
                            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) name = c.getString(idx)
                        }
                    }
                } catch (_: Exception) {
                }
                val displayName = name ?: "subtitles.srt"
                val dir = File(websubsDir, "manual")
                dir.mkdirs()
                val dest =
                    File(
                        dir,
                        "${System.currentTimeMillis()}_" +
                            displayName.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "_").take(120),
                    )
                try {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { out ->
                            copyStreamLimited(
                                input,
                                out,
                                com.terry2010.retrovid.model.Constants.MAX_SUBTITLE_FILE_BYTES.toLong(),
                                context.filesDir,
                            )
                        }
                    } ?: return@withContext null
                } catch (e: Exception) {
                    dest.delete()
                    return@withContext null
                }
                dest.absolutePath
            } catch (e: Exception) {
                null
            }
        }

    suspend fun importPresetFile(uri: Uri): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val bytes =
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        readStreamLimited(input, com.terry2010.retrovid.model.Constants.MAX_PRESET_FILE_BYTES)
                    } ?: return@withContext false
                val text = bytes.toString(Charsets.UTF_8)
                val res = presets.importToml(text)
                if (res is com.terry2010.retrovid.model.PresetLoadResult.Ok) {
                    showToast(
                        tr(
                            "settings_preset_import_ok",
                            res.preset.meta.name
                                .ifEmpty { res.preset.id },
                        ),
                    )
                    true
                } else {
                    val msg = (res as com.terry2010.retrovid.model.PresetLoadResult.Err).reason
                    showToast(tr("settings_preset_import_failed", msg))
                    false
                }
            } catch (e: Exception) {
                showToast(tr("settings_preset_import_failed", e.message ?: "error"))
                false
            }
        }
    }

    suspend fun addUrlToQueue(rawUrl: String): Boolean {
        val text = RemoteUrls.extractFirstUrl(rawUrl) ?: rawUrl.trim()
        val site = RemoteUrls.siteOf(text)
        if (site == null) {
            _urlError.value = tr("error_invalid_url")
            return false
        }
        _urlError.value = null
        _resolvingUrl.value = true
        try {
            val prepared: List<Pair<RemoteEntry, RemoteVideo?>> =
                withContext(Dispatchers.IO) {
                    try {
                        val multi = resolver.expandMulti(text)
                        if (multi != null && multi.isNotEmpty()) {
                            multi.map { it to null }
                        } else {
                            val rv = resolver.resolve(text)
                            listOf(rv.entry to rv)
                        }
                    } catch (e: RemoteException) {
                        throw e
                    }
                }
            for ((entry, rv) in prepared.take(100)) {
                val jobId = queueController.enqueueRemote(entry)
                if (rv != null) {
                    // Persist the freshly resolved CDN URL immediately: 3DS
                    // playback can fall back to it if Bilibili rate-limits
                    // fresh playurl requests right after adding a link.
                    queueController.updateJob(jobId) { job ->
                        job.copy(
                            remoteRvJson = RemoteJson.encode(rv),
                            remoteDurationSecs =
                                job.remoteDurationSecs?.takeIf { it > 0 }
                                    ?: rv.entry.durationSecs.takeIf { it > 0 },
                        )
                    }
                    resolveCache.put(rv.entry.url, rv)
                }
                remoteDetect.requestDetect(jobId, preResolved = rv)
            }
            return true
        } catch (e: RemoteException) {
            val key =
                when (e.kind) {
                    RemoteErrorKind.VIDEO_UNAVAILABLE -> "error_video_unavailable"
                    RemoteErrorKind.REGION_OR_AGE -> "error_region_age"
                    RemoteErrorKind.VERIFICATION_REQUIRED -> "error_verification_required"
                    RemoteErrorKind.NETWORK -> "error_network"
                }
            _urlError.value = tr(key)
            return false
        } catch (e: Exception) {
            _urlError.value = tr("error_resolve_failed", e.message ?: "network")
            return false
        } finally {
            _resolvingUrl.value = false
        }
    }

    suspend fun reprobeJob(jobId: Long) {
        val job = jobStore.get(jobId) ?: return
        if (job.kind == JobKind.LOCAL) {
            queueController.probeJob(jobId)
        } else if (job.kind == JobKind.REMOTE) {
            withContext(Dispatchers.IO) { remoteDetect.forceRefresh(jobId) }
        }
    }

    /** Reset input format to Auto and re-run local probe/detection or remote detection. */
    suspend fun redetectInput(jobId: Long) {
        val job = jobStore.get(jobId) ?: return
        queueController.updateJob(jobId) {
            it.copy(input3d = Input3DFormat.AUTO.key, detected3d = null, detectSource = null)
        }
        if (job.kind == JobKind.LOCAL) {
            queueController.reDetect(jobId)
        } else if (job.kind == JobKind.REMOTE) {
            withContext(Dispatchers.IO) { remoteDetect.forceRefresh(jobId) }
        }
    }

    /**
     * Prepare a loopback URL for the original online preview in Test conversion.
     * Re-resolves fresh when possible (fallback stored remote_rv), registers
     * upstream target with per-site proxy/headers; caller must release keys.
     */
    suspend fun prepareRemotePreview(jobId: Long): RemotePreviewSource? {
        val job = jobStore.get(jobId) ?: return null
        if (job.kind != JobKind.REMOTE) return null
        val pageUrl = job.remotePageUrl ?: return null
        val fresh =
            try {
                withContext(Dispatchers.IO) { resolver.resolve(pageUrl) }
            } catch (e: Exception) {
                appLog.warn("preview", "resolve job=$jobId failed: ${e.message}")
                null
            }
        val stored = RemoteJson.decode(job.remoteRvJson)
        val rv = fresh ?: stored ?: return null
        if (fresh != null && fresh != stored) {
            try {
                val latest = jobStore.get(jobId)
                if (latest != null) {
                    jobStore.update(
                        latest.copy(
                            remoteRvJson = RemoteJson.encode(fresh),
                            remoteDurationSecs =
                                latest.remoteDurationSecs?.takeIf { it > 0 }
                                    ?: fresh.entry.durationSecs.takeIf { it > 0 },
                        ),
                    )
                    queueController.reload()
                }
            } catch (_: Exception) {
            }
        }
        val settings = settingsRepo.state.value
        val proxy = ProxyPolicy.forSite(settings, rv.entry.site)
        val headers = rv.headerPairs()
        val keys = ArrayList<String>()
        return try {
            val vKey = bridge.register(UpstreamTarget(rv.videoUrl, headers, proxy))
            keys.add(vKey)
            val aKey =
                rv.audioUrl?.takeIf { it.isNotBlank() }?.let { a ->
                    bridge.register(UpstreamTarget(a, headers, proxy)).also { keys.add(it) }
                }
            val port = loopbackBridge.start()
            RemotePreviewSource(
                videoUrl = "http://127.0.0.1:$port/relay/up/$vKey",
                audioUrl = aKey?.let { "http://127.0.0.1:$port/relay/up/$it" },
                keys = keys.toList(),
            )
        } catch (e: Exception) {
            keys.forEach {
                try {
                    bridge.unregister(it)
                } catch (_: Exception) {
                }
            }
            appLog.warn("preview", "prepare job=$jobId failed: ${e.message}")
            null
        }
    }

    fun releaseRemotePreview(source: RemotePreviewSource?) {
        source?.keys?.forEach {
            try {
                bridge.unregister(it)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun enqueueRemoteAndDetect(entry: RemoteEntry): Long {
        val id = queueController.enqueueRemote(entry)
        remoteDetect.requestDetect(id)
        return id
    }

    suspend fun fetchPlatformSubtitles(jobId: Long): Boolean =
        withContext(Dispatchers.IO) {
            val job = jobStore.get(jobId) ?: return@withContext false
            val url = job.remotePageUrl ?: return@withContext false
            val langs = listOf("zh-Hans", "zh-Hant", "zh", "en", "ja")
            val files =
                try {
                    resolver.fetchSubtitles(url, langs, websubsDir, "job_${jobId}_${System.currentTimeMillis()}")
                } catch (e: Exception) {
                    emptyList()
                }
            val file = files.firstOrNull() ?: return@withContext false
            val latest = jobStore.get(jobId) ?: return@withContext false
            jobStore.update(latest.copy(subtitleSource = SubtitleSource.External(file.absolutePath).encode()))
            true
        }

    // ---- proxy / settings ----
    suspend fun updateProxy(
        site: Site,
        value: String,
    ): Boolean {
        if (!com.terry2010.retrovid.model.ProxySettings
                .isValid(value)
        ) {
            return false
        }
        settingsRepo.update { s ->
            when (site) {
                Site.YOUTUBE -> s.copy(proxyYoutube = value)
                Site.BILIBILI -> s.copy(proxyBilibili = value)
            }
        }
        // Invalidate only this site's resolve caches and online result graph.
        resolveCache.clearSite(site)
        onlineStore.clear()
        val remoteJobs = jobStore.list().filter { it.kind == JobKind.REMOTE && it.remoteSite == site.key }
        for (j in remoteJobs) {
            if (j.remoteRvJson != null) jobStore.update(j.copy(remoteRvJson = null))
        }
        return true
    }

    suspend fun clearStreamCache(): Long {
        val removed = streamCacheSize()
        serverEngine.stop()
        updateServerStatus(running = false, port = 0, error = null)
        withContext(Dispatchers.IO) {
            File(context.cacheDir, "stream-cache").listFiles()?.forEach { it.deleteRecursively() }
            File(context.cacheDir, "library").listFiles()?.forEach { it.deleteRecursively() }
            File(context.cacheDir, "relay-sessions").listFiles()?.forEach { it.deleteRecursively() }
            File(context.cacheDir, "relay-dl").listFiles()?.forEach { it.deleteRecursively() }
        }
        return removed
    }

    suspend fun streamCacheSize(): Long =
        withContext(Dispatchers.IO) {
            fun dirSize(f: File): Long = if (!f.exists()) 0L else f.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
            dirSize(File(context.cacheDir, "stream-cache")) + dirSize(File(context.cacheDir, "library")) +
                dirSize(File(context.cacheDir, "relay-sessions"))
        }

    suspend fun setDiagnosticsEnabled(enabled: Boolean) {
        settingsRepo.update { it.copy(diagnosticsEnabled = enabled) }
    }

    // ---- server lifecycle ----
    fun refreshAddresses() {
        val report: AddressReport = NetworkAddresses.enumerate()
        val old = _serverStatus.value
        val selected = old.selectedIp?.takeIf { ip -> report.addresses.any { it.ip == ip } }
        _serverStatus.value =
            old.copy(
                addresses = report.addresses,
                hasVpn = report.hasVpnInterface,
                hotspotCandidates = report.hotspotCandidates,
                selectedIp = selected,
            )
    }

    fun selectAddress(ip: String) {
        _serverStatus.value = _serverStatus.value.copy(selectedIp = ip)
    }

    private fun updateServerStatus(
        running: Boolean,
        port: Int,
        error: String?,
    ) {
        val report = NetworkAddresses.enumerate()
        val old = _serverStatus.value
        _serverStatus.value =
            old.copy(
                running = running,
                port = port,
                error = error,
                addresses = report.addresses,
                hasVpn = report.hasVpnInterface,
                hotspotCandidates = report.hotspotCandidates,
                selectedIp = old.selectedIp?.takeIf { ip -> report.addresses.any { it.ip == ip } },
            )
    }

    suspend fun startServerInternal(): Boolean {
        if (serverEngine.status.running) {
            updateServerStatus(true, serverEngine.status.port, null)
            return true
        }
        val s = settingsRepo.state.value
        if (!s.lanServer) settingsRepo.update { it.copy(lanServer = true) }
        portHolder.value = s.lanPort
        refreshAddresses()
        val res = withContext(Dispatchers.IO) { serverEngine.start(s.lanPort, "0.0.0.0") }
        return when (res) {
            is com.terry2010.retrovid.server.StartServerResult.Ok -> {
                powerLocks.acquireStreamLocks()
                updateServerStatus(true, res.port, null)
                appLog.info("server", "started on port ${res.port}")
                true
            }
            is com.terry2010.retrovid.server.StartServerResult.Err -> {
                settingsRepo.update { it.copy(lanServer = false) }
                updateServerStatus(false, 0, res.message)
                appLog.error("server", "start failed: ${res.message}")
                false
            }
        }
    }

    fun stopServerInternal() {
        try {
            serverEngine.stop()
        } catch (_: Exception) {
        }
        try {
            powerLocks.releaseAll()
        } catch (_: Exception) {
        }
        updateServerStatus(false, 0, null)
        scope.launch { settingsRepo.update { it.copy(lanServer = false) } }
    }

    // ---- crash logs ----
    fun logsDir(): File = File(context.filesDir, "logs").apply { mkdirs() }

    fun listCrashFiles(): List<File> =
        logsDir()
            .listFiles { f -> f.isFile && f.name.startsWith("crash-") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun readLatestCrash(): String? = listCrashFiles().firstOrNull()?.let { runCatching { it.readText() }.getOrNull() }

    fun dismissCrashBanner() {
        _latestCrash.value = null
    }

    suspend fun runDemo(jobId: Long): Long? = queueController.enqueueDemo(jobId, 10.0)

    suspend fun startJobs(ids: List<Long>) {
        if (ids.isEmpty()) return
        for (id in ids) queueController.startJob(id)
    }

    suspend fun startAllQueued() {
        queueController.startAll()
    }

    suspend fun openFileSchemeUri(uriString: String): Uri? {
        return if (uriString.startsWith("file://")) {
            try {
                val path = Uri.parse(uriString).path ?: return null
                val f = File(path)
                if (!f.exists()) return null
                androidx.core.content.FileProvider
                    .getUriForFile(context, "${context.packageName}.fileprovider", f)
            } catch (e: Exception) {
                null
            }
        } else {
            Uri.parse(uriString)
        }
    }

    fun deleteDemoFile(job: Job) {
        if (!job.demo) return
        val raw = job.outputUri?.removePrefix("file://") ?: return
        try {
            val demoRoot = File(context.cacheDir, "demo").canonicalFile
            val f = File(raw).canonicalFile
            if (f.path.startsWith(demoRoot.path + File.separator) && f.isFile) f.delete()
        } catch (_: Exception) {
        }
    }

    /** User-initiated exit: stop server/tasks, release locks, delete ephemeral temp, keep queue/settings. */
    fun shutdownAll(userExit: Boolean) {
        scope.launch {
            try {
                queueController.cancelRunning()
            } catch (_: Exception) {
            }
            try {
                serverEngine.stop()
            } catch (_: Exception) {
            }
            try {
                powerLocks.releaseAll()
            } catch (_: Exception) {
            }
            try {
                loopbackBridge.stop()
            } catch (_: Exception) {
            }
            updateServerStatus(false, 0, null)
            withContext(Dispatchers.IO) {
                for (name in listOf("staging", "test", "ass", "relay-sessions", "relay-dl", "update", "demo")) {
                    File(context.cacheDir, name).listFiles()?.forEach { it.deleteRecursively() }
                }
            }
            if (userExit) {
                try {
                    settingsRepo.update { it.copy(lanServer = false) }
                } catch (_: Exception) {
                }
            }
        }
    }
}
