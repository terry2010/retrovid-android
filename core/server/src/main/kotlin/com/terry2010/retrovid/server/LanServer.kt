package com.terry2010.retrovid.server

import com.terry2010.retrovid.engine.stream.DeviceCatalog
import com.terry2010.retrovid.engine.stream.DeviceKind
import com.terry2010.retrovid.engine.stream.HlsPlaylist
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.RemoteErrorKind
import com.terry2010.retrovid.model.RemoteException
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.relay.BridgeOpenResult
import com.terry2010.retrovid.relay.RangeHeader
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.request.header
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondOutputStream
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.head
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

class LocalPortHolder(
    initial: Int = 8741,
) {
    @Volatile
    var value: Int = initial
}

data class ServerStatus(
    val running: Boolean = false,
    val port: Int = 0,
    val error: String? = null,
)

sealed interface StartServerResult {
    data class Ok(
        val port: Int,
    ) : StartServerResult

    data class Err(
        val message: String,
    ) : StartServerResult
}

private fun parseDevKey(key: String?): DeviceKind? = DeviceKind.fromKey(key)

private fun contentTypeFor(path: String): ContentType =
    when (path.substringAfterLast('.', "").lowercase()) {
        "m3u8" -> ContentType.parse("application/vnd.apple.mpegurl")
        "ts" -> ContentType.parse("video/mp2t")
        "mp4" -> ContentType.Video.MP4
        "mkv" -> ContentType.parse("video/x-matroska")
        "vtt" -> ContentType.parse("text/vtt; charset=utf-8")
        "html" -> ContentType.parse("text/html; charset=utf-8")
        "txt" -> ContentType.Text.Plain
        else -> ContentType.Application.OctetStream
    }

private suspend fun ApplicationCall.respondAscii(
    status: HttpStatusCode,
    text: String,
) {
    respondText(text = text, contentType = ContentType.Text.Plain, status = status)
}

private fun asciiOnly(text: String): String = text.filter { it.code in 0x20..0x7E || it == '\n' || it == '\t' }

