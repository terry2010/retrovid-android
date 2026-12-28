package com.terry2010.retrovid.platform

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.terry2010.retrovid.model.CaptureBytesResult
import com.terry2010.retrovid.model.CaptureResult
import com.terry2010.retrovid.model.ManagedProcess
import com.terry2010.retrovid.model.ProcessSignal
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.RunResult
import com.terry2010.retrovid.model.SpawnSpec
import com.terry2010.retrovid.platform.hotspot.HotspotGuidance
import com.terry2010.retrovid.platform.power.PowerLocks
import com.terry2010.retrovid.platform.process.FfmpegEnvironment
import com.terry2010.retrovid.platform.process.RealManagedProcess
import com.terry2010.retrovid.platform.process.RealProcessSupervisor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class PlatformProcessAndMiscTest {
    private fun ctx(): Context = ApplicationProvider.getApplicationContext()

    private class FakeCaptureSup : ProcessSupervisor {
        var captureHandler: (SpawnSpec) -> CaptureResult = { CaptureResult(0, "", "") }

        override fun spawn(spec: SpawnSpec): ManagedProcess = throw UnsupportedOperationException()

        override suspend fun capture(
            spec: SpawnSpec,
            timeoutMs: Long,
            maxBytes: Int,
        ): CaptureResult = captureHandler(spec)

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
        ) = Unit
    }

    @Test
    fun realManagedProcessLifecycleAndCallbacks() {
        val reaped = ArrayList<Long>()
        val live = ProcessBuilder("/bin/sleep", "5").start()
        val managed = RealManagedProcess(live, 42L) { reaped.add(it) }
        assertEquals(42L, managed.pid)
        assertNull(managed.exitValueOrNull())
        assertNotNull(managed.stdout)
        assertNotNull(managed.stderr)
        managed.destroy()
        val code = managed.waitFor()
        assertTrue("destroy should terminate sleep, code=$code", code != 0)
        assertEquals(listOf(42L), reaped)
        // Second waitFor must not invoke onReaped again.
        managed.waitFor()
        assertEquals(1, reaped.size)
        managed.destroyForcibly()
        assertNotNull(managed.exitValueOrNull())

        val finished = ProcessBuilder("/bin/sh", "-c", "printf out; printf err >&2; exit 3").start()
        val done = RealManagedProcess(finished, -1L)
        assertEquals(3, done.waitFor())
        assertEquals("out", done.stdout.bufferedReader().readText())
        assertEquals("err", done.stderr.bufferedReader().readText())
        assertEquals(3, done.exitValueOrNull())
    }

    @Test
    fun childPidRegistryHelpersThroughReflection() {
        val cls = Class.forName("com.terry2010.retrovid.platform.process.ChildPidRegistry")
        val instance = cls.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
        val parse = cls.getDeclaredMethod("parsePpid", String::class.java).apply { isAccessible = true }
        assertEquals(123, parse.invoke(instance, "99 (ffmpeg) S 123 456 0"))
        assertEquals(1, parse.invoke(instance, "99 (weird (name)) R 1 0"))
        assertNull(parse.invoke(instance, "garbage"))
        assertNull(parse.invoke(instance, "99 (ffmpeg)"))
        assertNull(parse.invoke(instance, "99 (ffmpeg) S"))
        assertNull(parse.invoke(instance, "99 (ffmpeg) S notanint"))

        val reflectionPid = cls.getDeclaredMethod("reflectionPid", Process::class.java).apply { isAccessible = true }
        val p = ProcessBuilder("/bin/sleep", "5").start()
        try {
            val pid = reflectionPid.invoke(instance, p) as Long
            assertTrue("pid must be -1 or positive, got $pid", pid == -1L || pid > 0)
        } finally {
            p.destroyForcibly()
            p.waitFor()
        }
    }

    @Test
    fun realProcessSupervisorCaptureBytesZeroTimeoutRunTimeoutAndSignals() =
        runBlocking {
            val sup = RealProcessSupervisor()
            val bytes =
                sup.captureBytes(
                    SpawnSpec("/bin/sh", listOf("-c", "printf 0123456789; printf stderr-tail >&2")),
                    timeoutMs = 3000,
                    maxBytes = 4,
                )
            assertEquals(0, bytes.exitCode)
            assertEquals("0123", String(bytes.bytes))
            assertTrue(bytes.stderr.startsWith("stde"))
            assertFalse(bytes.timedOut)

            val timeoutStart = System.currentTimeMillis()
            val timedOut = sup.captureBytes(SpawnSpec("/bin/sleep", listOf("5")), timeoutMs = 150, maxBytes = 100)
            assertTrue(timedOut.timedOut)
            assertTrue("captureBytes timeout must be prompt", System.currentTimeMillis() - timeoutStart < 3000)

            val zeroTimeout = sup.capture(SpawnSpec("/bin/echo", listOf("zero-timeout")), timeoutMs = 0)
            assertEquals(0, zeroTimeout.exitCode)
            assertEquals("zero-timeout", zeroTimeout.stdout.trim())
            assertFalse(zeroTimeout.timedOut)

            val runStart = System.currentTimeMillis()
            val runTimeout = sup.run(SpawnSpec("/bin/sleep", listOf("5")), timeoutMs = 150, progress = false)
            assertTrue(runTimeout.timedOut)
            assertFalse(runTimeout.cancelled)
            assertTrue("run timeout must be prompt", System.currentTimeMillis() - runStart < 3000)

            // Exercise all signal branches without targeting a real process.
            sup.signal(-1L, ProcessSignal.KILL)
            for (s in ProcessSignal.entries) {
                sup.signal(1_500_000_000L, s)
            }
        }

    private class ThrowingInputStream : InputStream() {
        override fun read(): Int = throw IOException("stream failed")

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int = throw IOException("stream failed")
    }

    class ScriptedProcess(
        var alive: Boolean = true,
        var waitCode: Int = 0,
        var throwTimedWait: Boolean = false,
        var throwWait: Boolean = false,
        var throwExit: Boolean = false,
        var throwDestroy: Boolean = false,
        val out: InputStream = ByteArrayInputStream(ByteArray(0)),
        val err: InputStream = ByteArrayInputStream(ByteArray(0)),
        private val scriptedPid: Long = 777L,
    ) : Process() {
        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()

        override fun getInputStream(): InputStream = out

        override fun getErrorStream(): InputStream = err

        override fun waitFor(): Int {
            if (throwWait) throw InterruptedException("scripted wait")
            return waitCode
        }

        override fun waitFor(
            timeout: Long,
            unit: TimeUnit,
        ): Boolean {
            if (throwTimedWait) throw InterruptedException("scripted timed wait")
            return !alive
        }

        override fun exitValue(): Int {
            if (throwExit) throw IllegalThreadStateException("scripted exit")
            return waitCode
        }

        override fun destroy() {
            alive = false
        }

        override fun destroyForcibly(): Process {
            if (throwDestroy) throw RuntimeException("scripted destroy")
            alive = false
            return this
        }

        override fun isAlive(): Boolean = alive

        fun pid(): Long = scriptedPid
    }

    private class ScriptedSupervisor(
        private val proc: ScriptedProcess,
    ) : RealProcessSupervisor() {
        override fun spawn(spec: SpawnSpec): ManagedProcess = RealManagedProcess(proc, 777L)
    }

    @Test
    fun realProcessSupervisorExceptionBranchesWithScriptedProcess() =
        runBlocking {
            // capture timeout path: timed wait throws, force-destroy throws, post-kill wait throws,
            // exitValue throws, and drain calls hit IOException.
            val p1 =
                ScriptedProcess(
                    alive = true,
                    throwTimedWait = true,
                    throwDestroy = true,
                    throwExit = true,
                    out = ThrowingInputStream(),
                    err = ThrowingInputStream(),
                )
            val cap = ScriptedSupervisor(p1).capture(SpawnSpec("x", emptyList()), timeoutMs = 10)
            assertTrue(cap.timedOut)
            assertEquals(-1, cap.exitCode)

            // capture timeoutMs <= 0 path where waitFor() itself throws.
            val zero =
                ScriptedSupervisor(ScriptedProcess(alive = true, throwWait = true))
                    .capture(SpawnSpec("x", emptyList()), timeoutMs = 0)
            assertTrue(zero.timedOut)

            // captureBytes timeout path exercises its own destroy/exit catch branches.
            val p2 =
                ScriptedProcess(
                    alive = true,
                    throwTimedWait = true,
                    throwDestroy = true,
                    throwExit = true,
                    out = ThrowingInputStream(),
                    err = ThrowingInputStream(),
                )
            val capBytes = ScriptedSupervisor(p2).captureBytes(SpawnSpec("x", emptyList()), timeoutMs = 10)
            assertTrue(capBytes.timedOut)
            assertEquals(-1, capBytes.exitCode)

            // run cancellation path with throwing streams + destroyForcibly failure.
            val p3 =
                ScriptedProcess(
                    alive = true,
                    throwDestroy = true,
                    out = ThrowingInputStream(),
                    err = ThrowingInputStream(),
                )
            val cancelled =
                ScriptedSupervisor(p3).run(
                    SpawnSpec("x", emptyList()),
                    timeoutMs = 0,
                    cancel = AtomicBoolean(true),
                    progress = true,
                )
            assertTrue(cancelled.cancelled)
            assertEquals(0, cancelled.exitCode)

            // run timeout path with destroyForcibly failure.
            val p4 = ScriptedProcess(alive = true, throwDestroy = true)
            val timedOut =
                ScriptedSupervisor(p4).run(
                    SpawnSpec("x", emptyList()),
                    timeoutMs = 10,
                    progress = false,
                )
            assertTrue(timedOut.timedOut)
            assertEquals(0, timedOut.exitCode)

            // run waitFor failure after loop exit.
            val p5 = ScriptedProcess(alive = false, throwWait = true)
            val waitFailed =
                ScriptedSupervisor(p5).run(
                    SpawnSpec("x", emptyList()),
                    timeoutMs = 0,
                    progress = false,
                )
            assertEquals(-1, waitFailed.exitCode)
            assertFalse(waitFailed.cancelled)
            assertFalse(waitFailed.timedOut)

            // RealManagedProcess exitValue catch + reflectionPid success via public pid().
            val p6 = ScriptedProcess(alive = false, throwExit = true)
            assertNull(RealManagedProcess(p6, 5L).exitValueOrNull())
            val cls = Class.forName("com.terry2010.retrovid.platform.process.ChildPidRegistry")
            val instance = cls.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
            val reflectionPid = cls.getDeclaredMethod("reflectionPid", Process::class.java).apply { isAccessible = true }
            assertEquals(777L, reflectionPid.invoke(instance, p6))
        }

    @Test
    fun ffmpegEnvironmentAvailableVersionAndConfigFailurePaths() =
        runBlocking {
            val tempRoot = Files.createTempDirectory("ff-env").toFile()
            val nativeDir = File(tempRoot, "native").apply { mkdirs() }
            val filesDir = File(tempRoot, "files").apply { mkdirs() }
            val cacheDir = File(tempRoot, "cache").apply { mkdirs() }
            val ffmpeg = File(nativeDir, "libffmpeg.so").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
            val ffprobe = File(nativeDir, "libffprobe.so").apply { writeText("#!/bin/sh\n"); setExecutable(true) }
            val fakeCtx =
                object : ContextWrapper(ctx()) {
                    override fun getApplicationInfo(): android.content.pm.ApplicationInfo =
                        (ctx().applicationInfo ?: android.content.pm.ApplicationInfo()).apply {
                            nativeLibraryDir = nativeDir.absolutePath
                        }

                    override fun getFilesDir(): File = filesDir

                    override fun getCacheDir(): File = cacheDir
                }
            try {
                val env = FfmpegEnvironment(fakeCtx)
                val bins = env.resolve()
                assertTrue(bins.available)
                assertEquals(ffmpeg.absolutePath, bins.ffmpeg)
                assertEquals(ffprobe.absolutePath, bins.ffprobe)
                // Existing fonts.conf with matching content avoids rewrite; different content rewrites.
                val conf = env.ensureFontsConf()
                conf.writeText("stale")
                val rewritten = env.ensureFontsConf()
                assertTrue(rewritten.readText().contains("<fontconfig>"))

                val fake = FakeCaptureSup()
                fake.captureHandler = {
                    CaptureResult(
                        0,
                        "ffmpeg version 9.1 Copyright\nconfiguration: --enable-libass --enable-libx264\n",
                        "",
                    )
                }
                val withConf = env.versionString(fake)
                assertTrue(withConf.startsWith("ffmpeg version 9.1"))
                assertTrue(withConf.contains("--enable-libass"))

                fake.captureHandler = { CaptureResult(0, "ffmpeg version 9.1 plain\n", "") }
                assertEquals("ffmpeg version 9.1 plain", env.versionString(fake))

                fake.captureHandler = { CaptureResult(1, "", "bad") }
                assertEquals("unavailable", env.versionString(fake))

                // Font config write failure must be swallowed and still return the target path.
                val blocker = File(Files.createTempDirectory("ff-blocked").toFile(), "file")
                blocker.writeText("x")
                try {
                    val blockedCtx =
                        object : ContextWrapper(fakeCtx) {
                            override fun getFilesDir(): File = blocker
                        }
                    val blocked = FfmpegEnvironment(blockedCtx)
                    val path = blocked.ensureFontsConf()
                    assertFalse(path.exists())
                } finally {
                    blocker.parentFile?.deleteRecursively()
                }
            } finally {
                tempRoot.deleteRecursively()
            }
        }

    @Test
    fun hotspotGuidanceOpensSettingsAndFallsThroughOnFailure() {
        val app = ctx() as Application
        shadowOf(app).nextStartedActivity
        assertTrue(HotspotGuidance.openHotspotSettings(app))
        val started = shadowOf(app).nextStartedActivity
        assertNotNull(started)
        assertEquals(HotspotGuidance.ACTION_WIFI_TETHER_SETTINGS, started.action)

        val throwing =
            object : ContextWrapper(app) {
                override fun startActivity(intent: Intent): Unit = throw SecurityException("blocked")
            }
        assertFalse(HotspotGuidance.openHotspotSettings(throwing))
    }

    @Test
    @Config(sdk = [28])
    fun powerLocksLegacyWifiModeBranch() {
        val locks = PowerLocks(ctx())
        locks.acquireStreamLocks()
        assertTrue(locks.wakeHeld())
        assertTrue(locks.wifiHeld())
        locks.releaseAll()
        assertFalse(locks.wakeHeld())
        assertFalse(locks.wifiHeld())
    }
}
