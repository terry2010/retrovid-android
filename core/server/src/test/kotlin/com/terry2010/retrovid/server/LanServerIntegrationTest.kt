package com.terry2010.retrovid.server

import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.model.CaptureResult
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.relay.ProxyMode
import com.terry2010.retrovid.relay.UpstreamTarget
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.TimeUnit

class LanServerIntegrationTest {
    private lateinit var root: File
    private lateinit var env: ServerTestEnv
    private lateinit var base: String
    private val client = OkHttpClient.Builder()
        .proxy(java.net.Proxy.NO_PROXY)
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(3, TimeUnit.SECONDS)
        .build()
    private lateinit var mediaFile: File
    private lateinit var upstream: MockWebServer

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    @Before
    fun setUp() = kotlinx.coroutines.runBlocking {
        root = Files.createTempDirectory("lan-it").toFile()
        env = ServerTestEnv(root)
        val media = File(root, "media").apply { mkdirs() }
        mediaFile = File(media, "Movie <1>.mp4")
        // Put moov before mdat for faststart direct-play detection
        mediaFile.writeBytes("0000moov0000mdat".toByteArray() + ByteArray(1000) { (it % 251).toByte() })
        val probe = ProbeSummary(
            durationSecs = 60.0, formatName = "mov,mp4,m4a", width = 640, height = 360,
            fps = 30.0, videoCodec = "h264", videoPixFmt = "yuv420p",
            audioStreams = listOf(com.terry2010.retrovid.engine.probe.AudioStreamInfo(0, 1, "aac", 2, "eng")),
        )
        val local = LibraryItem(
            id = 1, title = "Movie <1>", inputPath = mediaFile.absolutePath, inputProbe = probe,
            input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.MONO2D, durationSecs = 60.0,
        )
        val remote = LibraryItem(
            id = 2, title = "Online Video", remote = RemoteEntry(Site.BILIBILI, "BV1test", "https://www.bilibili.com/video/BV1test", "Online Video", 20, "UP"),
            input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.MONO2D, durationSecs = 20.0,
        )
        env.items = listOf(local, remote)
        env.quickTerms = listOf("anime", "music & more")
        env.supervisor.onSpawn = { spec, _ ->
            val output = spec.args.lastOrNull()
            if (output != null && output.endsWith("index.m3u8")) {
                val dir = File(output).parentFile
                dir.mkdirs()
                File(dir, "index.m3u8").writeText(
                    "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:0\n" +
                        "#EXT-X-PLAYLIST-TYPE:EVENT\n#EXTINF:4.0,\nseg00000.ts\n",
                )
                File(dir, "seg00000.ts").writeBytes(ByteArray(188) { 7 })
            }
        }
        val port = freePort()
        val res = env.engine.start(port, "127.0.0.1")
        assertTrue("engine start: $res", res is StartServerResult.Ok)
        val actual = (res as StartServerResult.Ok).port
        base = "http://127.0.0.1:$actual"
        upstream = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        try {
            env.engine.stop()
        } catch (_: Exception) {
        }
        try {
            upstream.shutdown()
        } catch (_: Exception) {
        }
        root.deleteRecursively()
    }

    private fun get(path: String, ua: String? = null, headers: Map<String, String> = emptyMap()): okhttp3.Response {
        val b = Request.Builder().url(base + path)
        if (ua != null) b.header("User-Agent", ua)
        for ((k, v) in headers) b.header(k, v)
        return client.newCall(b.build()).execute()
    }

