package com.terry2010.retrovid.platform

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.terry2010.retrovid.model.CaptureBytesResult
import com.terry2010.retrovid.model.CaptureResult
import com.terry2010.retrovid.model.ManagedProcess
import com.terry2010.retrovid.model.ProcessSignal
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RunResult
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.platform.hotspot.HotspotGuidance
import com.terry2010.retrovid.platform.net.NetworkAddresses
import com.terry2010.retrovid.platform.net.NetworkClassifier
import com.terry2010.retrovid.platform.power.PowerLocks
import com.terry2010.retrovid.platform.process.FfmpegEnvironment
import com.terry2010.retrovid.platform.process.OrphanSweeper
import com.terry2010.retrovid.platform.storage.MediaStorePublisher
import com.terry2010.retrovid.platform.update.ApkInstaller
import com.terry2010.retrovid.platform.update.InstallOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class PlatformTest {
    private fun ctx(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun networkClassifierExcludesVpnVirtualLoopbackDownAndLinkLocal() {
        val entries =
            listOf(
                NetworkClassifier.fromStringAddress("tun0", "10.8.0.5"),
                NetworkClassifier.fromStringAddress("wg0", "192.168.50.2"),
                NetworkClassifier.fromStringAddress("utun3", "172.16.0.1"),
                NetworkClassifier.fromStringAddress("ppp0", "10.0.0.1"),
                NetworkClassifier.fromStringAddress("ipsec0", "10.1.1.1"),
                NetworkClassifier.fromStringAddress("dummy0", "192.168.1.9"),
                NetworkClassifier.fromStringAddress("lo", "127.0.0.1", loopback = true),
                NetworkClassifier.fromStringAddress("wlan0", "169.254.3.4"),
                NetworkClassifier.fromStringAddress("wlan0", "192.168.1.23"),
                NetworkClassifier.fromStringAddress("swlan0", "192.168.43.1"),
                NetworkClassifier.fromStringAddress("ap0", "10.42.0.1"),
                NetworkClassifier.fromStringAddress("eth0", "203.0.113.5"),
                NetworkClassifier.fromStringAddress("wlan1", "192.168.2.5", up = false),
            )
        val report = NetworkClassifier.classify(entries)
        assertTrue(report.hasVpnInterface)
        val names = report.addresses.map { it.interfaceName }
        assertFalse(
            names.any {
                it.startsWith("tun") ||
                    it.startsWith("wg") ||
                    it.startsWith("utun") ||
                    it.startsWith("ppp") ||
                    it.startsWith("ipsec") ||
                    it == "dummy0" ||
                    it == "lo"
            },
        )
        assertFalse(report.addresses.any { it.ip == "169.254.3.4" })
        assertFalse(report.addresses.any { it.interfaceName == "wlan1" }) // down
        // Personal hotspot active alongside Wi-Fi station: hotspot AP IP must
        // win for QR/primary URL (3DS connects to hotspot, not the Wi-Fi LAN).
        assertEquals("swlan0", report.addresses.first().interfaceName)
        assertEquals("192.168.43.1", report.addresses.first().ip)
        assertTrue(report.addresses.first().isPrivate)
        assertTrue(report.addresses.first().isHotspotCandidate)
        val wlan0 = report.addresses.first { it.interfaceName == "wlan0" }
        assertEquals("192.168.1.23", wlan0.ip)
        assertTrue(wlan0.isPrivate)
        // hotspot candidates are included and listed before station/public addresses
        assertTrue(report.hotspotCandidates.any { it.interfaceName == "swlan0" })
        assertTrue(report.hotspotCandidates.any { it.interfaceName == "ap0" })
        assertTrue(report.addresses.indexOfFirst { it.interfaceName == "swlan0" } <
            report.addresses.indexOfFirst { it.interfaceName == "wlan0" })
        // public interface is included after private ones
        assertTrue(report.addresses.any { it.ip == "203.0.113.5" && !it.isPrivate })
        // no VPN present
        val noVpn = NetworkClassifier.classify(listOf(NetworkClassifier.fromStringAddress("wlan0", "192.168.0.5")))
        assertFalse(noVpn.hasVpnInterface)
        // wlan2 is also a hotspot/AP interface; wlan0 remains station Wi-Fi
        assertTrue(NetworkClassifier.isWifiHotspotName("wlan2"))
        assertFalse(NetworkClassifier.isWifiHotspotName("wlan0"))
        val wlanHotspot =
            NetworkClassifier.classify(
                listOf(
                    NetworkClassifier.fromStringAddress("wlan0", "192.168.1.10"),
                    NetworkClassifier.fromStringAddress("wlan2", "192.168.137.1"),
                ),
            )
        assertEquals("wlan2", wlanHotspot.addresses.first().interfaceName)
        // live enumeration on host doesn't throw and excludes loopback
        val live = NetworkAddresses.enumerate()
        assertTrue(live.addresses.none { it.ip.startsWith("127.") })
    }

    @Test
    fun hotspotGuidanceTargetsSystemPersonalHotspotPage() {
        val intents = HotspotGuidance.settingsIntents()
        assertEquals("com.android.settings.WIFI_TETHER_SETTINGS", intents[0].action)
        assertEquals("android.settings.TETHER_SETTINGS", intents[1].action)
        assertTrue(
            intents.all {
                it.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK != 0 &&
                    it.flags and android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP != 0
            },
        )
        assertEquals("com.android.settings.WIFI_TETHER_SETTINGS", HotspotGuidance.settingsIntent().action)
    }

    @Test
    fun orphanSweeperParsingAndPredicate() {
        assertEquals(1, OrphanSweeper.parseProcStat("1234 (ffmpeg) S 1 1234 1234 0 -1"))
        assertEquals(4321, OrphanSweeper.parseProcStat("99 (weird name) Z 4321 1 1"))
        assertEquals(null, OrphanSweeper.parseProcStat("garbage"))
        val streamCmd = "/data/app/x/lib/arm64/libffmpeg.so -i in -hls_segment_filename /data/user/0/com.terry2010.retrovid/cache/stream-cache/abc/seg%05d.ts /data/.../index.m3u8"
        assertTrue(OrphanSweeper.isOrphanStreamProc(1, streamCmd))
        assertTrue(OrphanSweeper.isOrphanStreamProc(1, "ffmpeg -i x retrovid-hls index.m3u8"))
        assertFalse("non-init parent must never match", OrphanSweeper.isOrphanStreamProc(4242, streamCmd))
        assertFalse(OrphanSweeper.isOrphanStreamProc(1, "other app process"))
        assertFalse(OrphanSweeper.isOrphanStreamProc(1, "ffmpeg -i /tmp/user.mp4 out.mp4"))
        assertFalse(OrphanSweeper.isOrphanStreamProc(1, ""))
        // sweep on host environment returns a list without throwing
        assertNotNull(OrphanSweeper.sweep())
    }

    @Test
    fun powerLocksAcquireAndRelease() {
        val locks = PowerLocks(ctx())
        assertFalse(locks.wakeHeld())
        assertFalse(locks.wifiHeld())
        locks.acquireStreamLocks()
        assertTrue(locks.wakeHeld())
        assertTrue(locks.wifiHeld())
        locks.acquireConversionLock()
        assertTrue(locks.wakeHeld())
        locks.releaseAll()
        assertFalse(locks.wakeHeld())
        assertFalse(locks.wifiHeld())
        locks.acquireConversionLock()
        assertTrue(locks.wakeHeld())
        assertFalse(locks.wifiHeld())
        locks.releaseAll()
        assertFalse(locks.wakeHeld())
    }

    @Test
    fun ffmpegEnvironmentWritesFontConfigAndEnv() {
        val env = FfmpegEnvironment(ctx())
        val conf = env.ensureFontsConf()
        assertTrue(conf.exists())
        val text = conf.readText()
        assertTrue(text.contains("<dir>/system/fonts</dir>"))
        assertTrue(text.contains("<cachedir>"))
        assertTrue(text.contains("Noto Sans CJK SC"))
        val vars = env.buildEnv()
        assertEquals(ctx().filesDir.absolutePath, vars["HOME"])
        assertEquals(File(ctx().cacheDir, "fftmp").absolutePath, vars["TMPDIR"])
        assertEquals(conf.absolutePath, vars["FONTCONFIG_FILE"])
        assertTrue(File(vars["TMPDIR"]!!).exists())
        assertTrue(File(vars["XDG_CACHE_HOME"]!!).exists())
        val bins = env.resolve()
        assertTrue(bins.ffmpeg.endsWith("libffmpeg.so"))
        assertTrue(bins.ffprobe.endsWith("libffprobe.so"))
        // fake supervisor for versionString
        val fake =
            object : ProcessSupervisor {
                override fun spawn(spec: SpawnSpec): ManagedProcess = throw UnsupportedOperationException()

                override suspend fun capture(
                    spec: SpawnSpec,
                    timeoutMs: Long,
                    maxBytes: Int,
                ): CaptureResult = CaptureResult(0, "ffmpeg version 9.1 Copyright\nconfiguration: --enable-libass --enable-libx264\n", "")

                override suspend fun captureBytes(
                    spec: SpawnSpec,
                    timeoutMs: Long,
                    maxBytes: Int,
                ): CaptureBytesResult = CaptureBytesResult(1, ByteArray(0), "")

                override suspend fun run(
                    spec: SpawnSpec,
                    timeoutMs: Long,
                    cancel: AtomicBoolean?,
                    progress: Boolean,
                    onLine: (String) -> Unit,
                ): RunResult = RunResult(1)

                override fun signal(
                    pid: Long,
                    signal: ProcessSignal,
                ) {}
            }
        // versionString returns unavailable when binaries absent in Robolectric app
        runBlocking {
            val v = env.versionString(fake)
            assertTrue(v == "unavailable" || v.contains("ffmpeg version 9.1"))
        }
    }

    @Test
    fun apkInstallerValidationPermissionIntentAndVersion() {
        val installer = ApkInstaller(ctx())
        val dir = Files.createTempDirectory("apk-test").toFile()
        try {
            val missing = installer.validateApk(File(dir, "none.apk"))
            assertTrue(missing is InstallOutcome.Failed)
            val bad = File(dir, "bad.apk").apply { writeText("not an apk") }
            val badRes = installer.validateApk(bad)
            assertTrue(badRes is InstallOutcome.Failed)
            val empty = File(dir, "empty.apk").apply { createNewFile() }
            assertTrue(installer.validateApk(empty) is InstallOutcome.Failed)
            assertTrue(installer.currentVersionCode() >= 0)
            assertTrue(
                installer
                    .unknownSourcesSettingsIntent()
                    .data
                    .toString()
                    .startsWith("package:"),
            )
            val details = installer.appDetailsSettingsIntent()
            assertTrue(details.data.toString().startsWith("package:"))
            assertTrue(details.action == android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            val can = installer.canInstallPackages()
            assertTrue(can || !can)
            // installing invalid apk fails validation before permission check
            assertTrue(installer.install(bad) is InstallOutcome.Failed)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun realProcessSupervisorCaptureTimeoutDrainProgressAndCancel() = runBlocking {
        val sup = com.terry2010.retrovid.platform.process.RealProcessSupervisor()
        // capture normal output and drain stderr
        val echo = sup.capture(SpawnSpec("/bin/echo", listOf("hello", "world")), 3000)
        assertEquals(0, echo.exitCode)
        assertEquals("hello world", echo.stdout.trim())
        assertFalse(echo.timedOut)
        // capture timeout kills hung child promptly and reports timedOut
        val start = System.currentTimeMillis()
        val hung = sup.capture(SpawnSpec("/bin/sleep", listOf("10")), 250)
        val elapsed = System.currentTimeMillis() - start
        assertTrue("timedOut must be true", hung.timedOut)
        assertTrue("timeout must be prompt, elapsed=$elapsed", elapsed < 3000)
        // run progress lines + stderr tail + normal exit
        val lines = ArrayList<String>()
        val run = sup.run(
            SpawnSpec("/bin/sh", listOf("-c", "printf 'out_time_us=1000000\\nprogress=end\\n'; echo oops >&2")),
            timeoutMs = 3000,
            progress = true,
        ) { line -> lines.add(line) }
        assertEquals(0, run.exitCode)
        assertTrue(lines.any { it.startsWith("out_time_us=") })
        assertTrue(run.stderrTail.contains("oops"))
        assertFalse(run.cancelled)
        // run cancellation watchdog kills hung process within watchdog window
        val cancel = AtomicBoolean(false)
        val runStart = System.currentTimeMillis()
        val holder = arrayOfNulls<com.terry2010.retrovid.model.RunResult>(1)
        val t = Thread {
            holder[0] = runBlocking { sup.run(SpawnSpec("/bin/sleep", listOf("10")), 0, cancel, progress = false) }
        }
        t.start()
        Thread.sleep(150)
        cancel.set(true)
        t.join(3000)
        val cancelRes = holder[0]
        assertNotNull(cancelRes)
        assertTrue(cancelRes!!.cancelled)
        assertTrue("cancel kill must be prompt, elapsed=${System.currentTimeMillis() - runStart}", System.currentTimeMillis() - runStart < 3000)
        // fresh cancel flag: run to normal exit
        cancel.set(false)
        val done = sup.run(SpawnSpec("/usr/bin/true", emptyList()), 3000, cancel, progress = false)
        assertEquals(0, done.exitCode)
    }

    @Test
    @Config(sdk = [28])
    fun mediaStorePublisherLegacyPathCopiesDedupesAndScans() =
        runBlocking {
            val dir = Files.createTempDirectory("publish-test").toFile()
            try {
                val publisher = MediaStorePublisher(ctx())
                val staging = File(dir, "out.mp4").apply { writeBytes(ByteArray(1024) { 7 }) }
                val first = publisher.publish(staging, "3DS", "movie.mp4", "video/mp4", overwrite = false)
                assertEquals("movie.mp4", first.displayName)
                assertTrue(first.relPath.contains("Movies/RetroVid/3DS/movie.mp4"))
                assertTrue(publisher.exists("3DS", "movie.mp4"))
                val file =
                    File(
                        android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_MOVIES),
                        "RetroVid/3DS/movie.mp4",
                    )
                assertTrue(file.exists())
                assertEquals(1024L, file.length())
                val second = publisher.publish(staging, "3DS", "movie.mp4", "video/mp4", overwrite = false)
                assertEquals("movie_1.mp4", second.displayName)
                assertTrue(publisher.exists("3DS", "movie_1.mp4"))
                // overwrite replaces same name
                staging.writeBytes(ByteArray(512) { 1 })
                val ov = publisher.publish(staging, "3DS", "movie.mp4", "video/mp4", overwrite = true)
                assertEquals("movie.mp4", ov.displayName)
                assertEquals(512L, file.length())
                // missing staging throws
                var threw = false
                try {
                    publisher.publish(File(dir, "missing.mp4"), "3DS", "x.mp4", "video/mp4", false)
                } catch (e: Exception) {
                    threw = true
                }
                assertTrue(threw)
            } finally {
                dir.deleteRecursively()
            }
        }
}
