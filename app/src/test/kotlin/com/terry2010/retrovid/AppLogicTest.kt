package com.terry2010.retrovid

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.terry2010.retrovid.data.db.AppDatabase
import com.terry2010.retrovid.data.db.RoomJobStore
import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.data.settings.SettingsRepository
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Settings
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.platform.net.NetworkClassifier
import com.terry2010.retrovid.platform.process.RealProcessSupervisor
import com.terry2010.retrovid.platform.update.ApkInstaller
import com.terry2010.retrovid.relay.ProxyClientFactory
import com.terry2010.retrovid.relay.ProxyMode
import com.terry2010.retrovid.relay.RemoteResolver
import com.terry2010.retrovid.relay.ResolverVersion
import com.terry2010.retrovid.relay.UpstreamBridge
import com.terry2010.retrovid.ui.generateQrBitmap
import com.terry2010.retrovid.ui.nextStreamAddress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class AppLogicTest {
    @Test
    fun i18nCompleteThreeLanguagesConsistentPlaceholdersAndAllUsedKeysExist() {
        assertTrue("i18n check problems: ${I18n.fullCheck()}", I18n.fullCheck().isEmpty())
        assertEquals("zh", I18n.resolveLang("auto", "zh-CN"))
        assertEquals("ja", I18n.resolveLang("auto", "ja-JP"))
        assertEquals("en", I18n.resolveLang("auto", "fr-FR"))
        assertEquals("zh", I18n.resolveLang("zh", "en"))
        assertEquals("zh", I18n.hostLang("zh-CN"))
        assertEquals("fr", I18n.hostLang("fr-FR"))
        assertEquals("ko", I18n.hostLang("ko_KR"))
        assertEquals("en", I18n.hostLang("und"))
        assertEquals("en", I18n.hostLang(""))
        assertEquals("Added 3 file(s)", I18n.translate("en", "added_jobs", 3))
        assertEquals("已添加 3 个文件", I18n.translate("zh", "added_jobs", 3))
        assertEquals("3 件のファイルを追加しました", I18n.translate("ja", "added_jobs", 3))
        assertEquals("missing_key", I18n.translate("en", "missing_key"))
        assertTrue(I18n.translate("en", "settings_version", "1.0.0", "10000").contains("1.0.0"))
        assertTrue(I18n.translate("en", "settings_version", "1.0.0", "10000").contains("10000"))
        assertEquals("SBS", I18n.stereoInLabel("en", com.terry2010.retrovid.model.Input3DFormat.SBS))
        assertTrue(I18n.stereoInLabel("zh", com.terry2010.retrovid.model.Input3DFormat.SBS_HALF).isNotEmpty())
        assertEquals("SBS 3D", I18n.detected3dLabel("zh", Input3DFormat.SBS))
        assertEquals("2D", I18n.detected3dLabel("en", Input3DFormat.FLAT_2D))
        assertEquals("HSBS 3D", I18n.detected3dLabel("ja", Input3DFormat.SBS_HALF))
        assertEquals("SBS 3D", I18n.output3dLabel("zh", Output3DFormat.SBS))
        assertEquals("2D（单眼）", I18n.output3dLabel("zh", Output3DFormat.MONO2D))
        assertEquals("3D SBS", I18n.cardInputFormatLabel("zh", Input3DFormat.SBS))
        assertEquals("3D HSBS", I18n.cardInputFormatLabel("zh", Input3DFormat.SBS_HALF))
        assertEquals("自动（2D）", I18n.autoInputLabel("zh", Input3DFormat.FLAT_2D))
        assertEquals("自动（3D SBS）", I18n.autoInputLabel("zh", Input3DFormat.SBS))
        assertEquals("自动（3D HSBS）", I18n.autoInputLabel("zh", Input3DFormat.SBS_HALF))
        assertEquals("2D", I18n.cardOutputFormatLabel("zh", Output3DFormat.MONO2D))
        assertEquals("SBS", I18n.cardOutputFormatLabel("zh", Output3DFormat.SBS))
        assertEquals(
            "自动（2D） -> 3DS 2D",
            I18n.translate(
                "zh",
                "card_format_chain",
                I18n.autoInputLabel("zh", Input3DFormat.FLAT_2D),
                "3DS " + I18n.cardOutputFormatLabel("zh", Output3DFormat.MONO2D),
            ),
        )
        assertEquals(
            "Auto (3D HSBS) -> 3DS SBS",
            I18n.translate(
                "en",
                "card_format_chain",
                I18n.autoInputLabel("en", Input3DFormat.SBS_HALF),
                "3DS " + I18n.cardOutputFormatLabel("en", Output3DFormat.SBS),
            ),
        )
        val flatJob = Job(input3d = "auto", detected3d = "flat2d", output3d = "auto")
        assertEquals(Output3DFormat.MONO2D, flatJob.resolvedOutput3d(true))
        val stereoJob = Job(input3d = "auto", detected3d = "sbs_half", output3d = "auto")
        assertEquals(Output3DFormat.SBS, stereoJob.resolvedOutput3d(true))
        assertTrue(I18n.stereoOutLabel("ja", com.terry2010.retrovid.model.Output3DFormat.MONO2D).isNotEmpty())

        // Scan UI source for literal tr("...") keys used; every key must exist in the i18n table.
        val missing = ArrayList<String>()
        val uiDir = File("src/main/kotlin")
        val re = Regex("""tr\("([a-z0-9_]+)"""")
        val re2 = Regex("""I18n\.translate\([^,]+,\s*"([a-z0-9_]+)"""")
        uiDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { f ->
            val text = f.readText()
            for (m in re.findAll(text)) {
                val key = m.groupValues[1]
                if (I18n.lookup(key) == null) missing.add("${f.name}:$key")
            }
            for (m in re2.findAll(text)) {
                val key = m.groupValues[1]
                if (I18n.lookup(key) == null) missing.add("${f.name}:$key")
            }
        }
        assertTrue("untranslated literal keys: $missing", missing.isEmpty())
    }

    private fun texturedFrame(
        width: Int,
        height: Int,
        seed0: Long,
    ): ByteArray {
        var s = seed0

        fun next(): Long {
            s = s * 6364136223846793005L + 1442695040888963407L
            return s ushr 33
        }
        var img = FloatArray(width * height) { (next() and 0xFF).toFloat() }
        repeat(2) {
            val n = FloatArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    var acc = 0f
                    var c = 0
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            val xx = x + dx
                            val yy = y + dy
                            if (xx in 0 until width && yy in 0 until height) {
                                acc += img[yy * width + xx]
                                c++
                            }
                        }
                    }
                    n[y * width + x] = acc / c
                }
            }
            img = n
        }
        return ByteArray(width * height) { i -> (img[i] + ((next() % 24).toFloat() - 12f)).coerceIn(0f, 255f).toInt().toByte() }
    }

    private fun monoFrameBytes(
        w: Int = 320,
        h: Int = 180,
    ): ByteArray = texturedFrame(w, h, 42L)

    private fun sbsFrameBytes(
        w: Int = 320,
        h: Int = 180,
        shift: Int = 4,
    ): ByteArray {
        val half = w / 2
        val base = texturedFrame(half, h, 7L)
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until half) {
                out[y * w + x] = base[y * half + x]
                val sx = x + shift
                out[y * w + half + x] = if (sx < half) base[y * half + sx] else base[y * half + half - 1]
            }
        }
        return out
    }

    @Test
    fun cardFormatChainDetailLabelsAndOutputResolutionAreLinked() {
        assertEquals("3DS SBS", I18n.outputTargetLabel("zh", "3DS (SBS 3D)", Output3DFormat.SBS))
        assertEquals("3DS 2D", I18n.outputTargetLabel("zh", "3DS (SBS 3D)", Output3DFormat.MONO2D))
        assertEquals("PSP 2D", I18n.outputTargetLabel("en", "PSP (PlayStation Portable)", Output3DFormat.MONO2D))
        assertEquals("像素检测", I18n.detectSourceLabel("zh", "pixel"))
        assertEquals("元数据", I18n.detectSourceLabel("zh", "metadata"))
        assertEquals("文件名", I18n.detectSourceLabel("zh", "filename"))
        assertEquals("自动", I18n.detectSourceLabel("zh", null))
        assertEquals("pixel analysis", I18n.detectSourceLabel("en", "pixel"))
        assertEquals("打开 Bilibili", I18n.translate("zh", "detail_open_site", "Bilibili"))
        assertEquals("打开 YouTube", I18n.translate("zh", "detail_open_site", "YouTube"))
        assertEquals("复制网址", I18n.translate("zh", "detail_copy_url"))
        assertEquals("Convert", I18n.translate("en", "start"))
        assertEquals("转换", I18n.translate("zh", "start"))
        assertEquals("変換", I18n.translate("ja", "start"))
        assertEquals("自动识别（当前：3D SBS）", I18n.translate("zh", "detail_auto_option", "3D SBS"))
        assertEquals(
            "当前输出格式：3DS SBS",
            I18n.translate("zh", "detail_output_current", I18n.outputTargetLabel("zh", "3DS (SBS 3D)", Output3DFormat.SBS)),
        )

        val pendingAuto = Job(input3d = "auto", detected3d = null, output3d = "auto")
        assertEquals(Output3DFormat.MONO2D, pendingAuto.resolvedOutput3d(true))
        val manualFlat = Job(input3d = "flat2d", detected3d = "sbs", output3d = "sbs")
        assertEquals(Output3DFormat.MONO2D, manualFlat.resolvedOutput3d(true))
        val stereoOnSbsPreset = Job(input3d = "auto", detected3d = "sbs_half", output3d = "auto")
        assertEquals(Output3DFormat.SBS, stereoOnSbsPreset.resolvedOutput3d(true))
        val stereoOn2dPreset = Job(input3d = "sbs", output3d = "auto")
        assertEquals(Output3DFormat.MONO2D, stereoOn2dPreset.resolvedOutput3d(false))
        val stereoMonoOverride = Job(input3d = "sbs", output3d = "mono2d")
        assertEquals(Output3DFormat.MONO2D, stereoMonoOverride.resolvedOutput3d(true))
        val stereoExplicit = Job(input3d = "sbs_half", output3d = "sbs")
        assertEquals(Output3DFormat.SBS, stereoExplicit.resolvedOutput3d(true))
    }

    @Test
    fun remoteDetectWorkerWritesDetectionOnlyForAutoAndRespectsManual() =
        runBlocking {
            val root = Files.createTempDirectory("remote-detect").toFile()
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val db = AppDatabase.inMemory(ctx)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val store = RoomJobStore(db.jobDao())
                var resolveCalls = 0
                var duration = 20L
                val rvEntry = RemoteEntry(Site.BILIBILI, "BVdetect", "https://www.bilibili.com/video/BVdetect", "Detect", 20, "UP")
                val resolver =
                    object : RemoteResolver {
                        override suspend fun resolve(pageUrl: String): RemoteVideo {
                            resolveCalls++
                            return RemoteVideo(
                                rvEntry.copy(durationSecs = duration),
                                "https://cdn/v.mp4",
                                null,
                                listOf(listOf("User-Agent", "UA")),
                                30.0,
                                640,
                                360,
                            )
                        }

                        override suspend fun search(
                            site: Site,
                            query: String,
                            limit: Int,
                        ): List<RemoteEntry> = emptyList()

                        override suspend fun related(
                            site: Site,
                            vid: String,
                        ): List<RemoteEntry> = emptyList()

                        override suspend fun expandMulti(url: String): List<RemoteEntry>? = null

                        override suspend fun fetchSubtitles(
                            pageUrl: String,
                            langs: List<String>,
                            destDir: File,
                            stem: String,
                        ): List<File> = emptyList()

                        override fun version(): ResolverVersion = ResolverVersion("mock", "1", "mock")
                    }
                val bridge = UpstreamBridge(ProxyClientFactory())
                val loopback = LoopbackBridgeServer(bridge)
                var frame: ByteArray? = sbsFrameBytes()
                val coordinator =
                    RemoteDetectCoordinator(
                        jobStore = store,
                        resolverProvider = { resolver },
                        settingsProvider = { Settings() },
                        proxyModeProvider = { _, _ -> ProxyMode.Direct },
                        bridge = bridge,
                        loopback = loopback,
                        supervisor = RealProcessSupervisor(),
                        ffmpegPath = "/fake/ffmpeg",
                        env = emptyMap(),
                        scope = scope,
                        log = AppLog(),
                        frameExtractor = { _, _, _ -> frame },
                    )
                val autoId =
                    store.insert(
                        Job(
                            kind = JobKind.REMOTE,
                            displayName = "Detect",
                            sourceKey = "bilibili:BVdetect",
                            remoteSite = "bilibili",
                            remoteVid = "BVdetect",
                            remotePageUrl = rvEntry.url,
                            remoteDurationSecs = 20,
                            input3d = "auto",
                            orderKey = 1,
                        ),
                    )
                assertTrue(coordinator.detectJob(autoId))
                val autoJob = store.get(autoId)!!
                assertNotNull(autoJob.remoteRvJson)
                assertTrue(
                    "content detection should write SBS/HSBS, got ${autoJob.detected3d}",
                    autoJob.detected3d in setOf("sbs", "sbs_half"),
                )
                assertEquals("pixel", autoJob.detectSource)
                // second call without changes is a no-op (not needed)
                assertFalse(coordinator.detectJob(autoId))
                assertEquals(0, bridge.size()) // unregistered after detection

                // Manual input3d must not be overwritten; remote_rv still pre-resolved
                val manualId =
                    store.insert(
                        Job(
                            kind = JobKind.REMOTE,
                            displayName = "Manual",
                            sourceKey = "bilibili:BVmanual",
                            remoteSite = "bilibili",
                            remoteVid = "BVmanual",
                            remotePageUrl = rvEntry.url,
                            remoteDurationSecs = 20,
                            input3d = "flat2d",
                            orderKey = 2,
                        ),
                    )
                assertTrue(coordinator.detectJob(manualId))
                val manual = store.get(manualId)!!
                assertNotNull(manual.remoteRvJson)
                assertNull(manual.detected3d)

                // <4s remote entries skip content detection but still cache remote_rv
                duration = 2L
                val shortId =
                    store.insert(
                        Job(
                            kind = JobKind.REMOTE,
                            displayName = "Short",
                            sourceKey = "bilibili:BVshort",
                            remoteSite = "bilibili",
                            remoteVid = "BVshort",
                            remotePageUrl = rvEntry.url,
                            remoteDurationSecs = 2,
                            input3d = "auto",
                            orderKey = 3,
                        ),
                    )
                assertTrue(coordinator.detectJob(shortId))
                val shortJob = store.get(shortId)!!
                assertNotNull(shortJob.remoteRvJson)
                assertEquals("flat2d", shortJob.detected3d)
                assertEquals("auto", shortJob.detectSource)

                // Mono frames finalise as 2D (pixel evidence) instead of staying detecting.
                duration = 20L
                frame = monoFrameBytes()
                val monoId =
                    store.insert(
                        Job(
                            kind = JobKind.REMOTE,
                            displayName = "Mono",
                            sourceKey = "bilibili:BVmono",
                            remoteSite = "bilibili",
                            remoteVid = "BVmono",
                            remotePageUrl = rvEntry.url,
                            remoteDurationSecs = 20,
                            input3d = "auto",
                            orderKey = 5,
                        ),
                    )
                assertTrue(coordinator.detectJob(monoId))
                val monoJob = store.get(monoId)!!
                assertEquals("flat2d", monoJob.detected3d)
                assertEquals("pixel", monoJob.detectSource)
                assertEquals(Output3DFormat.MONO2D, monoJob.resolvedOutput3d(true))

                // No usable frames still finalise as conservative 2D fallback ("auto").
                frame = null
                val fallbackId =
                    store.insert(
                        Job(
                            kind = JobKind.REMOTE,
                            displayName = "Fallback",
                            sourceKey = "bilibili:BVfallback",
                            remoteSite = "bilibili",
                            remoteVid = "BVfallback",
                            remotePageUrl = rvEntry.url,
                            remoteDurationSecs = 20,
                            input3d = "auto",
                            orderKey = 6,
                        ),
                    )
                assertTrue(coordinator.detectJob(fallbackId))
                val fallbackJob = store.get(fallbackId)!!
                assertEquals("flat2d", fallbackJob.detected3d)
                assertEquals("auto", fallbackJob.detectSource)

                // Async request path records attempted ids
                val asyncId =
                    store.insert(
                        Job(
                            kind = JobKind.REMOTE,
                            displayName = "Async",
                            sourceKey = "bilibili:BVasync",
                            remoteSite = "bilibili",
                            remoteVid = "BVasync",
                            remotePageUrl = rvEntry.url,
                            remoteDurationSecs = 2,
                            input3d = "auto",
                            orderKey = 4,
                        ),
                    )
                coordinator.requestDetect(asyncId)
                val deadline = System.currentTimeMillis() + 3000
                while (System.currentTimeMillis() < deadline && store.get(asyncId)!!.remoteRvJson == null) Thread.sleep(20)
                assertNotNull(store.get(asyncId)!!.remoteRvJson)
                coordinator.requestDetect(asyncId) // already attempted -> ignored
                assertTrue(coordinator.attemptedIds().contains(asyncId))
                loopback.stop()
            } finally {
                scope.cancel()
                db.close()
                root.deleteRecursively()
            }
        }

    @Test
    fun updateControllerChecksAnnouncementAndSkipVersionOverMockEndpoint() =
        runBlocking {
            val root = Files.createTempDirectory("update-test").toFile()
            val server = MockWebServer()
            server.start()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val settings = SettingsRepository.forFile(File(root, "settings.preferences_pb"), settingsScope)
                settings.load()
                val ctx = ApplicationProvider.getApplicationContext<Context>()
                val log = AppLog(File(root, "log.txt"))
                val notifier = NotificationHelper(ctx)
                val installer = ApkInstaller(ctx)
                val uc =
                    UpdateController(
                        context = ctx,
                        settings = settings,
                        log = log,
                        installer = installer,
                        scope = scope,
                        versionName = "1.0.0",
                        endpoint = server.url("/retrovid/v1/check").toString(),
                        selfUpdateEnabled = true,
                        notifier = notifier,
                        currentLang = { "zh" },
                        systemLang = { "fr-FR" },
                    )
                server.enqueue(
                    MockResponse().setResponseCode(200).setBody(
                        """{"latest":"2.0.0","url":"https://github.com/terry2010/retrovid-android/releases/tag/v2.0.0","notes":"legacy",
                   "notes_i18n":{"en":"**New** features","zh":"**新**功能 [docs](https://example.com)","ja":"新機能"},
                   "assets":{"RetroVid-2.0.0-android.apk":"${"a".repeat(64)}"}}""",
                    ),
                )
                uc.checkNow()
                val avail = uc.state.value as UpdateUiState.Available
                assertEquals("2.0.0", avail.info.latest)
                assertEquals(
                    "https://github.com/terry2010/retrovid-android/releases/tag/v2.0.0",
                    avail.info.url,
                )
                assertEquals("新功能 docs (https://example.com)", avail.announcement)
                val req = server.takeRequest()
                assertTrue(req.path!!.contains("os=android"))
                assertTrue(req.path!!.contains("arch=arm64"))
                assertTrue(req.path!!.contains("lang=fr"))
                assertTrue(req.path!!.contains("t=rv1."))
                assertTrue(req.path!!.contains("iid="))
                // Skip version persists and suppresses automatic prompt
                uc.skipCurrent()
                var tries = 0
                while (settings.state.value.updateSkipVersion != "2.0.0" && tries < 100) {
                    Thread.sleep(20)
                    tries++
                }
                assertEquals("2.0.0", settings.state.value.updateSkipVersion)
                assertEquals(UpdateUiState.Idle, uc.state.value)
                assertNull(
                    uc.activeUpdateInfo
                        ?.latest
                        ?.takeIf { it != "2.0.0" }
                        ?.let { "x" },
                )
                // Auto check suppresses skipped version
                settings.update { it.copy(updateLastAttemptDay = "") }
                server.enqueue(MockResponse().setResponseCode(200).setBody("""{"latest":"2.0.0"}"""))
                uc.maybeAutoCheckOnStart()
                assertEquals(UpdateUiState.Idle, uc.state.value)
                assertNotNull(server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS))
                // Manual check bypasses skip
                server.enqueue(MockResponse().setResponseCode(200).setBody("""{"latest":"2.0.0"}"""))
                uc.checkNow()
                assertTrue(uc.state.value is UpdateUiState.Available)
                assertNotNull(server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS))
                // Newer version unlocks automatic prompt
                settings.update { it.copy(updateLastAttemptDay = "") }
                server.enqueue(MockResponse().setResponseCode(200).setBody("""{"latest":"2.0.1","notes_i18n":{"en":"fix"}}"""))
                uc.maybeAutoCheckOnStart()
                val avail2 = uc.state.value as UpdateUiState.Available
                assertEquals("2.0.1", avail2.info.latest)
                assertEquals("fix", avail2.announcement)
                assertNotNull(server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS))
                // Daily throttling: latest equals current -> no prompt & only one request per UTC day
                server.enqueue(MockResponse().setResponseCode(200).setBody("""{"latest":"1.0.0"}"""))
                settings.update { it.copy(updateLastAttemptDay = "") }
                uc.maybeAutoCheckOnStart()
                assertEquals(
                    com.terry2010.retrovid.update.UpdateProtocol
                        .currentUtcDay(),
                    settings.state.value.updateLastAttemptDay,
                )
                assertNotNull(server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS))
                uc.maybeAutoCheckOnStart()
                assertNull(server.takeRequest(200, java.util.concurrent.TimeUnit.MILLISECONDS))
                // Manual failure is silent (treated as no update)
                server.enqueue(MockResponse().setResponseCode(500))
                uc.checkNow()
                assertEquals(UpdateUiState.UpToDate, uc.state.value)
                assertNotNull(server.takeRequest(1, java.util.concurrent.TimeUnit.SECONDS))
                // play flavor channel doesn't offer install download
                val play =
                    UpdateController(
                        context = ctx,
                        settings = settings,
                        log = log,
                        installer = installer,
                        scope = scope,
                        versionName = "1.0.0",
                        endpoint = server.url("/check2").toString(),
                        selfUpdateEnabled = false,
                        notifier = notifier,
                        currentLang = { "en" },
                        systemLang = { "ja-JP" },
                    )
                server.enqueue(MockResponse().setResponseCode(200).setBody("""{"latest":"3.0.0"}"""))
                play.checkNow()
                assertTrue(play.state.value is UpdateUiState.Available)
                play.startDownload()
                val fail = play.state.value as UpdateUiState.Failed
                assertEquals("app_store_channel", fail.message)
            } finally {
                scope.cancel()
                settingsScope.cancel()
                server.shutdown()
                root.deleteRecursively()
            }
        }

    @Test
    fun outputShareProviderUriCarriesRealFilenameForOemSharesheets() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val target = android.net.Uri.parse("content://media/external/video/media/123456")
        OutputShareProvider.clearEntriesForTest()
        val uri = OutputShareProvider.uri(ctx, target, "我的视频 第1集.mkv", "video/x-matroska")
        assertEquals("我的视频 第1集.mkv", uri.lastPathSegment)
        val segments = uri.pathSegments
        assertEquals(listOf("v"), segments.take(1))
        assertEquals(3, segments.size)
        assertEquals(32, segments[1].length)
        assertEquals(target, OutputShareProvider.targetForTest(uri))
        // No client-controlled target/mime query params on the granted URI.
        assertNull(uri.query)
        assertFalse(uri.toString().contains("123456"))
        assertTrue(uri.toString().startsWith("content://"))
        assertEquals(ctx.packageName + ".outshare", uri.authority)
        // A rewritten path/query cannot resolve to any other target.
        val tampered = uri.buildUpon().appendQueryParameter("target", "file:///data/data/x").build()
        assertEquals(target, OutputShareProvider.targetForTest(tampered))
        assertNull(OutputShareProvider.targetForTest(uri.buildUpon().path("/v/deadbeef/other.mkv").build()))
    }

    @Test
    fun remoteDetectProbesOnlineSourceAndNotifiesUi() =
        runBlocking {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val db = AppDatabase.inMemory(ctx)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val store = RoomJobStore(db.jobDao())
                val probeJson =
                    """
                    {"format":{"duration":"120.0","size":"1234567","format_name":"mp4"},
                     "streams":[
                       {"index":0,"codec_type":"video","codec_name":"h264","width":1280,"height":720,
                        "pix_fmt":"yuv420p","avg_frame_rate":"30/1","r_frame_rate":"30/1"},
                       {"index":1,"codec_type":"audio","codec_name":"aac","channels":2,"sample_rate":"44100"}
                     ]}
                    """.trimIndent()
                val summary = ProbeParser.parse(probeJson)!!
                val entry = RemoteEntry(Site.BILIBILI, "BVprobe", "https://www.bilibili.com/video/BVprobe", "Probe Title", 120, "UP")
                val resolver =
                    object : RemoteResolver {
                        override suspend fun resolve(pageUrl: String): RemoteVideo =
                            RemoteVideo(entry, "https://cdn/video.mp4", null, listOf(listOf("Referer", "https://www.bilibili.com")), 30.0, 1280, 720)

                        override suspend fun search(site: Site, query: String, limit: Int): List<RemoteEntry> = emptyList()

                        override suspend fun related(site: Site, vid: String): List<RemoteEntry> = emptyList()

                        override suspend fun expandMulti(url: String): List<RemoteEntry>? = null

                        override suspend fun fetchSubtitles(pageUrl: String, langs: List<String>, destDir: File, stem: String): List<File> = emptyList()

                        override fun version(): ResolverVersion = ResolverVersion("mock", "1", "mock")
                    }
                var updatedCalls = 0
                var probedUrl: String? = null
                val bridge = UpstreamBridge(ProxyClientFactory())
                val loopback = LoopbackBridgeServer(bridge)
                val coordinator =
                    RemoteDetectCoordinator(
                        jobStore = store,
                        resolverProvider = { resolver },
                        settingsProvider = { Settings() },
                        proxyModeProvider = { _, _ -> ProxyMode.Direct },
                        bridge = bridge,
                        loopback = loopback,
                        supervisor = RealProcessSupervisor(),
                        ffmpegPath = "/fake/ffmpeg",
                        env = emptyMap(),
                        scope = scope,
                        log = AppLog(),
                        probeUrl = { url ->
                            probedUrl = url
                            summary
                        },
                        onJobUpdated = { updatedCalls++ },
                    )
                val id =
                    store.insert(
                        Job(
                            kind = JobKind.REMOTE,
                            displayName = "Probe Title",
                            sourceKey = "bilibili:BVprobe",
                            remoteSite = "bilibili",
                            remoteVid = "BVprobe",
                            remotePageUrl = entry.url,
                            remoteDurationSecs = 120,
                            input3d = "flat2d",
                            orderKey = 1,
                        ),
                    )
                assertTrue(coordinator.detectJob(id))
                val probed = store.get(id)!!
                assertNotNull(probed.probeJson)
                assertEquals(1280, ProbeParser.parse(probed.probeJson!!)!!.width)
                assertEquals(720, ProbeParser.parse(probed.probeJson!!)!!.height)
                assertTrue(probed.probeJson!!.contains("h264"))
                assertNull(probed.errorCode)
                assertTrue(probedUrl!!.startsWith("http://127.0.0.1:"))
                assertTrue(updatedCalls >= 2)
                loopback.stop()
            } finally {
                scope.cancel()
                db.close()
            }
        }

    @Test
    fun localLibraryProjectionKeepsConvertedOutputWhenInboxInputIsGone() {
        val root = Files.createTempDirectory("lib-proj").toFile()
        try {
            val out = File(root, "1.mkv").apply { writeBytes(ByteArray(64) { 1 }) }
            val job =
                Job(
                    id = 9,
                    kind = JobKind.LOCAL,
                    displayName = "Converted Local",
                    stagedPath = File(root, "missing-input.mkv").absolutePath,
                    status = JobStatus.DONE,
                    outputUri = "content://media/external/video/media/9",
                )
            val outProbe =
                ProbeSummary(
                    durationSecs = 60.0,
                    formatName = "matroska,webm",
                    width = 800,
                    height = 240,
                    fps = 24.0,
                    videoCodec = "h264",
                    videoPixFmt = "yuv420p",
                )
            // Input deleted by post-conversion cleanup: output copy must keep the entry.
            val projected =
                buildLocalLibraryItem(
                    job = job,
                    inputPath = job.stagedPath,
                    inputProbe = null,
                    outputPath = out.absolutePath,
                    outputProbe = outProbe,
                    input3d = Input3DFormat.SBS,
                    output3d = Output3DFormat.SBS,
                )
            assertNotNull(projected)
            projected!!
            assertEquals(9L, projected.id)
            assertEquals("Converted Local", projected.title)
            assertNull(projected.inputPath)
            assertEquals(out.absolutePath, projected.outputPath)
            assertEquals(60.0, projected.durationSecs, 0.001)
            assertEquals(Output3DFormat.SBS, projected.output3d)

            // Neither input nor output exists -> entry is dropped.
            val gone =
                buildLocalLibraryItem(
                    job = job,
                    inputPath = File(root, "gone.mkv").absolutePath,
                    inputProbe = null,
                    outputPath = File(root, "gone-out.mkv").absolutePath,
                    outputProbe = null,
                    input3d = Input3DFormat.SBS,
                    output3d = Output3DFormat.SBS,
                )
            assertNull(gone)
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun serverUiStatusSeparatesHotspotWifiAndOtherAddresses() {
        val hotspot = NetworkClassifier.fromStringAddress("swlan0", "192.168.43.1")
        val wifi = NetworkClassifier.fromStringAddress("wlan0", "192.168.1.23")
        val other = NetworkClassifier.fromStringAddress("eth0", "10.0.0.2")
        val status =
            ServerUiStatus(
                running = true,
                port = 8741,
                addresses = listOf(hotspot, wifi, other),
            )
        assertEquals(listOf("192.168.43.1"), status.hotspotAddresses.map { it.ip })
        assertTrue(status.hotspotAddresses.all { it.isHotspotCandidate })
        assertEquals(listOf("192.168.1.23"), status.wifiAddresses.map { it.ip })
        assertEquals(listOf("10.0.0.2"), status.otherAddresses.map { it.ip })
        assertEquals("http://192.168.43.1:8741/", status.primaryUrl)
        assertEquals(
            "http://192.168.1.23:8741/",
            status.copy(selectedIp = "192.168.1.23").primaryUrl,
        )
        assertEquals(
            "http://10.0.0.2:8741/",
            status.copy(selectedIp = "10.0.0.2").primaryUrl,
        )

        val wifiOnly = ServerUiStatus(running = true, port = 8741, addresses = listOf(wifi, other))
        assertTrue(wifiOnly.hotspotAddresses.isEmpty())
        assertEquals(listOf("192.168.1.23"), wifiOnly.wifiAddresses.map { it.ip })
        assertEquals("http://192.168.1.23:8741/", wifiOnly.primaryUrl)
    }

    @Test
    fun nextStreamAddressCyclesThroughSelectableAddresses() {
        val hotspot = NetworkClassifier.fromStringAddress("swlan0", "192.168.43.1")
        val wifi = NetworkClassifier.fromStringAddress("wlan0", "192.168.1.23")
        val other = NetworkClassifier.fromStringAddress("eth0", "10.0.0.2")
        val selectable = listOf(hotspot, wifi, other)
        assertEquals(wifi, nextStreamAddress(hotspot, selectable))
        assertEquals(other, nextStreamAddress(wifi, selectable))
        assertEquals(hotspot, nextStreamAddress(other, selectable))
        assertEquals(hotspot, nextStreamAddress(hotspot, emptyList()))
        val unknown = NetworkClassifier.fromStringAddress("wlan0", "1.2.3.4")
        assertEquals(hotspot, nextStreamAddress(unknown, selectable))
    }

    @Test
    fun qrBitmapIsCrispFullSizeAndDecodable() {
        val url = "http://192.168.43.1:8741/"
        val bitmap = generateQrBitmap(url, 512)
        assertNotNull(bitmap)
        bitmap!!
        assertEquals(512, bitmap.width)
        assertEquals(512, bitmap.height)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue("QR must contain black modules", pixels.any { it == 0xFF000000.toInt() })
        assertTrue("QR must contain white background", pixels.any { it == 0xFFFFFFFF.toInt() })
        val source = com.google.zxing.RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        val decoded =
            com.google.zxing.qrcode.QRCodeReader()
                .decode(com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source)))
        assertEquals(url, decoded.text)
    }
}
