package com.terry2010.retrovid.update

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

class UpdateTest {
    @Test
    fun sigKnownAnswerCrossLanguage() {
        // Desktop vectors (same key/canon format).
        assertEquals(
            "rv1.cf0c46104a5d0d02",
            UpdateProtocol.reportSig("test-uuid-1234", "2026-12-04", "1.0.0", "macos", "arm64"),
        )
        assertEquals(
            "rv1.9931545e5b4d16f6",
            UpdateProtocol.reportSig("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee", "2027-01-15", "2.3.1", "windows", "x64"),
        )
        // Android-specific vector computed independently with Python hmac.
        assertEquals(
            "rv1.f74c4bf49f95ea46",
            UpdateProtocol.reportSig("iid-a", "2026-12-26", "1.0.0", "android", "arm64"),
        )
        val base = UpdateProtocol.reportSig("uuid-1", "2026-12-02", "1.0.0", "android", "arm64")
        assertTrue(base.startsWith("rv1."))
        assertEquals(20, base.length)
        assertEquals(base, UpdateProtocol.reportSig("uuid-1", "2026-12-02", "1.0.0", "android", "arm64"))
        assertFalse(base == UpdateProtocol.reportSig("uuid-2", "2026-12-02", "1.0.0", "android", "arm64"))
        assertFalse(base == UpdateProtocol.reportSig("uuid-1", "2026-12-03", "1.0.0", "android", "arm64"))
        assertFalse(base == UpdateProtocol.reportSig("uuid-1", "2026-12-02", "1.0.1", "android", "arm64"))
        assertFalse(base == UpdateProtocol.reportSig("uuid-1", "2026-12-02", "1.0.0", "macos", "arm64"))
        assertFalse(base == UpdateProtocol.reportSig("uuid-1", "2026-12-02", "1.0.0", "android", "x64"))
    }

    @Test
    fun utcDayCivilAndUrlEncoding() {
        assertEquals("1970-01-01", UpdateProtocol.utcDay(0))
        assertEquals("1970-01-02", UpdateProtocol.utcDay(86400))
        assertEquals("2025-12-02", UpdateProtocol.utcDay(1764633600))
        assertEquals("2020-02-29", UpdateProtocol.utcDay(1582934400))
        assertEquals("2020-03-01", UpdateProtocol.utcDay(1583020800))
        assertEquals("%E4%B8%AD", UpdateProtocol.urlEncoded("中"))
        assertEquals("a%20b", UpdateProtocol.urlEncoded("a b"))
        val url = UpdateProtocol.buildCheckUrl("http://127.0.0.1:9/check", "1.0.0", "zh", "iid-1", "2026-12-26")
        assertTrue(url.contains("pkg=retrovid"))
        assertTrue(url.contains("os=android"))
        assertTrue(url.contains("arch=arm64"))
        assertTrue(url.contains("lang=zh"))
        assertTrue(url.contains("t=rv1."))
    }

    @Test
    fun sanitizeRejectsMalformedAndPathTraversal() {
        assertNotNull(UpdateProtocol.sanitize("""{"latest":"1.0.1"}"""))
        assertNull(UpdateProtocol.sanitize("""{"latest":"v1.0.1"}"""))
        assertNull(UpdateProtocol.sanitize("""{"latest":"1/../etc"}"""))
        assertNull(UpdateProtocol.sanitize("""{"latest":"1.0/../../x"}"""))
        assertNull(UpdateProtocol.sanitize("""{"latest":"1\\x"}"""))
        assertNotNull(UpdateProtocol.sanitize("""{"latest":"1.0-rc1"}"""))
        assertNull(UpdateProtocol.sanitize("""{"latest":"1 "}"""))
        assertNull(UpdateProtocol.sanitize("""{"latest":101}"""))
        assertNull(UpdateProtocol.sanitize("""{"other":"x"}"""))
        assertNull(UpdateProtocol.sanitize("\"string\""))
        assertNull(UpdateProtocol.sanitize("not json"))
        val good = UpdateProtocol.sanitize(
            """{"latest":"1.0.1","url":"https://github.com/terry2010/retrovid-android/releases/tag/v1.0.1","notes":"fixes"}""",
        )!!
        assertEquals("1.0.1", good.latest)
        assertEquals("https://github.com/terry2010/retrovid-android/releases/tag/v1.0.1", good.url)
        assertEquals("fixes", good.notes)
        val badUrl = UpdateProtocol.sanitize(
            """{"latest":"1.0.1","url":"https://updates.evil.example/releases/tag/v1.0.1"}""",
        )!!
        assertNull(badUrl.url)
        // Desktop repo URL must not pass Android validation even if tag matches.
        val desktopRepo = UpdateProtocol.sanitize(
            """{"latest":"1.0.1","url":"https://github.com/terry2010/retrovid/releases/tag/v1.0.1"}""",
        )!!
        assertNull(desktopRepo.url)
        val mismatch = UpdateProtocol.sanitize(
            """{"latest":"1.0.2","url":"https://github.com/terry2010/retrovid-android/releases/tag/v1.0.1"}""",
        )!!
        assertNull(mismatch.url)
        assertEquals(
            "https://api-site.zhuikan.com/retrovid/android/v1/check",
            UpdateProtocol.ENDPOINT,
        )
        assertTrue(
            UpdateProtocol.releasePageMatchesVersion(
                "https://github.com/terry2010/retrovid-android/releases/tag/v1.0.1.3",
                "1.0.1.3",
            ),
        )
        assertFalse(
            UpdateProtocol.releasePageMatchesVersion(
                "https://github.com/terry2010/retrovid/releases/tag/v1.0.1.3",
                "1.0.1.3",
            ),
        )
    }

