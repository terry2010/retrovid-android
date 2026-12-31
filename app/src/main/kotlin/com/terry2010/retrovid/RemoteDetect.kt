package com.terry2010.retrovid

import com.terry2010.retrovid.data.db.RoomJobStore
import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.engine.detect.DetectPolicy
import com.terry2010.retrovid.engine.detect.StereoDetect
import com.terry2010.retrovid.engine.detect.StereoVote
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RemoteException
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Settings
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.relay.BridgeOpenResult
import com.terry2010.retrovid.relay.ProxyMode
import com.terry2010.retrovid.relay.RangeHeader
import com.terry2010.retrovid.relay.RemoteResolver
import com.terry2010.retrovid.relay.UpstreamBridge
import com.terry2010.retrovid.relay.UpstreamTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore

object RemoteJson {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun encode(rv: RemoteVideo): String = json.encodeToString(RemoteVideo.serializer(), rv)

    fun decode(raw: String?): RemoteVideo? {
        if (raw.isNullOrBlank()) return null
        return try {
            json.decodeFromString(RemoteVideo.serializer(), raw)
        } catch (e: Exception) {
            null
        }
    }
}

/** Minimal loopback-only HTTP endpoint forwarding to UpstreamBridge for ffmpeg detection frames. */
class LoopbackBridgeServer(
    private val bridge: UpstreamBridge,
) {
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val connectionPermits = Semaphore(16)

    @Volatile
    var port: Int = 0
        private set

    @Synchronized
    fun start(): Int {
        if (serverSocket != null) return port
        val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        port = ss.localPort
        serverSocket = ss
        acceptThread =
            Thread {
                try {
                    while (!ss.isClosed) {
                        val sock =
                            try {
                                ss.accept()
                            } catch (e: Exception) {
                                break
                            }
                        if (!connectionPermits.tryAcquire()) {
                            try {
                                sock.close()
                            } catch (_: Exception) {
                            }
                            continue
                        }
                        Thread {
                            try {
                                handle(sock)
                            } finally {
                                connectionPermits.release()
                            }
                        }.apply {
                            isDaemon = true
                            start()
                        }
                    }
                } catch (_: Exception) {
                }
            }.apply {
                isDaemon = true
                name = "retrovid-loopback-bridge"
                start()
            }
        return port
    }

    @Synchronized
    fun stop() {
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        acceptThread = null
        port = 0
    }

    fun url(key: String): String = "http://127.0.0.1:$port/relay/up/$key"

    private fun readHttpLine(
        input: InputStream,
        maxBytes: Int,
    ): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) {
                return if (out.size() == 0) null else out.toString("ISO-8859-1")
            }
            if (b == '\n'.code) {
                val arr = out.toByteArray()
                val len = if (arr.isNotEmpty() && arr[arr.size - 1] == '\r'.code.toByte()) arr.size - 1 else arr.size
                return String(arr, 0, len, Charsets.ISO_8859_1)
            }
            if (out.size() >= maxBytes) return null
            out.write(b)
        }
    }

    private fun handle(sock: Socket) {
        try {
            sock.use { s ->
                s.soTimeout = 15_000
                val input = s.getInputStream()
                val requestLine = readHttpLine(input, 8192) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2 || parts[0] != "GET") {
                    s.getOutputStream().write(
                        "HTTP/1.1 405 Method Not Allowed\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                    )
                    return
                }
                var rangeHeader: String? = null
                var headerCount = 0
                while (true) {
                    val line = readHttpLine(input, 8192) ?: return
                    if (line.isEmpty()) break
                    if (++headerCount > 64) return
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val k = line.substring(0, idx).trim()
                        val v = line.substring(idx + 1).trim()
                        if (k.equals("Range", ignoreCase = true)) rangeHeader = v
                    }
                }
                val path = parts[1].substringBefore('?')
                val prefix = "/relay/up/"
                if (!path.startsWith(prefix) || path.length > prefix.length + 128) {
                    s.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    return
                }
                val key = path.removePrefix(prefix)
                val target = bridge.get(key)
                if (target == null) {
                    s.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    return
                }
                val range = RangeHeader.parse(rangeHeader)
                val out = s.getOutputStream()
                when (val open = bridge.open(target, range)) {
                    BridgeOpenResult.RangeNotSatisfiable -> {
                        out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    }
                    is BridgeOpenResult.Failed -> {
                        val body = open.message.toByteArray()
                        out.write(
                            "HTTP/1.1 502 Bad Gateway\r\nContent-Type: text/plain\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                                .toByteArray(),
                        )
                        out.write(body)
                    }
                    is BridgeOpenResult.Ok -> {
                        val status = if (rangeHeader != null) "206 Partial Content" else "200 OK"
                        val sb = StringBuilder()
                        sb.append("HTTP/1.1 $status\r\n")
                        sb.append("Content-Type: video/mp4\r\n")
                        sb.append("Accept-Ranges: bytes\r\n")
                        sb.append("Connection: close\r\n")
                        val total = open.total
                        val end = open.endInclusive
                        if (rangeHeader != null && total != null && end != null) {
                            sb.append("Content-Range: bytes ${open.start}-$end/$total\r\n")
                        }
                        if (end != null) sb.append("Content-Length: ${end - open.start + 1}\r\n")
                        sb.append("\r\n")
                        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                        try {
                            out.write(open.firstChunk)
                            bridge.streamRemaining(target, open.start + open.firstChunk.size, end, total) { chunk ->
                                out.write(chunk)
                            }
                            out.flush()
                        } catch (_: Exception) {
                            // client closed connection (ffmpeg got its frame)
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
    }
}

class RemoteDetectCoordinator(
    private val jobStore: RoomJobStore,
    private val resolverProvider: () -> RemoteResolver?,
    private val settingsProvider: () -> Settings,
    private val proxyModeProvider: (Settings, Site) -> ProxyMode,
    private val bridge: UpstreamBridge,
    private val loopback: LoopbackBridgeServer,
    private val supervisor: ProcessSupervisor,
    private val ffmpegPath: String,
    private val env: Map<String, String>,
    private val scope: CoroutineScope,
    private val log: AppLog = AppLog(),
    private val frameExtractor: (suspend (String, Double, Map<String, String>) -> ByteArray?)? = null,
    private val probeUrl: (suspend (String) -> ProbeSummary?)? = null,
    private val onJobUpdated: suspend () -> Unit = {},
) {
    private val mutex = Mutex()
    private val attempted: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    fun attemptedIds(): Set<Long> = attempted.toSet()

    fun requestDetect(
        jobId: Long,
        preResolved: RemoteVideo? = null,
    ) {
        if (attempted.contains(jobId)) return
        attempted.add(jobId)
        scope.launch(Dispatchers.IO) {
            mutex.withLock {
                try {
                    detectJobInternal(jobId, force = false, preResolved = preResolved)
                } catch (e: Exception) {
                    log.warn("remote-detect", "job=$jobId failed: ${e.message}")
                }
            }
        }
    }

    /** Deterministic entry for tests (does not consult/update attempted set). */
    suspend fun detectJob(jobId: Long): Boolean = mutex.withLock { detectJobInternal(jobId, force = false) }

    /** Manual refresh (Re-probe): resolve fresh, re-probe, and detect if still Auto. */
    suspend fun forceRefresh(jobId: Long): Boolean = mutex.withLock { detectJobInternal(jobId, force = true) }

    private suspend fun notifyUpdated() {
        try {
            onJobUpdated()
        } catch (_: Exception) {
        }
    }

    /** Persist a terminal Auto-detection result; never overwrite manual input. */
    private suspend fun finalizeDetection(
        jobId: Long,
        format: Input3DFormat,
        source: String,
    ): Boolean {
        val fresh = jobStore.get(jobId) ?: return false
        if (fresh.input3dEnum != Input3DFormat.AUTO || fresh.detected3d != null) return false
        jobStore.update(fresh.copy(detected3d = format.key, detectSource = source))
        notifyUpdated()
        return true
    }

    private suspend fun detectJobInternal(
        jobId: Long,
        force: Boolean = false,
        preResolved: RemoteVideo? = null,
    ): Boolean {
        val job = jobStore.get(jobId) ?: return false
        if (job.kind != JobKind.REMOTE) return false
        val remoteUrl = job.remotePageUrl ?: return false
        val needDetect = job.input3dEnum == Input3DFormat.AUTO && job.detected3d == null
        val needProbe = probeUrl != null && (force || job.probeJson == null)
        val needResolve = force || job.remoteRvJson == null || needDetect || needProbe
        if (!force && !needDetect && !needResolve) return false
        val rv: RemoteVideo =
            if (!force && preResolved != null) {
                preResolved
            } else {
                val resolver = resolverProvider()
                if (resolver == null) {
                    if (needDetect) finalizeDetection(jobId, Input3DFormat.FLAT_2D, "auto")
                    return false
                }
                try {
                    resolver.resolve(remoteUrl)
                } catch (e: RemoteException) {
                    log.warn("remote-detect", "resolve job=$jobId failed: ${e.kind.code}")
                    if (needDetect) finalizeDetection(jobId, Input3DFormat.FLAT_2D, "auto")
                    return false
                } catch (e: Exception) {
                    log.warn("remote-detect", "resolve job=$jobId failed: ${e.message}")
                    if (needDetect) finalizeDetection(jobId, Input3DFormat.FLAT_2D, "auto")
                    return false
                }
            }
        // Write shared remote_rv (also benefits manual-format entries).
        var latest = jobStore.get(jobId) ?: return false
        latest =
            latest.copy(
                remoteRvJson = RemoteJson.encode(rv),
                remoteDurationSecs =
                    latest.remoteDurationSecs?.takeIf { it > 0 }
                        ?: rv.entry.durationSecs.takeIf { it > 0 },
            )
        jobStore.update(latest)
        notifyUpdated()
        if (needProbe) {
            probeRemoteVideo(jobId, rv)
        }

        if (!needDetect) return true
        val duration =
            rv.entry.durationSecs
                .toDouble()
                .takeIf { it > 0 }
                ?: job.remoteDurationSecs?.toDouble() ?: 0.0
        if (!DetectPolicy.remoteEligible(duration)) {
            finalizeDetection(jobId, Input3DFormat.FLAT_2D, "auto")
            return true
        }

        val settings = settingsProvider()
        val site = rv.entry.site
        val proxy = proxyModeProvider(settings, site)
        val target = UpstreamTarget(rv.videoUrl, rv.headerPairs(), proxy)
        val key = bridge.register(target)
        try {
            val port = loopback.start()
            val localUrl = loopback.url(key)
            val vote = StereoVote()
            try {
                for (t in DetectPolicy.sampleTimes(duration)) {
                    val gray =
                        if (frameExtractor != null) {
                            frameExtractor(localUrl, t, env)
                        } else {
                            extractFrame(localUrl, t)
                        } ?: continue
                    val w = 320
                    val h = gray.size / w
                    if (h < 4 || h * w != gray.size) continue
                    val analysis = StereoDetect.analyzeFrame(gray, w, h)
                    vote.add(analysis)
                    if (vote.sufficient() && vote.unanimous()) break
                }
            } catch (e: Exception) {
                log.warn("remote-detect", "frame sampling job=$jobId failed: ${e.message}")
            }
            val detected = vote.detectedFormat()
            if (detected != null) {
                // Stereo formats or pixel-confirmed mono (FLAT_2D) both carry pixel evidence.
                finalizeDetection(jobId, detected, "pixel")
            } else {
                // Inconclusive / no usable frames: conservative 2D fallback so the
                // card never stays on "detecting…" and 3DS SBS degrades to 3DS 2D.
                finalizeDetection(jobId, Input3DFormat.FLAT_2D, "auto")
            }
            return true
        } finally {
            bridge.unregister(key)
        }
    }

    private suspend fun probeRemoteVideo(
        jobId: Long,
        rv: RemoteVideo,
    ) {
        val probe = probeUrl ?: return
        val settings = settingsProvider()
        val proxy = proxyModeProvider(settings, rv.entry.site)
        val target = UpstreamTarget(rv.videoUrl, rv.headerPairs(), proxy)
        val key = bridge.register(target)
        var summary: ProbeSummary? = null
        try {
            val port = loopback.start()
            summary = probe(loopback.url(key))
        } catch (e: Exception) {
            log.warn("remote-detect", "probe job=$jobId failed: ${e.message}")
        } finally {
            bridge.unregister(key)
        }
        val fresh = jobStore.get(jobId) ?: return
        if (summary != null && summary.hasVideo) {
            jobStore.update(
                fresh.copy(
                    probeJson = summary.rawJson,
                    remoteDurationSecs =
                        fresh.remoteDurationSecs?.takeIf { it > 0 }
                            ?: summary.durationSecs.toLong().takeIf { it > 0 },
                    errorCode = if (fresh.errorCode == "probe_failed") null else fresh.errorCode,
                    errorMessage = if (fresh.errorCode == "probe_failed") null else fresh.errorMessage,
                ),
            )
        } else if (fresh.probeJson == null) {
            jobStore.update(
                fresh.copy(errorCode = "probe_failed", errorMessage = "Cannot probe online source"),
            )
        }
        notifyUpdated()
    }

    private suspend fun extractFrame(
        localUrl: String,
        timeSecs: Double,
    ): ByteArray? {
        val res =
            supervisor.captureBytes(
                SpawnSpec(
                    ffmpegPath,
                    listOf(
                        "-v",
                        "error",
                        "-ss",
                        String.format(java.util.Locale.US, "%.3f", timeSecs),
                        "-i",
                        localUrl,
                        "-frames:v",
                        "1",
                        "-vf",
                        "scale=320:-2,format=gray",
                        "-f",
                        "rawvideo",
                        "pipe:1",
                    ),
                    null,
                    env,
                ),
                Constants.REMOTE_FRAME_TIMEOUT_MS,
            )
        if (res.exitCode != 0 || res.bytes.isEmpty()) return null
        return res.bytes
    }
}
