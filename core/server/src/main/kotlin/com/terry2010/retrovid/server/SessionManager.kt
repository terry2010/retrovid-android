package com.terry2010.retrovid.server

import com.terry2010.retrovid.engine.detect.LetterboxBars
import com.terry2010.retrovid.engine.detect.LetterboxDetect
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.engine.stream.ActiveArea
import com.terry2010.retrovid.engine.stream.DeviceCatalog
import com.terry2010.retrovid.engine.stream.DeviceKind
import com.terry2010.retrovid.engine.stream.DeviceProfile
import com.terry2010.retrovid.engine.stream.HlsPlaylist
import com.terry2010.retrovid.engine.stream.SessionInput
import com.terry2010.retrovid.engine.stream.SessionInputKind
import com.terry2010.retrovid.engine.stream.StreamCommandBuilder
import com.terry2010.retrovid.engine.stream.XcodeParams
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.ManagedProcess
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.ProcessSignal
import com.terry2010.retrovid.model.RemoteException
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.relay.UpstreamTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import kotlin.math.max

enum class SessionMode { ENCODE, REMUX }

internal data class SessionKey(
    val itemId: Long,
    val dev: DeviceKind,
)

internal class StreamSession(
    val key: SessionKey,
    val dir: File,
    val cacheKey: String,
    val layout: Input3DFormat,
    val outMono: Boolean,
    val tcInput: String,
    val tcInputIdentity: String,
    val sourceIdentity: String,
    val mode: SessionMode,
    val ephemeral: Boolean,
    val profile: DeviceProfile,
    val totalSecs: Double,
    val srcFps: Double,
    val interlaced: Boolean,
    val letterboxCrop: ActiveArea? = null,
    val remoteVideoUrl: String? = null,
    val remoteAudioUrl: String? = null,
    val remoteKeys: List<String> = emptyList(),
) {
    var child: ManagedProcess? = null
    var suspended: Boolean = false
    var done: Boolean = false
    var failed: Boolean = false
    var consumer: Boolean = false
    var removed: Boolean = false
    var killSuspended: Boolean = false
    var lastReqSeq: Int = 0
    var origReqSeq: Int? = null
    var lastTouchAt: Long = 0
    var suspendedAt: Long = 0
    var failedAt: Long = 0
    var lastSeekRestartAt: Long = 0
    var lastHeartbeatAt: Long = 0
    var startedAt: Long = 0
    var stderrTail: String = ""
    var errorText: String = ""
    var holes: MutableList<IntRange> = ArrayList()
    val remux: Boolean get() = mode == SessionMode.REMUX
    var monitorJob: Job? = null
    var lastBackfillSpawnAt: Long = 0
    var backfillSpawned: Boolean = false

    fun matches(
        layout: Input3DFormat,
        outMono: Boolean,
        tcInputIdentity: String,
        mode: SessionMode,
    ): Boolean =
        this.layout == layout &&
            this.outMono == outMono &&
            this.tcInputIdentity == tcInputIdentity &&
            this.mode == mode
}

internal sealed interface EnsureOutcome {
    data class Ready(
        val session: StreamSession,
        val forcedStartSeq: Int?,
        val wakeDenied: Boolean = false,
    ) : EnsureOutcome

    data class Error(
        val status: Int,
        val message: String,
    ) : EnsureOutcome
}

sealed interface PlaylistResponse {
    data class Ok(
        val body: String,
    ) : PlaylistResponse

    data class Error(
        val status: Int,
        val message: String,
    ) : PlaylistResponse
}

sealed interface SegmentResponse {
    data class Ok(
        val file: File,
    ) : SegmentResponse

    data object NotFound : SegmentResponse

    data object Busy : SegmentResponse

    data object Timeout : SegmentResponse

    data class Error(
        val status: Int,
        val message: String,
    ) : SegmentResponse
}

data class SessionSnapshot(
    val itemId: Long,
    val device: DeviceKind,
    val done: Boolean,
    val failed: Boolean,
    val suspended: Boolean,
    val remux: Boolean,
    val lastRequestSeq: Int,
    val lastTouchAt: Long,
)

/**
 * Streaming session manager: watch-gated HLS transcoding, admission cap 4,
 * frozen cap 8 with kill-suspend, seek-restart/backfill, position-preserving
 * rebuild, cache keys and LRU cap, ephemeral relay sessions with 15 min TTL.
 */
