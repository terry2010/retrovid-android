package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.AppClock
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RemoteUrls
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Settings
import com.terry2010.retrovid.model.Site
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.Proxy
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

class RelayTest {
    private lateinit var server: MockWebServer
    private val source: ByteArray by lazy {
        ByteArray(2_621_440) { i -> ((i * 31 + 7) and 0xFF).toByte() }
    }
    private val ranges = CopyOnWriteArrayList<String>()
    private val seenHeaders = CopyOnWriteArrayList<Map<String, String>>()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val hdrs =
                        request.headers
                            .toMultimap()
                            .mapKeys { it.key.lowercase() }
                            .mapValues { it.value.joinToString(",") }
                    seenHeaders.add(hdrs)
                    val range = request.getHeader("Range")
                    ranges.add(range ?: "")
                    if (range == null) {
                        return MockResponse().setResponseCode(200).setBody(Buffer().write(source))
                    }
                    val spec = range.removePrefix("bytes=")
                    val dash = spec.indexOf('-')
                    if (dash < 0) return MockResponse().setResponseCode(416)
                    val start = spec.substring(0, dash).toLongOrNull() ?: return MockResponse().setResponseCode(416)
                    val wantEnd = spec.substring(dash + 1).toLongOrNull() ?: (source.size - 1L)
                    if (start >= source.size || start < 0 || wantEnd < start) {
                        return MockResponse().setResponseCode(416).addHeader("Content-Range", "bytes */${source.size}")
                    }
                    val end = minOf(wantEnd, source.size - 1L)
                    val slice = source.copyOfRange(start.toInt(), (end + 1).toInt())
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Content-Range", "bytes $start-$end/${source.size}")
                        .addHeader("Content-Type", "video/mp4")
                        .setBody(Buffer().write(slice))
                }
            }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun proxyPolicyTriStateExactSemantics() {
        assertEquals(ProxyMode.Direct, ProxyPolicy.parse("direct"))
        assertEquals(ProxyMode.Auto, ProxyPolicy.parse("auto"))
        assertEquals(ProxyMode.Explicit(Proxy.Type.HTTP, "127.0.0.1", 7890), ProxyPolicy.parse("http://127.0.0.1:7890"))
        assertEquals(ProxyMode.Explicit(Proxy.Type.SOCKS, "host", 1080), ProxyPolicy.parse("socks5://host:1080"))
        assertEquals(ProxyMode.Explicit(Proxy.Type.HTTP, "proxy.local", 8080), ProxyPolicy.parse("https://proxy.local:8080/path"))
        assertEquals(ProxyMode.Auto, ProxyPolicy.parse("garbage"))
        val s = Settings()
        assertEquals(ProxyMode.Auto, ProxyPolicy.forSite(s, Site.YOUTUBE))
        assertEquals(ProxyMode.Direct, ProxyPolicy.forSite(s, Site.BILIBILI))
        assertEquals("auto", ProxyPolicy.describe(ProxyMode.Auto))
        assertEquals("direct", ProxyPolicy.describe(ProxyMode.Direct))
        assertEquals("http://127.0.0.1:7890", ProxyPolicy.describe(ProxyPolicy.parse("http://127.0.0.1:7890")))

        val direct = ProxyPolicy.clientFor(ProxyMode.Direct)
        assertEquals(Proxy.NO_PROXY, direct.proxy)
        val explicit = ProxyPolicy.clientFor(ProxyMode.Explicit(Proxy.Type.HTTP, "127.0.0.1", 7890))
        assertEquals(Proxy.Type.HTTP, explicit.proxy?.type())
        assertEquals("127.0.0.1", (explicit.proxy?.address() as java.net.InetSocketAddress).hostString)
        assertEquals(7890, (explicit.proxy?.address() as java.net.InetSocketAddress).port)
        val socks = ProxyPolicy.clientFor(ProxyMode.Explicit(Proxy.Type.SOCKS, "localhost", 1080))
        assertEquals(Proxy.Type.SOCKS, socks.proxy?.type())
        val auto = ProxyPolicy.clientFor(ProxyMode.Auto)
        assertNull("auto must stay system-selected (no explicit proxy override)", auto.proxy)
        val factory = ProxyClientFactory()
        assertEquals(direct.proxy, factory.client(ProxyMode.Direct).proxy)
        assertEquals(socks.proxy, factory.client(ProxyMode.Explicit(Proxy.Type.SOCKS, "localhost", 1080)).proxy)
    }

    @Test
    fun resolveCacheTtlOneHourAndPerSiteInvalidation() {
        var now = 1_000_000L
        val cache =
            ResolveCache(
                object : AppClock {
                    override fun nowMs(): Long = now
                },
            )
        val ytEntry = RemoteEntry(Site.YOUTUBE, "abc", "https://www.youtube.com/watch?v=abc", "YT", 10, "u")
        val blEntry = RemoteEntry(Site.BILIBILI, "BV1", "https://www.bilibili.com/video/BV1", "B", 10, "u")
        val yt = RemoteVideo(ytEntry, "https://cdn/v")
        val bl = RemoteVideo(blEntry, "https://cdn/a")
        cache.put(ytEntry.url, yt)
        cache.put(blEntry.url, bl)
        assertEquals(yt, cache.get(ytEntry.url))
        now += 3_599_999L
        assertEquals(yt, cache.get(ytEntry.url))
        now += 1L
        assertNull("TTL is 1h (3600s)", cache.get(ytEntry.url))
        cache.put(ytEntry.url, yt)
        cache.put(blEntry.url, bl)
        cache.clearSite(Site.BILIBILI)
        assertEquals(yt, cache.get(ytEntry.url))
        assertNull(cache.get(blEntry.url))
        cache.update(ytEntry.url, yt.copy(videoUrl = "https://cdn/v2"))
        assertEquals("https://cdn/v2", cache.get(ytEntry.url)?.videoUrl)
        cache.clearAll()
        assertEquals(0, cache.size())
        assertEquals(Constants.RESOLVE_CACHE_TTL_MS, 3_600_000L)
    }

    @Test
    fun rangeHeaderParsing() {
        assertEquals(ClientRange(0, null), RangeHeader.parse(null))
        assertEquals(ClientRange(0, null), RangeHeader.parse("bytes=0-"))
        assertEquals(ClientRange(10, 20), RangeHeader.parse("bytes=10-20"))
        assertEquals(ClientRange(5, null), RangeHeader.parse("bytes=5-"))
        assertEquals(ClientRange(0, null), RangeHeader.parse("garbage"))
        assertEquals(ClientRange(0, null), RangeHeader.parse("bytes=10-5"))
        assertEquals(ClientRange(0, null), RangeHeader.parse("bytes=0-10,20-30"))
        assertEquals(2621440L, RangeHeader.parseContentRangeTotal("bytes 0-1048575/2621440"))
        assertNull(RangeHeader.parseContentRangeTotal("bytes 0-100/*"))
        assertNull(RangeHeader.parseContentRangeTotal(null))
        assertEquals(1048576L, RangeHeader.parseContentRangeStart("bytes 1048576-2097151/2621440"))
        assertNull(RangeHeader.parseContentRangeStart("bytes */2621440"))
        assertNull(RangeHeader.parseContentRangeStart(null))
    }

    private fun target(extraHeaders: List<Pair<String, String>> = emptyList()): UpstreamTarget =
        UpstreamTarget(server.url("/video").toString(), extraHeaders, ProxyMode.Direct)

    @Test
    fun bridgeReadsAcrossWindowsByteExactWithRangeHeadersAndForwardedHeaders() {
        val bridge = UpstreamBridge(ProxyClientFactory())
        val t =
            target(
                listOf(
                    "User-Agent" to "TestUA/1",
                    "Referer" to "https://www.bilibili.com",
                    "X-Bad" to "a\r\nInjected: 1",
                    "Range" to "bytes=0-10",
                ),
            )
        val key = bridge.register(t)
        assertTrue("bridge key must be an unguessable token", key.length >= 24 && !key.all { it.isDigit() })
        val same = bridge.register(t)
        assertEquals(key, same)
        val other = bridge.register(UpstreamTarget(t.url, emptyList(), ProxyMode.Direct))
        assertFalse(other == key)
        assertNotNull(bridge.get(key))
        assertEquals(2, bridge.size())
        val (status, bytes) = bridge.readAll(t)
        assertEquals(200, status)
        assertArrayEquals(source, bytes)
        assertEquals(3, ranges.size)
        assertEquals("bytes=0-1048575", ranges[0])
        assertEquals("bytes=1048576-2097151", ranges[1])
        assertEquals("bytes=2097152-2621439", ranges[2])
        val h = seenHeaders.first()
        assertEquals("TestUA/1", h["user-agent"])
        assertEquals("https://www.bilibili.com", h["referer"])
        assertTrue("bridge manages Range", h["range"]!!.startsWith("bytes=0-1048575"))
        assertEquals("aInjected: 1", h["x-bad"])
        bridge.unregister(key)
        assertNull(bridge.get(key))
        bridge.clear()
        assertEquals(0, bridge.size())
    }

    @Test
    fun bridgeHonoursClientRangeAnd416AndUpstreamErrors() {
        val bridge = UpstreamBridge(ProxyClientFactory())
        val t = target()
        val open = bridge.open(t, RangeHeader.parse("bytes=100-199"))
        assertTrue(open is BridgeOpenResult.Ok)
        open as BridgeOpenResult.Ok
        assertEquals(100L, open.start)
        assertEquals(199L, open.endInclusive)
        assertEquals(source.size.toLong(), open.total)
        assertArrayEquals(source.copyOfRange(100, 200), open.firstChunk)
        // Explicit range bigger than window spans windows
        val full = bridge.readAll(t, "bytes=1048000-2098000")
        assertEquals(200, full.first)
        assertArrayEquals(source.copyOfRange(1048000, 2098001), full.second)
        ranges.clear()
        // 416
        val oob = bridge.open(t, RangeHeader.parse("bytes=${source.size}-"))
        assertTrue(oob is BridgeOpenResult.RangeNotSatisfiable)
        // Suffix range bytes=-N returns the last N bytes with correct Content-Range total.
        val suffix = bridge.open(t, RangeHeader.parse("bytes=-100"))
        assertTrue(suffix is BridgeOpenResult.Ok)
        suffix as BridgeOpenResult.Ok
        assertEquals(source.size.toLong() - 100L, suffix.start)
        assertEquals(source.size.toLong() - 1L, suffix.endInclusive)
        assertArrayEquals(source.copyOfRange(source.size - 100, source.size), suffix.firstChunk)
        // error upstream
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setResponseCode(403)
            }
        val failed = bridge.open(t, RangeHeader.parse(null))
        assertTrue(failed is BridgeOpenResult.Failed)
        assertEquals(502, (failed as BridgeOpenResult.Failed).status)
        assertTrue(failed.message.contains("403"))
    }

    @Test
    fun bridgeRejectsUpstreamIgnoringRangeAndAcceptsSmallFullResponse() {
        val bridge = UpstreamBridge(ProxyClientFactory())
        val t = target()
        // Upstream returns 200 full body even for non-zero Range: must fail, not duplicate/corrupt windows.
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    MockResponse().setResponseCode(200).setBody(okio.Buffer().write(source))
            }
        val ignored = bridge.open(t, RangeHeader.parse("bytes=100-199"))
        assertTrue(ignored is BridgeOpenResult.Failed)
        assertEquals(502, (ignored as BridgeOpenResult.Failed).status)
        assertTrue(ignored.message.contains("Range"))
        val ignoredStart = bridge.open(t, RangeHeader.parse(null))
        assertTrue(ignoredStart is BridgeOpenResult.Failed)

        // A small entity that fits in one window may legitimately come back as 200 full body.
        val small = "0123456789".toByteArray()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    MockResponse().setResponseCode(200).setBody(okio.Buffer().write(small))
            }
        val whole = bridge.open(t, RangeHeader.parse(null))
        assertTrue(whole is BridgeOpenResult.Ok)
        whole as BridgeOpenResult.Ok
        assertEquals(0L, whole.start)
        assertEquals(small.size.toLong(), whole.total)
        assertArrayEquals(small, whole.firstChunk)
    }

    @Test
    fun bridgeDownloadToFileProgressCancelAndSizeLimit() {
        val bridge = UpstreamBridge(ProxyClientFactory())
        val t = target()
        val dir =
            java.nio.file.Files
                .createTempDirectory("bridge-dl")
                .toFile()
        try {
            val dest = File(dir, "video.mp4")
            val progress = ArrayList<Pair<Long, Long?>>()
            val outcome = bridge.downloadToFile(t, dest, AtomicBoolean(false)) { d, total -> progress.add(d to total) }
            assertTrue(outcome is UpstreamBridge.DownloadOutcome.Ok)
            assertEquals(source.size.toLong(), dest.length())
            assertArrayEquals(source, dest.readBytes())
            assertEquals(3, progress.size)
            assertEquals(source.size.toLong(), progress.last().first)
            assertEquals(source.size.toLong(), progress.last().second)
            assertTrue(progress.zipWithNext().all { (a, b) -> b.first > a.first })
            assertFalse(File(dir, "video.mp4.part").exists())

            val cancel = AtomicBoolean(false)
            val cancelled = bridge.downloadToFile(t, File(dir, "c.mp4"), cancel) { _, _ -> cancel.set(true) }
            assertTrue(cancelled is UpstreamBridge.DownloadOutcome.Cancelled)
            assertFalse(File(dir, "c.mp4.part").exists())

            val tiny = UpstreamBridge(ProxyClientFactory(), maxRelayBytes = 1_500_000)
            val limited = tiny.downloadToFile(t, File(dir, "l.mp4"), AtomicBoolean(false))
            assertTrue(limited is UpstreamBridge.DownloadOutcome.Failed)
            assertTrue((limited as UpstreamBridge.DownloadOutcome.Failed).reason.contains("limit"))
            assertFalse(File(dir, "l.mp4.part").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun onlineStoreBoundsLruAndEvicts() {
        val store = OnlineStore(capacity = 3)
        val e = { i: Long -> RemoteEntry(Site.BILIBILI, "BV$i", "https://b/$i", "t$i", 10, "u") }
        val o1 = store.register(e(1), 1000)
        val o2 = store.register(e(2), 1000)
        val o3 = store.register(e(3), 1000)
        assertNotNull(store.get(o1))
        val o4 = store.register(e(4), 1000)
        assertEquals(3, store.size())
        assertNull("least recently accessed evicted", store.get(o2))
        assertNotNull(store.get(o1))
        assertNotNull(store.get(o3))
        assertNotNull(store.get(o4))
        assertEquals(3, store.evictOlderThan(1000 + 100_000, 50_000))
        store.clear()
        assertEquals(0, store.size())
        val ids = store.registerAll(listOf(e(5), e(6)))
        assertEquals(2, ids.size)
        assertTrue(ids[0] < ids[1])
    }

    @Test
    fun relayTempEvaporationAndStartupSweep() {
        val cache =
            java.nio.file.Files
                .createTempDirectory("relay-temp")
                .toFile()
        try {
            val persistent = File(cache, "stream-cache/abc")
            persistent.mkdirs()
            File(persistent, "done.flag").writeText("done")
            val sess = File(cache, "relay-sessions/key1")
            sess.mkdirs()
            File(sess, "index.m3u8").writeText("x")
            val old = File(cache, "relay-sessions/old")
            old.mkdirs()
            old.setLastModified(1000)
            val dl = File(cache, "relay-dl/7")
            dl.mkdirs()
            File(dl, "dl_video.mp4").writeText("v")
            val now = System.currentTimeMillis() + Constants.RELAY_SESSION_IDLE_TTL_MS + 5000
            val removed = RelayTemp.sweepEphemeral(cache, now)
            assertEquals(2, removed)
            assertFalse(old.exists())
            assertFalse(sess.exists())
            assertTrue(persistent.exists())
            val dl2 = File(cache, "relay-dl/8").apply { mkdirs() }
            RelayTemp.sweepAtStartup(cache)
            assertFalse(dl.exists())
            assertFalse(dl2.exists())
            assertTrue(persistent.exists())
            val jobDir = File(cache, "relay-dl/9").apply { mkdirs() }
            File(jobDir, "x").writeText("x")
            RelayTemp.deleteJobDownloads(cache, 9)
            assertFalse(jobDir.exists())
            assertEquals(15 * 60_000L, Constants.RELAY_SESSION_IDLE_TTL_MS)
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun extractUrlFromArbitraryShareTextAndShortLinks() {
        val biliShare =
            "【苹果的折叠屏，让我很不体面-iPhone Duo【值不值得买第751期】-哔哩哔哩】 https://b23.tv/HU9UMMy"
        assertEquals("https://b23.tv/HU9UMMy", RemoteUrls.extractFirstUrl(biliShare))
        assertEquals("https://b23.tv/HU9UMMy", RemoteUrls.extractFirstUrl("【标题】 https://b23.tv/HU9UMMy。"))
        assertEquals("https://b23.tv/HU9UMMy", RemoteUrls.extractFirstUrl("(https://b23.tv/HU9UMMy)"))
        assertEquals("https://youtu.be/dQw4w9WgXcQ", RemoteUrls.extractFirstUrl("Look: \"https://youtu.be/dQw4w9WgXcQ\" (great!)"))
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            RemoteUrls.extractFirstUrl("Watch this https://www.youtube.com/watch?v=dQw4w9WgXcQ，太好看了"),
        )
        assertEquals("https://b23.tv/HU9UMMy", RemoteUrls.extractFirstUrl("b23.tv/HU9UMMy"))
        assertNull(RemoteUrls.extractFirstUrl("no link here"))
        val extracted = RemoteUrls.extractFirstUrl(biliShare)!!
        assertTrue(RemoteUrls.isAllowed(extracted))
        assertEquals(Site.BILIBILI, RemoteUrls.siteOf(extracted))
    }

    @Test
    fun bilibiliShortLinkCanonicalizesToBvOrAv() {
        val short = "https://b23.tv/HU9UMMy"
        val finalUrl = "https://www.bilibili.com/video/BV1b7UQzYEkW?share_source=COPY&p=1"
        var asked: String? = null
        assertEquals(
            "BV1b7UQzYEkW",
            canonicalBiliVidFrom(short) {
                asked = it
                finalUrl
            },
        )
        assertEquals(short, asked)
        assertEquals(
            "BV1b7UQzYEkW",
            canonicalBiliVidFrom("https://www.bilibili.com/video/BV1b7UQzYEkW?p=1") { null },
        )
        assertEquals("av12345", extractDirectBiliVid("https://www.bilibili.com/video/av12345"))
        assertEquals("av12345", canonicalBiliVidFrom("https://b23.tv/av12345") { null })
        assertNull(canonicalBiliVidFrom(short) { null })
    }
}