    @Test
    fun sanitizeEntrywiseNotesI18nAndAssets() {
        val info = UpdateProtocol.sanitize(
            """{"latest":"1.0.6","notes_i18n":{"en":"- bug fixes","zh":"- 修复","ja":"- 修正","EN":"upper","english":"long","x1":"digit","fr":"","de":42}}""",
        )!!
        assertEquals(3, info.notesI18n.size)
        assertTrue(info.notesI18n.contains("zh" to "- 修复"))
        val legacy = UpdateProtocol.sanitize("""{"latest":"1.0.6","notes":"plain"}""")!!
        assertTrue(legacy.notesI18n.isEmpty())
        assertEquals("plain", legacy.notes)
        val h64 = "a".repeat(64)
        val assets = UpdateProtocol.sanitize(
            """{"latest":"1.0.3","assets":{"RetroVid-1.0.3-android.apk":"$h64","../evil.dmg":"${"b".repeat(64)}","abs/path.dmg":"${"c".repeat(64)}","upper.dmg":"${"A".repeat(64)}","short.dmg":"abc","num.dmg":42,"RetroVid-1.0.3-windows-x64.zip":"${"d".repeat(64)}"}}""",
        )!!
        assertEquals(2, assets.assets.size)
        assertTrue(assets.assets.contains("RetroVid-1.0.3-android.apk" to h64))
        assertTrue(UpdateProtocol.sanitize("""{"latest":"1.0.3"}""")!!.assets.isEmpty())
    }

    @Test
    fun announcementLanguageLadder() {
        val info = UpdateProtocol.sanitize(
            """{"latest":"1.0.6","notes":"legacy fallback","notes_i18n":{"en":"- english","zh":"- 中文","ja":"- 日本語"}}""",
        )!!
        assertEquals("- 中文", UpdateProtocol.pickAnnouncement(info, "zh"))
        assertEquals("- 日本語", UpdateProtocol.pickAnnouncement(info, "ja"))
        assertEquals("- english", UpdateProtocol.pickAnnouncement(info, "en"))
        assertEquals("- english", UpdateProtocol.pickAnnouncement(info, "fr"))
        val noEn = info.copy(notesI18n = info.notesI18n.filter { it.first != "en" })
        val fallback = UpdateProtocol.pickAnnouncement(noEn, "fr")!!
        assertTrue(fallback == "- 中文" || fallback == "- 日本語")
        val legacyOnly = info.copy(notesI18n = emptyList())
        assertEquals("legacy fallback", UpdateProtocol.pickAnnouncement(legacyOnly, "zh"))
        assertNull(UpdateProtocol.pickAnnouncement(legacyOnly.copy(notes = null), "zh"))
        assertNull(UpdateProtocol.pickAnnouncement(info.copy(notes = null, notesI18n = emptyList()), "zh"))
    }

    @Test
    fun semverComparison() {
        assertTrue(UpdateProtocol.compareSemver("1.0.1", "1.0.0")!! > 0)
        assertTrue(UpdateProtocol.compareSemver("1.0.0", "1.0.1")!! < 0)
        assertEquals(0, UpdateProtocol.compareSemver("1.0.0", "1.0.0"))
        assertEquals(0, UpdateProtocol.compareSemver("v1.2", "1.2.0"))
        assertTrue(UpdateProtocol.compareSemver("1.0.0-rc1", "1.0.0")!! < 0)
        assertNull(UpdateProtocol.compareSemver("garbage", "1.0.0"))
        assertTrue(UpdateProtocol.compareSemver("2.0", "1.9.9")!! > 0)
        // Android build-number rule: versionName gains a 0.0.0.1 tail per APK build.
        assertTrue(UpdateProtocol.compareSemver("1.0.0.1", "1.0.0")!! > 0)
        assertTrue(UpdateProtocol.compareSemver("1.0.0.2", "1.0.0.1")!! > 0)
        assertEquals(0, UpdateProtocol.compareSemver("1.0.0.0", "1.0.0"))
        assertEquals(0, UpdateProtocol.compareSemver("v1.2.2.0", "1.2.2"))
        assertTrue(UpdateProtocol.compareSemver("1.2.2", "1.0.0.1")!! > 0)
        assertTrue(UpdateProtocol.compareSemver("1.0.0.2", "1.0.0.1-rc1")!! > 0)
        assertNull(UpdateProtocol.compareSemver("1.0.0.1.2.3.4.5.6.7.8.9", "1.0.0"))
    }