class SessionManager(
    private val deps: ServerDeps,
    private val scope: CoroutineScope,
) {
    private val lock = Any()
    private val sessions = LinkedHashMap<SessionKey, StreamSession>()
    private var pendingProducers = 0
    private var lastCacheSweepAt = 0L
    private var gateJob: Job? = null

    @Volatile
    private var gateStarted = false

    private data class CachedLetterbox(
        val bars: LetterboxBars?,
    )

    private val letterboxCache = java.util.concurrent.ConcurrentHashMap<String, CachedLetterbox>()

    // ---- startup cleanup ----
    fun cleanupStartup() {
        synchronized(lock) {
            sessions.values.forEach { detachChildLocked(it, ProcessSignal.KILL) }
            sessions.clear()
            pendingProducers = 0
            cleanDir(deps.relaySessionsRoot)
            cleanDir(File(deps.cacheDir, "relay-dl"))
            val root = deps.streamCacheRoot
            if (root.exists()) {
                root.listFiles()?.forEach { d ->
                    if (d.isDirectory) {
                        val done = File(d, "done.flag").exists() && File(d, "index.m3u8").exists()
                        if (!done) {
                            d.deleteRecursively()
                        } else {
                            File(d, "in-progress.flag").delete()
                        }
                        d.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
                    }
                }
            }
        }
    }

    private fun cleanDir(dir: File) {
        if (dir.exists()) dir.listFiles()?.forEach { it.deleteRecursively() }
    }

    fun startGates() {
        if (gateStarted) return
        gateStarted = true
        gateJob =
            scope.launch(Dispatchers.IO) {
                while (isActive) {
                    try {
                        sweepOnce()
                    } catch (_: Exception) {
                    }
                    delay(deps.gateIntervalMs)
                }
            }
    }

    fun stopGates() {
        gateJob?.cancel()
        gateJob = null
        gateStarted = false
    }

    // ---- public helpers ----
    fun snapshots(): List<SessionSnapshot> =
        synchronized(lock) {
            sessions.values.map {
                SessionSnapshot(it.key.itemId, it.key.dev, it.done, it.failed, it.suspended, it.remux, it.lastReqSeq, it.lastTouchAt)
            }
        }

    internal fun dirOf(
        itemId: Long,
        dev: DeviceKind,
    ): File? =
        synchronized(lock) {
            sessions[SessionKey(itemId, dev)]?.dir
        }

    fun sessionState(
        itemId: Long,
        dev: DeviceKind,
    ): Triple<Boolean, Boolean, Boolean>? =
        synchronized(lock) {
            val s = sessions[SessionKey(itemId, dev)] ?: return null
            Triple(s.done, s.failed, s.suspended)
        }

    fun activeProducerCount(): Int = synchronized(lock) { activeProducerCountLocked() }

    fun pendingCount(): Int = synchronized(lock) { pendingProducers }

    fun frozenCount(): Int =
        synchronized(lock) {
            sessions.values.count { it.suspended && !it.remux && !it.done && !it.failed && it.child != null }
        }

    fun suspendedCount(): Int =
        synchronized(lock) {
            sessions.values.count { it.suspended && !it.remux && !it.done && !it.failed }
        }

    fun totalSessions(): Int = synchronized(lock) { sessions.size }

    fun isVodReady(
        item: LibraryItem?,
        dev: DeviceKind,
    ): Boolean =
        synchronized(lock) {
            val s = item?.let { sessions[SessionKey(it.id, dev)] } ?: return false
            s.done || s.consumer && File(s.dir, "done.flag").exists()
        }

    fun segmentCount(
        itemId: Long,
        dev: DeviceKind,
    ): Int =
        synchronized(lock) {
            val s = sessions[SessionKey(itemId, dev)] ?: return 0
            scanSequences(s.dir).size
        }

    // ---- plan computation ----
    private data class Plan(
        val layout: Input3DFormat,
        val outMono: Boolean,
        val tcInput: String,
        val tcInputIdentity: String,
        val sourceIdentity: String,
        val cacheKey: String,
        val ephemeral: Boolean,
        val mode: SessionMode,
        val profile: DeviceProfile,
        val totalSecs: Double,
        val srcFps: Double,
        val interlaced: Boolean,
        val letterboxCrop: ActiveArea?,
        val remoteVideoUrl: String?,
        val remoteAudioUrl: String?,
        val remoteKeys: List<String>,
    )

    private data class ResolvedRemote(
        val rv: RemoteVideo,
        val keys: List<String>,
        val videoUrl: String,
        val audioUrl: String?,
    )

    private fun sha256Hex(text: String): String =
        MessageDigest
            .getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun fileIdentity(path: String): String {
        val f = File(path)
        return "$path:${f.length()}:${f.lastModified()}"
    }

    private suspend fun resolveRemote(item: LibraryItem): Any {
        val remote = item.remote ?: return EnsureOutcome.Error(404, "not remote")
        val resolver = deps.resolverProvider()
        val stored =
            item.remoteVideo?.takeIf {
                it.entry.site == remote.site && it.entry.vid == remote.vid
            }
        var failure: String? = null
        val rv: RemoteVideo =
            deps.resolveCache.get(remote.url)
                ?: try {
                    val resolved = resolver?.resolve(remote.url)
                    if (resolved != null) deps.resolveCache.put(remote.url, resolved)
                    resolved
                } catch (e: RemoteException) {
                    failure = e.kind.code
                    deps.log("remote-resolve fallback job=${item.id}: ${e.kind.code}")
                    null
                } catch (e: Exception) {
                    failure = e.message ?: "network"
                    deps.log("remote-resolve fallback job=${item.id}: ${e.message ?: "network"}")
                    null
                } ?: stored
                ?: return EnsureOutcome.Error(
                    if (resolver == null) 503 else 502,
                    if (resolver == null) "online resolver unavailable" else "online resolve failed: ${failure ?: "network"}",
                )
        val mode = deps.proxyModeProvider(remote.site)
        val headers = rv.headerPairs()
        val vKey = deps.bridge.register(UpstreamTarget(rv.videoUrl, headers, mode))
        val aKey = rv.audioUrl?.let { deps.bridge.register(UpstreamTarget(it, headers, mode)) }
        val keys = listOfNotNull(vKey, aKey)
        val port = deps.localPortProvider()
        val vUrl = "http://127.0.0.1:$port/relay/up/$vKey"
        val aUrl = aKey?.let { "http://127.0.0.1:$port/relay/up/$it" }
        return ResolvedRemote(rv, keys, vUrl, aUrl)
    }

    private suspend fun letterboxCropFor(
        layout: Input3DFormat,
        width: Int,
        height: Int,
        tcInput: String,
        sourceIdentity: String,
        tcIdentity: String,
        durationSecs: Double,
        remote: Boolean,
    ): ActiveArea? {
        if (layout != Input3DFormat.SBS && layout != Input3DFormat.SBS_REVERSED) return null
        if (width < 16 || height < 16) return null
        // Obvious wide 32:9 frames have no room for meaningful top/bottom bars.
        if (width.toDouble() / height.toDouble() >= 3.2) return null
        val key = "$sourceIdentity|$tcIdentity"
        val bars =
            letterboxCache[key]?.bars
                ?: sampleLetterboxBars(tcInput, durationSecs, remote).also { found ->
                    if (letterboxCache.size > 256) letterboxCache.clear()
                    letterboxCache[key] = CachedLetterbox(found)
                }
        return ActiveArea.fromLetterbox(bars, width, height)
    }

    private suspend fun sampleLetterboxBars(
        input: String,
        durationSecs: Double,
        remote: Boolean,
    ): LetterboxBars? {
        val fracs =
            when {
                durationSecs >= 4.0 -> listOf(0.30, 0.55, 0.80)
                durationSecs > 0.5 -> listOf(0.50)
                else -> listOf(0.0)
            }
        val samples = ArrayList<LetterboxBars?>()
        for (frac in fracs) {
            val t = (durationSecs * frac).coerceAtLeast(0.0)
            val args = ArrayList<String>()
            args += listOf("-v", "error")
            if (t > 0.05) {
                args += "-ss"
                args += String.format(java.util.Locale.US, "%.3f", t)
            }
            args += listOf("-i", input, "-frames:v", "1")
            args += listOf("-vf", "scale=320:-2,format=gray", "-f", "rawvideo", "pipe:1")
            val res =
                try {
                    deps.supervisor.captureBytes(
                        com.terry2010.retrovid.model
                            .SpawnSpec(deps.ffmpegPath, args, null, deps.env),
                        if (remote) 15_000L else Constants.LOCAL_FRAME_TIMEOUT_MS,
                    )
                } catch (_: Exception) {
                    continue
                }
            if (res.exitCode != 0 || res.bytes.isEmpty()) continue
            val w = 320
            val h = res.bytes.size / w
            if (h < 8 || h * w != res.bytes.size) continue
            samples.add(LetterboxDetect.detect(res.bytes, w, h))
        }
        if (samples.isEmpty()) return null
        return LetterboxDetect.combine(samples, minAgree = if (samples.size <= 1) 1 else 2)
    }

    private suspend fun computePlan(
        item: LibraryItem,
        dev: DeviceKind,
    ): Any {
        val prof = DeviceCatalog.profile(dev)
        if (item.isRemote) {
            val rr = resolveRemote(item)
            if (rr is EnsureOutcome.Error) return rr
            rr as ResolvedRemote
            val layout = item.input3d
            val outMono = item.output3d == Output3DFormat.MONO2D && layout.isPackedStereo
            val sourceIdentity = "remote:${item.remote!!.site.key}:${item.remote.vid}:${item.remote.url}"
            val tcIdentity = "remote:${rr.videoUrl.hashCode()}:${rr.audioUrl.hashCode()}"
            val ephKey =
                "relay:${item.remote.site.key}:${item.remote.vid}:${item.id}:${dev.key}:" +
                    "${layout.key}:${if (outMono) "mono" else "stereo"}:${prof.key()}:${Constants.STREAM_CACHE_VERSION}"
            val total =
                if (item.effectiveDuration > 0) {
                    item.effectiveDuration
                } else {
                    rr.rv.entry.durationSecs
                        .toDouble()
                }
            val srcW = item.inputProbe?.width?.takeIf { it > 0 } ?: rr.rv.width.toInt()
            val srcH = item.inputProbe?.height?.takeIf { it > 0 } ?: rr.rv.height.toInt()
            val crop =
                letterboxCropFor(
                    layout = layout,
                    width = srcW,
                    height = srcH,
                    tcInput = rr.videoUrl,
                    sourceIdentity = sourceIdentity,
                    tcIdentity = tcIdentity,
                    durationSecs = total,
                    remote = true,
                )
            val srcFps =
                rr.rv.fps.takeIf { it > 0.0 }
                    ?: item.inputProbe?.fps?.takeIf { it > 0.0 }
                    ?: 0.0
            return Plan(
                layout = layout,
                outMono = outMono,
                tcInput = rr.videoUrl,
                tcInputIdentity = tcIdentity,
                sourceIdentity = sourceIdentity,
                cacheKey = ephKey,
                ephemeral = true,
                mode = SessionMode.ENCODE,
                profile = prof,
                totalSecs = total,
                srcFps = srcFps,
                interlaced = false,
                letterboxCrop = crop,
                remoteVideoUrl = rr.videoUrl,
                remoteAudioUrl = rr.audioUrl,
                remoteKeys = rr.keys,
            )
        }
        val inputPath = item.inputPath?.takeIf { File(it).exists() }
        val outputPath = item.outputPath?.takeIf { File(it).exists() }
        if (inputPath == null && outputPath == null) {
            return EnsureOutcome.Error(404, if (item.inputPath != null) "input file missing" else "no input file")
        }
        // 3DS always streams from the original input when present; if the inbox
        // copy was deleted after a successful conversion, the published output
        // copy is the only complete source and must be used.
        val useOutput = outputPath != null && (dev != DeviceKind.N3DS || inputPath == null)
        val tcInput: String =
            if (useOutput) {
                outputPath
            } else {
                inputPath ?: return EnsureOutcome.Error(404, "input file missing")
            }
        val layout = if (useOutput) item.output3d.asInput3d() else item.input3d
        val outMono = item.output3d == Output3DFormat.MONO2D && layout.isPackedStereo
        val baseProbe = if (useOutput) item.outputProbe else item.inputProbe
        val probe: ProbeSummary? = baseProbe ?: deps.probeProvider(tcInput)
        // Output-only fallback for 3DS re-encodes so frame-packing SEI is
        // injected (MKV stereo_mode metadata is lost in HLS/TS remux).
        val forceEncode = dev == DeviceKind.N3DS && useOutput
        val canRemux =
            !forceEncode &&
                !outMono &&
                probe != null &&
                DeviceCatalog.remuxOk(dev, probe.videoCodec, probe.width, probe.height, probe.videoPixFmt, probe.fps)
        val mode = if (canRemux) SessionMode.REMUX else SessionMode.ENCODE
        val sourceIdentity = "local:${fileIdentity(if (inputPath != null) inputPath else tcInput)}"
        val tcIdentity = fileIdentity(tcInput)
        val cacheKey =
            HlsPlaylist.cacheKey(
                Constants.STREAM_CACHE_VERSION,
                sourceIdentity,
                dev.key,
                tcIdentity,
                layout.key,
                outMono,
                prof.key(),
            )
        val total =
            when {
                probe != null && probe.durationSecs > 0 -> probe.durationSecs
                item.effectiveDuration > 0 -> item.effectiveDuration
                else -> 0.0
            }
        val crop =
            letterboxCropFor(
                layout = layout,
                width = probe?.width ?: 0,
                height = probe?.height ?: 0,
                tcInput = tcInput,
                sourceIdentity = sourceIdentity,
                tcIdentity = tcIdentity,
                durationSecs = total,
                remote = false,
            )
        return Plan(
            layout = layout,
            outMono = outMono,
            tcInput = tcInput,
            tcInputIdentity = tcIdentity,
            sourceIdentity = sourceIdentity,
            cacheKey = cacheKey,
            ephemeral = false,
            mode = mode,
            profile = prof,
            totalSecs = total,
            srcFps = probe?.fps ?: 0.0,
            interlaced = probe?.interlaced ?: false,
            letterboxCrop = crop,
            remoteVideoUrl = null,
            remoteAudioUrl = null,
            remoteKeys = emptyList(),
        )
    }

    // ---- ensure/touch/rebuild ----
    internal suspend fun ensureSession(
        item: LibraryItem,
        dev: DeviceKind,
        requestedStartSeq: Int?,
    ): EnsureOutcome {
        val planRes = computePlan(item, dev)
        if (planRes is EnsureOutcome.Error) return planRes
        val plan = planRes as Plan
        return synchronized(lock) {
            ensureLocked(item.id, dev, plan, requestedStartSeq)
        }
    }

    private fun ensureLocked(
        itemId: Long,
        dev: DeviceKind,
        plan: Plan,
        requestedStartSeq: Int?,
    ): EnsureOutcome {
        val now = deps.clock.nowMs()
        val key = SessionKey(itemId, dev)
        val existing = sessions[key]
        var carriedOrig: Int? = null
        var forcedStartSeq: Int? = null
        var seed: Int? = null
        var isRebuild = false

        if (existing != null && existing.matches(plan.layout, plan.outMono, plan.tcInputIdentity, plan.mode) && !existing.removed) {
            if (existing.failed) {
                // Fast-fail until the failed session is evicted (60s); callers surface 500 + stderr tail.
                return EnsureOutcome.Ready(existing, requestedStartSeq?.takeIf { it > 0 })
            }
            val wakeOk = touchLocked(existing, now)
            val forced = requestedStartSeq?.takeIf { it > 0 }
            return if (existing.suspended && !wakeOk) {
                EnsureOutcome.Ready(existing, forced, wakeDenied = true)
            } else {
                EnsureOutcome.Ready(existing, forced)
            }
        } else if (existing != null) {
            // Layout/input mismatch: position-preserving rebuild.
            isRebuild = true
            val raw =
                requestedStartSeq?.takeIf { it > 0 }
                    ?: existing.origReqSeq?.takeIf { it > 0 }
                    ?: existing.lastReqSeq.takeIf { it > 0 }
            carriedOrig = raw
            if (raw != null && raw > 0) {
                val k = max(0, raw - 2)
                seed = k
                forcedStartSeq = k
            }
            removeSessionLocked(existing, deletePersistentDir = existing.ephemeral)
        } else if (requestedStartSeq != null && requestedStartSeq > 0) {
            seed = requestedStartSeq
            forcedStartSeq = requestedStartSeq
        }

        // Build session directory and seed state.
        val dir: File
        var doneHit = false
        var consumerShare = false
        var startSeqForSpawn = seed ?: 0
        var holes: List<IntRange> = emptyList()

        if (plan.ephemeral) {
            dir = File(deps.relaySessionsRoot, sha256Hex(plan.cacheKey))
            dir.deleteRecursively()
            dir.mkdirs()
            if (seed != null && seed > 0) {
                holes = listOf(0 until seed)
                startSeqForSpawn = seed
            } else {
                startSeqForSpawn = 0
            }
        } else {
            dir = File(deps.streamCacheRoot, plan.cacheKey)
            val doneFlag = File(dir, "done.flag")
            val index = File(dir, "index.m3u8")
            if (dir.exists() && doneFlag.exists() && index.exists()) {
                doneHit = true
            } else if (!isRebuild) {
                // Shared in-progress cache from another live producer (worker pid alive)
                // must be checked BEFORE cleaning stale incomplete dirs.
                val ip = File(dir, "in-progress.flag")
                if (dir.exists() && ip.exists() && now - ip.lastModified() < Constants.PREVIEW_HEARTBEAT_STALE_MS) {
                    val pid = ip.readText().trim().toLongOrNull()
                    if (pid != null && pid != deps.processId() && File("/proc/$pid").exists()) {
                        consumerShare = true
                    }
                }
                if (!consumerShare) {
                    if (dir.exists()) dir.deleteRecursively()
                    dir.mkdirs()
                    if (seed != null && seed > 0) {
                        holes = listOf(0 until seed)
                        startSeqForSpawn = seed
                    } else {
                        startSeqForSpawn = 0
                    }
                }
            } else {
                dir.mkdirs()
                val existingSeqs = scanSequences(dir)
                val f = (existingSeqs.lastOrNull() ?: -1) + 1
                val k = seed ?: 0
                holes = missingRanges(existingSeqs, f)
                if (f < k) {
                    holes = mergeRanges(holes + listOf(f until k))
                    startSeqForSpawn = k
                } else {
                    startSeqForSpawn = f
                }
            }
        }

        val session =
            StreamSession(
                key = key,
                dir = dir,
                cacheKey = plan.cacheKey,
                layout = plan.layout,
                outMono = plan.outMono,
                tcInput = plan.tcInput,
                tcInputIdentity = plan.tcInputIdentity,
                sourceIdentity = plan.sourceIdentity,
                mode = plan.mode,
                ephemeral = plan.ephemeral,
                profile = plan.profile,
                totalSecs = plan.totalSecs,
                srcFps = plan.srcFps,
                interlaced = plan.interlaced,
                letterboxCrop = plan.letterboxCrop,
                remoteVideoUrl = plan.remoteVideoUrl,
                remoteAudioUrl = plan.remoteAudioUrl,
                remoteKeys = plan.remoteKeys,
            )
        session.lastTouchAt = now
        session.startedAt = now
        session.origReqSeq = carriedOrig ?: requestedStartSeq?.takeIf { it > 0 }
        session.holes = mergeRanges(holes).toMutableList()

        if (doneHit) {
            session.done = true
            session.consumer = true
            sessions[key] = session
            return EnsureOutcome.Ready(session, forcedStartSeq)
        }

        if (consumerShare) {
            session.consumer = true
            session.done = false
            sessions[key] = session
            return EnsureOutcome.Ready(session, forcedStartSeq)
        }

        // Admission: active producers + pending must stay below cap.
        if (activeProducerCountLocked() + pendingProducers >= deps.maxActiveProducers) {
            if (plan.ephemeral) {
                dir.deleteRecursively()
                unregisterRemoteKeys(plan.remoteKeys)
            }
            return EnsureOutcome.Error(503, "busy: too many active streams")
        }
        pendingProducers++
        val spawned =
            spawnLocked(
                session,
                if (startSeqForSpawn >
                    0
                ) {
                    Pair(startSeqForSpawn, startSeqForSpawn * Constants.SEG_SECS_D)
                } else {
                    null
                },
                null,
            )
        pendingProducers--
        if (!spawned) {
            if (plan.ephemeral) {
                dir.deleteRecursively()
                unregisterRemoteKeys(plan.remoteKeys)
            }
            return EnsureOutcome.Error(500, "transcode spawn failed")
        }
        sessions[key] = session
        return EnsureOutcome.Ready(session, forcedStartSeq)
    }

    private fun unregisterRemoteKeys(keys: List<String>) {
        for (k in keys) deps.bridge.unregister(k)
    }

    private fun activeProducerCountLocked(): Int =
        sessions.values.count { it.child != null && !it.suspended && !it.done && !it.failed && !it.removed }

    private fun removeSessionLocked(
        session: StreamSession,
        deletePersistentDir: Boolean,
    ) {
        session.removed = true
        detachChildLocked(session, ProcessSignal.KILL)
        session.monitorJob?.cancel()
        unregisterRemoteKeys(session.remoteKeys)
        if (session.ephemeral) {
            session.dir.deleteRecursively()
        } else {
            File(session.dir, "in-progress.flag").delete()
            if (deletePersistentDir) session.dir.deleteRecursively()
        }
        sessions.remove(session.key)
    }

    private fun detachChildLocked(
        session: StreamSession,
        signal: ProcessSignal,
    ) {
        val c = session.child ?: return
        session.child = null
        try {
            deps.supervisor.signal(c.pid, signal)
        } catch (_: Exception) {
        }
        if (signal == ProcessSignal.KILL) {
            try {
                c.destroyForcibly()
            } catch (_: Exception) {
            }
        }
    }

    private fun writeInProgress(
        session: StreamSession,
        now: Long,
    ) {
        if (session.ephemeral) return
        try {
            val f = File(session.dir, "in-progress.flag")
            f.writeText(deps.processId().toString())
            f.setLastModified(now)
        } catch (_: Exception) {
        }
    }

    private fun finishDoneLocked(
        session: StreamSession,
        now: Long,
    ) {
        // Write the durable completion marker before publishing session.done so
        // observers never see done=true with no done.flag on disk.
        if (!session.ephemeral) {
            try {
                File(session.dir, "done.flag").writeText("done")
                File(session.dir, "in-progress.flag").delete()
            } catch (_: Exception) {
            }
        } else {
            session.dir.setLastModified(now)
        }
        session.done = true
        session.failed = false
        session.suspended = false
        session.killSuspended = false
    }

    private fun spawnLocked(
        session: StreamSession,
        resume: Pair<Int, Double>?,
        limitSecs: Double?,
    ): Boolean =
        try {
            session.dir.mkdirs()
            val input =
                if (session.remoteVideoUrl != null) {
                    SessionInput(SessionInputKind.REMOTE, session.remoteVideoUrl, session.remoteAudioUrl, null)
                } else {
                    SessionInput(SessionInputKind.LOCAL, session.tcInput)
                }
            val args =
                if (session.mode == SessionMode.REMUX) {
                    StreamCommandBuilder.remuxArgs(session.profile, input, session.dir.absolutePath, resume, limitSecs)
                } else {
                    StreamCommandBuilder.xcodeArgs(
                        XcodeParams(
                            prof = session.profile,
                            input = input,
                            dir = session.dir.absolutePath,
                            resume = resume,
                            limitSecs = limitSecs,
                            layout = session.layout,
                            interlaced = session.interlaced,
                            srcFps = session.srcFps,
                            outMono = session.outMono,
                            letterboxCrop = session.letterboxCrop,
                        ),
                    )
                }
            deps.onStreamSpawn?.invoke(args)
            deps.log("spawn ${session.key.itemId}/${session.key.dev.key} ${args.joinToString(" ")}")
            val child =
                deps.supervisor.spawn(
                    SpawnSpec(deps.ffmpegPath, args, session.dir.absolutePath, deps.env),
                )
            session.child = child
            session.lastHeartbeatAt = deps.clock.nowMs()
            writeInProgress(session, deps.clock.nowMs())
            launchMonitor(session, child)
            true
        } catch (e: Exception) {
            session.errorText = e.message ?: "spawn failed"
            session.failed = true
            session.failedAt = deps.clock.nowMs()
            deps.log("spawn failed ${session.key}: ${e.message}")
            false
        }

    private fun launchMonitor(
        session: StreamSession,
        child: ManagedProcess,
    ) {
        session.monitorJob =
            scope.launch(Dispatchers.IO) {
                val tail = ArrayDeque<String>()
                val errJob =
                    launch(Dispatchers.IO) {
                        try {
                            child.stderr.bufferedReader().use { r ->
                                while (true) {
                                    val line = r.readLine() ?: break
                                    if (tail.size >= 30) tail.removeFirst()
                                    tail.addLast(line)
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                val outJob =
                    launch(Dispatchers.IO) {
                        try {
                            val buf = ByteArray(8192)
                            child.stdout.use { s ->
                                while (s.read(buf) >= 0) {
                                    // drain
                                }
                            }
                        } catch (_: Exception) {
                        }
                    }
                val code =
                    try {
                        child.waitFor()
                    } catch (e: Exception) {
                        -1
                    }
                try {
                    errJob.join()
                    outJob.join()
                } catch (_: Exception) {
                }
                synchronized(lock) {
                    onProcessExitLocked(session, child, code, tail.toList())
                }
            }
    }

    private fun onProcessExitLocked(
        session: StreamSession,
        child: ManagedProcess,
        code: Int,
        stderrTail: List<String>,
    ) {
        if (session.child !== child || session.removed) return
        session.child = null
        val now = deps.clock.nowMs()
        val tailText = stderrTail.joinToString("\n")
        session.stderrTail = tailText.takeLast(2000)
        if (session.backfillSpawned) {
            // We just finished a backfill generation; continue with remaining holes.
            session.backfillSpawned = false
            if (code == 0) {
                spawnNextHoleOrFinishLocked(session, now)
            } else {
                markFailedLocked(session, tailText, now)
            }
            return
        }
        if (code == 0) {
            spawnNextHoleOrFinishLocked(session, now)
        } else {
            markFailedLocked(session, tailText, now)
        }
    }

    private fun spawnNextHoleOrFinishLocked(
        session: StreamSession,
        now: Long,
    ) {
        if (session.remux) {
            finishDoneLocked(session, now)
            return
        }
        while (session.holes.isNotEmpty()) {
            val hole = session.holes.removeAt(0)
            if (hole.isEmpty()) continue
            val resume = Pair(hole.first, hole.first * Constants.SEG_SECS_D)
            val limit = (hole.last - hole.first + 1) * Constants.SEG_SECS_D + Constants.SEG_SECS_D
            if (spawnLocked(session, resume, limit)) {
                session.backfillSpawned = true
                session.lastBackfillSpawnAt = now
                return
            }
        }
        finishDoneLocked(session, now)
    }

    private fun markFailedLocked(
        session: StreamSession,
        tail: String,
        now: Long,
    ) {
        session.failed = true
        session.failedAt = now
        session.suspended = false
        session.killSuspended = false
        session.errorText = (session.errorText + "\n" + tail).trim().takeLast(300)
        if (!session.ephemeral) {
            File(session.dir, "in-progress.flag").delete()
        }
        deps.log("stream failed ${session.key.itemId}/${session.key.dev.key}: $tail")
    }

    private fun touchLocked(
        session: StreamSession,
        now: Long,
    ): Boolean {
        session.lastTouchAt = now
        if (session.done || session.failed) return true
        if (session.consumer) {
            if (File(session.dir, "done.flag").exists() && File(session.dir, "index.m3u8").exists()) {
                session.done = true
                session.consumer = false
            }
            return true
        }
        if (!session.suspended) {
            if (session.child == null && !session.done && !session.failed) {
                val frontier = recomputeFrontierAndHoles(session)
                val resume = if (frontier > 0) Pair(frontier, frontier * Constants.SEG_SECS_D) else null
                if (!spawnLocked(session, resume, null)) session.failed = true
            }
            return true
        }
        // suspended -> wake requires admission slot
        if (activeProducerCountLocked() + pendingProducers >= deps.maxActiveProducers) {
            return false
        }
        if (session.child != null) {
            try {
                deps.supervisor.signal(session.child!!.pid, ProcessSignal.CONT)
            } catch (_: Exception) {
            }
            session.suspended = false
            session.killSuspended = false
            deps.log("wake ${session.key.itemId}/${session.key.dev.key}")
            return true
        }
        // kill-suspended: respawn from frontier
        val frontier = recomputeFrontierAndHoles(session)
        val resume = if (frontier > 0) Pair(frontier, frontier * Constants.SEG_SECS_D) else null
        val ok = spawnLocked(session, resume, null)
        if (ok) {
            session.suspended = false
            session.killSuspended = false
            deps.log("wake-respawn ${session.key.itemId}/${session.key.dev.key} at $frontier")
        } else {
            session.suspended = true
        }
        return ok
    }

    private fun recomputeFrontierAndHoles(session: StreamSession): Int {
        val seqs = scanSequences(session.dir)
        val f = (seqs.lastOrNull() ?: -1) + 1
        val missing = missingRanges(seqs, f)
        session.holes = mergeRanges(session.holes + missing).toMutableList()
        return f
    }

    private fun seekRestartLocked(
        session: StreamSession,
        seq: Int,
    ): Boolean {
        val now = deps.clock.nowMs()
        if (now - session.lastSeekRestartAt < 1500) return false
        session.lastSeekRestartAt = now
        val existingMax = scanSequences(session.dir).lastOrNull() ?: -1
        if (seq > existingMax + 1) {
            val hole = (existingMax + 1) until seq
            session.holes = mergeRanges(session.holes + listOf(hole)).toMutableList()
        }
        detachChildLocked(session, ProcessSignal.KILL)
        session.suspended = false
        session.killSuspended = false
        session.backfillSpawned = false
        val resume = if (seq > 0) Pair(seq, seq * Constants.SEG_SECS_D) else null
        val ok = spawnLocked(session, resume, null)
        deps.log("seek-restart ${session.key.itemId}/${session.key.dev.key} seq=$seq ok=$ok")
        return ok
    }

    // ---- playlist / segment ----
    suspend fun fetchPlaylist(
        item: LibraryItem,
        dev: DeviceKind,
        startSeq: Int?,
    ): PlaylistResponse {
        val outcome = ensureSession(item, dev, startSeq)
        if (outcome is EnsureOutcome.Error) return PlaylistResponse.Error(outcome.status, outcome.message)
        outcome as EnsureOutcome.Ready
        if (outcome.wakeDenied) {
            // Serve existing playlist from disk if possible; otherwise busy.
            val dir = synchronized(lock) { sessions[SessionKey(item.id, dev)]?.dir }
            val idx = dir?.let { File(it, "index.m3u8") }
            if (idx == null || !idx.exists()) return PlaylistResponse.Error(503, "busy: too many active streams")
        }
        val deadline = System.currentTimeMillis() + if (outcome.session.ephemeral) deps.remotePlaylistWaitMs else deps.localPlaylistWaitMs
        var lastError = ""
        while (true) {
            val snap =
                synchronized(lock) {
                    val s = sessions[SessionKey(item.id, dev)]
                    val now = deps.clock.nowMs()
                    if (s != null && !s.done && !s.failed) {
                        if (s.consumer && File(s.dir, "done.flag").exists() && File(s.dir, "index.m3u8").exists()) s.done = true
                    }
                    Pair(s, now)
                }
            val s = snap.first
            if (s == null) {
                // Transient gap during rebuild: keep waiting until deadline.
            } else {
                if (s.failed) {
                    lastError = s.errorText.ifEmpty { s.stderrTail }
                    return PlaylistResponse.Error(500, asciiErrorTail(lastError))
                }
                val index = File(s.dir, "index.m3u8")
                if (index.exists() && (s.done || s.consumer || index.length() > 0)) {
                    val minSeq = outcome.forcedStartSeq ?: startSeq ?: 0
                    val body = buildPlaylist(s, minSeq)
                    if (body != null) return PlaylistResponse.Ok(body)
                }
            }
            if (System.currentTimeMillis() > deadline) {
                return PlaylistResponse.Error(503, "transcode warmup timeout")
            }
            delay(deps.pollIntervalMs)
        }
    }

    private fun buildPlaylist(
        session: StreamSession,
        minSeq: Int,
    ): String? {
        val raw = HlsPlaylist.mergedPlaylist(session.dir) ?: return null
        return if (session.done) {
            if (minSeq > 0) HlsPlaylist.rewritePlaylistText(raw, minSeq) ?: raw else raw
        } else {
            val full = HlsPlaylist.fullWindow(raw, session.totalSecs, minSeq)
            HlsPlaylist.vodify(full)
        }
    }

    suspend fun fetchSegment(
        item: LibraryItem,
        dev: DeviceKind,
        seq: Int,
    ): SegmentResponse {
        val key = SessionKey(item.id, dev)
        var outcome: EnsureOutcome
        val hasSession = synchronized(lock) { sessions.containsKey(key) }
        if (!hasSession) {
            outcome = ensureSession(item, dev, null)
            if (outcome is EnsureOutcome.Error) {
                return when {
                    outcome.status == 503 -> SegmentResponse.Busy
                    outcome.status == 404 -> SegmentResponse.NotFound
                    else -> SegmentResponse.Error(outcome.status, outcome.message)
                }
            }
        }
        val touched =
            synchronized(lock) {
                val s = sessions[key]
                if (s == null) {
                    Pair(null, true)
                } else {
                    s.lastReqSeq = seq
                    s.origReqSeq = seq
                    val wakeOk = touchLocked(s, deps.clock.nowMs())
                    Pair(s, wakeOk)
                }
            }
        val s0 = touched.first
        if (s0 == null) return SegmentResponse.NotFound
        if (s0.suspended && !touched.second) return SegmentResponse.Busy

        val segName = String.format(java.util.Locale.US, "seg%05d.ts", seq)
        val deadline = System.currentTimeMillis() + deps.segmentWaitMs
        while (true) {
            val action =
                synchronized(lock) {
                    val s = sessions[key]
                    if (s == null) return@synchronized SegAction.Wait
                    val now = deps.clock.nowMs()
                    s.lastTouchAt = now
                    if (s.consumer && !s.done && File(s.dir, "done.flag").exists()) s.done = true
                    val file = File(s.dir, segName)
                    if (file.exists() && file.length() > 0) return@synchronized SegAction.Found(file)
                    if (s.failed) return@synchronized SegAction.NotFound
                    if (s.done) return@synchronized SegAction.NotFound
                    if (s.suspended) {
                        val ok = touchLocked(s, now)
                        if (!ok) return@synchronized SegAction.Busy
                    }
                    if (!s.consumer && s.child != null && !s.suspended) {
                        val existingMax = scanSequences(s.dir).lastOrNull() ?: -1
                        val farFuture =
                            seq - existingMax > Constants.FAR_FUTURE_SEGMENTS ||
                                (seq > existingMax + 1 && seq > Constants.FAR_FUTURE_SEGMENTS + existingMax + 1)
                        val inHole = seq <= existingMax && !file.exists()
                        val holeRange = s.holes.any { seq in it }
                        if ((farFuture || inHole || holeRange) && now - s.lastSeekRestartAt >= 1500) {
                            seekRestartLocked(s, seq)
                        }
                    }
                    SegAction.Wait
                }
            when (action) {
                is SegAction.Found -> return SegmentResponse.Ok(action.file)
                SegAction.Busy -> return SegmentResponse.Busy
                SegAction.NotFound -> return SegmentResponse.NotFound
                SegAction.Wait -> Unit
            }
            if (System.currentTimeMillis() > deadline) return SegmentResponse.Timeout
            delay(deps.pollIntervalMs)
        }
    }

    private sealed interface SegAction {
        data class Found(
            val file: File,
        ) : SegAction

        data object Wait : SegAction

        data object NotFound : SegAction

        data object Busy : SegAction
    }

    private fun asciiErrorTail(text: String): String {
        val clean = text.replace(Regex("[^\\x20-\\x7E\\n\\t]"), "?").trim().takeLast(300)
        return if (clean.isEmpty()) "transcode failed" else "transcode failed: $clean"
    }

    // ---- gate sweep / freeze / caps / cache ----
    fun sweepOnce() {
        synchronized(lock) {
            val now = deps.clock.nowMs()
            // Consumer cache completion + heartbeat refresh
            for (s in sessions.values) {
                if (s.consumer && !s.done && File(s.dir, "done.flag").exists() && File(s.dir, "index.m3u8").exists()) {
                    s.done = true
                }
                if (s.child != null && !s.suspended && !s.ephemeral && now - s.lastHeartbeatAt >= Constants.HEARTBEAT_INTERVAL_MS) {
                    s.lastHeartbeatAt = now
                    writeInProgress(s, now)
                }
            }
            // Watch gate: freeze idle encoders (remux exempt)
            for (s in sessions.values) {
                if (s.done || s.failed || s.removed || s.consumer) continue
                if (s.remux) continue // remux exempt from freezing
                val child = s.child ?: continue
                if (!s.suspended && now - s.lastTouchAt >= deps.activeWindowMs) {
                    try {
                        deps.supervisor.signal(child.pid, ProcessSignal.STOP)
                    } catch (_: Exception) {
                    }
                    s.suspended = true
                    s.suspendedAt = now
                    deps.log("freeze ${s.key.itemId}/${s.key.dev.key} pid=${child.pid}")
                }
            }
            // Frozen cap: excess oldest -> kill-suspend (child=null, keep suspended)
            val frozen =
                sessions.values
                    .filter { it.suspended && !it.remux && !it.done && !it.failed && !it.removed && it.child != null }
                    .sortedBy { it.suspendedAt }
            val excess = frozen.size - deps.maxFrozenProducers
            if (excess > 0) {
                for (i in 0 until excess) {
                    val s = frozen[i]
                    if (s.child != null) {
                        detachChildLocked(s, ProcessSignal.KILL)
                        s.killSuspended = true
                        deps.log("kill-suspend ${s.key.itemId}/${s.key.dev.key}")
                    }
                }
            }
            // Relay ephemeral idle TTL sweep (compliance parameter, never raise)
            val toRemove =
                sessions.values.filter {
                    it.ephemeral && now - it.lastTouchAt >= deps.relayIdleTtlMs
                }
            for (s in toRemove) {
                deps.log("relay-evaporate ${s.key.itemId}/${s.key.dev.key}")
                removeSessionLocked(s, deletePersistentDir = true)
            }
            // Failed session memory evict after 60s
            val failedOld =
                sessions.values.filter {
                    it.failed && now - it.failedAt >= Constants.FAILED_SESSION_EVICT_MS
                }
            for (s in failedOld) removeSessionLocked(s, deletePersistentDir = false)

            // Disk LRU cap (throttled scan 300s)
            if (now - lastCacheSweepAt >= deps.cacheSweepThrottleMs) {
                lastCacheSweepAt = now
                enforceCacheCapLocked()
            }
        }
    }

    private fun enforceCacheCapLocked() {
        val root = deps.streamCacheRoot
        if (!root.exists()) return
        val activeDirs =
            sessions.values
                .filter { !it.done && !it.failed && !it.removed }
                .map { it.dir.absolutePath }
                .toSet()
        val dirs = root.listFiles()?.filter { it.isDirectory && !it.name.endsWith(".tmp") } ?: return
        var total = 0L
        val entries = ArrayList<Pair<File, Long>>()
        for (d in dirs) {
            val size = dirSize(d)
            total += size
            entries.add(d to size)
        }
        if (total <= deps.cacheCapBytes) return
        val sorted = entries.sortedBy { it.first.lastModified() }
        for ((d, size) in sorted) {
            if (total <= deps.cacheCapBytes) break
            if (d.absolutePath in activeDirs) continue
            d.deleteRecursively()
            total -= size
            deps.log("cache-lru evict ${d.name} bytes=$size")
        }
    }

    private fun dirSize(d: File): Long = d.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    fun shutdown() {
        stopGates()
        synchronized(lock) {
            for (s in sessions.values.toList()) {
                s.removed = true
                detachChildLocked(s, ProcessSignal.KILL)
                s.monitorJob?.cancel()
                unregisterRemoteKeys(s.remoteKeys)
                if (s.ephemeral) {
                    s.dir.deleteRecursively()
                } else {
                    File(s.dir, "in-progress.flag").delete()
                    s.dir
                        .listFiles()
                        ?.filter { it.name.endsWith(".tmp") }
                        ?.forEach { it.delete() }
                }
            }
            sessions.clear()
            pendingProducers = 0
        }
    }

    // ---- static helpers ----
    companion object {
        fun scanSequences(dir: File): List<Int> {
            val names = dir.listFiles()?.map { it.name } ?: emptyList()
            val out = ArrayList<Int>()
            val re = Regex("^seg(\\d{5})\\.ts$")
            for (n in names) {
                val m = re.matchEntire(n) ?: continue
                m.groupValues[1].toIntOrNull()?.let { out.add(it) }
            }
            out.sort()
            return out
        }

        fun missingRanges(
            existing: List<Int>,
            upTo: Int,
        ): List<IntRange> {
            if (upTo <= 0) return emptyList()
            val set = existing.toHashSet()
            val out = ArrayList<IntRange>()
            var i = 0
            while (i < upTo) {
                if (set.contains(i)) {
                    i++
                    continue
                }
                var j = i
                while (j < upTo && !set.contains(j)) j++
                out.add(i until j)
                i = j
            }
            return out
        }

        fun mergeRanges(ranges: List<IntRange>): List<IntRange> {
            val filtered = ranges.filter { !it.isEmpty() }.sortedBy { it.first }
            if (filtered.isEmpty()) return emptyList()
            val out = ArrayList<IntRange>()
            var curStart = filtered[0].first
            var curEnd = filtered[0].last
            for (r in filtered.drop(1)) {
                if (r.first <= curEnd + 1) {
                    curEnd = max(curEnd, r.last)
                } else {
                    out.add(curStart..curEnd)
                    curStart = r.first
                    curEnd = r.last
                }
            }
            out.add(curStart..curEnd)
            return out
        }
    }
}
