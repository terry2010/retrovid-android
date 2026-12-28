package com.terry2010.retrovid.server

import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.engine.stream.DeviceKind
import com.terry2010.retrovid.model.CaptureBytesResult
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.RemoteEntry
import com.terry2010.retrovid.model.RemoteErrorKind
import com.terry2010.retrovid.model.RemoteException
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.model.Site
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SessionManagerTest {
    private fun tempDir(): File = Files.createTempDirectory("retrovid-sm").toFile()

    private fun makeFile(dir: File, name: String): File {
        val f = File(dir, name)
        f.parentFile?.mkdirs()
        f.writeBytes(ByteArray(2048) { 1 })
        return f
    }

    private fun argsOf(env: ServerTestEnv, idx: Int): List<String> = env.supervisor.spawned[idx].first.args

    private fun procOf(env: ServerTestEnv, idx: Int): FakeProcess = env.supervisor.spawned[idx].second

    @Test
    fun admissionCapFourBusyAsciiAndRelease() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val media = File(root, "media").apply { mkdirs() }
            val items = (1L..5L).map { id -> sampleItem(id, makeFile(media, "in$id.mkv")) }
            env.items = items
            for (i in 0 until 4) {
                val r = env.manager.ensureSession(items[i], DeviceKind.N3DS, null)
                assertTrue("session $i should be Ready: $r", r is EnsureOutcome.Ready)
            }
            assertEquals(4, env.manager.activeProducerCount())
            assertEquals(0, env.manager.pendingCount())
            assertEquals(4, env.supervisor.spawned.size)
            val firstArgs = argsOf(env, 0)
            assertTrue(firstArgs.contains("-copyts"))
            assertEquals("independent_segments+temp_file", parseArgs(firstArgs, "-hls_flags"))
            assertTrue(parseArgs(firstArgs, "-hls_segment_filename")!!.endsWith("/seg%05d.ts"))
            // 5th rejected with pure ASCII busy message
            val fifth = env.manager.ensureSession(items[4], DeviceKind.N3DS, null)
            assertTrue(fifth is EnsureOutcome.Error)
            fifth as EnsureOutcome.Error
            assertEquals(503, fifth.status)
            assertEquals("busy: too many active streams", fifth.message)
            assertTrue(fifth.message.all { it.code in 0x20..0x7E })
            assertEquals(4, env.supervisor.spawned.size)
            // Finishing one releases a slot
            procOf(env, 0).finish(0)
            assertTrue(waitUntil { env.manager.activeProducerCount() == 3 })
            val retry = env.manager.ensureSession(items[4], DeviceKind.N3DS, null)
            assertTrue(retry is EnsureOutcome.Ready)
            assertEquals(4, env.manager.activeProducerCount())
            assertEquals(5, env.supervisor.spawned.size)
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
    }

    @Test
    fun watchGateFreezeAt90sAndWakeAdmissionGate() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val media = File(root, "media").apply { mkdirs() }
            val items = (1L..5L).map { id -> sampleItem(id, makeFile(media, "in$id.mkv")) }
            env.items = items
            for (i in 0 until 4) assertTrue(env.manager.ensureSession(items[i], DeviceKind.N3DS, null) is EnsureOutcome.Ready)
            // 89s: still active, no freeze
            env.clock.advance(89_000)
            env.manager.sweepOnce()
            assertEquals(0, env.manager.frozenCount())
            assertTrue(env.supervisor.signals.none { it.second.name == "STOP" })
            // 90s threshold crossed -> all 4 frozen via SIGSTOP
            env.clock.advance(1_000)
            env.manager.sweepOnce()
            assertEquals(4, env.manager.frozenCount())
            assertEquals(4, env.supervisor.signals.count { it.second.name == "STOP" })
            assertEquals(0, env.manager.activeProducerCount())
            // frozen sessions still hold child/pids
            assertEquals(4, env.manager.totalSessions())

            // Wake one slot -> SIGCONT, occupies active slot
            val wake1 = env.manager.ensureSession(items[0], DeviceKind.N3DS, null)
            assertTrue(wake1 is EnsureOutcome.Ready && !wake1.wakeDenied)
            assertEquals(1, env.manager.activeProducerCount())
            assertEquals(1, env.supervisor.signals.count { it.second.name == "CONT" })

            // Create 3 more active producers while remaining 3 sessions stay frozen; total active = 4
            for (i in 1..3) {
                val r = env.manager.ensureSession(items[i], DeviceKind.N3DS, null)
                assertTrue(r is EnsureOutcome.Ready)
                assertFalse((r as EnsureOutcome.Ready).wakeDenied)
            }
            assertEquals(4, env.manager.activeProducerCount())
            assertEquals(0, env.manager.frozenCount())

            // Freeze them again, then wake 3 and add a 5th active -> full, 4th wake denied
            env.clock.advance(95_000)
            env.manager.sweepOnce()
            assertEquals(4, env.manager.frozenCount())
            for (i in 0 until 3) assertTrue(env.manager.ensureSession(items[i], DeviceKind.N3DS, null) is EnsureOutcome.Ready)
            val a5 = env.manager.ensureSession(items[4], DeviceKind.N3DS, null)
            assertTrue("5th source should occupy last active slot when 4 frozen", a5 is EnsureOutcome.Ready)
            assertEquals(4, env.manager.activeProducerCount())
            val contBefore = env.supervisor.signals.count { it.second.name == "CONT" }
            val denied = env.manager.ensureSession(items[3], DeviceKind.N3DS, null)
            assertTrue(denied is EnsureOutcome.Ready)
            denied as EnsureOutcome.Ready
            assertTrue("wake must be denied while 4 active", denied.wakeDenied)
            assertTrue(denied.session.suspended)
            assertEquals(contBefore, env.supervisor.signals.count { it.second.name == "CONT" })
            // Release an active slot -> next touch wakes the frozen session
            a5 as EnsureOutcome.Ready
            val a5Pid = a5.session.child!!.pid
            env.supervisor.spawned.first { it.second.pid == a5Pid }.second.finish(0)
            assertTrue(waitUntil { env.manager.activeProducerCount() <= 3 })
            val woken = env.manager.ensureSession(items[3], DeviceKind.N3DS, null)
            assertTrue(woken is EnsureOutcome.Ready)
            assertFalse((woken as EnsureOutcome.Ready).wakeDenied)
            assertTrue(env.supervisor.signals.count { it.second.name == "CONT" } > contBefore)
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
    }

    @Test
    fun frozenCapEightKillSuspendsOldestAndRemuxExempt() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val media = File(root, "media").apply { mkdirs() }
            // Remux-exempt item on Vita (640x360 h264 yuv420p @30 is within remux gate)
            val remuxItem = sampleItem(100, makeFile(media, "remux.mkv"))
            env.items = listOf(remuxItem)
            val remux = env.manager.ensureSession(remuxItem, DeviceKind.VITA, null)
            assertTrue(remux is EnsureOutcome.Ready)
            remux as EnsureOutcome.Ready
            assertEquals(SessionMode.REMUX, remux.session.mode)
            assertTrue(argsOf(env, 0).contains("copy"))
            val remuxPid = remux.session.child!!.pid
            env.clock.advance(95_000)
            env.manager.sweepOnce()
            assertFalse("remux must never be frozen", remux.session.suspended)
            assertNotNull(remux.session.child)
            assertTrue(env.supervisor.signals.none { it.first == remuxPid && it.second.name == "STOP" })

            // Create 10 encoder sessions in batches respecting admission cap 4 (remux holds 1 active slot)
            var nextId = 1L
            val created = ArrayList<EnsureOutcome.Ready>()
            val createdPids = ArrayList<Long>()
            for (n in listOf(3, 3, 3, 1)) {
                for (i in 0 until n) {
                    val item = sampleItem(nextId, makeFile(media, "in$nextId.mkv"))
                    env.items = env.items + item
                    val r = env.manager.ensureSession(item, DeviceKind.N3DS, null)
                    assertTrue("batch item $nextId: $r", r is EnsureOutcome.Ready)
                    val ready = r as EnsureOutcome.Ready
                    created.add(ready)
                    createdPids.add(ready.session.child!!.pid)
                    nextId++
                }
                env.clock.advance(95_000)
                env.manager.sweepOnce()
            }
            assertEquals(10, created.size)
            assertEquals(8, env.manager.frozenCount())
            assertEquals(10, env.manager.suspendedCount())
            // Oldest two were kill-suspended: child null, still suspended, KILL signaled
            assertNull(created[0].session.child)
            assertNull(created[1].session.child)
            assertTrue(created[0].session.suspended)
            assertTrue(created[1].session.suspended)
            assertTrue(created[0].session.killSuspended)
            assertTrue(env.supervisor.signals.count { it.second.name == "KILL" && it.first in listOf(createdPids[0], createdPids[1]) } >= 2)
            for (i in 2 until 10) {
                assertNotNull("session $i must keep child", created[i].session.child)
            }
            // A second sweep must not kill more (kill-suspended not counted against cap)
            val killsBefore = env.supervisor.signals.count { it.second.name == "KILL" }
            env.manager.sweepOnce()
            assertEquals(killsBefore, env.supervisor.signals.count { it.second.name == "KILL" })
            assertEquals(8, env.manager.frozenCount())
            // Wake kill-suspended session -> respawns from frontier, still admission gated
            val item1 = env.items.first { it.id == 1L }
            val woke = env.manager.ensureSession(item1, DeviceKind.N3DS, null)
            assertTrue(woke is EnsureOutcome.Ready)
            assertTrue((woke as EnsureOutcome.Ready).session.child != null)
            assertFalse(woke.session.suspended)
            assertTrue(woke.session.killSuspended.not())
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
    }

    private fun sampleItem(id: Long, file: File, layout: Input3DFormat = Input3DFormat.FLAT_2D): LibraryItem =
        sampleItem(id, file, "Item $id", layout, Output3DFormat.MONO2D)

    @Test
    fun seekRestartBackfillAndPositionPreservingRebuild() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val media = File(root, "media").apply { mkdirs() }
            val file = makeFile(media, "movie.mkv")
            val sbsItem = sampleItem(1, file)
            env.items = listOf(sbsItem)
            val ready = env.manager.ensureSession(sbsItem, DeviceKind.N3DS, null) as EnsureOutcome.Ready
            val s1 = ready.session
            val oldDir = s1.dir
            assertTrue(oldDir.exists())
            // Produce seq 0 and 5 (gap exists)
            File(oldDir, "seg00000.ts").writeBytes(ByteArray(188))
            File(oldDir, "seg00005.ts").writeBytes(ByteArray(188))
            val segOk = env.manager.fetchSegment(sbsItem, DeviceKind.N3DS, 5)
            assertTrue(segOk is SegmentResponse.Ok)
            assertTrue(waitUntil { s1.lastReqSeq == 5 })

            // In-flight segment request for seq 5 on old dir? Currently exists; instead request seq 4 (missing hole) later.
            // Rebuild to OU layout: position carried from orig seq 5 -> K=3, start at seq 3 => -ss 12.000 -start_number 3
            val ouItem = sampleItem(1, file, Input3DFormat.OU)
            env.items = listOf(ouItem)
            val rebuilt = env.manager.ensureSession(ouItem, DeviceKind.N3DS, null) as EnsureOutcome.Ready
            val s2 = rebuilt.session
            assertEquals(3, rebuilt.forcedStartSeq)
            assertEquals(Input3DFormat.OU, s2.layout)
            assertFalse("new layout must use a different cache dir", oldDir.absolutePath == s2.dir.absolutePath)
            assertEquals(2, env.supervisor.spawned.size)
            val args2 = argsOf(env, env.supervisor.spawned.size - 1)
            assertEquals("12.000", parseArgs(args2, "-ss"))
            assertEquals("3", parseArgs(args2, "-start_number"))
            // Old child was killed
            assertTrue(env.supervisor.signals.any { it.second.name == "KILL" })
            // Second rapid flip back to SBS carries raw seq 5 (not 5-2=3) -> K remains 3 => -ss 12.000
            val backItem = sampleItem(1, file, Input3DFormat.SBS)
            env.items = listOf(backItem)
            val flipped = env.manager.ensureSession(backItem, DeviceKind.N3DS, null) as EnsureOutcome.Ready
            assertEquals(3, flipped.forcedStartSeq)
            val args3 = argsOf(env, 2)
            assertEquals("12.000", parseArgs(args3, "-ss"))
            assertEquals("3", parseArgs(args3, "-start_number"))

            // In-flight segment request survives rebuild: request seq 7 (missing) on SBS session, then flip to OU
            val inflight = launch(Dispatchers.IO) {
                env.manager.fetchSegment(backItem, DeviceKind.N3DS, 7)
            }
            Thread.sleep(30)
            env.items = listOf(ouItem)
            val rebuilt2 = env.manager.ensureSession(ouItem, DeviceKind.N3DS, null) as EnsureOutcome.Ready
            val newDir = rebuilt2.session.dir
            // old dir for OU already exists from earlier rebuild (segments none) -> reuse; write requested seq there
            File(newDir, "seg00007.ts").writeBytes(ByteArray(188))
            val inflightRes = kotlinx.coroutines.withTimeout(1500) { inflight.join(); Unit }
            assertNotNull(inflightRes)
            val delivered = env.manager.fetchSegment(ouItem, DeviceKind.N3DS, 7)
            assertTrue("in-flight/new request resolves new dir: $delivered", delivered is SegmentResponse.Ok)

            // Far-future seek restart + holes + backfill args
            val freshRoot = tempDir()
            val env2 = ServerTestEnv(freshRoot)
            try {
                val media2 = File(freshRoot, "m").apply { mkdirs() }
                val f2 = makeFile(media2, "long.mkv")
                val item = sampleItem(1, f2)
                env2.items = listOf(item)
                val r = env2.manager.ensureSession(item, DeviceKind.N3DS, null) as EnsureOutcome.Ready
                val dir = r.session.dir
                File(dir, "seg00000.ts").writeBytes(ByteArray(188))
                File(dir, "seg00005.ts").writeBytes(ByteArray(188))
                // Request far-future seq 100 (>5+45) in background
                val fut = launch(Dispatchers.IO) {
                    env2.manager.fetchSegment(item, DeviceKind.N3DS, 100)
                }
                assertTrue(waitUntil { env2.supervisor.spawned.size >= 2 })
                val seekArgs = argsOf(env2, 1)
                assertEquals("400.000", parseArgs(seekArgs, "-ss"))
                assertEquals("100", parseArgs(seekArgs, "-start_number"))
                // Serve requested segment from new generation dir
                File(dir, "seg00100.ts").writeBytes(ByteArray(188))
                val res = kotlinx.coroutines.withTimeout(1500) { fut.join(); Unit }
                assertNotNull(res)
                val futResult = env2.manager.fetchSegment(item, DeviceKind.N3DS, 100)
                assertTrue(futResult is SegmentResponse.Ok)
                // Main seek generation (spawned at index 1) exits 0 -> backfill next hole starts at seq 6 with limit
                procOf(env2, 1).finish(0)
                assertTrue(waitUntil { env2.supervisor.spawned.size >= 3 })
                val holeArgs = argsOf(env2, 2)
                assertEquals("24.000", parseArgs(holeArgs, "-ss"))
                assertEquals("6", parseArgs(holeArgs, "-start_number"))
                assertEquals("380.000", parseArgs(holeArgs, "-t"))
                // Finish main (seek) generation? It was replaced/killed; current child is backfill? Actually hole spawn happens when seek generation exits.
                // Finish the remaining child to complete session
                val last = env2.supervisor.spawned.last().second
                last.finish(0)
                assertTrue(waitUntil { r.session.done })
                assertTrue(File(dir, "done.flag").exists())
            } finally {
                env2.manager.shutdown()
                freshRoot.deleteRecursively()
            }
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
    }

    private fun ServerTestEnv.envIndexSpawnedLast(): Int = supervisor.spawned.size - 1

    @Test
    fun ephemeralRemoteTtlEvaporationAndPersistentCacheDoneHit() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val remote = RemoteEntry(Site.BILIBILI, "BV1test", "https://www.bilibili.com/video/BV1test", "Test Video", 20, "UP")
            val remoteItem = LibraryItem(
                id = 50, title = "Test Video", remote = remote,
                input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.MONO2D, durationSecs = 20.0,
            )
            env.items = listOf(remoteItem)
            val r = env.manager.ensureSession(remoteItem, DeviceKind.N3DS, null)
            assertTrue(r is EnsureOutcome.Ready)
            r as EnsureOutcome.Ready
            assertTrue(r.session.ephemeral)
            assertTrue(r.session.dir.absolutePath.contains("relay-sessions"))
            assertFalse(r.session.dir.absolutePath.contains("stream-cache"))
            assertTrue(r.session.dir.exists())
            assertEquals(1, env.resolver.resolveCalls)
            assertEquals(1, env.bridge.size())
            val args = argsOf(env, 0)
            assertTrue(args.any { it.startsWith("http://127.0.0.1:8741/relay/up/") })
            assertFalse("bridge injects headers, ffmpeg must not get -headers", args.contains("-headers"))
            // cached resolve within 1h -> second request reuses resolve cache
            assertEquals(1, env.resolver.resolveCalls)
            env.clock.advance(Constants.RELAY_SESSION_IDLE_TTL_MS)
            env.manager.sweepOnce()
            assertFalse("ephemeral dir must evaporate after 15min idle", r.session.dir.exists())
            assertEquals(0, env.bridge.size())
            assertTrue(env.manager.snapshots().isEmpty())
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
        // persistent cache done hit -> no ffmpeg spawn
        val root2 = tempDir()
        val envA = ServerTestEnv(root2)
        val media = File(root2, "media").apply { mkdirs() }
        val item = sampleItem(1, makeFile(media, "cache.mkv"))
        try {
            envA.items = listOf(item)
            val r = envA.manager.ensureSession(item, DeviceKind.N3DS, null) as EnsureOutcome.Ready
            val dir = r.session.dir
            File(dir, "index.m3u8").writeText("#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:0\n#EXTINF:4.0,\nseg00000.ts\n#EXT-X-ENDLIST\n")
            File(dir, "seg00000.ts").writeBytes(ByteArray(188))
            procOf(envA, 0).finish(0)
            assertTrue(waitUntil { r.session.done && File(dir, "done.flag").exists() })
            assertEquals(1, envA.supervisor.spawned.size)
        } finally {
            envA.manager.shutdown()
        }
        val envB = ServerTestEnv(root2)
        try {
            envB.items = listOf(item)
            val hit = envB.manager.ensureSession(item, DeviceKind.N3DS, null)
            assertTrue(hit is EnsureOutcome.Ready)
            hit as EnsureOutcome.Ready
            assertTrue(hit.session.done)
            assertEquals("cache hit must not spawn ffmpeg", 0, envB.supervisor.spawned.size)
        } finally {
            envB.manager.shutdown()
            root2.deleteRecursively()
        }
    }

    @Test
    fun playlistWaitTimeoutAndFailureAreAsciiAndCacheLruEvictsOldest() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val media = File(root, "m").apply { mkdirs() }
            val item = sampleItem(1, makeFile(media, "x.mkv"))
            env.items = listOf(item)
            // No index written -> timeout 503
            val timeout = env.manager.fetchPlaylist(item, DeviceKind.N3DS, null)
            assertTrue(timeout is PlaylistResponse.Error)
            timeout as PlaylistResponse.Error
            assertEquals(503, timeout.status)
            assertEquals("transcode warmup timeout", timeout.message)
            env.manager.shutdown()

            // Failure path -> 500 with ASCII tail
            val rootF = tempDir()
            val envF = ServerTestEnv(rootF)
            try {
                val mediaF = File(rootF, "m").apply { mkdirs() }
                val fItem = sampleItem(1, makeFile(mediaF, "y.mkv"))
                envF.items = listOf(fItem)
                val r = envF.manager.ensureSession(fItem, DeviceKind.N3DS, null) as EnsureOutcome.Ready
                procOf(envF, 0).finish(1)
                assertTrue(waitUntil { r.session.failed })
                val failed = envF.manager.fetchPlaylist(fItem, DeviceKind.N3DS, null)
                assertTrue(failed is PlaylistResponse.Error)
                failed as PlaylistResponse.Error
                assertEquals(500, failed.status)
                assertTrue(failed.message.startsWith("transcode failed"))
                assertTrue(failed.message.all { it.code in 0x20..0x7E || it == '\n' || it == '\t' })
            } finally {
                envF.manager.shutdown()
                rootF.deleteRecursively()
            }

            // LRU cache cap evicts oldest completed cache dirs
            val rootL = tempDir()
            val envL = ServerTestEnv(rootL)
            envL.streamCacheCap = 450
            try {
                val cacheRoot = File(envL.cacheDir, "stream-cache").apply { mkdirs() }
                val dirs = (1..3).map { i ->
                    File(cacheRoot, "key$i").apply { mkdirs() }.also { d ->
                        File(d, "seg00000.ts").writeBytes(ByteArray(200))
                        File(d, "done.flag").writeText("done")
                        File(d, "index.m3u8").writeText("x")
                        d.setLastModified(1000L * i)
                        File(d, "done.flag").setLastModified(1000L * i)
                    }
                }
                envL.manager.sweepOnce()
                assertFalse("oldest dir evicted", dirs[0].exists())
                assertTrue(dirs[1].exists())
                assertTrue(dirs[2].exists())
            } finally {
                envL.manager.shutdown()
                rootL.deleteRecursively()
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun shutdownKillsAllChildrenAndRemovesEphemeral() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val media = File(root, "m").apply { mkdirs() }
            val local = sampleItem(1, makeFile(media, "a.mkv"))
            val remoteItem = LibraryItem(
                id = 2, title = "R", remote = RemoteEntry(Site.BILIBILI, "BV1test", "https://www.bilibili.com/video/BV1test", "R", 20, "UP"),
                input3d = Input3DFormat.FLAT_2D, output3d = Output3DFormat.MONO2D, durationSecs = 20.0,
            )
            env.items = listOf(local, remoteItem)
            val r1 = env.manager.ensureSession(local, DeviceKind.N3DS, null) as EnsureOutcome.Ready
            val r2 = env.manager.ensureSession(remoteItem, DeviceKind.N3DS, null) as EnsureOutcome.Ready
            val p1 = r1.session.child!!.pid
            val p2 = r2.session.child!!.pid
            val eDir = r2.session.dir
            env.manager.shutdown()
            assertTrue(env.supervisor.signals.any { it.first == p1 && it.second.name == "KILL" })
            assertTrue(env.supervisor.signals.any { it.first == p2 && it.second.name == "KILL" })
            assertFalse(eDir.exists())
            assertEquals(0, env.manager.totalSessions())
            assertTrue(r1.session.dir.exists())
            assertFalse(File(r1.session.dir, "in-progress.flag").exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun localOutputFallbackWhenInboxInputWasDeleted() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val media = File(root, "media").apply { mkdirs() }
            val output = makeFile(media, "published.mkv")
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
            val item =
                LibraryItem(
                    id = 7,
                    title = "Converted Local",
                    inputPath = File(media, "deleted-inbox.mkv").absolutePath,
                    inputProbe = null,
                    outputPath = output.absolutePath,
                    outputProbe = outProbe,
                    input3d = Input3DFormat.SBS,
                    output3d = Output3DFormat.SBS,
                    durationSecs = 60.0,
                )
            env.items = listOf(item)
            val ready = env.manager.ensureSession(item, DeviceKind.N3DS, null)
            assertTrue("output-only item must still stream: $ready", ready is EnsureOutcome.Ready)
            val args = argsOf(env, 0)
            val inputIdx = args.indexOf("-i")
            assertTrue(inputIdx >= 0)
            assertEquals(output.absolutePath, args[inputIdx + 1])
            assertFalse("deleted inbox path must not be used", args.any { it.contains("deleted-inbox.mkv") })
            assertTrue("3DS output fallback must emit frame-packing SEI", args.any { it.contains("frame-packing=3") })
            assertTrue(args.contains("-x264-params"))
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
    }

    @Test
    fun remoteStreamFallsBackToStoredVideoWhenResolverRateLimited() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val entry = RemoteEntry(Site.BILIBILI, "BVstored", "https://www.bilibili.com/video/BVstored", "Stored Video", 20, "UP")
            val stored =
                RemoteVideo(
                    entry = entry,
                    videoUrl = "https://cdn.example/stored.mp4",
                    audioUrl = null,
                    headers = listOf(listOf("Referer", "https://www.bilibili.com")),
                    fps = 30.0,
                    width = 640,
                    height = 360,
                )
            val item =
                LibraryItem(
                    id = 61,
                    title = "Stored Video",
                    remote = entry,
                    remoteVideo = stored,
                    input3d = Input3DFormat.FLAT_2D,
                    output3d = Output3DFormat.MONO2D,
                    durationSecs = 20.0,
                )
            env.items = listOf(item)
            env.resolver.failWith = RemoteException(RemoteErrorKind.NETWORK, "rate limited")
            val ready = env.manager.ensureSession(item, DeviceKind.N3DS, null)
            assertTrue("stored remote video must keep playback working: $ready", ready is EnsureOutcome.Ready)
            assertEquals(1, env.resolver.resolveCalls)
            assertEquals(1, env.bridge.size())
            val args = argsOf(env, 0)
            assertTrue(args.any { it.startsWith("http://127.0.0.1:8741/relay/up/") })
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
    }

    @Test
    fun remoteStreamAppliesStereoFpsCapFromResolverOrProbe() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val entryA = RemoteEntry(Site.BILIBILI, "BVfpsA", "https://www.bilibili.com/video/BVfpsA", "FPS A", 20, "UP")
            val entryB = RemoteEntry(Site.BILIBILI, "BVfpsB", "https://www.bilibili.com/video/BVfpsB", "FPS B", 20, "UP")
            val storedA =
                RemoteVideo(
                    entry = entryA,
                    videoUrl = "https://cdn.example/a.mp4",
                    fps = 30.0,
                    width = 1280,
                    height = 720,
                )
            val storedB = storedA.copy(entry = entryB, videoUrl = "https://cdn.example/b.mp4", fps = 0.0)
            val itemA =
                LibraryItem(
                    id = 65,
                    title = "FPS A",
                    remote = entryA,
                    remoteVideo = storedA,
                    input3d = Input3DFormat.SBS,
                    output3d = Output3DFormat.SBS,
                    durationSecs = 20.0,
                )
            val itemB =
                LibraryItem(
                    id = 66,
                    title = "FPS B",
                    remote = entryB,
                    remoteVideo = storedB,
                    inputProbe = ProbeSummary(durationSecs = 20.0, width = 1280, height = 720, fps = 30.0),
                    input3d = Input3DFormat.SBS,
                    output3d = Output3DFormat.SBS,
                    durationSecs = 20.0,
                )
            env.items = listOf(itemA, itemB)
            env.resolver.failWith = RemoteException(RemoteErrorKind.NETWORK, "rate limited")
            assertTrue(env.manager.ensureSession(itemA, DeviceKind.N3DS, null) is EnsureOutcome.Ready)
            assertTrue(env.manager.ensureSession(itemB, DeviceKind.N3DS, null) is EnsureOutcome.Ready)
            val argsA = argsOf(env, 0)
            val argsB = argsOf(env, 1)
            assertEquals("24", parseArgs(argsA, "-r"))
            assertEquals("24", parseArgs(argsB, "-r"))
            assertEquals("veryfast", parseArgs(argsA, "-preset"))
            assertEquals("19", parseArgs(argsA, "-crf"))
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
    }

    @Test
    fun measuredLetterboxBarsCropFullSbsStreamBeforeScaling() = runBlocking {
        val root = tempDir()
        val env = ServerTestEnv(root)
        try {
            val media = File(root, "media").apply { mkdirs() }
            val input = makeFile(media, "letterboxed-sbs.mp4")
            val probe =
                ProbeSummary(
                    durationSecs = 60.0,
                    formatName = "mov,mp4,m4a,3gp,3g2,mj2",
                    width = 1280,
                    height = 720,
                    fps = 30.0,
                    videoCodec = "h264",
                    videoPixFmt = "yuv420p",
                )
            // Gray 320x180 sample: top/bottom 45 rows black, middle content lit.
            val frame = ByteArray(320 * 180) { i ->
                val y = i / 320
                if (y in 45 until 135) 120.toByte() else 0
            }
            env.supervisor.captureBytesHandler = { CaptureBytesResult(0, frame, "") }
            val full =
                LibraryItem(
                    id = 71,
                    title = "Letterboxed SBS",
                    inputPath = input.absolutePath,
                    inputProbe = probe,
                    input3d = Input3DFormat.SBS,
                    output3d = Output3DFormat.SBS,
                    durationSecs = 60.0,
                )
            val half = full.copy(id = 72, title = "HSBS", input3d = Input3DFormat.SBS_HALF)
            env.items = listOf(full, half)
            assertTrue(env.manager.ensureSession(full, DeviceKind.N3DS, null) is EnsureOutcome.Ready)
            assertTrue(env.manager.ensureSession(half, DeviceKind.N3DS, null) is EnsureOutcome.Ready)
            val fullVf = parseArgs(argsOf(env, 0), "-vf")
            assertTrue(
                "measured bars must crop 1280x720 -> 1280x360@y180: $fullVf",
                fullVf != null && fullVf.startsWith("crop=1280:360:0:180,scale=800:240"),
            )
            val halfVf = parseArgs(argsOf(env, 1), "-vf")
            assertTrue(
                "half-SBS must not crop: $halfVf",
                halfVf != null && halfVf.startsWith("scale=800:240") && !halfVf.startsWith("crop="),
            )
        } finally {
            env.manager.shutdown()
            root.deleteRecursively()
        }
    }

    @Test
    fun cleanupStartupGatesSnapshotsAndConsumerHelpers() =
        runBlocking {
            val root = tempDir()
            val env = ServerTestEnv(root)
            try {
                val media = File(root, "m").apply { mkdirs() }
                val item = sampleItem(1, makeFile(media, "a.mkv"))
                env.items = listOf(item)
                val ready = env.manager.ensureSession(item, DeviceKind.N3DS, null) as EnsureOutcome.Ready
                val session = ready.session
                val dir = session.dir
                assertEquals(1, env.manager.totalSessions())
                val snapshot = env.manager.snapshots().single()
                assertEquals(1L, snapshot.itemId)
                assertEquals(DeviceKind.N3DS, snapshot.device)
                assertFalse(snapshot.done)
                assertEquals(dir, env.manager.dirOf(1L, DeviceKind.N3DS))
                assertNull(env.manager.dirOf(999L, DeviceKind.N3DS))
                assertEquals(Triple(false, false, false), env.manager.sessionState(1L, DeviceKind.N3DS))
                assertNull(env.manager.sessionState(999L, DeviceKind.N3DS))
                assertFalse(env.manager.isVodReady(item, DeviceKind.N3DS))
                assertFalse(env.manager.isVodReady(null, DeviceKind.N3DS))
                assertEquals(0, env.manager.segmentCount(999L, DeviceKind.N3DS))

                // Consumer share promotion via sweep and isVodReady consumer branch.
                session.consumer = true
                File(dir, "done.flag").writeText("done")
                File(dir, "index.m3u8").writeText("#EXTM3U\n")
                env.manager.sweepOnce()
                assertTrue(session.done)
                assertTrue(env.manager.isVodReady(item, DeviceKind.N3DS))

                // Startup cleanup kills live children, clears sessions and ephemeral/cache files.
                File(env.deps.relaySessionsRoot, "sess").apply { mkdirs(); File(this, "x").writeText("x") }
                File(env.cacheDir, "relay-dl/dl").apply { mkdirs(); File(this, "x").writeText("x") }
                val cacheRoot = env.deps.streamCacheRoot.apply { mkdirs() }
                val incomplete = File(cacheRoot, "incomplete").apply { mkdirs(); File(this, "x").writeText("x") }
                val complete =
                    File(cacheRoot, "complete").apply {
                        mkdirs()
                        File(this, "done.flag").writeText("done")
                        File(this, "index.m3u8").writeText("x")
                        File(this, "in-progress.flag").writeText("1")
                        File(this, "junk.tmp").writeText("j")
                    }
                val childPid = session.child!!.pid
                env.manager.cleanupStartup()
                assertTrue(env.supervisor.signals.any { it.first == childPid && it.second.name == "KILL" })
                assertEquals(0, env.manager.totalSessions())
                assertFalse(File(env.deps.relaySessionsRoot, "sess").exists())
                assertFalse(File(env.cacheDir, "relay-dl/dl").exists())
                assertFalse(incomplete.exists())
                assertFalse(File(complete, "in-progress.flag").exists())
                assertFalse(File(complete, "junk.tmp").exists())
                assertTrue(File(complete, "done.flag").exists())

                // Gate loop start/stop is idempotent.
                env.manager.startGates()
                env.manager.startGates()
                env.manager.stopGates()
                env.manager.stopGates()
            } finally {
                env.manager.shutdown()
                root.deleteRecursively()
            }
        }
}