private fun formatDuration(secs: Long): String {
    val h = secs / 3600
    val m = (secs % 3600) / 60
    val s = secs % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun parseRangeStrict(
    header: String?,
    total: Long,
): Triple<Long, Long, Boolean>? {
    // Returns (start, endInclusive, valid). null = no range.
    if (header.isNullOrBlank()) return null
    val t = header.trim()
    if (!t.startsWith("bytes=")) return Triple(0, 0, false)
    val spec = t.removePrefix("bytes=").trim()
    if (spec.contains(',')) return Triple(0, 0, false)
    val dash = spec.indexOf('-')
    if (dash < 0) return Triple(0, 0, false)
    val a = spec.substring(0, dash).trim()
    val b = spec.substring(dash + 1).trim()
    if (a.isEmpty()) {
        val n = b.toLongOrNull() ?: return Triple(0, 0, false)
        if (n <= 0) return Triple(0, 0, false)
        val start = maxOf(0L, total - n)
        return Triple(start, total - 1, true)
    }
    val start = a.toLongOrNull() ?: return Triple(0, 0, false)
    if (start < 0 || start >= total) return Triple(0, 0, false)
    val end = if (b.isEmpty()) total - 1 else (b.toLongOrNull() ?: return Triple(0, 0, false))
    if (end < start) return Triple(0, 0, false)
    return Triple(start, minOf(end, total - 1), true)
}

private fun mp4Faststart(file: File): Boolean {
    // Check moov atom appears before mdat in the first 4 MiB.
    return try {
        val len = minOf(file.length(), 4L * 1024 * 1024).toInt()
        val buf = ByteArray(len)
        RandomAccessFile(file, "r").use { it.readFully(buf) }
        val s = String(buf, Charsets.ISO_8859_1)
        val moov = s.indexOf("moov")
        val mdat = s.indexOf("mdat")
        moov >= 0 && (mdat < 0 || moov < mdat)
    } catch (e: Exception) {
        false
    }
}

class LanServerEngine(
    private val deps: ServerDeps,
    private val manager: SessionManager,
    private val portHolder: LocalPortHolder,
) {
    @Volatile
    private var server: EmbeddedServer<*, *>? = null

    @Volatile
    var status: ServerStatus = ServerStatus()
        private set

    val currentPort: Int get() = portHolder.value

    suspend fun start(
        basePort: Int,
        host: String = "0.0.0.0",
    ): StartServerResult {
        if (status.running) return StartServerResult.Ok(status.port)
        var lastError: String? = null
        for (delta in 0 until 10) {
            val port = basePort + delta
            if (port > 65535) break
            try {
                val e =
                    embeddedServer(CIO, port = port, host = host) {
                        installRoutes(deps, manager, deps.cacheDir)
                    }
                withContext(Dispatchers.IO) { e.startSuspend(wait = false) }
                server = e
                portHolder.value = port
                status = ServerStatus(running = true, port = port, error = null)
                manager.startGates()
                return StartServerResult.Ok(port)
            } catch (e: Throwable) {
                lastError = e.message ?: "bind failed"
                try {
                    server?.stop(100, 500)
                } catch (_: Exception) {
                }
                server = null
            }
        }
        status = ServerStatus(running = false, port = 0, error = lastError ?: "no free port")
        return StartServerResult.Err(lastError ?: "no free port")
    }

    fun stop() {
        try {
            manager.shutdown()
        } catch (_: Exception) {
        }
        try {
            server?.stop(300, 1500)
        } catch (_: Exception) {
        }
        server = null
        status = ServerStatus(running = false, port = 0, error = null)
    }
}

fun Application.installRoutes(
    deps: ServerDeps,
    manager: SessionManager,
    @Suppress("UNUSED_PARAMETER") cacheDir: File,
) {
    suspend fun serveFile(
        call: ApplicationCall,
        file: File,
        forceContentType: ContentType? = null,
        headOnly: Boolean = false,
    ) {
        if (!file.exists() || !file.isFile) {
            call.respondAscii(HttpStatusCode.NotFound, "not found")
            return
        }
        val total = file.length()
        val etag = "\"$total-${file.lastModified().toString(16)}\""
        val rangeHeader = call.request.header(HttpHeaders.Range)
        val ifRange = call.request.header(HttpHeaders.IfRange)
        val contentType = forceContentType ?: contentTypeFor(file.name)
        val range = if (ifRange == null || ifRange == etag) parseRangeStrict(rangeHeader, total) else null
        if (range != null && !range.third) {
            call.response.header(HttpHeaders.ContentRange, "bytes */$total")
            call.respondAscii(HttpStatusCode.RequestedRangeNotSatisfiable, "range not satisfiable")
            return
        }
        val start = if (range != null && range.third) range.first else 0L
        val end = if (range != null && range.third) range.second else maxOf(0L, total - 1)
        val partial = range != null && range.third
        val status = if (partial) HttpStatusCode.PartialContent else HttpStatusCode.OK
        val length = if (total == 0L) 0L else (end - start + 1)
        call.response.header(HttpHeaders.AcceptRanges, "bytes")
        call.response.header(HttpHeaders.ETag, etag)
        call.response.header(HttpHeaders.CacheControl, "no-cache")
        if (partial) {
            call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$total")
        }
        if (headOnly) {
            call.response.header(HttpHeaders.ContentLength, length.toString())
            call.response.header(HttpHeaders.ContentType, contentType.toString())
            call.respond(status)
            return
        }
        call.response.header(HttpHeaders.ContentLength, length.toString())
        try {
            call.respondOutputStream(contentType = contentType, status = status, contentLength = length) {
                if (length == 0L) return@respondOutputStream
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(start)
                    val buf = ByteArray(64 * 1024)
                    var remaining = length
                    while (remaining > 0) {
                        val n = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                        if (n <= 0) break
                        write(buf, 0, n)
                        remaining -= n
                    }
                }
            }
        } catch (_: Exception) {
            // client disconnected
        }
    }

    suspend fun rowsFor(dev: DeviceKind): List<RenderRow> {
        val items = deps.libraryProvider()
        return items.map { item ->
            RenderRow(
                id = item.id,
                name = item.title,
                playerUrl = "/player/${item.id}",
                badge = if (item.inputProbe != null && item.inputProbe.videoCodec == "h264") "HD" else "live",
            )
        }
    }

    suspend fun isDirectPlayable(
        dev: DeviceKind,
        item: LibraryItem,
    ): Boolean {
        if (dev == DeviceKind.N3DS) return false
        if (item.isRemote) return false
        val outProbe = item.outputProbe
        val outPath = item.outputPath
        if (outProbe != null && outPath != null && File(outPath).exists()) {
            val audio = outProbe.audioStreams.firstOrNull()?.codec ?: ""
            if (DeviceCatalog.directPlayOk(
                    dev,
                    outProbe.formatName,
                    outProbe.videoCodec,
                    outProbe.width,
                    outProbe.height,
                    audio,
                    outProbe.videoPixFmt,
                    outProbe.fps,
                )
            ) {
                return true
            }
        }
        val inProbe = item.inputProbe
        val inPath = item.inputPath
        if (inProbe != null && inPath != null && File(inPath).exists()) {
            val audio = inProbe.audioStreams.firstOrNull()?.codec ?: ""
            val direct =
                DeviceCatalog.directPlayOk(
                    dev,
                    inProbe.formatName,
                    inProbe.videoCodec,
                    inProbe.width,
                    inProbe.height,
                    audio,
                    inProbe.videoPixFmt,
                    inProbe.fps,
                )
            if (direct) {
                val isMp4 = inProbe.formatName.contains("mp4") || inProbe.formatName.contains("mov")
                if (!isMp4 || mp4Faststart(File(inPath))) return true
            }
        }
        return false
    }

    routing {
        get("/healthz") {
            call.respondText("ok", ContentType.Text.Plain)
        }

        get("/") {
            val ua = call.request.header(HttpHeaders.UserAgent) ?: ""
            val dev = DeviceKind.sniff(ua)
            val rows = rowsFor(dev)
            call.response.header(HttpHeaders.CacheControl, "no-store, no-cache")
            call.respondText(PageRenderer.index(dev, rows, ""), ContentType.parse("text/html; charset=utf-8"))
        }

        route("/player/{id}") {
            get {
                val id = call.parameters["id"]?.toLongOrNull()
                if (id == null) {
                    call.respondAscii(HttpStatusCode.NotFound, "not found")
                    return@get
                }
                val item = deps.itemProvider(id)
                if (item == null) {
                    call.respondAscii(HttpStatusCode.NotFound, "no such item")
                    return@get
                }
                val ua = call.request.header(HttpHeaders.UserAgent) ?: ""
                val dev = DeviceKind.sniff(ua)
                val segQuery =
                    call.request.queryParameters["seg"]
                        ?.toIntOrNull()
                        ?.takeIf { it >= 0 }
                val direct = isDirectPlayable(dev, item)
                val liveSuffix =
                    if (deviceParamValid(call.request.queryParameters["dev"])) {
                        call.request.queryParameters["dev"]!!
                    } else {
                        dev.key
                    }
                val srcUrl: String
                val upgrade: PlayerUpgrade?
                if (direct) {
                    srcUrl =
                        if (item.outputPath != null && File(item.outputPath).exists() && dev != DeviceKind.N3DS) {
                            "/file/$id?src=output"
                        } else {
                            "/file/$id?src=input"
                        }
                    upgrade = null
                } else {
                    val basePl = "/live/$id/$liveSuffix/index.m3u8"
                    val pl = if (segQuery != null) "$basePl?seg=$segQuery" else basePl
                    srcUrl = pl
                    upgrade =
                        PlayerUpgrade(
                            livestatUrl = "/livestat/$id/$liveSuffix",
                            jumpbarUrl = "/jumpbar/$id/$liveSuffix",
                            playlistUrl = basePl,
                        )
                }
                val subMeta = deps.subtitleMetaProvider(id)
                val track =
                    if (subMeta != null) {
                        SubTrack(url = "/sub/$id", label = subMeta.first, srclang = subMeta.second)
                    } else {
                        null
                    }
                val jumps =
                    if (upgrade != null) {
                        val segs = manager.segmentCount(id, dev)
                        HlsPlaylist.jumpLinks(item.effectiveDuration.takeIf { it > 0 }, segs)
                    } else {
                        emptyList()
                    }
                val stereo = item.output3d.isPackedStereo
                call.response.header(HttpHeaders.CacheControl, "no-cache, no-store")
                call.respondText(
                    PageRenderer.player(
                        item.title,
                        srcUrl,
                        dev,
                        track,
                        upgrade,
                        stereo,
                        jumps,
                    ),
                    ContentType.parse("text/html; charset=utf-8"),
                )
            }
        }

        route("/file/{id}") {
            get {
                handleFile(call, deps, headOnly = false, ::serveFile)
            }
            head {
                handleFile(call, deps, headOnly = true, ::serveFile)
            }
        }

        route("/vod/{id}/{dev}") {
            get {
                val id = call.parameters["id"]?.toLongOrNull()
                val dev = parseDevKey(call.parameters["dev"])
                if (id != null && dev != null) {
                    // Touch/wake via a playlist-independent state check.
                    val item = deps.itemProvider(id)
                    if (item != null) {
                        // No session spawn here; just touch any existing session.
                        manager.snapshots().firstOrNull { it.itemId == id && it.device == dev }
                    }
                }
                handleFile(call, deps, headOnly = false, ::serveFile)
            }
        }

        get("/vodstatus/{id}/{dev}") {
            val id = call.parameters["id"]?.toLongOrNull()
            val dev = parseDevKey(call.parameters["dev"])
            if (id == null || dev == null) {
                call.respondAscii(HttpStatusCode.NotFound, "not found")
                return@get
            }
            val item = deps.itemProvider(id)
            val ready = manager.isVodReady(item, dev) || (item != null && isDirectPlayable(dev, item))
            call.response.header(HttpHeaders.CacheControl, "no-cache")
            call.respondText(if (ready) "1" else "0", ContentType.Text.Plain)
        }

        route("/live/{id}/{dev}/index.m3u8") {
            get {
                val id = call.parameters["id"]?.toLongOrNull()
                val dev = parseDevKey(call.parameters["dev"])
                if (id == null || dev == null) {
                    call.respondAscii(HttpStatusCode.NotFound, "not found")
                    return@get
                }
                val item = deps.itemProvider(id)
                if (item == null) {
                    call.respondAscii(HttpStatusCode.NotFound, "no such item")
                    return@get
                }
                val startSeq =
                    call.request.queryParameters["seg"]
                        ?.toIntOrNull()
                        ?.takeIf { it >= 0 }
                when (val r = manager.fetchPlaylist(item, dev, startSeq)) {
                    is PlaylistResponse.Ok -> {
                        call.response.header(HttpHeaders.CacheControl, "no-cache, no-store")
                        call.respondText(
                            r.body,
                            ContentType.parse("application/vnd.apple.mpegurl"),
                        )
                    }
                    is PlaylistResponse.Error -> {
                        call.response.header(HttpHeaders.CacheControl, "no-cache")
                        call.respondAscii(
                            if (r.status in 400..599) HttpStatusCode.fromValue(r.status) else HttpStatusCode.InternalServerError,
                            r.message,
                        )
                    }
                }
            }
        }

        get("/live/{id}/{dev}/{seg}") {
            val id = call.parameters["id"]?.toLongOrNull()
            val dev = parseDevKey(call.parameters["dev"])
            val seg = call.parameters["seg"] ?: ""
            if (id == null ||
                dev == null ||
                !Regex("[A-Za-z0-9._-]+").matches(seg) ||
                seg.contains("..") ||
                seg.endsWith(".tmp") ||
                !seg.endsWith(".ts")
            ) {
                call.respondAscii(HttpStatusCode.NotFound, "not found")
                return@get
            }
            val seq =
                Regex("seg(\\d{5})\\.ts")
                    .matchEntire(seg)
                    ?.groupValues
                    ?.get(1)
                    ?.toIntOrNull()
            if (seq == null) {
                call.respondAscii(HttpStatusCode.NotFound, "not found")
                return@get
            }
            val item = deps.itemProvider(id)
            if (item == null) {
                call.respondAscii(HttpStatusCode.NotFound, "no such item")
                return@get
            }
            when (val r = manager.fetchSegment(item, dev, seq)) {
                is SegmentResponse.Ok -> {
                    val bytes =
                        try {
                            r.file.readBytes()
                        } catch (e: Exception) {
                            call.respondAscii(HttpStatusCode.NotFound, "segment gone")
                            return@get
                        }
                    call.response.header(HttpHeaders.CacheControl, "no-cache")
                    call.respondBytes(bytes, ContentType.parse("video/mp2t"))
                }
                SegmentResponse.NotFound -> call.respondAscii(HttpStatusCode.NotFound, "segment not found")
                SegmentResponse.Busy -> call.respondAscii(HttpStatusCode.ServiceUnavailable, "busy: too many active streams")
                SegmentResponse.Timeout -> call.respondAscii(HttpStatusCode.ServiceUnavailable, "segment wait timeout")
                is SegmentResponse.Error -> call.respondAscii(HttpStatusCode.fromValue(r.status), asciiOnly(r.message))
            }
        }

        get("/jumpbar/{id}/{dev}") {
            val id = call.parameters["id"]?.toLongOrNull()
            val dev = parseDevKey(call.parameters["dev"])
            if (id == null || dev == null) {
                call.respondAscii(HttpStatusCode.NotFound, "not found")
                return@get
            }
            val item = deps.itemProvider(id)
            val jumps =
                if (item != null) {
                    HlsPlaylist.jumpLinks(item.effectiveDuration.takeIf { it > 0 }, manager.segmentCount(id, dev))
                } else {
                    emptyList()
                }
            call.respondText(PageRenderer.jumpbarFragment(jumps), ContentType.parse("text/html; charset=utf-8"))
        }

        get("/livestat/{id}/{dev}") {
            val id = call.parameters["id"]?.toLongOrNull()
            val dev = parseDevKey(call.parameters["dev"])
            if (id == null || dev == null) {
                call.respondAscii(HttpStatusCode.NotFound, "not found")
                return@get
            }
            val item = deps.itemProvider(id)
            val segs = manager.segmentCount(id, dev)
            val done = manager.sessionState(id, dev)?.first == true
            val total = (item?.effectiveDuration ?: 0.0).toInt()
            call.response.header(HttpHeaders.CacheControl, "no-cache, no-store")
            call.respondText(
                "${segs * Constants.SEG_SECS}|${if (done) 1 else 0}|$segs|$total",
                ContentType.Text.Plain,
            )
        }

        get("/sub/{id}") {
            val id = call.parameters["id"]?.toLongOrNull()
            if (id == null) {
                call.respondAscii(HttpStatusCode.NotFound, "not found")
                return@get
            }
            val vtt = deps.subtitleVttProvider(id)
            if (vtt == null) {
                call.respondAscii(HttpStatusCode.NotFound, "no subtitles")
                return@get
            }
            call.response.header(HttpHeaders.CacheControl, "no-cache")
            call.respondText(vtt, ContentType.parse("text/vtt; charset=utf-8"))
        }

        get("/substatus/{id}") {
            val id = call.parameters["id"]?.toLongOrNull() ?: return@get call.respondText("0", ContentType.Text.Plain)
            val vtt = deps.subtitleVttProvider(id)
            call.respondText(if (vtt != null) "1" else "0", ContentType.Text.Plain)
        }

        get("/diag") {
            if (!deps.diagnosticsEnabledProvider()) {
                call.respondAscii(HttpStatusCode.NotFound, "diagnostics disabled")
                return@get
            }
            call.response.header(HttpHeaders.CacheControl, "no-store")
            call.respondText(PageRenderer.diagPage(), ContentType.parse("text/html; charset=utf-8"))
        }

        get("/diag/log") {
            if (!deps.diagnosticsEnabledProvider()) {
                call.respondAscii(HttpStatusCode.NotFound, "diagnostics disabled")
                return@get
            }
            val raw = call.request.queryParameters["m"] ?: ""
            val clean = raw.filter { it.code >= 0x20 && it.code != 0x7F }.take(512)
            deps.log("[3DS-DIAG] $clean")
            call.respondText("ok", ContentType.Text.Plain)
        }

        get("/diag/asset.mp4") {
            if (!deps.diagnosticsEnabledProvider()) {
                call.respondAscii(HttpStatusCode.NotFound, "diagnostics disabled")
                return@get
            }
            val f = generateDiagAsset(deps, "mp4")
            if (f == null) {
                call.respondAscii(HttpStatusCode.ServiceUnavailable, "diag asset unavailable")
            } else {
                serveFile(call, f, forceContentType = ContentType.Video.MP4, headOnly = call.request.httpMethod == HttpMethod.Head)
            }
        }

        get("/diag/hls/index.m3u8") {
            if (!deps.diagnosticsEnabledProvider()) {
                call.respondAscii(HttpStatusCode.NotFound, "diagnostics disabled")
                return@get
            }
            val f = generateDiagAsset(deps, "hls")
            if (f == null) {
                call.respondAscii(HttpStatusCode.ServiceUnavailable, "diag asset unavailable")
            } else {
                call.response.header(HttpHeaders.CacheControl, "no-cache")
                call.respondText(f.readText(), ContentType.parse("application/vnd.apple.mpegurl"))
            }
        }

        get("/diag/hls/{seg}") {
            if (!deps.diagnosticsEnabledProvider()) {
                call.respondAscii(HttpStatusCode.NotFound, "diagnostics disabled")
                return@get
            }
            val seg = call.parameters["seg"] ?: ""
            if (!Regex("[A-Za-z0-9._-]+").matches(seg) || seg.contains("..") || seg.endsWith(".tmp")) {
                call.respondAscii(HttpStatusCode.NotFound, "not found")
                return@get
            }
            val root = File(deps.diagDir, "hls")
            generateDiagAsset(deps, "hls")
            val f = File(root, seg)
            val rootCanonical = root.canonicalPath + File.separator
            if (!f.canonicalPath.startsWith(rootCanonical)) {
                call.respondAscii(HttpStatusCode.BadRequest, "bad path")
                return@get
            }
            serveFile(call, f, forceContentType = ContentType.parse("video/mp2t"))
        }

        // ---- online pages ----
        get("/online/{site}") {
            val site = Site.fromKey(call.parameters["site"])
            if (site == null) {
                call.respondAscii(HttpStatusCode.NotFound, "unknown site")
                return@get
            }
            val resolver = deps.resolverProvider()
            val terms = deps.quickTermsProvider(site)
            val pinned =
                deps.libraryProvider().mapNotNull { item ->
                    val r = item.remote ?: return@mapNotNull null
                    if (r.site != site) return@mapNotNull null
                    OnlineRow(item.id, r.title, formatDuration(r.durationSecs), r.uploader)
                }
            call.response.header(HttpHeaders.CacheControl, "no-store, no-cache")
            call.respondText(
                PageRenderer.onlineSite(site, resolver != null, terms, pinned),
                ContentType.parse("text/html; charset=utf-8"),
            )
        }

        get("/online/{site}/search") {
            val site = Site.fromKey(call.parameters["site"])
            if (site == null) {
                call.respondAscii(HttpStatusCode.NotFound, "unknown site")
                return@get
            }
            val q = (call.request.queryParameters["q"]?.trim() ?: "").take(200)
            val resolver = deps.resolverProvider()
            if (resolver == null) {
                call.respondText(
                    PageRenderer.onlineResults(site, q, emptyList(), "online resolver unavailable"),
                    ContentType.parse("text/html; charset=utf-8"),
                )
                return@get
            }
            if (q.isEmpty()) {
                call.respondText(
                    PageRenderer.onlineResults(site, q, emptyList(), null),
                    ContentType.parse("text/html; charset=utf-8"),
                )
                return@get
            }
            try {
                val results = resolver.search(site, q, Constants.SEARCH_LIMIT).take(Constants.SEARCH_LIMIT)
                val oids = deps.onlineStore.registerAll(results)
                val rows =
                    results.zip(oids).map { (e, oid) ->
                        OnlineRow(oid, e.title, formatDuration(e.durationSecs), e.uploader)
                    }
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respondText(
                    PageRenderer.onlineResults(site, q, rows, null),
                    ContentType.parse("text/html; charset=utf-8"),
                )
            } catch (e: RemoteException) {
                val msg =
                    when (e.kind) {
                        RemoteErrorKind.VIDEO_UNAVAILABLE -> "video unavailable"
                        RemoteErrorKind.REGION_OR_AGE -> "region or age restricted"
                        RemoteErrorKind.VERIFICATION_REQUIRED -> "verification required"
                        RemoteErrorKind.NETWORK -> "network error"
                    }
                call.respondText(
                    PageRenderer.onlineResults(site, q, emptyList(), msg),
                    ContentType.parse("text/html; charset=utf-8"),
                )
            } catch (e: Exception) {
                call.respondText(
                    PageRenderer.onlineResults(site, q, emptyList(), "search failed"),
                    ContentType.parse("text/html; charset=utf-8"),
                )
            }
        }

        get("/online/enqueue/{oid}") {
            val oid = call.parameters["oid"]?.toLongOrNull()
            val entry = oid?.let { deps.onlineStore.get(it) }
            if (entry == null) {
                call.respondAscii(HttpStatusCode.NotFound, "no such online entry")
                return@get
            }
            val jobId = deps.enqueueRemoteProvider(entry)
            call.response.header(HttpHeaders.Location, "/player/$jobId")
            call.response.header(HttpHeaders.CacheControl, "no-store")
            // 303 per protocol; include an HTML fallback body/meta-refresh for
            // old handheld browsers that ignore 303 redirects.
            call.respondText(
                "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
                    "<meta http-equiv=\"refresh\" content=\"0;url=/player/$jobId\"></head>" +
                    "<body><a href=\"/player/$jobId\">Open player</a></body></html>",
                contentType = ContentType.parse("text/html; charset=utf-8"),
                status = HttpStatusCode.SeeOther,
            )
        }

        get("/online/related/{oid}") {
            val oid = call.parameters["oid"]?.toLongOrNull()
            val entry = oid?.let { deps.onlineStore.get(it) }
            if (entry == null) {
                call.respondAscii(HttpStatusCode.NotFound, "no such online entry")
                return@get
            }
            if (entry.site != Site.BILIBILI) {
                call.respondAscii(HttpStatusCode.NotFound, "related unavailable for this site")
                return@get
            }
            val resolver = deps.resolverProvider()
            if (resolver == null) {
                call.respondAscii(HttpStatusCode.ServiceUnavailable, "online resolver unavailable")
                return@get
            }
            try {
                val related = resolver.related(Site.BILIBILI, entry.vid).take(Constants.RELATED_LIMIT)
                val oids = deps.onlineStore.registerAll(related)
                val rows =
                    related.zip(oids).map { (e, id) ->
                        OnlineRow(id, e.title, formatDuration(e.durationSecs), e.uploader)
                    }
                call.respondText(
                    PageRenderer.onlineResults(Site.BILIBILI, "related", rows, null),
                    ContentType.parse("text/html; charset=utf-8"),
                )
            } catch (e: Exception) {
                call.respondText(
                    PageRenderer.onlineResults(Site.BILIBILI, "related", emptyList(), "related failed"),
                    ContentType.parse("text/html; charset=utf-8"),
                )
            }
        }

        // ---- loopback bridge ----
        get("/relay/up/{key}") {
            val remoteHost =
                try {
                    call.request.origin.remoteHost
                } catch (e: Exception) {
                    "127.0.0.1"
                }
            val isLoopback =
                remoteHost == "127.0.0.1" ||
                    remoteHost == "localhost" ||
                    remoteHost == "::1" ||
                    remoteHost == "0:0:0:0:0:0:0:1"
            if (!isLoopback) {
                call.respondAscii(HttpStatusCode.Forbidden, "loopback only")
                return@get
            }
            val key = call.parameters["key"] ?: ""
            val target = deps.bridge.get(key)
            if (target == null) {
                call.respondAscii(HttpStatusCode.NotFound, "unknown relay key")
                return@get
            }
            val rangeHeader = call.request.header(HttpHeaders.Range)
            val range = RangeHeader.parse(rangeHeader)
            when (val open = deps.bridge.open(target, range)) {
                BridgeOpenResult.RangeNotSatisfiable -> {
                    call.respondAscii(HttpStatusCode.RequestedRangeNotSatisfiable, "")
                }
                is BridgeOpenResult.Failed -> {
                    call.respondAscii(HttpStatusCode.BadGateway, asciiOnly(open.message))
                }
                is BridgeOpenResult.Ok -> {
                    val status = if (rangeHeader != null) HttpStatusCode.PartialContent else HttpStatusCode.OK
                    val total = open.total
                    val end = open.endInclusive
                    call.response.header(HttpHeaders.AcceptRanges, "bytes")
                    if (status == HttpStatusCode.PartialContent && total != null && end != null) {
                        call.response.header(HttpHeaders.ContentRange, "bytes ${open.start}-$end/$total")
                    }
                    val contentLength = if (end != null) (end - open.start + 1) else null
                    if (contentLength != null) call.response.header(HttpHeaders.ContentLength, contentLength.toString())
                    try {
                        call.respondOutputStream(
                            contentType = ContentType.parse("video/mp4"),
                            status = status,
                            contentLength = contentLength,
                        ) {
                            try {
                                write(open.firstChunk)
                                deps.bridge.streamRemaining(target, open.start + open.firstChunk.size, end, total) { chunk ->
                                    write(chunk)
                                }
                            } catch (_: Exception) {
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        }

        // Manual device index escape hatch: /3ds /vita /psp /pc
        get("/{dev}") {
            val dev = parseDevKey(call.parameters["dev"])
            if (dev == null) {
                call.respondAscii(HttpStatusCode.NotFound, "unknown device path")
                return@get
            }
            val rows = rowsFor(dev)
            call.response.header(HttpHeaders.CacheControl, "no-store, no-cache")
            call.respondText(PageRenderer.index(dev, rows, ""), ContentType.parse("text/html; charset=utf-8"))
        }
    }
}

private fun deviceParamValid(v: String?): Boolean = parseDevKey(v) != null

private suspend fun handleFile(
    call: ApplicationCall,
    deps: ServerDeps,
    headOnly: Boolean,
    serve: suspend (ApplicationCall, File, ContentType?, Boolean) -> Unit,
) {
    val id = call.parameters["id"]?.toLongOrNull()
    if (id == null) {
        call.respondAscii(HttpStatusCode.NotFound, "not found")
        return
    }
    val item = deps.itemProvider(id)
    if (item == null) {
        call.respondAscii(HttpStatusCode.NotFound, "no such item")
        return
    }
    val src = call.request.queryParameters["src"]
    val outPath = item.outputPath?.takeIf { File(it).exists() }
    val inPath = item.inputPath?.takeIf { File(it).exists() }
    val chosen =
        when (src) {
            "output" -> outPath ?: inPath
            "input" -> inPath ?: outPath
            else -> if (item.isRemote) null else (outPath ?: inPath)
        }
    if (chosen == null) {
        call.respondAscii(HttpStatusCode.NotFound, "file not available")
        return
    }
    serve(call, File(chosen), null, headOnly)
}

private suspend fun generateDiagAsset(
    deps: ServerDeps,
    kind: String,
): File? {
    val dir = deps.diagDir
    val target =
        when (kind) {
            "mp4" -> File(dir, "asset.mp4")
            "hls" -> File(dir, "hls/index.m3u8")
            else -> return null
        }
    if (target.exists() && target.length() > 0) return target
    dir.mkdirs()
    val args =
        if (kind == "mp4") {
            listOf(
                "-hide_banner",
                "-y",
                "-f",
                "lavfi",
                "-i",
                "testsrc2=size=320x240:rate=24:duration=6",
                "-f",
                "lavfi",
                "-i",
                "sine=frequency=440:duration=6",
                "-c:v",
                "libx264",
                "-preset",
                "ultrafast",
                "-pix_fmt",
                "yuv420p",
                "-c:a",
                "aac",
                "-shortest",
                "-movflags",
                "+faststart",
                target.absolutePath,
            )
        } else {
            val hlsDir = File(dir, "hls")
            hlsDir.mkdirs()
            listOf(
                "-hide_banner",
                "-y",
                "-f",
                "lavfi",
                "-i",
                "testsrc2=size=320x240:rate=24:duration=8",
                "-f",
                "lavfi",
                "-i",
                "sine=frequency=440:duration=8",
                "-c:v",
                "libx264",
                "-preset",
                "ultrafast",
                "-pix_fmt",
                "yuv420p",
                "-c:a",
                "aac",
                "-shortest",
                "-f",
                "hls",
                "-hls_time",
                "2",
                "-hls_list_size",
                "0",
                "-hls_playlist_type",
                "vod",
                "-hls_segment_filename",
                File(hlsDir, "seg%05d.ts").absolutePath,
                target.absolutePath,
            )
        }
    val res =
        deps.supervisor.capture(
            com.terry2010.retrovid.model
                .SpawnSpec(deps.ffmpegPath, args, null, deps.env),
            20_000,
        )
    return if (res.exitCode == 0 && target.exists() && target.length() > 0) target else null
}
