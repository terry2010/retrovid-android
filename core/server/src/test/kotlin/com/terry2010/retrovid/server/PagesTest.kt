package com.terry2010.retrovid.server

import com.terry2010.retrovid.engine.stream.DeviceKind
import com.terry2010.retrovid.model.Site
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PagesTest {
    private val rows = listOf(
        RenderRow(1, "Movie <one>", "/player/1", badge = "HD"),
        RenderRow(2, "电影.sbs.mkv", "/player/2", badge = "live", convertingPct = 42),
    )

    @Test
    fun indexOrderOnlineAfterLibraryAndPspOmitsOnline() {
        val html = PageRenderer.index(DeviceKind.N3DS, rows, "")
        val movieIdx = html.indexOf("Movie &lt;one&gt;")
        val onlineIdx = html.indexOf(">Online<")
        val diagIdx = html.indexOf("/diag")
        assertTrue(movieIdx > 0 && onlineIdx > movieIdx && diagIdx > onlineIdx)
        assertTrue(html.contains("/online/youtube"))
        assertTrue(html.contains("/online/bilibili"))
        assertTrue(html.contains(">Y<"))
        assertTrue(html.contains(">B<"))
        assertFalse(html.contains("youtube.com"))
        // 3DS page has no Chinese UI text; user content with CJK is escaped as-is (user title only)
        assertFalse(html.contains("转码中"))
        // PSP minimal page: no online section, no flex/grid
        val psp = PageRenderer.index(DeviceKind.PSP, rows, "")
        assertFalse(psp.contains("Online"))
        assertFalse(psp.contains("display:flex"))
        assertFalse(psp.contains("display:grid"))
        assertTrue(psp.contains("42%"))
        assertFalse(psp.contains("PLAY_TRI"))
        assertTrue(psp.contains(PageRenderer.PLAY_TRI))
        // empty library
        val empty = PageRenderer.index(DeviceKind.VITA, emptyList(), "")
        assertTrue(empty.contains("No videos yet") || empty.contains("Drag videos"))
    }

    @Test
    fun player3dsUsesWidth100AndInlinePlayAndHints() {
        val html = PageRenderer.player(
            name = "Avatar <3D>",
            srcUrl = "/live/1/3ds/index.m3u8?seg=2&x='y'",
            dev = DeviceKind.N3DS,
            subtitleTrack = null,
            upgrade = PlayerUpgrade("/livestat/1/3ds", "/jumpbar/1/3ds", "/live/1/3ds/index.m3u8"),
            stereo = true,
            jumps = listOf("0:00" to 0, "0:30" to 30),
        )
        assertTrue(html.contains("<video id=\"v\" controls autoplay style=\"width:100%;background:#000\""))
        assertFalse(html.contains("height:240px"))
        assertFalse(html.contains("max-width:none"))
        assertFalse(html.contains("position:fixed"))
        assertFalse(html.contains("height:240px;width:auto"))
        assertTrue(html.contains(">${PageRenderer.PLAY_TRI} PLAY</button>"))
        assertTrue(html.contains("3D video: if not auto-detected"))
        assertTrue(html.contains("3D映像："))
        assertTrue(html.contains("&rarr; Side by Side"))
        assertTrue(html.contains("playback error code="))
        assertTrue(html.contains("エラー発生 / error"))
        assertTrue(html.contains("viddim vw="))
        assertTrue(html.contains("/diag/log?m="))
        assertTrue(html.contains("Subtitle added - tap here to enable"))
        assertTrue(html.contains("/substatus/"))
        assertTrue(html.contains("Avatar &lt;3D&gt;"))
        assertTrue(html.contains("/livestat/1/3ds"))
        assertTrue(html.contains("/jumpbar/1/3ds"))
        assertTrue(html.contains("jumpTo(30)"))
        // src escaped in html attribute; script payload escaped
        assertTrue(html.contains("Avatar &lt;3D&gt;") || html.contains("Avatar"))
        assertTrue(html.contains("src=\"/live/1/3ds/index.m3u8?seg=2&amp;x='y'\""))
        assertTrue(html.contains("x=\\'y\\'"))
        // No simplified Chinese UI strings
        for (bad in listOf("转码中", "字幕", "播放", "设置", "完成")) {
            assertFalse("forbidden zh UI '$bad'", html.contains(bad))
        }
        // Vita onclick hack, no hint3d when not stereo
        val vita = PageRenderer.player("x", "/live/1/vita/index.m3u8", DeviceKind.VITA, null, null, false, emptyList())
        assertTrue(vita.contains("onclick=\"this.play()\""))
        assertFalse(vita.contains("3D video"))
        assertTrue(vita.contains("src=\"/live/1/vita/index.m3u8\""))
        // subtitle track injected and subwatch omitted
        val tracked = PageRenderer.player(
            "x", "/live/1/vita/index.m3u8", DeviceKind.VITA,
            SubTrack("/sub/1", "简体中文", "zh-CN"), null, false, emptyList(),
        )
        assertTrue(tracked.contains("<track kind=\"subtitles\" src=\"/sub/1\" srclang=\"zh-CN\" label=\"简体中文\" default>"))
        assertFalse(tracked.contains("substatus"))
    }

    @Test
    fun escapingPreventsInjection() {
        assertEquals("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt;", PageRenderer.esc("<script>alert(\"x\")</script>"))
        val js = PageRenderer.escJs("x'y</script>\n")
        assertEquals("x\\'y\\x3c/script\\x3e\\n", js)
        assertFalse(js.contains("</"))
        assertEquals("Movie%20/%20%E4%B8%AD", PageRenderer.urlenc("Movie / 中"))
        assertEquals("a/b", PageRenderer.urlenc("a/b"))
        val html = PageRenderer.index(DeviceKind.PC, listOf(RenderRow(9, "<img src=x onerror=alert(1)>", "/player/9")), "")
        assertFalse(html.contains("<img src=x"))
        assertTrue(html.contains("&lt;img src=x onerror=alert(1)&gt;"))
    }

    @Test
    fun onlineSiteResultsAndRelatedHtml() {
        val terms = listOf("动画", "music & more")
        val pinned = listOf(OnlineRow(5, "Pinned <title>", "12:34", "UP主"))
        val site = PageRenderer.onlineSite(Site.BILIBILI, false, terms, pinned)
        assertTrue(site.contains("yt-dlp missing — online playback unavailable"))
        assertTrue(site.contains("action=\"/online/bilibili/search\""))
        assertTrue(site.contains("/online/bilibili/search?q=%E5%8A%A8%E7%94%BB"))
        assertTrue(site.contains("music &amp; more"))
        assertTrue(site.contains("/player/5"))
        assertTrue(site.contains("Pinned &lt;title&gt;"))
        assertTrue(site.contains("UP主"))
        val emptySite = PageRenderer.onlineSite(Site.YOUTUBE, true, emptyList(), emptyList())
        assertFalse(emptySite.contains("yt-dlp missing"))
        assertFalse(emptySite.contains("quick:"))
        assertTrue(emptySite.contains("push videos from the RetroVid stream panel"))

        val results = PageRenderer.onlineResults(
            Site.YOUTUBE, "cats & dogs",
            listOf(OnlineRow(77, "Cute cats", "3:05", "Channel")),
        )
        assertTrue(results.contains("value=\"cats &amp; dogs\""))
        assertTrue(results.contains("/online/enqueue/77"))
        assertTrue(results.contains("Cute cats"))
        assertTrue(results.contains("3:05"))
        val related = PageRenderer.onlineResults(Site.BILIBILI, "related", emptyList(), null)
        assertTrue(related.contains("related videos"))
        assertTrue(related.contains("no results"))
        val error = PageRenderer.onlineResults(Site.BILIBILI, "q", emptyList(), "network error")
        assertTrue(error.contains("network error"))
        assertFalse(error.contains("no results"))
    }

    @Test
    fun diagPageHasBeaconProbe() {
        val d = PageRenderer.diagPage()
        assertTrue(d.contains("/diag/asset.mp4"))
        assertTrue(d.contains("/diag/hls/index.m3u8"))
        assertTrue(d.contains("/diag/log?m="))
        assertTrue(d.contains("viddim"))
        assertFalse(d.contains("转码中"))
    }
}