    @Test
    fun healthIndexPagesAndDeviceRouting() {
        env.subtitleVtt = null
        get("/healthz").use { r ->
            assertEquals(200, r.code)
            assertEquals("ok", r.body!!.string())
        }
        get("/", ua = "Mozilla/5.0 Nintendo 3DS").use { r ->
            assertEquals(200, r.code)
            val body = r.body!!.string()
            assertTrue(body.contains("Movie &lt;1&gt;"))
            assertTrue(body.contains("Online"))
            assertTrue(body.contains("/online/youtube"))
            assertFalse(body.contains("Movie <1>"))
        }
        get("/psp").use { r ->
            assertEquals(200, r.code)
            val body = r.body!!.string()
            assertFalse(body.contains(">Online<"))
        }
        get("/bogus").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("unknown device path"))
        }
        get("/player/1", ua = "Mozilla/5.0 Chrome").use { r ->
            assertEquals(200, r.code)
            val body = r.body!!.string()
            assertTrue(body.contains("/file/1?src=input"))
            assertTrue(body.contains("width:100%"))
            assertTrue(body.contains("substatus"))
        }
        get("/player/1", ua = "Mozilla/5.0 Nintendo 3DS").use { r ->
            val body = r.body!!.string()
            assertTrue("N3DS always HLS", body.contains("/live/1/3ds/index.m3u8"))
            assertTrue(body.contains("/livestat/1/3ds"))
            assertTrue(body.contains("/jumpbar/1/3ds"))
        }
        get("/player/2", ua = "Mozilla/5.0 Chrome").use { r ->
            val body = r.body!!.string()
            assertTrue(body.contains("/live/2/pc/index.m3u8"))
            assertTrue(body.contains("transcoding"))
        }
        get("/player/999").use { r -> assertEquals(404, r.code) }
        get("/player/1?seg=3", ua = "Mozilla/5.0 Nintendo 3DS").use { r ->
            assertTrue(r.body!!.string().contains("index.m3u8?seg=3"))
        }
    }

    @Test
    fun fileRangeHead416AndContentType() {
        val expected = mediaFile.readBytes()
        get("/file/1?src=input").use { r ->
            assertEquals(200, r.code)
            assertArrayEquals(expected, r.body!!.bytes())
            assertEquals("no-cache", r.header("Cache-Control"))
            assertEquals("bytes", r.header("Accept-Ranges"))
            assertTrue(r.header("Content-Type")!!.startsWith("video/mp4"))
            assertEquals(expected.size.toLong().toString(), r.header("Content-Length"))
        }
        get("/file/1?src=input", headers = mapOf("Range" to "bytes=0-9")).use { r ->
            assertEquals(206, r.code)
            assertArrayEquals(expected.copyOfRange(0, 10), r.body!!.bytes())
            assertEquals("bytes 0-9/${expected.size}", r.header("Content-Range"))
            assertEquals("10", r.header("Content-Length"))
        }
        get("/file/1?src=input", headers = mapOf("Range" to "bytes=100-")).use { r ->
            assertEquals(206, r.code)
            assertArrayEquals(expected.copyOfRange(100, expected.size), r.body!!.bytes())
            assertEquals("bytes 100-${expected.size - 1}/${expected.size}", r.header("Content-Range"))
        }
        client.newCall(Request.Builder().url("$base/file/1?src=input").head().build()).execute().use { r ->
            assertEquals(200, r.code)
            assertEquals("0", r.body!!.string().length.toString().let { if (r.body!!.contentLength() == 0L) "0" else it })
            assertEquals(expected.size.toLong(), r.header("Content-Length")!!.toLong())
        }
        get("/file/1?src=input", headers = mapOf("Range" to "bytes=999999-")).use { r ->
            assertEquals(416, r.code)
        }
        get("/file/1?src=input", headers = mapOf("Range" to "bytes=abc")).use { r ->
            assertEquals(416, r.code)
        }
        get("/file/2").use { r -> assertEquals(404, r.code) }
        get("/vod/1/3ds").use { r -> assertEquals(200, r.code) }
        get("/vodstatus/1/pc").use { r -> assertEquals("1", r.body!!.string()) }
    }

    @Test
    fun liveSessionPlaylistSegmentJumpbarSubtitleAndDiag() {
        get("/live/1/3ds/index.m3u8").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.header("Content-Type")!!.contains("mpegurl"))
            assertEquals("no-cache, no-store", r.header("Cache-Control"))
            val body = r.body!!.string()
            assertTrue(body.contains("#EXT-X-MEDIA-SEQUENCE:0"))
            assertTrue(body.contains("#EXT-X-PLAYLIST-TYPE:VOD"))
            assertTrue(body.contains("#EXT-X-ENDLIST"))
            // fallback probe audio codec etc
        }
        get("/live/1/3ds/index.m3u8?seg=2").use { r ->
            assertEquals(200, r.code)
            val body = r.body!!.string()
            assertTrue(body.contains("#EXT-X-MEDIA-SEQUENCE:2"))
            assertFalse(body.contains("seg00000.ts"))
        }
        get("/live/1/3ds/seg00000.ts").use { r ->
            assertEquals(200, r.code)
            assertEquals(188, r.body!!.bytes().size)
            assertTrue(r.header("Content-Type")!!.contains("video/mp2t"))
            assertEquals("no-cache", r.header("Cache-Control"))
        }
        get("/live/1/3ds/seg00000.ts.tmp").use { r -> assertEquals(404, r.code) }
        get("/live/1/3ds/bad..x.ts").use { r -> assertEquals(404, r.code) }
        get("/live/1/3ds/seg99999.ts").use { r -> assertEquals(503, r.code) } // wait timeout (800ms)
        get("/jumpbar/1/3ds").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.body!!.string().contains("jumpTo("))
        }
        get("/livestat/1/3ds").use { r ->
            assertEquals(200, r.code)
            val parts = r.body!!.string().split("|")
            assertEquals(4, parts.size)
            assertEquals("0", parts[1])
            assertEquals("60", parts[3])
        }
        env.subtitleVtt = "WEBVTT\n\n1\n00:00:01.000 --> 00:00:02.000\nhi\n"
        get("/sub/1").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.header("Content-Type")!!.contains("text/vtt"))
            assertEquals("no-cache", r.header("Cache-Control"))
            assertTrue(r.body!!.string().startsWith("WEBVTT"))
        }
        get("/substatus/1").use { r -> assertEquals("1", r.body!!.string()) }
        get("/sub/2").use { r -> assertEquals(404, r.code) }
        env.subtitleVtt = null
        get("/substatus/2").use { r -> assertEquals("0", r.body!!.string()) }

        // Remote entry: resolves via mock resolver and uses loopback bridge URL in spawn args
        get("/live/2/3ds/index.m3u8").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.body!!.string().contains("#EXT-X-ENDLIST"))
        }
        val remoteArgs = env.supervisor.spawned.last().first.args
        assertTrue(remoteArgs.any { it.startsWith("http://127.0.0.1:8741/relay/up/") })
        assertFalse(remoteArgs.contains("-headers"))

        // Diagnostics page/beacon & sanitization
        get("/diag").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.body!!.string().contains("/diag/log?m="))
        }
        val longMsg = "ab\u0001cd" + "x".repeat(600)
        get("/diag/log?m=" + java.net.URLEncoder.encode(longMsg, "UTF-8")).use { r ->
            assertEquals(200, r.code)
        }
        val beacon = env.logs.last { it.startsWith("[3DS-DIAG]") }
        assertEquals("[3DS-DIAG] " + "abcd" + "x".repeat(508), beacon)
        // control chars removed, truncated to 512 body chars
        assertFalse(beacon.contains("\u0001"))
        assertEquals("[3DS-DIAG] ".length + 512, beacon.length)
        env.diagnostics = false
        get("/diag").use { r -> assertEquals(404, r.code) }
        get("/diag/log?m=x").use { r -> assertEquals(404, r.code) }
    }

    @Test
    fun onlineSiteSearchEnqueue303RelatedAndMissingResolver() {
        get("/online/bilibili").use { r ->
            assertEquals(200, r.code)
            val body = r.body!!.string()
            assertTrue(body.contains("Online") || body.contains("bilibili"))
            assertTrue(body.contains("action=\"/online/bilibili/search\""))
            assertTrue(body.contains("anime"))
            assertTrue(body.contains("music &amp; more"))
            assertTrue(body.contains("Online Video"))
            assertTrue(body.contains("/player/2"))
        }
        get("/online/unknown").use { r -> assertEquals(404, r.code) }

        var firstOid: String? = null
        get("/online/bilibili/search?q=cats").use { r ->
            assertEquals(200, r.code)
            val body = r.body!!.string()
            val matches = Regex("/online/enqueue/(\\d+)").findAll(body).map { it.groupValues[1] }.toList()
            assertEquals("search limit fixed at 8", 8, matches.size)
            firstOid = matches.first()
            assertTrue(body.contains("Title 1 &lt;cats&gt;"))
            assertEquals(8, env.onlineStore.size())
        }
        val oid = firstOid!!
        get("/online/enqueue/$oid").use { r ->
            assertEquals(303, r.code)
            assertEquals("/player/1", r.header("Location"))
            val body = r.body!!.string()
            assertTrue("old handheld fallback body must link player", body.contains("/player/1"))
            assertTrue(body.contains("http-equiv=\"refresh\""))
            assertEquals(1, env.enqueued.size)
            assertEquals("v1", env.enqueued[0].vid)
        }
        get("/online/enqueue/999999").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("no such online entry"))
        }
        get("/online/related/$oid").use { r ->
            assertEquals(200, r.code)
            val body = r.body!!.string()
            assertTrue(body.contains("related videos"))
            val links = Regex("/online/enqueue/(\\d+)").findAll(body).count()
            assertEquals("related capped at 12", 12, links)
        }
        var youtubeOid: String? = null
        get("/online/youtube/search?q=dog").use { r ->
            val body = r.body!!.string()
            youtubeOid = Regex("/online/enqueue/(\\d+)").find(body)?.groupValues?.get(1)
        }
        get("/online/related/$youtubeOid").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("related unavailable for this site"))
        }
        get("/online/related/999999").use { r -> assertEquals(404, r.code) }

        env.resolverEnabled = false
        get("/online/bilibili").use { r ->
            val body = r.body!!.string()
            assertTrue(body.contains("yt-dlp missing — online playback unavailable"))
        }
        get("/online/bilibili/search?q=x").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.body!!.string().contains("online resolver unavailable"))
        }
    }

    @Test
    fun relayBridgeRouteServesWindowsWithRangeHeadersAndLoopback() {
        val data = ByteArray(300_000) { (it % 199).toByte() }
        upstream.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val range = request.getHeader("Range") ?: return MockResponse().setResponseCode(200).setBody(Buffer().write(data))
                val spec = range.removePrefix("bytes=")
                val start = spec.substringBefore('-').toLong().toInt()
                val wantEnd = spec.substringAfter('-').toIntOrNull() ?: (data.size - 1)
                if (start >= data.size) return MockResponse().setResponseCode(416)
                val end = minOf(wantEnd, data.size - 1)
                return MockResponse().setResponseCode(206)
                    .addHeader("Content-Range", "bytes $start-$end/${data.size}")
                    .setBody(Buffer().write(data.copyOfRange(start, end + 1)))
            }
        }
        val key = env.bridge.register(UpstreamTarget(upstream.url("/v").toString(), listOf("User-Agent" to "UA1"), ProxyMode.Direct))
        get("/relay/up/$key", headers = mapOf("Range" to "bytes=100-199")).use { r ->
            assertEquals(206, r.code)
            assertArrayEquals(data.copyOfRange(100, 200), r.body!!.bytes())
            assertEquals("bytes 100-199/${data.size}", r.header("Content-Range"))
            assertEquals("100", r.header("Content-Length"))
            assertEquals("bytes", r.header("Accept-Ranges"))
            assertTrue(r.header("Content-Type")!!.contains("video/mp4"))
        }
        get("/relay/up/$key").use { r ->
            assertEquals(200, r.code)
            assertArrayEquals(data, r.body!!.bytes())
            assertEquals(data.size.toString(), r.header("Content-Length"))
        }
        get("/relay/up/nonexistent").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("unknown relay key"))
        }
        env.bridge.unregister(key)
        get("/relay/up/$key").use { r -> assertEquals(404, r.code) }
    }

    @Test
    fun diagAssetsGeneratedServedValidationAndUnavailable() {
        var captures = 0
        env.supervisor.captureHandler = { spec ->
            captures++
            val target = File(spec.args.last())
            target.parentFile?.mkdirs()
            if (target.name == "asset.mp4") {
                target.writeBytes(ByteArray(2048) { (it % 251).toByte() })
            } else if (target.name == "index.m3u8") {
                target.writeText("#EXTM3U\n#EXT-X-VERSION:3\n#EXTINF:2.0,\nseg00000.ts\n#EXT-X-ENDLIST\n")
                File(target.parentFile, "seg00000.ts").writeBytes(ByteArray(188) { 5 })
            }
            CaptureResult(0, "", "")
        }
        get("/diag/asset.mp4").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.header("Content-Type")!!.startsWith("video/mp4"))
            assertEquals(2048, r.body!!.bytes().size)
            assertEquals("no-cache", r.header("Cache-Control"))
        }
        assertEquals("existing diag mp4 must be reused", 1, captures)
        get("/diag/asset.mp4").use { r -> assertEquals(200, r.code) }
        assertEquals(1, captures)

        get("/diag/hls/index.m3u8").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.header("Content-Type")!!.contains("mpegurl"))
            assertTrue(r.body!!.string().contains("seg00000.ts"))
            assertEquals("no-cache", r.header("Cache-Control"))
        }
        assertEquals(2, captures)
        get("/diag/hls/seg00000.ts").use { r ->
            assertEquals(200, r.code)
            assertEquals(188, r.body!!.bytes().size)
            assertTrue(r.header("Content-Type")!!.contains("video/mp2t"))
        }

        // Symlink escaping the diag HLS root is rejected by canonical path check.
        val outside = File(root, "outside.ts").apply { writeBytes(ByteArray(8)) }
        val hlsDir = File(env.deps.diagDir, "hls")
        Files.createSymbolicLink(File(hlsDir, "evil.ts").toPath(), outside.toPath())
        get("/diag/hls/evil.ts").use { r ->
            assertEquals(400, r.code)
            assertTrue(r.body!!.string().contains("bad path"))
        }
        get("/diag/hls/bad..ts").use { r -> assertEquals(404, r.code) }
        get("/diag/hls/seg99999.ts").use { r -> assertEquals(404, r.code) }

        // Generation failure -> 503 for both asset endpoints.
        env.deps.diagDir.deleteRecursively()
        env.supervisor.captureHandler = { CaptureResult(1, "", "boom") }
        get("/diag/asset.mp4").use { r ->
            assertEquals(503, r.code)
            assertTrue(r.body!!.string().contains("diag asset unavailable"))
        }
        get("/diag/hls/index.m3u8").use { r ->
            assertEquals(503, r.code)
            assertTrue(r.body!!.string().contains("diag asset unavailable"))
        }

        // Feature disabled rejects all diag assets.
        env.diagnostics = false
        get("/diag/asset.mp4").use { r -> assertEquals(404, r.code) }
        get("/diag/hls/index.m3u8").use { r -> assertEquals(404, r.code) }
        get("/diag/hls/seg00000.ts").use { r -> assertEquals(404, r.code) }
    }

    @Test
    fun routeErrorBranchesPlayerVariantsAndEmptyOnlineSearch() {
        env.subtitleVtt = "WEBVTT\n\n1\n00:00:00.000 --> 00:00:01.000\nhi\n"
        get("/player/not-a-number").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("not found"))
        }
        get("/player/999").use { r -> assertEquals(404, r.code) }
        get("/player/2?dev=psp").use { r ->
            assertEquals(200, r.code)
            val body = r.body!!.string()
            assertTrue(body.contains("/live/2/psp/index.m3u8"))
            assertTrue(body.contains("/livestat/2/psp"))
            assertTrue(body.contains("/jumpbar/2/psp"))
        }
        get("/player/1?dev=3ds").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.body!!.string().contains("/sub/1"))
        }

        get("/file/abc").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("not found"))
        }
        get("/file/999").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("no such item"))
        }
        get("/vodstatus/abc/psp").use { r -> assertEquals(404, r.code) }
        get("/vodstatus/1/bad").use { r -> assertEquals(404, r.code) }

        get("/live/abc/psp/index.m3u8").use { r -> assertEquals(404, r.code) }
        get("/live/1/bad/index.m3u8").use { r -> assertEquals(404, r.code) }
        get("/live/999/psp/index.m3u8").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("no such item"))
        }
        get("/live/1/psp/seg00.ts").use { r -> assertEquals(404, r.code) }
        get("/live/1/psp/abc.ts").use { r -> assertEquals(404, r.code) }
        get("/live/1/bad/seg00000.ts").use { r -> assertEquals(404, r.code) }
        get("/live/999/psp/seg00000.ts").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("no such item"))
        }
        get("/live/1/psp/seg00000.ts").use { r ->
            assertEquals(200, r.code)
            assertEquals(188, r.body!!.bytes().size)
        }

        get("/jumpbar/abc/psp").use { r -> assertEquals(404, r.code) }
        get("/jumpbar/999/psp").use { r ->
            assertEquals(200, r.code)
            assertEquals("", r.body!!.string())
        }
        get("/livestat/abc/psp").use { r -> assertEquals(404, r.code) }
        get("/livestat/999/psp").use { r ->
            assertEquals(200, r.code)
            assertEquals("0|0|0|0", r.body!!.string())
        }
        get("/sub/abc").use { r -> assertEquals(404, r.code) }

        get("/online/unknown/search?q=x").use { r ->
            assertEquals(404, r.code)
            assertTrue(r.body!!.string().contains("unknown site"))
        }
        get("/online/youtube/search").use { r ->
            assertEquals(200, r.code)
            assertTrue(r.body!!.string().contains("<form"))
        }
        get("/manual").use { r -> assertEquals(404, r.code) }
        get("/3ds").use { r -> assertEquals(200, r.code) }
    }

    @Test
    fun relayBridge416AndUpstreamFailureMapToProtocolStatus() {
        upstream.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                when {
                    request.path!!.startsWith("/forbidden") -> MockResponse().setResponseCode(403)
                    else -> MockResponse().setResponseCode(416).addHeader("Content-Range", "bytes */10")
                }
        }
        val rangeKey = env.bridge.register(UpstreamTarget(upstream.url("/range").toString(), emptyList(), ProxyMode.Direct))
        get("/relay/up/$rangeKey").use { r -> assertEquals(416, r.code) }
        val failKey = env.bridge.register(UpstreamTarget(upstream.url("/forbidden").toString(), emptyList(), ProxyMode.Direct))
        get("/relay/up/$failKey").use { r ->
            assertEquals(502, r.code)
            assertTrue(r.body!!.string().contains("403"))
        }
    }
}
