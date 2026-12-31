package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.Constants
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

data class UpstreamTarget(
    val url: String,
    val headers: List<Pair<String, String>>,
    val proxy: ProxyMode,
)

data class ClientRange(
    val start: Long,
    val endInclusive: Long?,
)

object RangeHeader {
    fun parse(header: String?): ClientRange {
        if (header.isNullOrBlank()) return ClientRange(0, null)
        val t = header.trim()
        if (!t.startsWith("bytes=")) return ClientRange(0, null)
        val spec = t.removePrefix("bytes=").trim()
        if (spec.contains(',')) return ClientRange(0, null)
        val dash = spec.indexOf('-')
        if (dash < 0) return ClientRange(0, null)
        val a = spec.substring(0, dash).trim()
        val b = spec.substring(dash + 1).trim()
        if (a.isEmpty()) {
            // suffix range bytes=-N
            val n = b.toLongOrNull() ?: return ClientRange(0, null)
            if (n <= 0) return ClientRange(0, null)
            return ClientRange(-n, null)
        }
        val start = a.toLongOrNull() ?: return ClientRange(0, null)
        if (start < 0) return ClientRange(0, null)
        val end = if (b.isEmpty()) null else b.toLongOrNull() ?: return ClientRange(0, null)
        if (end != null && end < start) return ClientRange(0, null)
        return ClientRange(start, end)
    }

    fun parseContentRangeTotal(value: String?): Long? {
        if (value == null) return null
        val slash = value.lastIndexOf('/')
        if (slash < 0) return null
        val total = value.substring(slash + 1).trim()
        return total.toLongOrNull()
    }

    fun parseContentRangeStart(value: String?): Long? {
        if (value == null) return null
        val m = Regex("^bytes\\s+(\\d+)-(\\d+)/(\\d+|\\*)$").matchEntire(value.trim()) ?: return null
        return m.groupValues[1].toLongOrNull()
    }
}

data class WindowResponse(
    val status: Int,
    val bytes: ByteArray = ByteArray(0),
    val total: Long? = null,
    val error: String? = null,
    val contentRangeStart: Long? = null,
)

interface UpstreamWindowFetcher {
    /** Fetch a single closed window [start, endInclusiveInclusive] from upstream. */
    fun fetch(
        target: UpstreamTarget,
        start: Long,
        endInclusive: Long,
        client: OkHttpClient,
    ): WindowResponse
}

class OkHttpWindowFetcher : UpstreamWindowFetcher {
    override fun fetch(
        target: UpstreamTarget,
        start: Long,
        endInclusive: Long,
        client: OkHttpClient,
    ): WindowResponse {
        val builder = Request.Builder().url(target.url)
        for ((rawName, rawValue) in target.headers) {
            val name = rawName.trim()
            val value = rawValue.replace("\r", "").replace("\n", "")
            if (name.isEmpty() || name.equals("range", ignoreCase = true)) continue
            if (name.equals("accept-encoding", ignoreCase = true)) continue
            try {
                builder.header(name, value)
            } catch (e: Exception) {
                // Ignore invalid header names/values from upstream metadata.
            }
        }
        builder.header("Range", "bytes=$start-$endInclusive")
        builder.header("Accept-Encoding", "identity")
        val req = builder.get().build()
        return try {
            client.newCall(req).execute().use { resp ->
                val cr = resp.header("Content-Range")
                val total = RangeHeader.parseContentRangeTotal(cr)
                val status = resp.code
                if (status == 416) {
                    return WindowResponse(416, total = total)
                }
                if (status !in 200..299) {
                    return WindowResponse(502, error = "upstream: HTTP $status", total = total)
                }
                val want = (endInclusive - start + 1).coerceAtMost(Constants.RELAY_WINDOW_BYTES.toLong()).toInt()
                val body = resp.body ?: return WindowResponse(502, error = "upstream: empty body")
                val stream = body.byteStream()
                val buf = ByteArray(64 * 1024)

                fun readUpTo(max: Int): ByteArray {
                    val out = java.io.ByteArrayOutputStream()
                    var remaining = max
                    while (remaining > 0) {
                        val n = stream.read(buf, 0, minOf(buf.size, remaining))
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        remaining -= n
                    }
                    return out.toByteArray()
                }

                when (status) {
                    206 -> {
                        val crStart = RangeHeader.parseContentRangeStart(cr)
                        if (crStart == null || crStart != start) {
                            return WindowResponse(502, error = "upstream range mismatch", total = total)
                        }
                        val bytes = readUpTo(want)
                        WindowResponse(status, bytes, total, null, start)
                    }
                    200 -> {
                        if (start > 0) {
                            return WindowResponse(502, error = "upstream ignored Range", total = total)
                        }
                        // A 200 response is only usable when the whole entity fits in
                        // one window; otherwise Range is being ignored and streaming
                        // further windows would duplicate bytes.
                        val bytes = readUpTo(want + 1)
                        if (bytes.size > want) {
                            return WindowResponse(502, error = "upstream ignored Range", total = total)
                        }
                        val contentLength = resp.header("Content-Length")?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
                        val effectiveTotal = total ?: contentLength ?: bytes.size.toLong()
                        WindowResponse(status, bytes, effectiveTotal, null, 0)
                    }
                    else -> {
                        // Other 2xx statuses: treat like a complete body only when not
                        // seeking past the start.
                        if (start > 0) return WindowResponse(502, error = "upstream unsupported status $status", total = total)
                        val bytes = readUpTo(want + 1)
                        WindowResponse(status, bytes.take(want).toByteArray(), total, null, 0)
                    }
                }
            }
        } catch (e: Exception) {
            WindowResponse(502, error = "upstream: ${e.message ?: "network error"}")
        }
    }
}

