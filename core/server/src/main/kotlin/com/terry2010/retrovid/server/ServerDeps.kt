package com.terry2010.retrovid.server

import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.model.AppClock
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.relay.OnlineStore
import com.terry2010.retrovid.relay.ProxyMode
import com.terry2010.retrovid.relay.RemoteResolver
import com.terry2010.retrovid.relay.ResolveCache
import com.terry2010.retrovid.relay.UpstreamBridge
import java.io.File

data class LibraryItem(
    val id: Long,
    val title: String,
    val inputPath: String? = null,
    val inputProbe: ProbeSummary? = null,
    val outputPath: String? = null,
    val outputProbe: ProbeSummary? = null,
    val remote: RemoteEntry? = null,
    /** Last successfully resolved online media URL (fallback if fresh resolve is rate-limited). */
    val remoteVideo: RemoteVideo? = null,
    /** Effective input layout for inputPath (manual choice or detected; Flat2D if none). */
    val input3d: Input3DFormat = Input3DFormat.FLAT_2D,
    /** Resolved output format (Auto already resolved by preset requires_sbs). */
    val output3d: Output3DFormat = Output3DFormat.MONO2D,
    val durationSecs: Double = 0.0,
    val subtitleTrackId: Long = id,
) {
    val isRemote: Boolean get() = remote != null
    val effectiveDuration: Double
        get() =
            when {
                inputProbe != null && inputProbe.durationSecs > 0 -> inputProbe.durationSecs
                outputProbe != null && outputProbe.durationSecs > 0 -> outputProbe.durationSecs
                durationSecs > 0 -> durationSecs
                remote != null && remote.durationSecs > 0 -> remote.durationSecs.toDouble()
                else -> 0.0
            }
}

class ServerDeps(
    val cacheDir: File,
    val filesDir: File,
    val supervisor: ProcessSupervisor,
    val ffmpegPath: String,
    val env: Map<String, String>,
    val clock: AppClock,
    val processId: () -> Long,
    val bridge: UpstreamBridge,
    val resolverProvider: () -> RemoteResolver?,
    val resolveCache: ResolveCache,
    val proxyModeProvider: (Site) -> ProxyMode,
    val onlineStore: OnlineStore,
    val libraryProvider: suspend () -> List<LibraryItem>,
    val itemProvider: suspend (Long) -> LibraryItem?,
    val subtitleVttProvider: suspend (Long) -> String?,
    val subtitleMetaProvider: suspend (Long) -> Pair<String, String>? = { null },
    val enqueueRemoteProvider: suspend (RemoteEntry) -> Long,
    val quickTermsProvider: (Site) -> List<String> = { emptyList() },
    val probeProvider: suspend (String) -> ProbeSummary? = { null },
    val diagnosticsEnabledProvider: () -> Boolean = { false },
    val logSink: (String) -> Unit = {},
    val localPortProvider: () -> Int = { 8741 },
    val pollIntervalMs: Long = 100L,
    val segmentWaitMs: Long = 90_000L,
    val localPlaylistWaitMs: Long = 12_000L,
    val remotePlaylistWaitMs: Long = 30_000L,
    val cacheCapBytes: Long = 8L * 1024 * 1024 * 1024,
    val maxActiveProducers: Int = 4,
    val maxFrozenProducers: Int = 8,
    val activeWindowMs: Long = 90_000L,
    val relayIdleTtlMs: Long = 15 * 60_000L,
    val gateIntervalMs: Long = 3_000L,
    val cacheSweepThrottleMs: Long = 300_000L,
) {
    val streamCacheRoot: File get() = File(cacheDir, "stream-cache")
    val relaySessionsRoot: File get() = File(cacheDir, "relay-sessions")
    val diagDir: File get() = File(cacheDir, "diag")

    /** Test hook to capture spawned stream argv for assertions. */
    var onStreamSpawn: ((List<String>) -> Unit)? = null

    fun log(entry: String) {
        try {
            logSink(entry)
        } catch (_: Exception) {
        }
    }
}
