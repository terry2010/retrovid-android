package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.RemoteErrorKind
import com.terry2010.retrovid.model.RemoteException
import com.terry2010.retrovid.model.Settings
import com.terry2010.retrovid.model.Site
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Exercises KotlinResolver end-to-end against a local MockWebServer via an OkHttp
 * interceptor. Production endpoints stay absolute; the interceptor only rewrites
 * transport host while preserving path/query/method/body.
 */
class KotlinResolverTest {
    private lateinit var server: MockWebServer
    private var handler: (RecordedRequest) -> MockResponse = { MockResponse().setResponseCode(404) }
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests.add(request)
                    return handler(request)
                }
            }
        server.start()
        requests.clear()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun resolver(limit: Int = 4): KotlinResolver {
        val base =
            OkHttpClient
                .Builder()
                .addInterceptor { chain ->
                    val req = chain.request()
                    val host = req.header("X-Orig-Host") ?: req.url.host
                    val path = req.url.encodedPath
                    val query = req.url.encodedQuery
                    val local = server.url(path + if (query != null) "?$query" else "")
                    chain.proceed(
                        req
                            .newBuilder()
                            .url(local)
                            .header("X-Orig-Host", host)
                            .removeHeader("Host")
                            .build(),
                    )
                }.build()
        return KotlinResolver({ Settings() }, ProxyClientFactory(base), limit)
    }

    private fun throwingResolver(): KotlinResolver {
        val base = OkHttpClient.Builder().addInterceptor { throw java.io.IOException("boom") }.build()
        return KotlinResolver({ Settings() }, ProxyClientFactory(base), 4)
    }

    private fun json(
        body: String,
        code: Int = 200,
    ): MockResponse = MockResponse().setResponseCode(code).addHeader("Content-Type", "application/json").setBody(body)

    private fun expectError(
        kind: RemoteErrorKind,
        messagePart: String? = null,
        block: () -> Unit,
    ) {
        try {
            block()
            fail("expected RemoteException $kind")
        } catch (e: RemoteException) {
            assertEquals(kind, e.kind)
            if (messagePart != null) {
                assertTrue("message '${e.message}' should contain '$messagePart'", e.message.orEmpty().contains(messagePart))
            }
        }
    }

    private fun queryValue(
        request: RecordedRequest,
        key: String,
    ): String? =
        request.requestUrl?.queryParameter(key)

    private val biliViewOk =
        """
        {"code":0,"data":{"bvid":"BV1b7UQzYEkW","cid":99,"title":"Title","duration":123,
        "owner":{"name":"Owner"},"dimension":{"width":1920,"height":1080}}}
        """.trimIndent()

    @Test
    fun bilibiliResolveDurlSuccessHeadersAndViewCache() {
        handler = { req ->
            when {
                req.path!!.startsWith("/x/web-interface/view") -> json(biliViewOk)
                req.path!!.startsWith("/x/player/playurl") ->
                    json("""{"code":0,"data":{"durl":[{"url":"https://cdn.example/v.mp4"}]}}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val r = resolver()
        val url = "https://www.bilibili.com/video/BV1b7UQzYEkW?p=1"
        val video = runBlocking { r.resolve(url) }
        assertEquals(Site.BILIBILI, video.entry.site)
        assertEquals("BV1b7UQzYEkW", video.entry.vid)
        assertEquals("Title", video.entry.title)
        assertEquals(123L, video.entry.durationSecs)
        assertEquals("Owner", video.entry.uploader)
        assertEquals("https://cdn.example/v.mp4", video.videoUrl)
        assertNull(video.audioUrl)
        assertEquals(1920L, video.width)
        assertEquals(1080L, video.height)
        val headers = video.headerPairs().toMap()
        assertTrue(headers["User-Agent"]!!.contains("Mozilla/5.0"))
        assertTrue("CDN rejects Android UA", headers["User-Agent"]!!.contains("Windows NT"))
        assertEquals("https://www.bilibili.com", headers["Referer"])

        val viewReq = requests.first { it.path!!.startsWith("/x/web-interface/view") }
        assertEquals("api.bilibili.com", viewReq.getHeader("X-Orig-Host"))
        assertTrue(viewReq.getHeader("User-Agent")!!.contains("Mozilla/5.0"))
        assertEquals("https://www.bilibili.com", viewReq.getHeader("Referer"))
        assertEquals("https://www.bilibili.com", viewReq.getHeader("Origin"))
        assertEquals("application/json, text/plain, */*", viewReq.getHeader("Accept"))
        assertEquals("BV1b7UQzYEkW", queryValue(viewReq, "bvid"))
        val playReq = requests.first { it.path!!.startsWith("/x/player/playurl") }
        assertEquals("99", queryValue(playReq, "cid"))
        assertEquals("80", queryValue(playReq, "qn"))
        assertEquals("4048", queryValue(playReq, "fnval"))
        assertEquals("1", queryValue(playReq, "try_look"))

        // Resolving again hits the 60s view cache but still asks playurl for a fresh URL.
        runBlocking { r.resolve(url) }
        assertEquals(1, requests.count { it.path!!.startsWith("/x/web-interface/view") })
        assertEquals(2, requests.count { it.path!!.startsWith("/x/player/playurl") })
    }

    @Test
    fun bilibiliResolveAvDashFallbacksAndAudioSelection() {
        handler = { req ->
            when {
                req.path!!.startsWith("/x/web-interface/view") ->
                    json("""{"code":0,"data":{"pages":[{"cid":555}]}}""")
                req.path!!.startsWith("/x/player/playurl") -> {
                    val q = req.requestUrl!!.queryParameter("qn")
                    val fnval = req.requestUrl!!.queryParameter("fnval")
                    if (fnval == "4048") {
                        MockResponse().setResponseCode(500)
                    } else if (q == "64" && fnval == "0") {
                        MockResponse().setResponseCode(500)
                    } else if (q == "32") {
                        json("""{"code":1}""")
                    } else {
                        json(
                            """
                            {"code":0,"data":{"dash":{
                              "video":[
                                {"id":64,"codecs":"hev1.1.6.L120.90","baseUrl":"https://cdn/high-hev.mp4"},
                                {"id":32,"codecs":"hev1","base_url":"https://cdn/hev.mp4"},
                                {"id":16,"codecs":"avc1.4d401f","base_url":"https://cdn/low.mp4"},
                                {"id":32,"codecs":"avc1.4d401e","width":852,"height":480,"frameRate":"24.000","baseUrl":"https://cdn/avc32.mp4"}
                              ],
                              "audio":[
                                {"id":30280,"bandwidth":1000,"baseUrl":"https://cdn/a1.m4a"},
                                {"id":30232,"bandwidth":2000,"base_url":"https://cdn/a2.m4a"}
                              ]
                            }}}
                            """.trimIndent(),
                        )
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        val video = runBlocking { resolver().resolve("https://www.bilibili.com/video/av123") }
        assertEquals("av123", video.entry.vid)
        assertEquals("untitled", video.entry.title)
        assertEquals(0L, video.entry.durationSecs)
        assertEquals("", video.entry.uploader)
        assertEquals("https://cdn/avc32.mp4", video.videoUrl)
        assertEquals("https://cdn/a2.m4a", video.audioUrl)
        assertEquals(852L, video.width)
        assertEquals(480L, video.height)
        assertEquals(24.0, video.fps, 0.0001)
        val viewReq = requests.first { it.path!!.startsWith("/x/web-interface/view") }
        assertEquals("123", queryValue(viewReq, "aid"))
        val playRequests = requests.filter { it.path!!.startsWith("/x/player/playurl") }
        assertEquals(4, playRequests.size)
        assertTrue(playRequests[3].path!!.contains("avid=123"))
        assertEquals("16", playRequests[3].path!!.substringAfter("fnval=").substringBefore("&"))
    }

    @Test
    fun bilibiliResolvePrefers1080pAvcDashAndParsesFps() {
        handler = { req ->
            when {
                req.path!!.startsWith("/x/web-interface/view") ->
                    json(
                        """
                        {"code":0,"data":{"bvid":"BV1b7UQzYEkW","cid":99,"title":"1080p","duration":500,
                        "owner":{"name":"Owner"},"dimension":{"width":2560,"height":1440}}}
                        """.trimIndent(),
                    )
                req.path!!.startsWith("/x/player/playurl") ->
                    json(
                        """
                        {"code":0,"data":{"dash":{
                          "video":[
                            {"id":80,"codecs":"hev1.1.6.L150.90","width":1920,"height":1080,"frameRate":"30.000","baseUrl":"https://cdn/1080-hev.mp4"},
                            {"id":80,"codecs":"avc1.640032","width":1920,"height":1080,"frameRate":"30.000","baseUrl":"https://cdn/1080-avc.mp4"},
                            {"id":64,"codecs":"avc1.640028","width":1280,"height":720,"frameRate":"30.000","baseUrl":"https://cdn/720-avc.mp4"},
                            {"id":32,"codecs":"avc1.64001F","width":852,"height":480,"frameRate":"30.000","baseUrl":"https://cdn/480-avc.mp4"}
                          ],
                          "audio":[
                            {"id":30216,"bandwidth":44927,"baseUrl":"https://cdn/a-low.m4a"},
                            {"id":30280,"bandwidth":194847,"base_url":"https://cdn/a-best.m4a"}
                          ]
                        }}}
                        """.trimIndent(),
                    )
                else -> MockResponse().setResponseCode(404)
            }
        }
        val video = runBlocking { resolver().resolve("https://www.bilibili.com/video/BV1b7UQzYEkW") }
        assertEquals("https://cdn/1080-avc.mp4", video.videoUrl)
        assertEquals("https://cdn/a-best.m4a", video.audioUrl)
        assertEquals(1920L, video.width)
        assertEquals(1080L, video.height)
        assertEquals(30.0, video.fps, 0.0001)
        val playReq = requests.single { it.path!!.startsWith("/x/player/playurl") }
        assertEquals("80", queryValue(playReq, "qn"))
        assertEquals("4048", queryValue(playReq, "fnval"))
        assertEquals("1", queryValue(playReq, "try_look"))
        assertEquals("1", queryValue(playReq, "fourk"))
        assertEquals("pc", queryValue(playReq, "platform"))
    }

    @Test
    fun bilibiliResolveFallsBackToHtml5DurlWhenDashFails() {
        handler = { req ->
            when {
                req.path!!.startsWith("/x/web-interface/view") -> json(biliViewOk)
                req.path!!.startsWith("/x/player/playurl") -> {
                    val fnval = req.requestUrl!!.queryParameter("fnval")
                    if (fnval == "4048") {
                        json("""{"code":-1}""")
                    } else {
                        json("""{"code":0,"data":{"durl":[{"url":"https://cdn/720p.mp4"}]}}""")
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        val video = runBlocking { resolver().resolve("https://www.bilibili.com/video/BV1b7UQzYEkW") }
        assertEquals("https://cdn/720p.mp4", video.videoUrl)
        assertNull(video.audioUrl)
        val playRequests = requests.filter { it.path!!.startsWith("/x/player/playurl") }
        assertEquals(2, playRequests.size)
        assertEquals("0", queryValue(playRequests[1], "fnval"))
        assertEquals("html5", queryValue(playRequests[1], "platform"))
    }

    @Test
    fun bilibiliResolveErrorMatrix() {
        fun playableHandler(viewBody: String) {
            handler = { req ->
                when {
                    req.path!!.startsWith("/x/web-interface/view") -> json(viewBody)
                    else -> json("""{"code":-1}""")
                }
            }
        }
        val url = "https://www.bilibili.com/video/BV1b7UQzYEkW"

        handler = { MockResponse().setResponseCode(500) }
        expectError(RemoteErrorKind.NETWORK, "bilibili http 500") { runBlocking { resolver().resolve(url) } }

        playableHandler("not-json")
        expectError(RemoteErrorKind.NETWORK, "bad bilibili response") { runBlocking { resolver().resolve(url) } }

        for (code in listOf(-404, 62002, 62004, 62012)) {
            playableHandler("""{"code":$code}""")
            expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "video unavailable") { runBlocking { resolver().resolve(url) } }
        }
        for (code in listOf(-403, 62006)) {
            playableHandler("""{"code":$code}""")
            expectError(RemoteErrorKind.REGION_OR_AGE, "region restricted") { runBlocking { resolver().resolve(url) } }
        }
        for (code in listOf(-400, 404)) {
            playableHandler("""{"code":$code}""")
            expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "bad request") { runBlocking { resolver().resolve(url) } }
        }
        playableHandler("""{"code":7}""")
        expectError(RemoteErrorKind.NETWORK, "bilibili code 7") { runBlocking { resolver().resolve(url) } }

        playableHandler("""{"code":0}""")
        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "no data") { runBlocking { resolver().resolve(url) } }

        playableHandler("""{"code":0,"data":{"title":"No cid"}}""")
        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "no cid") { runBlocking { resolver().resolve(url) } }

        playableHandler("""{"code":0,"data":{"cid":1,"pages":[]}}""")
        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "no playable format") { runBlocking { resolver().resolve(url) } }

        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "unsupported url") {
            runBlocking { resolver().resolve("https://example.com/video/BV1b7UQzYEkW") }
        }

        handler = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START) }
        expectError(RemoteErrorKind.NETWORK) { runBlocking { resolver().resolve(url) } }
    }

    @Test
    fun bilibiliShortLinkResolutionCachesAndFailures() {
        handler = { req ->
            when {
                req.path!!.startsWith("/HU9UMMy") ->
                    MockResponse().setResponseCode(302).addHeader("Location", "/video/BV1b7UQzYEkW?p=1")
                req.path!!.startsWith("/x/web-interface/view") -> json(biliViewOk)
                req.path!!.startsWith("/x/player/playurl") ->
                    json("""{"code":0,"data":{"durl":[{"url":"https://cdn/short.mp4"}]}}""")
                else -> MockResponse().setResponseCode(404)
            }
        }
        val r = resolver(limit = 1)
        val short = "https://b23.tv/HU9UMMy"
        val video = runBlocking { r.resolve(short) }
        assertEquals("BV1b7UQzYEkW", video.entry.vid)
        assertEquals("https://cdn/short.mp4", video.videoUrl)
        assertEquals(1, requests.count { it.path!!.startsWith("/HU9UMMy") })
        runBlocking { r.resolve(short) }
        assertEquals(1, requests.count { it.path!!.startsWith("/HU9UMMy") })

        handler = { MockResponse().setResponseCode(200).setBody("ok") }
        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "invalid bilibili url") {
            runBlocking { resolver().resolve("https://b23.tv/link") }
        }
        expectError(RemoteErrorKind.NETWORK, "short link resolve failed") {
            runBlocking { throwingResolver().resolve("https://b23.tv/link") }
        }
    }

    @Test
    fun directBilibiliVidExtractionAndCanonicalHelpers() {
        assertEquals("BV1b7UQzYEkW", extractDirectBiliVid("https://www.bilibili.com/video/BV1b7UQzYEkW?p=1"))
        assertEquals("av123", extractDirectBiliVid("https://www.bilibili.com/video/av123"))
        assertEquals("av456", extractDirectBiliVid("https://www.bilibili.com/video?aid=456"))
        assertEquals("BVraw123456", extractDirectBiliVid("  BVraw123456  "))
        assertEquals("av789", extractDirectBiliVid("av789"))
        assertNull(extractDirectBiliVid("https://example.com/video"))
        assertEquals("BV1b7UQzYEkW", canonicalBiliVidFrom("https://b23.tv/x") { "https://www.bilibili.com/video/BV1b7UQzYEkW" })
        assertNull(canonicalBiliVidFrom("https://b23.tv/x") { "https://example.com/none" })
        assertNull(canonicalBiliVidFrom("https://b23.tv/x") { null })
    }

    @Test
    fun youtubeResolveMergesAudioAndParsesHeaders() {
        var seenBody = ""
        handler = { req ->
            if (req.path!!.startsWith("/youtubei/v1/player")) {
                seenBody = req.body.readUtf8()
                json(
                    """
                    {
                      "playabilityStatus":{"status":"OK"},
                      "videoDetails":{"title":"YT Title","lengthSeconds":"212","author":"Author"},
                      "streamingData":{
                        "formats":["ignored",{"url":"https://cdn/ignored.mp4","mimeType":"video/mp4","height":720,"fps":"30","protocol":"m3u8"}],
                        "adaptiveFormats":[
                          {"url":"https://cdn/manifest.m3u8","mimeType":"video/mp4","height":1080,"protocol":"m3u8"},
                          {"mimeType":"video/mp4","height":1080},
                          {"url":"https://cdn/v720.mp4","mimeType":"video/mp4","height":720,"fps":"29.97","mimeType":"video/mp4"},
                          {"url":"https://cdn/v1080.mp4","mimeType":"video/mp4","height":1080,"fps":"60","mimeType":"video/mp4"},
                          {"url":"https://cdn/a128.webm","mimeType":"audio/webm","bitrate":"128000","audioCodec":"none"},
                          {"url":"https://cdn/a192.m4a","mimeType":"audio/mp4","bitrate":"192000","audioCodec":"opus","http_headers":"{\"X-Audio\":\"yes\",\"Count\":2,\"Skip\":null}"}
                        ]
                      }
                    }
                    """.trimIndent(),
                )
            } else {
                MockResponse().setResponseCode(404)
            }
        }
        val video = runBlocking { resolver().resolve("https://youtu.be/abcdefghijk") }
        assertTrue(seenBody.contains("\"videoId\":\"abcdefghijk\""))
        assertTrue(seenBody.contains("\"clientName\":\"VISIONOS\""))
        assertEquals("abcdefghijk", video.entry.vid)
        assertEquals("YT Title", video.entry.title)
        assertEquals(212L, video.entry.durationSecs)
        assertEquals("Author", video.entry.uploader)
        assertEquals("https://cdn/v720.mp4", video.videoUrl)
        assertEquals("https://cdn/a192.m4a", video.audioUrl)
        assertEquals(29.97, video.fps, 0.0001)
        assertEquals(720L, video.height)
        assertEquals(0L, video.width)
        val h = video.headerPairs().toMap()
        assertEquals("yes", h["X-Audio"])
        assertEquals("2", h["Count"])
        val post = requests.first { it.method == "POST" }
        assertEquals("www.youtube.com", post.getHeader("X-Orig-Host"))
        assertTrue(post.getHeader("User-Agent")!!.contains("Mozilla/5.0"))
        assertEquals("en-US,en;q=0.9", post.getHeader("Accept-Language"))
        assertEquals("101", post.getHeader("X-Youtube-Client-Name"))
        assertEquals("1.02", post.getHeader("X-Youtube-Client-Version"))
        assertTrue(seenBody.contains("\"html5Preference\":\"HTML5_PREF_WANTS\""))
    }

    @Test
    fun youtubeResolveSelectionHeadersAndPlayabilityErrors() {
        fun handlerFor(
            status: String,
            reason: String,
            formats: String,
        ) {
            handler = { req ->
                if (req.path!!.startsWith("/youtubei/v1/player")) {
                    json(
                        """
                        {"playabilityStatus":{"status":"$status","reason":"$reason"},
                         "streamingData":{"formats":[$formats],"adaptiveFormats":[]}}
                        """.trimIndent(),
                    )
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }
        val url = "https://www.youtube.com/watch?v=abcdefghijk"

        // Preferred <=480 picks the tallest eligible, and explicit audioCodec avoids audio merge.
        handler =
            {
                json(
                    """
                    {"playabilityStatus":{"status":"OK"},
                     "streamingData":{"formats":[
                       {"url":"https://cdn/480.mp4","mimeType":"video/mp4","height":480,"audioCodec":"mp4a","http_headers":"{\"User-Agent\":\"VUA\",\"Empty\":null}"},
                       {"url":"https://cdn/240.mp4","mimeType":"video/mp4","height":240,"audioCodec":"mp4a"},
                       {"url":"https://cdn/1080.mp4","mimeType":"video/mp4","height":1080,"audioCodec":"mp4a"}
                     ],"adaptiveFormats":[]}}
                    """.trimIndent(),
                )
            }
        var video = runBlocking { resolver().resolve(url) }
        assertEquals("https://cdn/480.mp4", video.videoUrl)
        assertNull(video.audioUrl)
        assertEquals("VUA", video.headerPairs().toMap()["User-Agent"])
        assertEquals("untitled", video.entry.title)

        // Above 480 picks the smallest height; CRLF header string parsed.
        handler =
            {
                json(
                    """
                    {"playabilityStatus":{"status":"OK"},
                     "streamingData":{"formats":[
                       {"url":"https://cdn/1080.mp4","mimeType":"video/mp4","height":1080,"audioCodec":"avc1"},
                       {"url":"https://cdn/720.mp4","mimeType":"video/mp4","height":720,"audioCodec":"avc1","httpHeaders":"User-Agent: CRLF\r\nX-Test: yes\r\nBadLine\r\n: empty"}
                     ],"adaptiveFormats":[]}}
                    """.trimIndent(),
                )
            }
        video = runBlocking { resolver().resolve(url) }
        assertEquals("https://cdn/720.mp4", video.videoUrl)
        assertEquals(mapOf("User-Agent" to "CRLF", "X-Test" to "yes"), video.headerPairs().toMap())

        handlerFor("ERROR", "country blocked", "{\"url\":\"u\",\"mimeType\":\"video/mp4\"}")
        expectError(RemoteErrorKind.REGION_OR_AGE, "region/age") { runBlocking { resolver().resolve(url) } }

        handlerFor("LOGIN_REQUIRED", "Sign in to confirm your age", "{\"url\":\"u\",\"mimeType\":\"video/mp4\"}")
        expectError(RemoteErrorKind.REGION_OR_AGE, "region/age") { runBlocking { resolver().resolve(url) } }

        handlerFor("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot", "{\"url\":\"u\",\"mimeType\":\"video/mp4\"}")
        expectError(RemoteErrorKind.VERIFICATION_REQUIRED, "verification") { runBlocking { resolver().resolve(url) } }

        handlerFor("UNPLAYABLE", "private video", "{\"url\":\"u\",\"mimeType\":\"video/mp4\"}")
        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "private video") { runBlocking { resolver().resolve(url) } }

        handlerFor("OK", "", "")
        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "no formats") { runBlocking { resolver().resolve(url) } }

        handlerFor("OK", "", "{\"url\":\"u\",\"mimeType\":\"video/mp4\",\"protocol\":\"m3u8\"}")
        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "no usable formats") { runBlocking { resolver().resolve(url) } }

        handlerFor("OK", "", "{\"url\":\"https://cdn/a.m4a\",\"mimeType\":\"audio/mp4\"}")
        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "no video formats") { runBlocking { resolver().resolve(url) } }

        handler = { json("not-json") }
        expectError(RemoteErrorKind.NETWORK, "bad youtube response") { runBlocking { resolver().resolve(url) } }

        handler = { MockResponse().setResponseCode(503) }
        expectError(RemoteErrorKind.NETWORK, "youtube http 503") { runBlocking { resolver().resolve(url) } }

        expectError(RemoteErrorKind.VIDEO_UNAVAILABLE, "invalid youtube url") {
            runBlocking { resolver().resolve("https://www.youtube.com/watch") }
        }
    }

    @Test
    fun bilibiliSearchExtractsEntriesAndFallsBack() {
        var primaryCalled = 0
        var allCalled = 0
        handler = { req ->
            when {
                req.path!!.startsWith("/x/web-interface/search/type") -> {
                    primaryCalled++
                    json(
                        """
                        {"code":0,"data":{"result":[
                          "not-an-object",
                          {"type":"video","bvid":"BV1234567890","title":"A &amp; B <b>x</b>","duration":"1:02:03","author":"Auth"},
                          {"type":"video","aid":77,"title":"NoBV"},
                          {"type":"other","result_type":"video","data":[{"bvid":"BV2234567890","title":"Nested"}]},
                          {"type":"video","title":"skipped"}
                        ]}}
                        """.trimIndent(),
                    )
                }
                req.path!!.startsWith("/x/web-interface/search/all/v2") -> {
                    allCalled++
                    json(
                        """
                        {"code":0,"data":{"result":[
                          {"result_type":"video","data":[
                            {"bvid":"BV3234567890","title":"Fallback","duration":"bad:xx","author":"AU"}
                          ]}
                        ]}}
                        """.trimIndent(),
                    )
                }
                else -> MockResponse().setResponseCode(500)
            }
        }
        val r = resolver(limit = 1)
        var list = runBlocking { r.search(Site.BILIBILI, "测试 query", 2) }
        assertEquals(2, list.size)
        assertEquals("BV1234567890", list[0].vid)
        assertEquals("A & B x", list[0].title)
        assertEquals(3723L, list[0].durationSecs)
        assertEquals("Auth", list[0].uploader)
        assertEquals("av77", list[1].vid)
        assertEquals("NoBV", list[1].title)
        assertEquals(0L, list[1].durationSecs)
        assertEquals("", list[1].uploader)
        val primary = requests.first { it.path!!.startsWith("/x/web-interface/search/type") }
        assertEquals("测试 query", queryValue(primary, "keyword"))
        assertEquals("2", queryValue(primary, "page_size"))
        assertEquals(0, allCalled)

        primaryCalled = 0
        requests.clear()
        handler = { req ->
            when {
                req.path!!.startsWith("/x/web-interface/search/type") -> {
                    primaryCalled++
                    MockResponse().setResponseCode(500)
                }
                req.path!!.startsWith("/x/web-interface/search/all/v2") -> {
                    allCalled++
                    json(
                        """
                        {"code":0,"data":{"result":[
                          {"result_type":"video","data":[
                            {"bvid":"BV3234567890","title":"Fallback","duration":"bad:xx","author":"AU"}
                          ]}
                        ]}}
                        """.trimIndent(),
                    )
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        list = runBlocking { resolver().search(Site.BILIBILI, "fallback", 0) }
        assertEquals(1, primaryCalled)
        assertEquals(1, allCalled)
        assertEquals(1, list.size)
        assertEquals("BV3234567890", list.single().vid)
        assertEquals("Fallback", list.single().title)
        assertEquals(0L, list.single().durationSecs)
        assertEquals("AU", list.single().uploader)
        val allReq = requests.first { it.path!!.startsWith("/x/web-interface/search/all/v2") }
        assertEquals("1", queryValue(allReq, "page"))
        val primaryReq = requests.first { it.path!!.startsWith("/x/web-interface/search/type") }
        assertEquals("1", queryValue(primaryReq, "page_size"))

        // Both endpoints return unusable responses -> empty list.
        handler = { json("""{"code":1}""") }
        assertTrue(runBlocking { resolver().search(Site.BILIBILI, "none", 5) }.isEmpty())

        // Transport exception on both attempts surfaces as NETWORK.
        expectError(RemoteErrorKind.NETWORK, "bilibili search failed") {
            runBlocking { throwingResolver().search(Site.BILIBILI, "boom", 5) }
        }
    }

    @Test
    fun youtubeSearchWalksNestedRenderersAndHandlesErrors() {
        var body = ""
        handler = { req ->
            body = req.body.readUtf8()
            json(
                """
                {
                  "contents":[
                    "primitive",
                    {"videoRenderer":{"videoId":"vid000001","title":{"runs":[{"text":"First"}]},
                      "lengthText":"3:05","ownerText":{"runs":[{"text":"Owner1"}]}}},
                    {"nested":{"videoRenderer":{"videoId":"vid000002","title":"Plain Title",
                      "longBylineText":{"runs":[{"text":"Owner2"}]}}}},
                    {"videoRenderer":{"title":{"runs":[{"text":"No id"}]}}},
                    {"videoRenderer":{"videoId":"vid000003","title":{"runs":[{"text":"Third"}]},
                      "ownerText":{"runs":[{"text":"Owner3"}]}}}
                  ]
                }
                """.trimIndent(),
            )
        }
        val list = runBlocking { resolver().search(Site.YOUTUBE, "query", 2) }
        assertEquals(2, list.size)
        assertEquals("vid000001", list[0].vid)
        assertEquals("First", list[0].title)
        assertEquals(185L, list[0].durationSecs)
        assertEquals("Owner1", list[0].uploader)
        assertEquals("vid000002", list[1].vid)
        assertEquals("Plain Title", list[1].title)
        assertEquals("Owner2", list[1].uploader)
        assertEquals(0L, list[1].durationSecs)
        assertTrue(body.contains("\"query\":\"query\""))
        val post = requests.first()
        assertEquals("POST", post.method)
        assertEquals("www.youtube.com", post.getHeader("X-Orig-Host"))

        // Renderer without title/uploader defaults, then limit stop.
        handler =
            {
                json(
                    """
                    {"videoRenderer":{"videoId":"vid000004","title":{"runs":[]}}}
                    """.trimIndent(),
                )
            }
        val defaulted = runBlocking { resolver().search(Site.YOUTUBE, "q", 5) }
        assertEquals("untitled", defaulted.single().title)
        assertEquals("", defaulted.single().uploader)

        handler = { MockResponse().setResponseCode(500) }
        expectError(RemoteErrorKind.NETWORK, "youtube search http 500") {
            runBlocking { resolver().search(Site.YOUTUBE, "q", 1) }
        }
        handler = { json("not json") }
        expectError(RemoteErrorKind.NETWORK, "bad search response") {
            runBlocking { resolver().search(Site.YOUTUBE, "q", 1) }
        }
    }

    @Test
    fun youtubeResolveRetriesWithVisitorDataOnBotCheck() {
        var playerCalls = 0
        var visitorCalls = 0
        val bodies = ArrayList<String>()
        handler = { req ->
            when {
                req.path!!.startsWith("/youtubei/v1/visitor_id") -> {
                    visitorCalls++
                    json("""{"responseContext":{"visitorData":"VISITOR123"}}""")
                }
                req.path!!.startsWith("/youtubei/v1/player") -> {
                    playerCalls++
                    val body = req.body.readUtf8()
                    bodies.add(body)
                    val vis = req.getHeader("X-Goog-Visitor-Id")
                    if (vis == "VISITOR123" && body.contains("VISITOR123")) {
                        json(
                            """
                            {"playabilityStatus":{"status":"OK"},
                             "videoDetails":{"title":"Bot Bypass","lengthSeconds":"10","author":"A"},
                             "streamingData":{"formats":[
                               {"url":"https://cdn/v480.mp4","mimeType":"video/mp4","height":480,"audioCodec":"mp4a"}
                             ],"adaptiveFormats":[]}}
                            """.trimIndent(),
                        )
                    } else {
                        json("""{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you’re not a bot"}}""")
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        val video = runBlocking { resolver().resolve("https://youtu.be/hjWq65eqlFg?si=abc") }
        assertEquals("https://cdn/v480.mp4", video.videoUrl)
        assertEquals("Bot Bypass", video.entry.title)
        assertEquals(2, playerCalls)
        assertEquals(1, visitorCalls)
        assertTrue(bodies[1].contains("\"visitorData\":\"VISITOR123\""))
        val secondPlayer = requests.filter { it.path!!.startsWith("/youtubei/v1/player") }[1]
        assertEquals("VISITOR123", secondPlayer.getHeader("X-Goog-Visitor-Id"))
    }

    @Test
    fun youtubeSearchSupportsAndroidVrCompactRenderer() {
        var body = ""
        handler = { req ->
            body = req.body.readUtf8()
            json(
                """
                {
                  "contents":[
                    {"compactVideoRenderer":{
                      "videoId":"vr000000001",
                      "title":{"runs":[{"text":"VR Compact"}]},
                      "lengthText":{"runs":[{"text":"50:20"}]},
                      "longBylineText":{"runs":[{"text":"VR Owner"}]}
                    }},
                    {"compactVideoRenderer":{
                      "videoId":"vr000000002",
                      "title":{"runs":[{"text":"VR Second"}]},
                      "shortBylineText":{"runs":[{"text":"Short Owner"}]},
                      "lengthText":"1:02"
                    }}
                  ]
                }
                """.trimIndent(),
            )
        }
        val list = runBlocking { resolver().search(Site.YOUTUBE, "vr query", 2) }
        assertEquals(2, list.size)
        assertEquals("vr000000001", list[0].vid)
        assertEquals("VR Compact", list[0].title)
        assertEquals(3020L, list[0].durationSecs)
        assertEquals("VR Owner", list[0].uploader)
        assertEquals("vr000000002", list[1].vid)
        assertEquals(62L, list[1].durationSecs)
        assertEquals("Short Owner", list[1].uploader)
        assertTrue(body.contains("\"clientName\":\"VISIONOS\""))
    }

    @Test
    fun relatedBilibiliBranchesAndLimits() {
        var handlerCalls = 0
        handler = { req ->
            handlerCalls++
            if (req.path!!.startsWith("/x/web-interface/archive/related") && queryValue(req, "aid") == "123") {
                json("""{"code":0,"data":[{"bvid":"BV1234567890","title":"AV","duration":9}]}""")
            } else {
                val items =
                    (1..13).joinToString(",") { i ->
                        """{"bvid":"BV12345678${i.toString().padStart(2, '0')}","title":"T$i","duration":$i,"owner":{"name":"U$i"}}"""
                    }
                json("""{"code":0,"data":[$items,"notobj",{"title":"no bvid"}]}""")
            }
        }
        val r = resolver()
        assertTrue(runBlocking { r.related(Site.YOUTUBE, "BV1234567890") }.isEmpty())
        assertEquals(0, handlerCalls)

        val related = runBlocking { r.related(Site.BILIBILI, "https://www.bilibili.com/video/BV1234567890") }
        assertEquals(12, related.size)
        assertEquals("T1", related[0].title)
        assertEquals("U1", related[0].uploader)
        assertEquals(1L, related[0].durationSecs)
        assertEquals("https://www.bilibili.com/video/BV1234567801", related[0].url)

        val byAv = runBlocking { r.related(Site.BILIBILI, "av123") }
        assertEquals(1, byAv.size)
        assertEquals("BV1234567890", byAv.single().vid)
        assertEquals("", byAv.single().uploader)
        assertEquals(9L, byAv.single().durationSecs)

        handler = { MockResponse().setResponseCode(404) }
        expectError(RemoteErrorKind.NETWORK, "related http 404") {
            runBlocking { resolver().related(Site.BILIBILI, "BV1234567890") }
        }
        handler = { json("bad") }
        expectError(RemoteErrorKind.NETWORK, "bad related response") {
            runBlocking { resolver().related(Site.BILIBILI, "BV1234567890") }
        }
        handler = { json("""{"code":1}""") }
        assertTrue(runBlocking { resolver().related(Site.BILIBILI, "BV1234567890") }.isEmpty())
        handler = { json("""{"code":0}""") }
        assertTrue(runBlocking { resolver().related(Site.BILIBILI, "BV1234567890") }.isEmpty())
    }

    @Test
    fun expandMultiBilibiliPagesAndFailureBranches() {
        handler = { req ->
            when {
                req.path!!.startsWith("/short") ->
                    MockResponse().setResponseCode(302).addHeader("Location", "/video/BV1b7UQzYEkW")
                req.path!!.startsWith("/x/web-interface/view") -> {
                    val bvid = queryValue(req, "bvid")
                    if (bvid == "BVbadjson0001") {
                        json("not json")
                    } else if (bvid == "BVnoauth00001") {
                        MockResponse().setResponseCode(500)
                    } else {
                        json(
                            """
                            {"code":0,"data":{"bvid":"$bvid","title":"Series","owner":{"name":"Up"},
                            "pages":[
                              {"page":1,"part":"One","duration":10},
                              {"page":2,"part":"","duration":20},
                              {"part":"NoPageNoDuration"}
                            ]}}
                            """.trimIndent(),
                        )
                    }
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        val r = resolver(limit = 1)
        assertNull(runBlocking { r.expandMulti("https://example.com/v") })
        val pages = runBlocking { r.expandMulti("https://www.bilibili.com/video/BV1b7UQzYEkW") }
        assertNotNull(pages)
        assertEquals(3, pages!!.size)
        assertEquals("Series - P1 One", pages[0].title)
        assertEquals("https://www.bilibili.com/video/BV1b7UQzYEkW?p=1", pages[0].url)
        assertEquals(10L, pages[0].durationSecs)
        assertEquals("Up", pages[0].uploader)
        assertEquals("Series", pages[1].title)
        assertEquals("https://www.bilibili.com/video/BV1b7UQzYEkW?p=2", pages[1].url)
        assertEquals("Series - P1 NoPageNoDuration", pages[2].title)
        assertEquals("https://www.bilibili.com/video/BV1b7UQzYEkW?p=1", pages[2].url)
        assertEquals(0L, pages[2].durationSecs)

        val shortPages = runBlocking { r.expandMulti("https://b23.tv/short") }
        assertEquals(3, shortPages!!.size)

        // Single page -> null; no pages -> null.
        handler = { json("""{"code":0,"data":{"pages":[{"page":1}]}}""") }
        assertNull(runBlocking { r.expandMulti("https://www.bilibili.com/video/BVsingle00001") })
        handler = { json("""{"code":0,"data":{}}""") }
        assertNull(runBlocking { r.expandMulti("https://www.bilibili.com/video/BVnopages0001") })

        handler = { json("not json") }
        assertNull(runBlocking { resolver(limit = 1).expandMulti("https://www.bilibili.com/video/BV1b7UQzYEkW") })
        handler = { MockResponse().setResponseCode(500) }
        assertNull(runBlocking { resolver(limit = 1).expandMulti("https://www.bilibili.com/video/BV1b7UQzYEkW") })
        handler = { json("""{"code":1}""") }
        assertNull(runBlocking { resolver(limit = 1).expandMulti("https://www.bilibili.com/video/BV1b7UQzYEkW") })
        handler = { json("""{"code":0}""") }
        assertNull(runBlocking { resolver(limit = 1).expandMulti("https://www.bilibili.com/video/BV1b7UQzYEkW") })
        handler = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START) }
        assertNull(runBlocking { resolver(limit = 1).expandMulti("https://www.bilibili.com/video/BV1b7UQzYEkW") })
        assertNull(runBlocking { resolver(limit = 1).expandMulti("https://b23.tv/shortfail") })
    }

    @Test
    fun expandMultiYouTubePlaylistBranches() {
        var bodies = ArrayList<String>()
        handler = { req ->
            if (req.path!!.startsWith("/youtubei/v1/browse")) {
                bodies.add(req.body.readUtf8())
                json(
                    """
                    {"contents":[
                      "primitive",
                      {"playlistVideoRenderer":{"videoId":"pl00000001","title":{"runs":[{"text":"P1"}]},"lengthText":"1:01"}},
                      {"nested":{"playlistVideoRenderer":{"videoId":"pl00000002","title":"Plain"}}},
                      {"playlistVideoRenderer":{"videoId":"pl00000001","title":{"runs":[{"text":"Dup"}]}}},
                      {"playlistVideoRenderer":{"title":{"runs":[{"text":"Missing id"}]}}}
                    ]}
                    """.trimIndent(),
                )
            } else {
                MockResponse().setResponseCode(404)
            }
        }
        val r = resolver()
        assertNull(runBlocking { r.expandMulti("https://www.youtube.com/watch?v=abcdefghijk") })
        val out = runBlocking { r.expandMulti("https://www.youtube.com/playlist?list=PL123") }
        assertEquals(2, out!!.size)
        assertEquals("P1", out[0].title)
        assertEquals(61L, out[0].durationSecs)
        assertEquals("", out[0].uploader)
        assertEquals("Plain", out[1].title)
        assertTrue(bodies.single().contains("\"browseId\":\"VLPL123\""))
        val explicit = runBlocking { r.expandMulti("https://www.youtube.com/playlist?list=VLxyz") }
        assertEquals(2, explicit!!.size)
        assertTrue(bodies[1].contains("\"browseId\":\"VLxyz\""))

        assertNull(runBlocking { r.expandMulti("https://www.youtube.com/playlist?list=!!") })

        // Only one unique entry -> null.
        handler = { json("""{"playlistVideoRenderer":{"videoId":"onlyone001","title":"Only"}}""") }
        assertNull(runBlocking { r.expandMulti("https://www.youtube.com/playlist?list=PL1") })

        handler = { MockResponse().setResponseCode(500) }
        assertNull(runBlocking { r.expandMulti("https://www.youtube.com/playlist?list=PL1") })
        handler = { json("bad") }
        assertNull(runBlocking { r.expandMulti("https://www.youtube.com/playlist?list=PL1") })
        handler = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START) }
        assertNull(runBlocking { r.expandMulti("https://www.youtube.com/playlist?list=PL1") })
    }

    @Test
    fun fetchSubtitlesSelectionAndVttToSrt() {
        val dir = Files.createTempDirectory("subs-test").toFile()
        try {
            handler = { req ->
                when {
                    req.path!!.startsWith("/youtubei/v1/player") ->
                        json(
                            """
                            {"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[
                              {"languageCode":"fr-FR","baseUrl":"https://www.youtube.com/api/timedtext?lang=fr"},
                              {"languageCode":"en-US","baseUrl":"https://www.youtube.com/api/timedtext?lang=en"},
                              {"languageCode":"zh-Hans","baseUrl":"https://www.youtube.com/api/timedtext?lang=zh"}
                            ]}}}
                            """.trimIndent(),
                        )
                    req.path!!.startsWith("/api/timedtext") -> {
                        val lang = queryValue(req, "lang")
                        if (lang == "fr") {
                            MockResponse().setResponseCode(200).setBody("")
                        } else {
                            json(
                                """
                                WEBVTT

                                00:00:01.000 --> 00:00:03.000 align:start position:0%
                                Hello <b>World</b>

                                00:00:04.500 --> 00:00:05.000
                                <i></i>

                                00:00:06.000 --> 00:00:07.000
                                Line one
                                Line two
                                """.trimIndent(),
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
            val r = resolver()
            assertTrue(runBlocking { r.fetchSubtitles("https://example.com/x", emptyList(), dir, "x") }.isEmpty())
            assertTrue(
                runBlocking { r.fetchSubtitles("https://www.bilibili.com/video/BV1b7UQzYEkW", emptyList(), dir, "x") }.isEmpty(),
            )
            assertTrue(runBlocking { r.fetchSubtitles("https://www.youtube.com/watch", emptyList(), dir, "x") }.isEmpty())

            val files = runBlocking { r.fetchSubtitles("https://www.youtube.com/watch?v=abcdefghijk", emptyList(), dir, "video") }
            assertEquals(1, files.size)
            assertEquals("video.srt", files.single().name)
            val srt = files.single().readText()
            assertEquals(
                """
                1
                00:00:01,000 --> 00:00:03,000
                Hello World

                2
                00:00:06,000 --> 00:00:07,000
                Line one
                Line two

                """.trimIndent() + "\n",
                srt,
            )
            val subReq = requests.first { it.path!!.startsWith("/api/timedtext") }
            assertEquals("www.youtube.com", subReq.getHeader("X-Orig-Host"))
            assertTrue(subReq.getHeader("Accept-Language")!!.contains("en-US"))
            assertEquals("en-US,en;q=0.9", subReq.getHeader("Accept-Language"))

            // Explicit language requests en-US via prefix matching.
            val enFiles = runBlocking { r.fetchSubtitles("https://www.youtube.com/watch?v=abcdefghijk", listOf("en"), dir, "en") }
            assertEquals(1, enFiles.size)
            // No matching language falls back to the first track, whose VTT is blank -> empty.
            val frFiles = runBlocking { r.fetchSubtitles("https://www.youtube.com/watch?v=abcdefghijk", listOf("fr"), dir, "fr") }
            assertTrue(frFiles.isEmpty())

            // Missing captions / missing baseUrl / bad JSON all yield empty.
            val emptyCases =
                listOf(
                    """{"captions":{}}""",
                    """{"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[{"languageCode":"en"}]}}}""",
                    "not json",
                )
            for (body in emptyCases) {
                handler = { json(body) }
                assertTrue(runBlocking { r.fetchSubtitles("https://www.youtube.com/watch?v=abcdefghijk", listOf("en"), dir, "x") }.isEmpty())
            }

            // HTTP non-200 or blank VTT for the chosen track.
            handler = { req ->
                if (req.path!!.startsWith("/youtubei/v1/player")) {
                    json(
                        """{"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[{"languageCode":"en","baseUrl":"https://www.youtube.com/t?x=1"}]}}}""",
                    )
                } else {
                    MockResponse().setResponseCode(500)
                }
            }
            assertTrue(runBlocking { r.fetchSubtitles("https://www.youtube.com/watch?v=abcdefghijk", listOf("en"), dir, "x") }.isEmpty())
            handler = { req ->
                if (req.path!!.startsWith("/youtubei/v1/player")) {
                    json(
                        """{"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[{"languageCode":"en","baseUrl":"https://www.youtube.com/t?x=1"}]}}}""",
                    )
                } else {
                    MockResponse().setResponseCode(200).setBody("   ")
                }
            }
            assertTrue(runBlocking { r.fetchSubtitles("https://www.youtube.com/watch?v=abcdefghijk", listOf("en"), dir, "x") }.isEmpty())

            handler = { MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START) }
            assertTrue(runBlocking { r.fetchSubtitles("https://www.youtube.com/watch?v=abcdefghijk", listOf("en"), dir, "x") }.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun versionAndSubtitlesToNestedDirectory() {
        val r = resolver(limit = 1)
        val version = r.version()
        assertEquals("kotlin-resolver", version.name)
        assertEquals("1.0", version.version)
        assertEquals("bilibili-public-api+youtube-innertube", version.backend)
        val root = Files.createTempDirectory("subs-nested").toFile()
        try {
            handler = { req ->
                if (req.path!!.startsWith("/youtubei/v1/player")) {
                    json(
                        """{"captions":{"playerCaptionsTracklistRenderer":{"captionTracks":[{"languageCode":"ja-JP","baseUrl":"https://www.youtube.com/api/timedtext?lang=ja"}]}}}""",
                    )
                } else {
                    json("WEBVTT\n\n00:01.000 --> 00:02.000\nこんにちは")
                }
            }
            val files = runBlocking { r.fetchSubtitles("https://www.youtube.com/watch?v=abcdefghijk", listOf("ja"), File(root, "a/b"), "s") }
            assertEquals(1, files.size)
            assertEquals("1\n00:01,000 --> 00:02,000\nこんにちは\n\n", files.single().readText())
            assertNotNull(files.single().parentFile)
        } finally {
            root.deleteRecursively()
        }
    }
}