    @Test
    fun mdToPlainPortFixtureRules() {
        assertEquals("Hello world", Announcement.mdToPlain("**Hello** world"))
        assertEquals("Hello world", Announcement.mdToPlain("__Hello__ world"))
        assertEquals("Hello world", Announcement.mdToPlain("*Hello* world"))
        assertEquals("Hello world", Announcement.mdToPlain("_Hello_ world"))
        assertEquals("strike", Announcement.mdToPlain("~~strike~~"))
        assertEquals("snake_case_name", Announcement.mdToPlain("snake_case_name"))
        assertEquals("This is a title (https://example.com)", Announcement.mdToPlain("This is a [title](https://example.com)"))
        assertEquals("https://example.com", Announcement.mdToPlain("[https://example.com](https://example.com)"))
        assertEquals("alt text", Announcement.mdToPlain("![alt text](https://example.com/i.png)"))
        assertEquals("use foo_bar here", Announcement.mdToPlain("use `foo_bar` here"))
        assertEquals("- item one\n- item two", Announcement.mdToPlain("- item one\n- item two"))
        assertEquals("Title\nquoted", Announcement.mdToPlain("# Title\n> quoted"))
        assertEquals("before  after", Announcement.mdToPlain("before <!-- hidden --> after"))
        assertEquals("code has ** stars", Announcement.mdToPlain("`code has ** stars`"))
        assertEquals("a and b", Announcement.mdToPlain("a and ~~b~~").replace("~~", ""))
    }

    @Test
    fun extractAnnouncementsAndPackedNotes() {
        val md =
            """
            # v1.0.0
            <!-- announcement:en:start -->
            **Big** update
            <!-- announcement:en:end -->
            <!-- announcement:zh:start -->
            **重大**更新
            <!-- announcement:zh:end -->
            <!-- announcement:ja:start -->
            **重要**な更新
            <!-- announcement:ja:end -->
            """.trimIndent()
        val out = Announcement.extractAnnouncements(md)
        assertEquals(setOf("en", "zh", "ja"), out.keys)
        assertEquals("Big update", out["en"])
        assertEquals("重大更新", out["zh"])
        assertEquals("重要な更新", out["ja"])
        assertTrue(Announcement.extractAnnouncements("no markers").isEmpty())
        val packed = "[[en]]\nEnglish text\n\n[[zh]]\n中文文本\n\n[[ja]]\n日本語"
        val parsed = Announcement.parsePackedNotes(packed)
        assertEquals("English text", parsed["en"])
        assertEquals("中文文本", parsed["zh"])
        assertEquals("日本語", parsed["ja"])
        assertTrue(Announcement.parsePackedNotes("legacy plain").isEmpty())
    }

