package com.terry2010.retrovid.server

import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.model.AppClock
import com.terry2010.retrovid.model.CaptureBytesResult
import com.terry2010.retrovid.model.CaptureResult
import com.terry2010.retrovid.model.ManagedProcess
import com.terry2010.retrovid.model.ProcessSignal
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.RunResult
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.relay.OnlineStore
import com.terry2010.retrovid.relay.ProxyClientFactory
import com.terry2010.retrovid.relay.ProxyMode
import com.terry2010.retrovid.relay.RemoteResolver
import com.terry2010.retrovid.relay.ResolveCache
import com.terry2010.retrovid.relay.ResolverVersion
import com.terry2010.retrovid.relay.UpstreamBridge
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class MutableClock(var now: Long = 1_000_000L) : AppClock {
    override fun nowMs(): Long = now
    fun advance(ms: Long) {
        now += ms
    }
}

class FakeProcess(override val pid: Long) : ManagedProcess {
    private val latch = CountDownLatch(1)

    @Volatile
    var code: Int = 0

    @Volatile
    var killed = false
    override val stdout: InputStream = ByteArrayInputStream(ByteArray(0))
    override val stderr: InputStream = ByteArrayInputStream(ByteArray(0))
    override fun waitFor(): Int {
        latch.await()
        return code
    }
    override fun exitValueOrNull(): Int? = if (latch.count == 0L) code else null
    override fun destroy() {
        finish(-1)
    }
    override fun destroyForcibly() {
        killed = true
        finish(-9)
    }
    fun finish(exit: Int) {
        code = exit
        latch.countDown()
    }
}

class FakeSupervisor : ProcessSupervisor {
    val spawned = CopyOnWriteArrayList<Pair<SpawnSpec, FakeProcess>>()
    val signals = CopyOnWriteArrayList<Pair<Long, ProcessSignal>>()
    var onSpawn: ((SpawnSpec, FakeProcess) -> Unit)? = null
    var captureResult: CaptureResult = CaptureResult(0, "", "")
    var captureHandler: ((SpawnSpec) -> CaptureResult)? = null
    var captureBytesHandler: ((SpawnSpec) -> CaptureBytesResult)? = null
    private val nextPid = AtomicLong(2000)

    override fun spawn(spec: SpawnSpec): ManagedProcess {
        val p = FakeProcess(nextPid.getAndIncrement())
        spawned.add(spec to p)
        onSpawn?.invoke(spec, p)
        return p
    }

    override suspend fun capture(spec: SpawnSpec, timeoutMs: Long, maxBytes: Int): CaptureResult =
        captureHandler?.invoke(spec) ?: captureResult

    override suspend fun captureBytes(spec: SpawnSpec, timeoutMs: Long, maxBytes: Int): CaptureBytesResult =
        captureBytesHandler?.invoke(spec) ?: CaptureBytesResult(0, ByteArray(0), "")

    override suspend fun run(
        spec: SpawnSpec,
        timeoutMs: Long,
        cancel: AtomicBoolean?,
        progress: Boolean,
        onLine: (String) -> Unit,
    ): RunResult = RunResult(0)

    override fun signal(pid: Long, signal: ProcessSignal) {
        signals.add(pid to signal)
    }

    fun livePids(): List<Long> = spawned.map { it.second }.filter { it.exitValueOrNull() == null && !it.killed }.map { it.pid }
}

class MockResolver(
    var video: RemoteVideo? = RemoteVideo(
        RemoteEntry(Site.BILIBILI, "BV1test", "https://www.bilibili.com/video/BV1test", "Test Video", 20, "UP"),
        "https://cdn.example/v.mp4",
        null,
        listOf(listOf("User-Agent", "UA"), listOf("Referer", "https://www.bilibili.com")),
        30.0,
        640,
        360,
    ),
    var failWith: Exception? = null,
) : RemoteResolver {
    var resolveCalls = 0
    override suspend fun resolve(pageUrl: String): RemoteVideo {
        resolveCalls++
        failWith?.let { throw it }
        return video!!
    }
    override suspend fun search(site: Site, query: String, limit: Int): List<RemoteEntry> =
        (1..limit).map { RemoteEntry(site, "v$it", "https://x/$it", "Title $it <$query>", 60L + it, "up$it") }
    override suspend fun related(site: Site, vid: String): List<RemoteEntry> =
        (1..20).map { RemoteEntry(Site.BILIBILI, "r$it", "https://b/r$it", "Related $it", 30L, "up") }
    override suspend fun expandMulti(url: String): List<RemoteEntry>? = null
    override suspend fun fetchSubtitles(pageUrl: String, langs: List<String>, destDir: File, stem: String): List<File> = emptyList()
    override fun version(): ResolverVersion = ResolverVersion("mock", "1.0", "mock")
}