sealed interface BridgeOpenResult {
    data class Ok(
        val start: Long,
        val endInclusive: Long?,
        val total: Long?,
        val firstChunk: ByteArray,
    ) : BridgeOpenResult

    data object RangeNotSatisfiable : BridgeOpenResult

    data class Failed(
        val status: Int,
        val message: String,
    ) : BridgeOpenResult
}

class UpstreamBridge(
    private val clientFactory: ProxyClientFactory = ProxyClientFactory(),
    private val fetcher: UpstreamWindowFetcher = OkHttpWindowFetcher(),
    private val maxRelayBytes: Long = Constants.MAX_RELAY_BYTES,
    private val windowBytes: Int = Constants.RELAY_WINDOW_BYTES,
) {
    private val targets = java.util.concurrent.ConcurrentHashMap<String, UpstreamTarget>()

    /** Idempotent registration: same url+headers+proxy returns the same key. */
    @Synchronized
    fun register(target: UpstreamTarget): String {
        for ((k, v) in targets) {
            if (v == target) return k
        }
        // Unguessable capability token: loopback/LAN relay endpoints are reachable
        // from other apps on this device, so bridge keys must not be predictable.
        var key: String
        do {
            key = java.util.UUID.randomUUID().toString().replace("-", "")
        } while (targets.containsKey(key))
        targets[key] = target
        return key
    }

    fun unregister(key: String) {
        targets.remove(key)
    }

    fun get(key: String): UpstreamTarget? = targets[key]

    fun clear() {
        targets.clear()
    }

    fun size(): Int = targets.size

    private fun clientFor(target: UpstreamTarget): OkHttpClient = clientFactory.client(target.proxy)

    /** Open the first 1 MiB closed window for the effective request range. */
    fun open(
        target: UpstreamTarget,
        range: ClientRange,
    ): BridgeOpenResult {
        val client = clientFor(target)
        var start = if (range.start < 0) 0 else range.start
        var suffix = range.start < 0
        var knownTotal: Long? = null
        if (suffix) {
            // Resolve bytes=-N against the upstream total with a minimal probe.
            val probe = fetcher.fetch(target, 0, 0, client)
            if (probe.status == 416) return BridgeOpenResult.RangeNotSatisfiable
            if (probe.status !in 200..299) {
                return BridgeOpenResult.Failed(502, probe.error ?: "upstream: HTTP ${probe.status}")
            }
            val total = probe.total
            if (total == null || total <= 0) {
                return BridgeOpenResult.Failed(502, "suffix range requires known total")
            }
            knownTotal = total
            start = maxOf(0L, total + range.start)
        }
        val winEnd = maxOf(start, start + windowBytes.toLong() - 1)
        val cappedEnd = range.endInclusive?.let { minOf(winEnd, it) } ?: winEnd
        val resp = fetcher.fetch(target, start, cappedEnd, client)
        if (resp.status == 416) return BridgeOpenResult.RangeNotSatisfiable
        if (resp.status !in 200..299) {
            return BridgeOpenResult.Failed(502, resp.error ?: "upstream: HTTP ${resp.status}")
        }
        val total = resp.total ?: knownTotal
        if (total != null && start >= total) return BridgeOpenResult.RangeNotSatisfiable
        val effEnd =
            if (suffix) {
                total?.minus(1)
            } else {
                range.endInclusive ?: total?.minus(1)
            }
        val clampedEnd = effEnd?.let { minOf(it, total?.minus(1) ?: it) }
        val bytes =
            if (clampedEnd != null) {
                val allowed = (clampedEnd - start + 1).coerceAtLeast(0).coerceAtMost(resp.bytes.size.toLong()).toInt()
                resp.bytes.take(allowed).toByteArray()
            } else {
                resp.bytes
            }
        return BridgeOpenResult.Ok(start, clampedEnd, total, bytes)
    }

    /** Stream remaining 1 MiB windows after the first chunk until hard end or EOF. */
    fun streamRemaining(
        target: UpstreamTarget,
        posAfterFirst: Long,
        reqEndInclusive: Long?,
        total: Long?,
        emit: (ByteArray) -> Unit,
    ): Long {
        var pos = posAfterFirst
        var emitted = 0L
        val hardEnd = minOf(reqEndInclusive ?: Long.MAX_VALUE, total?.minus(1) ?: Long.MAX_VALUE)
        val client = clientFor(target)
        while (pos <= hardEnd && emitted < maxRelayBytes) {
            if (total != null && pos >= total) break
            val winEnd = minOf(pos + windowBytes.toLong() - 1, hardEnd)
            val resp = fetcher.fetch(target, pos, winEnd, client)
            if (resp.status == 416) break
            if (resp.status !in 200..299) break
            if (resp.bytes.isEmpty()) break
            var chunk = resp.bytes
            val allowed = (maxRelayBytes - emitted).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            var done = false
            if (chunk.size > allowed) {
                chunk = chunk.copyOf(allowed)
                done = true
            }
            if (total != null) {
                val remain = total - pos
                if (chunk.size.toLong() > remain) chunk = chunk.copyOf(remain.toInt())
            }
            if (chunk.isEmpty()) break
            emit(chunk)
            emitted += chunk.size
            pos += chunk.size
            val requested = winEnd - (pos - chunk.size) + 1
            if (done) break
            // Short read without a known total means EOF; with a known total a
            // short window is still followed by the next window if bytes remain.
            if (total == null && chunk.size < requested) break
            if (total != null && pos >= total) break
        }
        return emitted
    }

    /** Convenience for tests and small requests: read entire effective range into memory. */
    fun readAll(
        target: UpstreamTarget,
        rangeHeader: String? = null,
    ): Pair<Int, ByteArray> {
        val range = RangeHeader.parse(rangeHeader)
        return when (val open = open(target, range)) {
            is BridgeOpenResult.Ok -> {
                val out = java.io.ByteArrayOutputStream()
                out.write(open.firstChunk)
                val emitted =
                    streamRemaining(
                        target,
                        open.start + open.firstChunk.size,
                        open.endInclusive,
                        open.total,
                    ) { out.write(it) }
                if (out.size().toLong() > maxRelayBytes) {
                    200 to out.toByteArray().take(maxRelayBytes.toInt()).toByteArray()
                } else {
                    200 to out.toByteArray()
                }
            }
            BridgeOpenResult.RangeNotSatisfiable -> 416 to ByteArray(0)
            is BridgeOpenResult.Failed -> open.status to open.message.toByteArray()
        }
    }

    sealed interface DownloadOutcome {
        data class Ok(
            val bytes: Long,
        ) : DownloadOutcome

        data object Cancelled : DownloadOutcome

        data class Failed(
            val reason: String,
        ) : DownloadOutcome
    }

    /** Sequential window download to a local file (online conversion temporary input). */
    fun downloadToFile(
        target: UpstreamTarget,
        dest: File,
        cancel: AtomicBoolean,
        onProgress: (downloaded: Long, total: Long?) -> Unit = { _, _ -> },
    ): DownloadOutcome {
        dest.parentFile?.mkdirs()
        val tmp = File(dest.parentFile, dest.name + ".part")
        var total: Long? = null
        var pos = 0L
        try {
            FileOutputStream(tmp).use { out ->
                val client = clientFor(target)
                while (true) {
                    if (cancel.get()) {
                        tmp.delete()
                        return DownloadOutcome.Cancelled
                    }
                    val hardEnd = total?.minus(1)
                    if (total != null && pos > hardEnd!!) break
                    val winEnd = minOf(pos + windowBytes.toLong() - 1, hardEnd ?: Long.MAX_VALUE)
                    val resp = fetcher.fetch(target, pos, winEnd, client)
                    if (resp.status == 416) {
                        if (pos == 0L && total == null) {
                            tmp.delete()
                            return DownloadOutcome.Failed("upstream 416")
                        }
                        break
                    }
                    if (resp.status !in 200..299) {
                        tmp.delete()
                        return DownloadOutcome.Failed(resp.error ?: "upstream HTTP ${resp.status}")
                    }
                    if (resp.total != null) total = resp.total
                    if (resp.bytes.isEmpty()) break
                    var chunk = resp.bytes
                    if (total != null) {
                        val remain = total - pos
                        if (remain <= 0) break
                        if (chunk.size > remain) chunk = chunk.copyOf(remain.toInt())
                    }
                    if (pos + chunk.size > maxRelayBytes) {
                        tmp.delete()
                        return DownloadOutcome.Failed("relay size limit exceeded")
                    }
                    out.write(chunk)
                    pos += chunk.size
                    onProgress(pos, total)
                    val requested = winEnd - (pos - chunk.size) + 1
                    if (total == null && chunk.size < requested) break
                    if (total != null && pos >= total) break
                }
            }
            if (cancel.get()) {
                tmp.delete()
                return DownloadOutcome.Cancelled
            }
            if (tmp.length() == 0L) {
                tmp.delete()
                return DownloadOutcome.Failed("empty upstream response")
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            return DownloadOutcome.Ok(pos)
        } catch (e: Exception) {
            tmp.delete()
            return if (cancel.get()) {
                DownloadOutcome.Cancelled
            } else {
                DownloadOutcome.Failed(e.message ?: "download failed")
            }
        }
    }
}
