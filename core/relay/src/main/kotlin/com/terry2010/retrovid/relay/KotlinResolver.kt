package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RemoteErrorKind
import com.terry2010.retrovid.model.RemoteException
import com.terry2010.retrovid.model.RemoteUrls
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Site
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/**
 * Pure-Kotlin RemoteResolver (M0 fallback B / default shipping implementation).
 * Bilibili: public web APIs. YouTube: InnerTube client. All network calls go
 * through okhttp with per-site proxy policy; no runtime self-update of resolver.
 */
private const val MAX_JSON_BODY_BYTES = 4 * 1024 * 1024
private const val MAX_SUBTITLE_BODY_BYTES = 8 * 1024 * 1024

private fun urlEnc(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")

private fun readBodyCapped(
    resp: okhttp3.Response,
    maxBytes: Int = MAX_JSON_BODY_BYTES,
): String {
    val body = resp.body ?: return ""
    val declared = body.contentLength()
    if (declared > maxBytes.toLong()) return ""
    return try {
        body.byteStream().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                if (out.size() + n > maxBytes) return ""
                out.write(buf, 0, n)
            }
            out.toString("UTF-8")
        }
    } catch (_: Exception) {
        ""
    }
}

class KotlinResolver(
    private val proxySettingsProvider: () -> com.terry2010.retrovid.model.Settings,
    private val proxyClients: ProxyClientFactory = ProxyClientFactory(),
    private val concurrencyLimit: Int = 4,
) : RemoteResolver {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    private val semaphore = Semaphore(concurrencyLimit)
    private val biliUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private val ytUa =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    private val ytInnerTubeKey = "AIzaSyA8eiZmM1FaDVjRy-df2KTyQ_vz_yYM39w"

    @Volatile private var ytVisitorCache: Pair<Long, String>? = null

    private fun clientFor(site: Site): OkHttpClient = proxyClients.client(ProxyPolicy.forSite(proxySettingsProvider(), site))

    private fun biliHeaders(builder: Request.Builder) {
        // CDN hotlink protection rejects the Android Chrome UA with 403;
        // desktop Chrome UA is accepted by both public API and CDN.
        builder.header("User-Agent", biliUa)
        builder.header("Referer", "https://www.bilibili.com")
        builder.header("Origin", "https://www.bilibili.com")
        builder.header("Accept", "application/json, text/plain, */*")
    }

    private fun ytHeaders(builder: Request.Builder) {
        builder.header("User-Agent", ytUa)
        builder.header("Accept-Language", "en-US,en;q=0.9")
    }

    private fun ytClientHeaders(builder: Request.Builder) {
        builder.header("Origin", "https://www.youtube.com")
        builder.header("X-Youtube-Client-Name", "101")
        builder.header("X-Youtube-Client-Version", "1.02")
    }

    private inline fun <T> netWrap(block: () -> T): T =
        try {
            block()
        } catch (e: RemoteException) {
            throw e
        } catch (e: Exception) {
            throw RemoteException(RemoteErrorKind.NETWORK, e.message ?: "network error", e)
        }

    private fun httpGet(
        site: Site,
        url: String,
        maxBytes: Int = MAX_JSON_BODY_BYTES,
        headers: (Request.Builder) -> Unit = {},
    ): Pair<Int, String> {
        val req =
            Request
                .Builder()
                .url(url)
                .get()
                .also(headers)
                .build()
        clientFor(site).newCall(req).execute().use { resp ->
            return resp.code to readBodyCapped(resp, maxBytes)
        }
    }

    private fun parseObj(text: String): JsonObject? =
        try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (e: Exception) {
            null
        }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray

    private val biliShortCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    // Short-lived share of /x/web-interface/view between expandMulti() and
    // resolve() (adding one link otherwise hits the same endpoint twice).
    private val biliViewCache =
        java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Pair<Int, String>>>()

    private fun biliView(vid: String): Pair<Int, String> {
        val now = System.currentTimeMillis()
        biliViewCache[vid]?.let { (at, resp) ->
            if (now - at in 0..60_000L && resp.first == 200) return resp
        }
        val api =
            if (vid.startsWith("BV")) {
                "https://api.bilibili.com/x/web-interface/view?bvid=${urlEnc(vid)}"
            } else {
                "https://api.bilibili.com/x/web-interface/view?aid=${urlEnc(vid.removePrefix("av"))}"
            }
        val resp = httpGet(Site.BILIBILI, api) { biliHeaders(it) }
        if (resp.first == 200) {
            if (biliViewCache.size > 32) biliViewCache.clear()
            biliViewCache[vid] = now to resp
        }
        return resp
    }

    private fun fetchFinalUrl(url: String): String? {
        val req = Request.Builder().url(url).get().also { biliHeaders(it) }.build()
        return try {
            clientFor(Site.BILIBILI).newCall(req).execute().use { resp -> resp.request.url.toString() }
        } catch (_: Exception) {
            null
        }
    }

    private fun canonicalBiliVid(raw: String): String {
        extractDirectBiliVid(raw)?.let { return it }
        val finalUrl =
            biliShortCache[raw] ?: fetchFinalUrl(raw)?.also {
                if (biliShortCache.size > 64) biliShortCache.clear()
                biliShortCache[raw] = it
            }
                ?: throw RemoteException(RemoteErrorKind.NETWORK, "bilibili short link resolve failed")
        return extractDirectBiliVid(finalUrl)
            ?: throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "invalid bilibili url")
    }

    private fun biliDurationToSecs(text: String): Long {
        val parts = text.trim().split(':')
        var total = 0L
        for (p in parts) total = total * 60 + (p.toLongOrNull() ?: 0)
        return total
    }

    private fun stripTags(s: String): String =
        s
            .replace(Regex("<[^>]+>"), "")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")

    override suspend fun resolve(pageUrl: String): RemoteVideo =
        withContext(Dispatchers.IO) {
            semaphore.withPermit {
                val site =
                    RemoteUrls.siteOf(pageUrl)
                        ?: throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "unsupported url")
                when (site) {
                    Site.BILIBILI -> resolveBilibili(pageUrl)
                    Site.YOUTUBE -> resolveYouTube(pageUrl)
                }
            }
        }

    private fun resolveBilibili(pageUrl: String): RemoteVideo =
        netWrap {
            val vid = canonicalBiliVid(pageUrl)
            val (code, body) = biliView(vid)
            if (code != 200) throw RemoteException(RemoteErrorKind.NETWORK, "bilibili http $code")
            val root = parseObj(body) ?: throw RemoteException(RemoteErrorKind.NETWORK, "bad bilibili response")
            when (root.int("code")) {
                -404, 62002, 62004, 62012 -> throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "video unavailable")
                -403, 62006 -> throw RemoteException(RemoteErrorKind.REGION_OR_AGE, "region restricted")
                0 -> Unit
                else -> {
                    if (root.int("code") == -400 || root.int("code") == 404) {
                        throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "bad request/video unavailable")
                    }
                    throw RemoteException(RemoteErrorKind.NETWORK, "bilibili code ${root.int("code")}")
                }
            }
            val data = root.obj("data") ?: throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "no data")
            val bvid = data.str("bvid") ?: vid
            val cid =
                data.long("cid") ?: data
                    .arr("pages")
                    ?.firstOrNull()
                    ?.jsonObject
                    ?.long("cid")
                    ?: throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "no cid")
            val entry =
                RemoteEntry(
                    site = Site.BILIBILI,
                    vid = bvid,
                    url = "https://www.bilibili.com/video/$bvid",
                    title = data.str("title") ?: "untitled",
                    durationSecs = data.long("duration") ?: 0,
                    uploader = (data["owner"] as? JsonObject)?.str("name") ?: "",
                )
            val idParam =
                if (bvid.startsWith("av")) {
                    "avid=${urlEnc(bvid.removePrefix("av"))}"
                } else {
                    "bvid=${urlEnc(bvid)}"
                }
            val playApis =
                listOf(
                    // DASH first: anonymous try_look=1 returns AVC 1080P (id 80) and
                    // split audio, instead of the 720P merged HTML5 durl fallback.
                    "https://api.bilibili.com/x/player/playurl?$idParam&cid=$cid&qn=80&fnval=4048&fnver=0&fourk=1&platform=pc&high_quality=1&try_look=1",
                    "https://api.bilibili.com/x/player/playurl?$idParam&cid=$cid&qn=64&fnval=0&fnver=0&fourk=0&platform=html5&high_quality=1",
                    "https://api.bilibili.com/x/player/playurl?$idParam&cid=$cid&qn=32&platform=html5&high_quality=1",
                    "https://api.bilibili.com/x/player/playurl?$idParam&cid=$cid&qn=64&fnval=16&fourk=0",
                )
            var videoUrl: String? = null
            var audioUrl: String? = null
            var pickedWidth = 0L
            var pickedHeight = 0L
            var pickedFps = 0.0
            for (playApi in playApis) {
                val (pcode, pbody) = httpGet(Site.BILIBILI, playApi) { biliHeaders(it) }
                if (pcode != 200) continue
                val proot = parseObj(pbody) ?: continue
                if (proot.int("code") != 0) continue
                val pdata = proot.obj("data") ?: continue
                val durl = pdata.arr("durl")
                if (!durl.isNullOrEmpty()) {
                    val url = durl[0].jsonObject.str("url")
                    if (!url.isNullOrEmpty()) {
                        videoUrl = url
                        break
                    }
                }
                val dash = pdata.obj("dash")
                if (dash != null) {
                    val videos = dash.arr("video")?.filterIsInstance<JsonObject>() ?: emptyList()
                    val audios = dash.arr("audio")
                    val avcVideo = videos.filter { it.str("codecs")?.startsWith("avc") == true }.maxByOrNull { it.int("id") ?: -1 }
                    val pickVideo = avcVideo ?: videos.maxByOrNull { it.int("id") ?: -1 }
                    val pickAudio = audios?.filterIsInstance<JsonObject>()?.maxByOrNull { it.long("bandwidth") ?: 0L }
                    val vurl = pickVideo?.str("baseUrl") ?: pickVideo?.str("base_url")
                    val aurl = pickAudio?.str("baseUrl") ?: pickAudio?.str("base_url")
                    if (!vurl.isNullOrEmpty()) {
                        videoUrl = vurl
                        audioUrl = aurl
                        pickedWidth = (pickVideo?.int("width") ?: 0).toLong()
                        pickedHeight = (pickVideo?.int("height") ?: 0).toLong()
                        pickedFps =
                            (pickVideo?.str("frameRate") ?: pickVideo?.str("frame_rate"))
                                ?.toDoubleOrNull() ?: 0.0
                        break
                    }
                }
            }
            val vurl = videoUrl ?: throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "no playable format")
            val headers =
                listOf(
                    "User-Agent" to biliUa,
                    "Referer" to "https://www.bilibili.com",
                )
            val dim = data.obj("dimension")
            RemoteVideo(
                entry = entry,
                videoUrl = vurl,
                audioUrl = audioUrl,
                headers = RemoteVideo.pairsToLists(headers),
                fps = pickedFps,
                width = pickedWidth.takeIf { it > 0 } ?: (dim?.int("width") ?: 0).toLong(),
                height = pickedHeight.takeIf { it > 0 } ?: (dim?.int("height") ?: 0).toLong(),
            )
        }

    private fun ytVideoId(pageUrl: String): String? = RemoteUrls.extractVid(pageUrl, Site.YOUTUBE)

    private fun ytContext(
        hl: String = "en",
        visitorData: String? = null,
    ): JsonObject =
        buildJsonObject {
            putJsonObject("client") {
                // VISIONOS InnerTube is currently the most reliable anonymous
                // client (ANDROID/IOS return HTTP 400, ANDROID_VR hits bot checks
                // on some videos). visitorData is required for bot-checked videos.
                put("clientName", "VISIONOS")
                put("clientVersion", "1.02")
                put("deviceMake", "Apple")
                put("deviceModel", "RealityDevice17,1")
                put("userAgent", ytUa)
                put("osName", "visionOS")
                put("osVersion", "26.5.23O471")
                put("hl", hl)
                put("timeZone", "UTC")
                put("utcOffsetMinutes", 0)
                if (!visitorData.isNullOrEmpty()) put("visitorData", visitorData)
            }
        }

    private fun ytPost(
        url: String,
        bodyJson: String,
        visitorData: String? = null,
    ): Pair<Int, String> {
        val req =
            Request
                .Builder()
                .url(url)
                .post(bodyJson.toRequestBody("application/json".toMediaType()))
                .also { b ->
                    ytHeaders(b)
                    ytClientHeaders(b)
                    if (!visitorData.isNullOrEmpty()) b.header("X-Goog-Visitor-Id", visitorData)
                }.build()
        return clientFor(Site.YOUTUBE).newCall(req).execute().use { resp ->
            resp.code to readBodyCapped(resp)
        }
    }

    private fun fetchYtVisitorData(): String? {
        val now = System.currentTimeMillis()
        ytVisitorCache?.let { (at, value) ->
            if (now - at in 0..3_600_000L && value.isNotEmpty()) return value
        }
        val payload = buildJsonObject { put("context", ytContext()) }.toString()
        val (code, body) = ytPost("https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false", payload)
        if (code != 200) return null
        val visitor = parseObj(body)?.obj("responseContext")?.str("visitorData") ?: return null
        if (visitor.isNotEmpty()) ytVisitorCache = now to visitor
        return visitor.takeIf { it.isNotEmpty() }
    }

    private fun ytPlayerPost(
        vid: String,
        visitorData: String?,
    ): Pair<Int, String> {
        val bodyJson =
            buildJsonObject {
                put("videoId", vid)
                put("context", ytContext(visitorData = visitorData))
                putJsonObject("playbackContext") {
                    putJsonObject("contentPlaybackContext") {
                        put("html5Preference", "HTML5_PREF_WANTS")
                    }
                }
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }.toString()
        return ytPost(
            "https://www.youtube.com/youtubei/v1/player?key=$ytInnerTubeKey&prettyPrint=false",
            bodyJson,
            visitorData,
        )
    }

    private fun ytPlayerRoot(vid: String): JsonObject {
        var (code, body) = ytPlayerPost(vid, null)
        if (code == 200) {
            val firstRoot = parseObj(body)
            val firstStatus = firstRoot?.obj("playabilityStatus")?.str("status")
            if (firstStatus == "LOGIN_REQUIRED") {
                val visitor = fetchYtVisitorData()
                if (visitor != null) {
                    val retry = ytPlayerPost(vid, visitor)
                    if (retry.first == 200) {
                        code = retry.first
                        body = retry.second
                    }
                }
            }
        }
        if (code != 200) throw RemoteException(RemoteErrorKind.NETWORK, "youtube http $code")
        return parseObj(body) ?: throw RemoteException(RemoteErrorKind.NETWORK, "bad youtube response")
    }

    private fun ytText(el: JsonElement?): String? {
        val primitive = el as? JsonPrimitive
        if (primitive != null) return primitive.contentOrNull
        val obj = el as? JsonObject ?: return null
        return obj.arr("runs")?.firstOrNull()?.jsonObject?.str("text")
            ?: obj.str("simpleText")
    }

    private fun resolveYouTube(pageUrl: String): RemoteVideo =
        netWrap {
            val vid = ytVideoId(pageUrl) ?: throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "invalid youtube url")
            val root = ytPlayerRoot(vid)
            val status = root.obj("playabilityStatus")?.str("status")
            if (status == "ERROR" || status == "UNPLAYABLE" || status == "LOGIN_REQUIRED") {
                val reason = (root.obj("playabilityStatus")?.str("reason") ?: "").lowercase()
                if (reason.contains("country") ||
                    reason.contains("region") ||
                    reason.contains("age") ||
                    reason.contains("inappropriate") ||
                    reason.contains("member")
                ) {
                    throw RemoteException(RemoteErrorKind.REGION_OR_AGE, "youtube region/age: $reason")
                }
                if (status == "LOGIN_REQUIRED" ||
                    reason.contains("sign in") ||
                    reason.contains("login") ||
                    reason.contains("bot")
                ) {
                    throw RemoteException(RemoteErrorKind.VERIFICATION_REQUIRED, "youtube verification: $reason")
                }
                throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "youtube unavailable: $reason")
            }
            val details = root.obj("videoDetails")
            val streaming = root.obj("streamingData")
            val formats =
                (streaming?.arr("formats")?.filterIsInstance<JsonObject>() ?: emptyList()) +
                    (streaming?.arr("adaptiveFormats")?.filterIsInstance<JsonObject>() ?: emptyList())
            if (formats.isEmpty()) throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "no formats")

            data class Fmt(
                val url: String,
                val mime: String,
                val height: Int,
                val fps: Double,
                val acodec: String,
                val abr: Double,
                val isVideo: Boolean,
                val headers: List<Pair<String, String>>,
            )
            val parsed =
                formats
                    .mapNotNull { f ->
                        val url = f.str("url") ?: return@mapNotNull null
                        val protocol = f.str("protocol") ?: ""
                        if (protocol.contains("m3u8", ignoreCase = true)) return@mapNotNull null
                        val mime = f.str("mimeType") ?: ""
                        val headers = parseHeaderString(f.str("http_headers") ?: f.str("httpHeaders"))
                        val isVideo = mime.startsWith("video/")
                        Fmt(
                            url = url,
                            mime = mime,
                            height = f.int("height") ?: 0,
                            fps = f.str("fps")?.toDoubleOrNull() ?: 0.0,
                            acodec = f.str("audioCodec") ?: (if (mime.startsWith("audio/")) "audio" else ""),
                            abr = f.str("bitrate")?.toDoubleOrNull()?.div(1000.0) ?: 0.0,
                            isVideo = isVideo,
                            headers = headers,
                        )
                    }.filter { it.isVideo || it.mime.startsWith("audio/") }
            if (parsed.isEmpty()) throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "no usable formats")
            val videos = parsed.filter { it.isVideo }
            if (videos.isEmpty()) throw RemoteException(RemoteErrorKind.VIDEO_UNAVAILABLE, "no video formats")

            fun heightScore(h: Int): Int = if (h in 1..480) 0 else 1

            fun avcScore(m: String): Int = if (m.contains("avc1")) 0 else 1
            val chosen =
                videos
                    .sortedWith(
                        compareBy<Fmt> { heightScore(it.height) }
                            .thenBy { if (heightScore(it.height) == 0) -it.height else it.height }
                            .thenBy { avcScore(it.mime) },
                    ).first()
            val hasAudio = chosen.acodec.isNotEmpty() && chosen.acodec != "none"
            val audio: Fmt? =
                if (!hasAudio) {
                    parsed.filter { !it.isVideo && !it.acodec.equals("none", true) }.maxByOrNull { it.abr }
                } else {
                    null
                }
            val headers = if (chosen.headers.isNotEmpty()) chosen.headers else (audio?.headers ?: emptyList())
            val entry =
                RemoteEntry(
                    site = Site.YOUTUBE,
                    vid = vid,
                    url = "https://www.youtube.com/watch?v=$vid",
                    title = details?.str("title") ?: "untitled",
                    durationSecs = details?.str("lengthSeconds")?.toLongOrNull() ?: 0,
                    uploader = details?.str("author") ?: "",
                )
            RemoteVideo(
                entry = entry,
                videoUrl = chosen.url,
                audioUrl = audio?.url,
                headers = RemoteVideo.pairsToLists(headers),
                fps = chosen.fps,
                width = 0,
                height = chosen.height.toLong(),
            )
        }

    private fun parseHeaderString(h: String?): List<Pair<String, String>> {
        if (h.isNullOrEmpty()) return emptyList()
        val pairs = ArrayList<Pair<String, String>>()
        // Accept "\r\n"-delimited "K: v" pairs as well as JSON object text.
        val obj = parseObj(h)
        if (obj != null) {
            for ((k, v) in obj) {
                val s = (v as? JsonPrimitive)?.contentOrNull
                if (s != null) pairs.add(k to s)
            }
        } else {
            for (line in h.split('\n')) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val k = line.substring(0, idx).trim()
                    val v = line.substring(idx + 1).trim()
                    if (k.isNotEmpty()) pairs.add(k to v)
                }
            }
        }
        return pairs
    }

    override suspend fun search(
        site: Site,
        query: String,
        limit: Int,
    ): List<RemoteEntry> =
        withContext(Dispatchers.IO) {
            semaphore.withPermit {
                val capped = limit.coerceIn(1, 32)
                when (site) {
                    Site.BILIBILI -> searchBilibili(query, capped)
                    Site.YOUTUBE -> searchYouTube(query, capped)
                }
            }
        }

    private fun searchBilibili(
        query: String,
        limit: Int,
    ): List<RemoteEntry> =
        netWrap {
            val q = java.net.URLEncoder.encode(query, "UTF-8")
            val apis =
                listOf(
                    "https://api.bilibili.com/x/web-interface/search/type?search_type=video&keyword=$q&page=1&page_size=$limit",
                    "https://api.bilibili.com/x/web-interface/search/all/v2?keyword=$q&page=1",
                )
            var lastError: Exception? = null
            for (api in apis) {
                try {
                    val (code, body) = httpGet(Site.BILIBILI, api) { biliHeaders(it) }
                    if (code != 200) continue
                    val root = parseObj(body) ?: continue
                    if (root.int("code") != 0) continue
                    val data = root.obj("data") ?: continue
                    val result = data.arr("result") ?: continue
                    val entries = ArrayList<RemoteEntry>()
                    for (el in result) {
                        val o = el as? JsonObject ?: continue
                        if (o.str("type") == "video") {
                            parseBiliSearchObj(o, entries)
                        } else if (o.str("result_type") == "video") {
                            o.arr("data")?.forEach { d ->
                                (d as? JsonObject)?.let { parseBiliSearchObj(it, entries) }
                            }
                        }
                        if (entries.size >= limit) break
                    }
                    if (entries.isNotEmpty()) return@netWrap entries.take(limit)
                } catch (e: Exception) {
                    lastError = e
                }
            }
            if (lastError != null) throw RemoteException(RemoteErrorKind.NETWORK, "bilibili search failed", lastError)
            emptyList()
        }

    private fun parseBiliSearchObj(
        o: JsonObject,
        out: MutableList<RemoteEntry>,
    ) {
        val bvid = o.str("bvid") ?: (o.long("aid")?.let { "av$it" }) ?: return
        val title = stripTags(o.str("title") ?: "untitled")
        val dur = o.str("duration")?.let { biliDurationToSecs(it) } ?: 0
        out.add(
            RemoteEntry(
                site = Site.BILIBILI,
                vid = bvid,
                url = "https://www.bilibili.com/video/$bvid",
                title = title,
                durationSecs = dur,
                uploader = o.str("author") ?: "",
            ),
        )
    }

    private fun searchYouTube(
        query: String,
        limit: Int,
    ): List<RemoteEntry> =
        netWrap {
            val bodyJson =
                buildJsonObject {
                    put("query", query)
                    put("context", ytContext())
                }.toString()
            val req =
                Request
                    .Builder()
                    .url("https://www.youtube.com/youtubei/v1/search?key=$ytInnerTubeKey&prettyPrint=false")
                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                    .also {
                        ytHeaders(it)
                        ytClientHeaders(it)
                    }
                    .build()
            val (code, body) =
                clientFor(Site.YOUTUBE).newCall(req).execute().use { resp ->
                    resp.code to readBodyCapped(resp)
                }
            if (code != 200) throw RemoteException(RemoteErrorKind.NETWORK, "youtube search http $code")
            val root = parseObj(body) ?: throw RemoteException(RemoteErrorKind.NETWORK, "bad search response")
            val entries = ArrayList<RemoteEntry>()

            fun walk(el: JsonElement?) {
                if (el == null || entries.size >= limit) return
                when (el) {
                    is JsonObject -> {
                        val renderer =
                            (el["videoRenderer"] ?: el["compactVideoRenderer"]) as? JsonObject
                        if (renderer != null) {
                            val vid = renderer.str("videoId")
                            if (vid != null) {
                                val title = ytText(renderer["title"]) ?: "untitled"
                                val durText = ytText(renderer["lengthText"]) ?: ""
                                val dur = biliDurationToSecs(durText)
                                val uploader =
                                    ytText(renderer["ownerText"])
                                        ?: ytText(renderer["longBylineText"])
                                        ?: ytText(renderer["shortBylineText"])
                                        ?: ""
                                entries.add(
                                    RemoteEntry(
                                        site = Site.YOUTUBE,
                                        vid = vid,
                                        url = "https://www.youtube.com/watch?v=$vid",
                                        title = title,
                                        durationSecs = dur,
                                        uploader = uploader,
                                    ),
                                )
                            }
                        }
                        for ((_, v) in el) walk(v)
                    }
                    is JsonArray -> for (v in el) walk(v)
                    else -> Unit
                }
            }
            walk(root)
            entries.take(limit)
        }

    override suspend fun related(
        site: Site,
        vid: String,
    ): List<RemoteEntry> =
        withContext(Dispatchers.IO) {
            semaphore.withPermit {
                if (site != Site.BILIBILI) return@withPermit emptyList()
                netWrap {
                    val v = extractDirectBiliVid(vid) ?: vid
                    val api =
                        if (v.startsWith("BV")) {
                            "https://api.bilibili.com/x/web-interface/archive/related?bvid=${urlEnc(v)}"
                        } else {
                            "https://api.bilibili.com/x/web-interface/archive/related?aid=${urlEnc(v.removePrefix("av"))}"
                        }
                    val (code, body) = httpGet(Site.BILIBILI, api) { biliHeaders(it) }
                    if (code != 200) throw RemoteException(RemoteErrorKind.NETWORK, "related http $code")
                    val root =
                        parseObj(body)
                            ?: throw RemoteException(RemoteErrorKind.NETWORK, "bad related response")
                    if (root.int("code") != 0) return@netWrap emptyList()
                    val data = root.arr("data") ?: return@netWrap emptyList()
                    data.filterIsInstance<JsonObject>().take(12).mapNotNull { o ->
                        val bvid = o.str("bvid") ?: return@mapNotNull null
                        RemoteEntry(
                            site = Site.BILIBILI,
                            vid = bvid,
                            url = "https://www.bilibili.com/video/$bvid",
                            title = o.str("title") ?: "untitled",
                            durationSecs = o.long("duration") ?: 0,
                            uploader = (o["owner"] as? JsonObject)?.str("name") ?: "",
                        )
                    }
                }
            }
        }

    override suspend fun expandMulti(url: String): List<RemoteEntry>? =
        withContext(Dispatchers.IO) {
            val site = RemoteUrls.siteOf(url) ?: return@withContext null
            semaphore.withPermit {
                when (site) {
                    Site.BILIBILI -> {
                        val vid =
                            try {
                                canonicalBiliVid(url)
                            } catch (_: Exception) {
                                return@withPermit null
                            }
                        try {
                            val (code, body) = biliView(vid)
                            if (code != 200) return@withPermit null
                            val root = parseObj(body) ?: return@withPermit null
                            if (root.int("code") != 0) return@withPermit null
                            val data = root.obj("data") ?: return@withPermit null
                            val pages = data.arr("pages")?.filterIsInstance<JsonObject>() ?: emptyList()
                            if (pages.size <= 1) return@withPermit null
                            val bvid = data.str("bvid") ?: vid
                            val baseTitle = data.str("title") ?: "untitled"
                            val uploader = (data["owner"] as? JsonObject)?.str("name") ?: ""
                            pages.take(100).map { p ->
                                val part = p.str("part") ?: ""
                                val pageNo = p.long("page") ?: 1
                                RemoteEntry(
                                    site = Site.BILIBILI,
                                    vid = bvid,
                                    url = "https://www.bilibili.com/video/$bvid?p=$pageNo",
                                    title = if (pages.size > 1 && part.isNotEmpty()) "$baseTitle - P$pageNo $part" else baseTitle,
                                    durationSecs = p.long("duration") ?: 0,
                                    uploader = uploader,
                                )
                            }
                        } catch (e: Exception) {
                            null
                        }
                    }
                    Site.YOUTUBE -> {
                        if (!url.contains("list=")) return@withPermit null
                        try {
                            val listId =
                                Regex("[?&]list=([A-Za-z0-9_-]+)").find(url)?.groupValues?.get(1)
                                    ?: return@withPermit null
                            val bodyJson =
                                buildJsonObject {
                                    put("browseId", if (listId.startsWith("VL")) listId else "VL$listId")
                                    put("context", ytContext())
                                }.toString()
                            val req =
                                Request
                                    .Builder()
                                    .url("https://www.youtube.com/youtubei/v1/browse?key=$ytInnerTubeKey&prettyPrint=false")
                                    .post(bodyJson.toRequestBody("application/json".toMediaType()))
                                    .also {
                                        ytHeaders(it)
                                        ytClientHeaders(it)
                                    }
                                    .build()
                            val (code, body) =
                                clientFor(Site.YOUTUBE).newCall(req).execute().use {
                                    it.code to readBodyCapped(it)
                                }
                            if (code != 200) return@withPermit null
                            val root = parseObj(body) ?: return@withPermit null
                            val out = ArrayList<RemoteEntry>()

                            fun walk(el: JsonElement?) {
                                if (el == null || out.size >= 100) return
                                when (el) {
                                    is JsonObject -> {
                                        val pv = el["playlistVideoRenderer"] as? JsonObject
                                        if (pv != null) {
                                            val vid = pv.str("videoId")
                                            if (vid != null) {
                                                val title = ytText(pv["title"]) ?: vid
                                                val dur = biliDurationToSecs(ytText(pv["lengthText"]) ?: "")
                                                out.add(
                                                    RemoteEntry(
                                                        Site.YOUTUBE,
                                                        vid,
                                                        "https://www.youtube.com/watch?v=$vid",
                                                        title,
                                                        dur,
                                                        "",
                                                    ),
                                                )
                                            }
                                        }
                                        for ((_, v) in el) walk(v)
                                    }
                                    is JsonArray -> for (v in el) walk(v)
                                    else -> Unit
                                }
                            }
                            walk(root)
                            if (out.size <= 1) null else out.distinctBy { it.vid }
                        } catch (e: Exception) {
                            null
                        }
                    }
                }
            }
        }

    override suspend fun fetchSubtitles(
        pageUrl: String,
        langs: List<String>,
        destDir: File,
        stem: String,
    ): List<File> =
        withContext(Dispatchers.IO) {
            val site = RemoteUrls.siteOf(pageUrl) ?: return@withContext emptyList()
            if (site != Site.YOUTUBE) return@withContext emptyList()
            try {
                val vid = ytVideoId(pageUrl) ?: return@withContext emptyList()
                val root = ytPlayerRoot(vid)
                val tracks =
                    root
                        .obj("captions")
                        ?.obj("playerCaptionsTracklistRenderer")
                        ?.arr("captionTracks")
                        ?.filterIsInstance<JsonObject>() ?: return@withContext emptyList()
                val priority = if (langs.isNotEmpty()) langs else listOf("zh-Hans", "zh-Hant", "zh", "en", "ja")
                val chosen =
                    priority.firstNotNullOfOrNull { want ->
                        tracks.firstOrNull { t ->
                            val code = t.str("languageCode") ?: ""
                            code.equals(want, true) || code.substringBefore('-').equals(want.substringBefore('-'), true)
                        }
                    } ?: tracks.firstOrNull()
                val baseUrl = chosen?.str("baseUrl") ?: return@withContext emptyList()
                destDir.mkdirs()
                val out = File(destDir, "${stem.replace(Regex("[^A-Za-z0-9._-]"), "_")}.srt")
                val sep = if (baseUrl.contains('?')) "&" else "?"
                val (code, vtt) =
                    httpGet(Site.YOUTUBE, baseUrl + sep + "fmt=vtt", maxBytes = MAX_SUBTITLE_BODY_BYTES) { ytHeaders(it) }
                if (code != 200 || vtt.isBlank()) return@withContext emptyList()
                out.writeText(vttToSrt(vtt).take(MAX_SUBTITLE_BODY_BYTES * 2))
                listOf(out)
            } catch (e: Exception) {
                emptyList()
            }
        }

    private fun vttToSrt(vtt: String): String {
        val lines = vtt.replace("\r\n", "\n").split('\n')
        val sb = StringBuilder()
        var idx = 1
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.contains("-->")) {
                val tsLine = line.replace(Regex("\\s+align:.*$"), "").replace('.', ',')
                val textLines = ArrayList<String>()
                i++
                while (i < lines.size && lines[i].isNotBlank()) {
                    val t = lines[i].replace(Regex("<[^>]+>"), "")
                    if (t.isNotBlank()) textLines.add(t)
                    i++
                }
                if (textLines.isNotEmpty()) {
                    sb
                        .append(idx++)
                        .append('\n')
                        .append(tsLine)
                        .append('\n')
                    textLines.forEach { sb.append(it).append('\n') }
                    sb.append('\n')
                }
            } else {
                i++
            }
        }
        return sb.toString()
    }

    override fun version(): ResolverVersion = ResolverVersion("kotlin-resolver", "1.0", "bilibili-public-api+youtube-innertube")
}

internal fun extractDirectBiliVid(raw: String): String? {
    val t = raw.trim()
    val bv = Regex("""BV[0-9A-Za-z]{10}""").find(t)?.value
    if (bv != null) return bv
    val av =
        Regex("""/av(\d+)""").find(t)?.groupValues?.get(1)
            ?: Regex("""[?&]aid=(\d+)""").find(t)?.groupValues?.get(1)
    if (av != null) return "av$av"
    if (t.startsWith("BV") || t.startsWith("av")) return t
    return null
}

/** Testable core of b23.tv short-link canonicalization without network. */
internal fun canonicalBiliVidFrom(
    raw: String,
    fetchFinalUrl: (String) -> String?,
): String? {
    extractDirectBiliVid(raw)?.let { return it }
    val finalUrl = fetchFinalUrl(raw) ?: return null
    return extractDirectBiliVid(finalUrl)
}