fun sampleItem(
    id: Long,
    inputFile: File,
    title: String = "Item $id",
    layout: com.terry2010.retrovid.model.Input3DFormat = com.terry2010.retrovid.model.Input3DFormat.FLAT_2D,
    output3d: com.terry2010.retrovid.model.Output3DFormat = com.terry2010.retrovid.model.Output3DFormat.MONO2D,
    probe: ProbeSummary? = ProbeSummary(
        durationSecs = 60.0, formatName = "matroska,webm", width = 640, height = 360,
        fps = 30.0, videoCodec = "h264", videoPixFmt = "yuv420p",
    ),
): LibraryItem = LibraryItem(
    id = id, title = title, inputPath = inputFile.absolutePath, inputProbe = probe,
    input3d = layout, output3d = output3d, durationSecs = probe?.durationSecs ?: 0.0,
)

class ServerTestEnv(
    val root: File,
    val clock: MutableClock = MutableClock(),
    val supervisor: FakeSupervisor = FakeSupervisor(),
    val resolver: MockResolver = MockResolver(),
    val localPort: Int = 8741,
) {
    val cacheDir = File(root, "cache").apply { mkdirs() }
    val filesDir = File(root, "files").apply { mkdirs() }
    val bridge = UpstreamBridge(ProxyClientFactory())
    val resolveCache = ResolveCache(clock)
    val onlineStore = OnlineStore()
    val logs = CopyOnWriteArrayList<String>()
    var items: List<LibraryItem> = emptyList()
    var diagnostics = true
    var enqueued = CopyOnWriteArrayList<RemoteEntry>()
    var enqueueId = 0L
    var subtitleVtt: String? = "WEBVTT\n\n"
    var quickTerms: List<String> = emptyList()
    var resolverEnabled = true
    var streamCacheCap: Long = 8L * 1024 * 1024 * 1024

    val deps: ServerDeps by lazy {
        ServerDeps(
            cacheDir = cacheDir,
            filesDir = filesDir,
            supervisor = supervisor,
            ffmpegPath = "/fake/ffmpeg",
            env = emptyMap(),
            clock = clock,
            processId = { 4242L },
            bridge = bridge,
            resolverProvider = { if (resolverEnabled) resolver else null },
            resolveCache = resolveCache,
            proxyModeProvider = { ProxyMode.Direct },
            onlineStore = onlineStore,
            libraryProvider = { items },
            itemProvider = { id -> items.firstOrNull { it.id == id } },
            subtitleVttProvider = { id -> if (id == 1L && subtitleVtt != null) subtitleVtt else null },
            subtitleMetaProvider = { id -> if (id == 1L && subtitleVtt != null) ("English" to "en") else null },
            enqueueRemoteProvider = { entry ->
                enqueued.add(entry)
                ++enqueueId
            },
            quickTermsProvider = { quickTerms },
            diagnosticsEnabledProvider = { diagnostics },
            logSink = { logs.add(it) },
            localPortProvider = { localPort },
            pollIntervalMs = 10,
            segmentWaitMs = 800,
            localPlaylistWaitMs = 500,
            remotePlaylistWaitMs = 500,
            cacheCapBytes = streamCacheCap,
        )
    }

    val manager by lazy { SessionManager(deps, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)) }
    val engine by lazy { LanServerEngine(deps, manager, LocalPortHolder(localPort)) }
}

fun waitUntil(timeoutMs: Long = 2000, cond: () -> Boolean): Boolean {
    val end = System.currentTimeMillis() + timeoutMs
    while (System.currentTimeMillis() < end) {
        if (cond()) return true
        Thread.sleep(10)
    }
    return cond()
}

fun parseArgs(args: List<String>, flag: String): String? {
    val i = args.indexOf(flag)
    return if (i >= 0 && i + 1 < args.size) args[i + 1] else null
}