    @Test
    fun httpCheckOnceAndDownloader() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"latest":"2.0.0","notes":"n"}"""))
            val info = UpdateProtocol.checkOnce("1.0.0", "en", "iid", "2026-12-26", server.url("/check").toString(), UpdateProtocol.defaultClient())
            assertNotNull(info)
            assertEquals("2.0.0", info!!.latest)
            val req = server.takeRequest()
            assertTrue(req.path!!.contains("pkg=retrovid"))
            assertTrue(req.path!!.contains("os=android"))
            assertTrue(req.path!!.contains("arch=arm64"))
            assertEquals("retrovid/1.0.0", req.getHeader("User-Agent"))
            server.enqueue(MockResponse().setResponseCode(500))
            assertNull(UpdateProtocol.checkOnce("1.0.0", "en", "iid", "2026-12-26", server.url("/check").toString(), UpdateProtocol.defaultClient()))
            server.enqueue(MockResponse().setResponseCode(200).setBody("bad json"))
            assertNull(UpdateProtocol.checkOnce("1.0.0", "en", "iid", "2026-12-26", server.url("/check").toString(), UpdateProtocol.defaultClient()))
            // Oversized response is rejected while streaming, before full buffering.
            val oversized = "{\"latest\":\"2.0.0\",\"notes\":\"" + "x".repeat(UpdateProtocol.RESPONSE_CAP + 64) + "\"}"
            server.enqueue(MockResponse().setResponseCode(200).setBody(oversized))
            assertNull(UpdateProtocol.checkOnce("1.0.0", "en", "iid", "2026-12-26", server.url("/check").toString(), UpdateProtocol.defaultClient()))

            val bytes = ByteArray(300_000) { (it % 251).toByte() }
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(bytes)))
            val dir = java.nio.file.Files.createTempDirectory("upd-dl").toFile()
            val dest = File(dir, "app.apk")
            val progress = ArrayList<Long>()
            val ok = UpdateDownloader.download(server.url("/apk").toString(), dest, sha, UpdateProtocol.defaultClient(), AtomicBoolean(false)) { d, _ -> progress.add(d) }
            assertTrue(ok is DownloadResult.Ok)
            assertArrayEquals(bytes, dest.readBytes())
            assertEquals(sha, (ok as DownloadResult.Ok).sha256)
            assertTrue(progress.isNotEmpty())
            assertFalse(File(dir, "app.apk.part").exists())

            server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(bytes)))
            val bad = UpdateDownloader.download(server.url("/apk").toString(), File(dir, "bad.apk"), "0".repeat(64), UpdateProtocol.defaultClient(), AtomicBoolean(false))
            assertTrue(bad is DownloadResult.Failed)
            assertFalse(File(dir, "bad.apk").exists())
            assertFalse(File(dir, "bad.apk.part").exists())

            val cancel = AtomicBoolean(true)
            server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(bytes)))
            val cancelled = UpdateDownloader.download(server.url("/apk").toString(), File(dir, "c.apk"), sha, UpdateProtocol.defaultClient(), cancel)
            assertTrue(cancelled is DownloadResult.Cancelled)
            assertFalse(File(dir, "c.apk").exists())
            dir.deleteRecursively()

            val info2 = UpdateInfo(
                latest = "1.2.0",
                url = "https://github.com/terry2010/retrovid-android/releases/tag/v1.2.0",
                assets = listOf(
                    "RetroVid-1.2.0-macos.dmg" to "a".repeat(64),
                    "RetroVid-1.2.0-play-android.apk" to "c".repeat(64),
                    "RetroVid-1.2.0-android.apk" to "b".repeat(64),
                ),
            )
            // Play-flavor APK is present but must never be selected for self-update.
            assertEquals("RetroVid-1.2.0-android.apk", UpdateDownloader.pickAndroidAsset(info2)!!.first)
            assertEquals(
                "https://github.com/terry2010/retrovid-android/releases/download/v1.2.0/RetroVid-1.2.0-android.apk",
                UpdateDownloader.assetUrl(info2, "RetroVid-1.2.0-android.apk"),
            )
            assertNull(UpdateDownloader.pickAndroidAsset(info2.copy(assets = emptyList())))
            assertNull(
                UpdateDownloader.pickAndroidAsset(
                    info2.copy(assets = listOf("RetroVid-1.2.0-play-android.apk" to "c".repeat(64))),
                ),
            )
            assertNull(UpdateDownloader.assetUrl(info2.copy(url = "https://example.com/releases"), "x.apk"))
            assertEquals(sha, UpdateDownloader.sha256Hex(bytes))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun downloaderResumesInterruptedPartWithRangeAndKeepsPartialOnFailure() {
        val server = MockWebServer()
        server.start()
        val dir = java.nio.file.Files.createTempDirectory("upd-resume").toFile()
        try {
            val bytes = ByteArray(300_000) { (it % 239).toByte() }
            val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val dest = File(dir, "app.apk")
            val part = File(dir, "app.apk.part")

            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)
                    .setBody(okio.Buffer().write(bytes)),
            )
            val first = UpdateDownloader.download(server.url("/apk").toString(), dest, sha, UpdateProtocol.defaultClient(), AtomicBoolean(false))
            assertTrue("first attempt should fail mid-stream", first is DownloadResult.Failed)
            assertFalse(dest.exists())
            assertTrue("partial file must be kept for resume", part.isFile && part.length() > 0)
            val have = part.length().toInt()
            assertNull(server.takeRequest().getHeader("Range"))

            server.enqueue(
                MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes $have-${bytes.size - 1}/${bytes.size}")
                    .setBody(okio.Buffer().write(bytes.copyOfRange(have, bytes.size))),
            )
            val progress = ArrayList<Long>()
            val second = UpdateDownloader.download(server.url("/apk").toString(), dest, sha, UpdateProtocol.defaultClient(), AtomicBoolean(false)) { d, _ -> progress.add(d) }
            assertTrue("second attempt should succeed", second is DownloadResult.Ok)
            assertEquals("bytes=$have-", server.takeRequest().getHeader("Range"))
            assertArrayEquals(bytes, dest.readBytes())
            assertFalse(part.exists())
            assertEquals(bytes.size.toLong(), progress.last())
        } finally {
            server.shutdown()
            dir.deleteRecursively()
        }
    }
}
