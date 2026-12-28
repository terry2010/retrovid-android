package com.terry2010.retrovid.engine.stream

import com.terry2010.retrovid.model.Input3DFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamCommandsHlsTest {
    private fun xcodeArgs(
        kind: DeviceKind = DeviceKind.N3DS,
        layout: Input3DFormat = Input3DFormat.FLAT_2D,
        srcFps: Double = 0.0,
        outMono: Boolean = false,
        interlaced: Boolean = false,
        letterboxCrop: ActiveArea? = null,
        input: SessionInput = SessionInput(SessionInputKind.LOCAL, "/x.mkv"),
        resume: Pair<Int, Double>? = null,
        limit: Double? = null,
        dir: String = "/tmp/stream",
    ): List<String> =
        StreamCommandBuilder.xcodeArgs(
            XcodeParams(DeviceCatalog.profile(kind), input, dir, resume, limit, layout, interlaced, srcFps, outMono, letterboxCrop),
        )

    private fun List<String>.valueAfter(flag: String): String? {
        val i = indexOf(flag)
        return if (i >= 0 && i + 1 < size) this[i + 1] else null
    }

    @Test
    fun deviceProfilesMatchDesktop() {
        val n = DeviceCatalog.profile(DeviceKind.N3DS)
        assertEquals(800, n.maxW)
        assertEquals(240, n.maxH)
        assertEquals("main", n.vprofile)
        assertEquals("3.2", n.level)
        assertEquals("ref=3", n.x264Params)
        assertEquals("veryfast", n.preset)
        assertEquals(19, n.crf)
        assertEquals(128, 128)
        assertEquals("128k", n.audioBitrate)
        assertEquals(18000L, n.maxMbRate)
        assertEquals(24, n.fpsCapStereo)
        assertEquals(30, n.fpsCapFlat)
        val v = DeviceCatalog.profile(DeviceKind.VITA)
        assertEquals(960, v.maxW)
        assertEquals(544, v.maxH)
        assertEquals("high", v.vprofile)
        assertEquals("3.1", v.level)
        assertEquals(22, v.crf)
        assertEquals(61200L, v.maxMbRate)
        assertEquals("", v.x264Params)
        val p = DeviceCatalog.profile(DeviceKind.PSP)
        assertEquals(480, p.maxW)
        assertEquals(272, p.maxH)
        assertEquals("baseline", p.vprofile)
        assertEquals("2.1", p.level)
        assertEquals("ref=3:bframes=0", p.x264Params)
        assertEquals("96k", p.audioBitrate)
        assertEquals(15300L, p.maxMbRate)
        val pc = DeviceCatalog.profile(DeviceKind.PC)
        assertEquals(1280, pc.maxW)
        assertEquals(720, pc.maxH)
        assertEquals("4.0", pc.level)
        assertEquals(21, pc.crf)
        assertEquals(0, pc.fpsCapStereo)
        assertEquals(0, pc.fpsCapFlat)
    }

    @Test
    fun uaSniffOrder() {
        assertEquals(DeviceKind.PSP, DeviceKind.sniff("Mozilla/5.0 TileFinch/1.0 Nintendo 3DS"))
        assertEquals(DeviceKind.VITA, DeviceKind.sniff("Mozilla/5.0 (PlayStation Vita 3.74)"))
        assertEquals(DeviceKind.VITA, DeviceKind.sniff("PSVITA browser"))
        assertEquals(DeviceKind.N3DS, DeviceKind.sniff("Mozilla/5.0 Nintendo 3DS"))
        assertEquals(DeviceKind.PC, DeviceKind.sniff("Mozilla/5.0 Chrome"))
        assertEquals(DeviceKind.N3DS, DeviceKind.fromKey("3ds"))
        assertNull(DeviceKind.fromKey("xbox"))
    }

    @Test
    fun directPlayAndRemuxGateTruthTable() {
        // N3DS 800x240@24 remux ok (main playback); 60fps fails mb rate
        assertTrue(DeviceCatalog.remuxOk(DeviceKind.N3DS, "h264", 800, 240, "yuv420p", 24.0))
        assertTrue(DeviceCatalog.remuxOk(DeviceKind.N3DS, "h264", 400, 240, "yuv420p", 30.0))
        assertFalse(DeviceCatalog.remuxOk(DeviceKind.N3DS, "h264", 800, 240, "yuv420p", 60.0))
        assertFalse(DeviceCatalog.remuxOk(DeviceKind.N3DS, "h264", 800, 240, "yuv420p", 30.0))
        assertTrue(DeviceCatalog.remuxOk(DeviceKind.N3DS, "h264", 800, 240, "yuv420p", 0.0))
        // hi10p rejected by both gates
        assertFalse(DeviceCatalog.remuxOk(DeviceKind.N3DS, "h264", 800, 240, "yuv420p10le", 24.0))
        assertFalse(DeviceCatalog.directPlayOk(DeviceKind.N3DS, "mov,mp4", "h264", 800, 240, "aac", "yuv420p10le", 24.0))
        // empty pix_fmt conservative reject
        assertFalse(DeviceCatalog.remuxOk(DeviceKind.N3DS, "h264", 800, 240, "", 24.0))
        // Vita rate boundary
        assertTrue(DeviceCatalog.remuxOk(DeviceKind.VITA, "h264", 960, 544, "yuv420p", 30.0))
        assertFalse(DeviceCatalog.remuxOk(DeviceKind.VITA, "h264", 960, 544, "yuv420p", 60.0))
        // PSP boundary: 480x272@30 = 30*30*17=15300
        assertTrue(DeviceCatalog.remuxOk(DeviceKind.PSP, "h264", 480, 272, "yuv420p", 30.0))
        assertFalse(DeviceCatalog.remuxOk(DeviceKind.PSP, "h264", 640, 480, "yuv420p", 30.0))
        // direct play container/audio rules
        assertTrue(DeviceCatalog.directPlayOk(DeviceKind.VITA, "mov,mp4,m4a", "h264", 960, 544, "aac", "yuv420p", 30.0))
        assertTrue(DeviceCatalog.directPlayOk(DeviceKind.VITA, "mov,mp4", "h264", 960, 544, "", "yuvj420p", 30.0))
        assertTrue(DeviceCatalog.directPlayOk(DeviceKind.VITA, "mov,mp4", "h264", 960, 544, "mp3", "yuv420p", 0.0))
        assertFalse(DeviceCatalog.directPlayOk(DeviceKind.VITA, "matroska,webm", "h264", 960, 544, "aac", "yuv420p", 30.0))
        assertFalse(DeviceCatalog.directPlayOk(DeviceKind.VITA, "mov,mp4", "hevc", 960, 544, "aac", "yuv420p", 30.0))
        assertFalse(DeviceCatalog.directPlayOk(DeviceKind.VITA, "mov,mp4", "h264", 960, 544, "ac3", "yuv420p", 30.0))
        // PC unthrottled mb rate but size bound 1280x720
        assertTrue(DeviceCatalog.remuxOk(DeviceKind.PC, "h264", 1280, 720, "yuv420p", 120.0))
        assertFalse(DeviceCatalog.remuxOk(DeviceKind.PC, "h264", 1920, 1080, "yuv420p", 30.0))
    }

    @Test
    fun xcodeArgsStereoFlatMonoFpsAndHlsFlags() {
        val stereo = xcodeArgs(layout = Input3DFormat.SBS, srcFps = 60.0)
        assertEquals(listOf("-hide_banner", "-nostdin", "-copyts", "-hwaccel", "auto"), stereo.take(5))
        assertEquals("-i", stereo[5])
        assertEquals("/x.mkv", stereo[6])
        val maps = stereo.indices.filter { stereo[it] == "-map" }.map { stereo[it + 1] }
        assertEquals(listOf("0:V:0", "0:a:0?"), maps)
        assertEquals("libx264", stereo.valueAfter("-c:v"))
        assertEquals("veryfast", stereo.valueAfter("-preset"))
        assertEquals("main", stereo.valueAfter("-profile:v"))
        assertEquals("3.2", stereo.valueAfter("-level"))
        assertEquals("19", stereo.valueAfter("-crf"))
        assertEquals("yuv420p", stereo.valueAfter("-pix_fmt"))
        assertEquals("ref=3:frame-packing=3", stereo.valueAfter("-x264-params"))
        assertEquals("24", stereo.valueAfter("-r"))
        assertEquals("scale=800:240:force_divisible_by=2,setsar=1/2,sidedata=mode=delete:type=STEREO3D", stereo.valueAfter("-vf"))
        assertTrue(stereo.valueAfter("-force_key_frames")!!.let { it == "expr:gte(t,n_forced*4)" })
        assertEquals("aac", stereo.valueAfter("-c:a"))
        assertEquals("128k", stereo.valueAfter("-b:a"))
        assertEquals("2", stereo.valueAfter("-ac"))
        assertEquals("aformat=channel_layouts=stereo:sample_rates=48000,loudnorm=I=-14:TP=-1.5:LRA=11", stereo.valueAfter("-af"))
        assertEquals("48000", stereo.valueAfter("-ar"))
        assertEquals("hls", stereo.valueAfter("-f"))
        assertEquals("4", stereo.valueAfter("-hls_time"))
        assertEquals("0", stereo.valueAfter("-hls_list_size"))
        assertEquals("event", stereo.valueAfter("-hls_playlist_type"))
        assertEquals("independent_segments+temp_file", stereo.valueAfter("-hls_flags"))
        val segIdx = stereo.indexOf("-hls_segment_filename")
        assertEquals("/tmp/stream/seg%05d.ts", stereo[segIdx + 1])
        assertEquals("/tmp/stream/index.m3u8", stereo.last())
        assertFalse(stereo.contains("videotoolbox"))

        // 23.976 not capped; 30 stereo capped to 24
        assertNull(xcodeArgs(layout = Input3DFormat.SBS, srcFps = 23.976).valueAfter("-r"))
        assertEquals("24", xcodeArgs(layout = Input3DFormat.SBS, srcFps = 30.0).valueAfter("-r"))
        assertEquals("30", xcodeArgs(layout = Input3DFormat.FLAT_2D, srcFps = 60.0).valueAfter("-r"))
        assertNull(xcodeArgs(layout = Input3DFormat.FLAT_2D, srcFps = 30.0).valueAfter("-r"))
        assertNull(xcodeArgs(layout = Input3DFormat.FLAT_2D, srcFps = 0.0).valueAfter("-r"))
        // Mono2D output uses flat cap even on packed input layout
        assertEquals("30", xcodeArgs(layout = Input3DFormat.SBS, srcFps = 60.0, outMono = true).valueAfter("-r"))
        val mono = xcodeArgs(layout = Input3DFormat.SBS, outMono = true)
        assertEquals("ref=3", mono.valueAfter("-x264-params"))
        assertFalse("mono must not inject frame-packing", mono.valueAfter("-x264-params")!!.contains("frame-packing"))
        assertEquals(
            "crop=iw/2:ih:0:0,scale='min(800,iw)':'min(240,ih)':force_original_aspect_ratio=decrease:force_divisible_by=2,sidedata=mode=delete:type=STEREO3D",
            mono.valueAfter("-vf"),
        )
        assertFalse(mono.valueAfter("-vf")!!.contains("setsar=1/2"))
        // Mono on HSBS unsquishes first
        assertTrue(
            xcodeArgs(
                layout = Input3DFormat.SBS_HALF,
                outMono = true,
            ).valueAfter("-vf")!!.startsWith("crop=iw/2:ih:0:0,scale=iw*2:ih:force_divisible_by=2,"),
        )

        // OU family rearranged to SBS; half unsquished
        assertEquals(
            "stereo3d=abl:sbsl,scale=800:240:force_divisible_by=2,setsar=1/2,sidedata=mode=delete:type=STEREO3D",
            xcodeArgs(layout = Input3DFormat.OU).valueAfter("-vf"),
        )
        assertEquals(
            "stereo3d=abr:sbsl,scale=800:240:force_divisible_by=2,setsar=1/2,sidedata=mode=delete:type=STEREO3D",
            xcodeArgs(layout = Input3DFormat.OU_REVERSED).valueAfter("-vf"),
        )
        assertTrue(
            xcodeArgs(
                layout = Input3DFormat.OU_HALF,
            ).valueAfter("-vf")!!.startsWith("stereo3d=abl:sbsl,scale=iw:ih*2:force_divisible_by=2,scale=800:240"),
        )
        assertTrue(xcodeArgs(layout = Input3DFormat.OU_HALF_REVERSED).valueAfter("-vf")!!.startsWith("stereo3d=abr:sbsl,scale=iw:ih*2"))

        // Flat fit + no stereo params
        val flat = xcodeArgs(layout = Input3DFormat.FLAT_2D)
        assertEquals("scale='min(800,iw)':'min(240,ih)':force_original_aspect_ratio=decrease:force_divisible_by=2,sidedata=mode=delete:type=STEREO3D", flat.valueAfter("-vf"))
        assertEquals("ref=3", flat.valueAfter("-x264-params"))
        assertFalse(flat.valueAfter("-x264-params")!!.contains("frame-packing"))
        // Interlaced prefixes yadif
        assertTrue(xcodeArgs(layout = Input3DFormat.SBS, interlaced = true).valueAfter("-vf")!!.startsWith("yadif,scale="))

        // PSP params and resume/limit
        val psp = xcodeArgs(kind = DeviceKind.PSP, layout = Input3DFormat.FLAT_2D, resume = 30 to 120.0, limit = 16.0, dir = "/d/")
        assertEquals("baseline", psp.valueAfter("-profile:v"))
        assertEquals(
            "ref=3:bframes=0:frame-packing=3".let {
                if (Input3DFormat.FLAT_2D.isPackedStereo) it else "ref=3:bframes=0"
            },
            psp.valueAfter("-x264-params"),
        )
        val pspStereo = xcodeArgs(kind = DeviceKind.PSP, layout = Input3DFormat.SBS, resume = 30 to 120.0, limit = 16.0, dir = "/d/")
        assertEquals("ref=3:bframes=0:frame-packing=3", pspStereo.valueAfter("-x264-params"))
        assertEquals("120.000", pspStereo.valueAfter("-ss"))
        assertEquals("30", pspStereo.valueAfter("-start_number"))
        assertEquals("16.000", pspStereo.valueAfter("-t"))
        assertEquals("/d/seg%05d.ts", pspStereo.valueAfter("-hls_segment_filename"))
        assertEquals(1, pspStereo.count { it == "-ss" })
        // Vita/PC no x264 params base; Vita stereo still frame-packing only
        assertEquals("frame-packing=3", xcodeArgs(kind = DeviceKind.VITA, layout = Input3DFormat.SBS).valueAfter("-x264-params"))
        assertEquals("", xcodeArgs(kind = DeviceKind.PC, layout = Input3DFormat.FLAT_2D).valueAfter("-x264-params") ?: "")
    }

    @Test
    fun remoteDualInputArgs() {
        val remote =
            SessionInput(
                SessionInputKind.REMOTE,
                video = "http://127.0.0.1:8741/relay/up/1",
                audio = "http://127.0.0.1:8741/relay/up/2",
                headers = null,
            )
        val args = xcodeArgs(input = remote, layout = Input3DFormat.SBS)
        val iCount = args.count { it == "-i" }
        assertEquals(2, iCount)
        val maps = args.indices.filter { args[it] == "-map" }.map { args[it + 1] }
        assertEquals(listOf("0:V:0", "1:a:0?"), maps)
        assertTrue(args.contains("-reconnect"))
        assertFalse(args.contains("-headers"))
        // Single remote input uses 0:a:0?
        val single = xcodeArgs(input = SessionInput(SessionInputKind.REMOTE, "http://127.0.0.1:1/relay/up/3"))
        val sMaps = single.indices.filter { single[it] == "-map" }.map { single[it + 1] }
        assertEquals(listOf("0:V:0", "0:a:0?"), sMaps)
        // resume duplicates -ss per remote input
        val resumed = xcodeArgs(input = remote, resume = 5 to 20.0)
        assertEquals(2, resumed.count { it == "-ss" })
    }

    @Test
    fun remuxArgsVideoCopy() {
        val args =
            StreamCommandBuilder.remuxArgs(
                DeviceCatalog.profile(DeviceKind.VITA),
                SessionInput(SessionInputKind.LOCAL, "/x.mkv"),
                "/tmp/d",
                resume = 10 to 40.0,
                limitSecs = 8.0,
            )
        assertEquals("-copyts", args[2])
        assertEquals("copy", args.valueAfter("-c:v"))
        assertEquals("aac", args.valueAfter("-c:a"))
        assertEquals("independent_segments+temp_file", args.valueAfter("-hls_flags"))
        assertEquals("10", args.valueAfter("-start_number"))
        assertEquals("8.000", args.valueAfter("-t"))
        assertEquals("event", args.valueAfter("-hls_playlist_type"))
        assertEquals("4", args.valueAfter("-hls_time"))
    }

    @Test
    fun mergedPlaylistSortsAndRewritesSequence() {
        val dir =
            java.nio.file.Files
                .createTempDirectory("hls-test")
                .toFile()
        try {
            java.io.File(dir, "index_part0.m3u8").writeText(
                "#EXTM3U\n#EXT-X-VERSION:3\n#EXTINF:4.0,\nseg00000.ts\n#EXTINF:4.0,\nseg00001.ts\n",
            )
            java.io.File(dir, "index_part1.m3u8").writeText("#EXTINF:4.0,\nseg00004.ts\n")
            java.io.File(dir, "index.m3u8").writeText(
                "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:5\n" +
                    "#EXT-X-PLAYLIST-TYPE:EVENT\n#EXTINF:4.0,\nseg00005.ts\n#EXTINF:4.0,\nseg00002.ts\n",
            )
            val merged = HlsPlaylist.mergedPlaylist(dir)!!
            val entries = HlsPlaylist.parseSegments(merged)
            assertEquals(listOf(0, 1, 2, 4, 5), entries.map { it.seq })
            assertTrue(merged.contains("#EXT-X-MEDIA-SEQUENCE:0"))
            assertFalse(merged.contains("ENDLIST"))
            java.io.File(dir, "seg00003.ts.tmp").writeText("partial")
            assertEquals(5, HlsPlaylist.parseSegments(HlsPlaylist.mergedPlaylist(dir)!!).size)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun fullWindowHolesTailVodifyAndRewrite() {
        val base =
            "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:4\n#EXT-X-MEDIA-SEQUENCE:2\n" +
                "#EXT-X-PLAYLIST-TYPE:EVENT\n#EXTINF:4.0,\nseg00002.ts\n#EXTINF:4.0,\nseg00004.ts\n"
        // total 20s => 5 segments 0..4; holes 0,1,3 filled; media sequence minSeq
        val out = HlsPlaylist.fullWindow(base, 20.0, 1)
        val entries = HlsPlaylist.parseSegments(out)
        assertEquals(listOf(1, 2, 3, 4), entries.map { it.seq })
        assertTrue(out.contains("#EXT-X-MEDIA-SEQUENCE:1"))
        assertTrue(out.contains("#EXTINF:4.000000,\nseg00001.ts"))
        assertTrue(out.contains("#EXTINF:4.000000,\nseg00003.ts"))
        assertFalse(out.contains("ENDLIST"))
        // last tail segment uses remaining duration
        val tail = HlsPlaylist.fullWindow("#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:0\n#EXTINF:4.0,\nseg00000.ts\n", 10.0, 0)
        assertTrue(tail.contains("seg00002.ts"))
        assertTrue(tail.contains("#EXTINF:2.000000,"))
        // pathological durations unchanged
        assertEquals(base, HlsPlaylist.fullWindow(base, Double.NaN, 0))
        assertEquals(base, HlsPlaylist.fullWindow(base, Double.POSITIVE_INFINITY, 0))
        assertEquals(base, HlsPlaylist.fullWindow(base, 0.0, 0))
        // already complete -> unchanged
        val complete = "#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:0\n#EXTINF:4.0,\nseg00000.ts\n#EXTINF:4.0,\nseg00001.ts\n"
        assertEquals(complete, HlsPlaylist.fullWindow(complete, 8.0, 0))

        val vod = HlsPlaylist.vodify(base)
        assertTrue(vod.contains("#EXT-X-PLAYLIST-TYPE:VOD"))
        assertTrue(vod.endsWith("#EXT-X-ENDLIST\n"))
        val vodNoType = HlsPlaylist.vodify("#EXTM3U\n#EXTINF:4.0,\nseg00000.ts\n")
        assertEquals("#EXTM3U\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXTINF:4.0,\nseg00000.ts\n#EXT-X-ENDLIST\n", vodNoType)

        val rewritten =
            HlsPlaylist.rewritePlaylistText(
                "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-MEDIA-SEQUENCE:0\n#EXTINF:4.0,\nseg00000.ts\n#EXTINF:4.0,\nseg00001.ts\n#EXTINF:4.0,\nseg00002.ts\n#EXT-X-ENDLIST\n",
                2,
            )!!
        val rEntries = HlsPlaylist.parseSegments(rewritten)
        assertEquals(listOf(2), rEntries.map { it.seq })
        assertTrue(rewritten.contains("#EXT-X-MEDIA-SEQUENCE:2"))
        assertTrue(rewritten.contains("ENDLIST"))
        // VOD type after sequence survives rewrite (labels pass through)
        val withVod =
            HlsPlaylist.rewritePlaylistText(
                "#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:VOD\n#EXTINF:4.0,\nseg00000.ts\n#EXTINF:4.0,\nseg00001.ts\n",
                1,
            )!!
        assertTrue(withVod.contains("#EXT-X-PLAYLIST-TYPE:VOD"))
    }

    @Test
    fun jumpLinksAndCacheKeyDimensions() {
        val jumps = HlsPlaylist.jumpLinks(100.0, 0)
        assertEquals(8, jumps.size)
        assertEquals(listOf("0:00", "0:14", "0:28", "0:42", "0:57", "1:11", "1:25", "1:40"), jumps.map { it.first })
        assertEquals(0, jumps.first().second)
        assertEquals(100, jumps.last().second)
        // short span dedupe
        val short = HlsPlaylist.jumpLinks(9.0, 0)
        assertTrue(short.size <= 8)
        val labels = short.map { it.first }
        assertEquals(labels.distinct(), labels)
        // fallback to produced region
        val fallback = HlsPlaylist.jumpLinks(null, 10)
        assertEquals("0:36", fallback.last().first)
        assertTrue(HlsPlaylist.jumpLinks(null, 1).isEmpty())
        // huge spans do not overflow
        assertNotNull(HlsPlaylist.jumpLinks(1e18, 0).last())
        // cache key includes every dimension and version
        val base =
            HlsPlaylist.cacheKey(
                sourceIdentity = "src",
                devKey = "3ds",
                tcInputIdentity = "tc",
                layout = "sbs",
                outMono = false,
                profileSignature = "p",
            )
        assertTrue(base.length == 64)
        assertFalse(
            base ==
                HlsPlaylist.cacheKey(
                    sourceIdentity = "src2",
                    devKey = "3ds",
                    tcInputIdentity = "tc",
                    layout = "sbs",
                    outMono = false,
                    profileSignature = "p",
                ),
        )
        assertFalse(
            base ==
                HlsPlaylist.cacheKey(
                    sourceIdentity = "src",
                    devKey = "vita",
                    tcInputIdentity = "tc",
                    layout = "sbs",
                    outMono = false,
                    profileSignature = "p",
                ),
        )
        assertFalse(
            base ==
                HlsPlaylist.cacheKey(
                    sourceIdentity = "src",
                    devKey = "3ds",
                    tcInputIdentity = "tc2",
                    layout = "sbs",
                    outMono = false,
                    profileSignature = "p",
                ),
        )
        assertFalse(
            base ==
                HlsPlaylist.cacheKey(
                    sourceIdentity = "src",
                    devKey = "3ds",
                    tcInputIdentity = "tc",
                    layout = "ou",
                    outMono = false,
                    profileSignature = "p",
                ),
        )
        assertFalse(
            base ==
                HlsPlaylist.cacheKey(
                    sourceIdentity = "src",
                    devKey = "3ds",
                    tcInputIdentity = "tc",
                    layout = "sbs",
                    outMono = true,
                    profileSignature = "p",
                ),
        )
        assertFalse(
            base ==
                HlsPlaylist.cacheKey(
                    sourceIdentity = "src",
                    devKey = "3ds",
                    tcInputIdentity = "tc",
                    layout = "sbs",
                    outMono = false,
                    profileSignature = "p2",
                ),
        )
        assertFalse(
            base ==
                HlsPlaylist.cacheKey(
                    version = "a3",
                    sourceIdentity = "src",
                    devKey = "3ds",
                    tcInputIdentity = "tc",
                    layout = "sbs",
                    outMono = false,
                    profileSignature = "p",
                ),
        )
    }

    @Test
    fun capsToOutputGeometryNotInputLayout() {
        // Mono output obey flat cap on N3DS even if layout packed
        val mono = xcodeArgs(layout = Input3DFormat.OU, srcFps = 30.0, outMono = true)
        assertNull(mono.valueAfter("-r"))
        assertFalse(mono.valueAfter("-vf")!!.contains("stereo3d"))
        assertFalse(mono.valueAfter("-x264-params")!!.contains("frame-packing"))
        // 30fps stereo capped to 24
        assertEquals("24", xcodeArgs(layout = Input3DFormat.OU, srcFps = 30.0).valueAfter("-r"))
    }

    @Test
    fun measuredLetterboxCropIsAppliedOnlyToFullSbsGeometry() {
        val crop = ActiveArea(x = 0, y = 180, width = 1280, height = 360)
        val cropped = xcodeArgs(layout = Input3DFormat.SBS, letterboxCrop = crop)
        assertEquals(
            "crop=1280:360:0:180,scale=800:240:force_divisible_by=2,setsar=1/2,sidedata=mode=delete:type=STEREO3D",
            cropped.valueAfter("-vf"),
        )
        val mono =
            xcodeArgs(
                layout = Input3DFormat.SBS,
                outMono = true,
                letterboxCrop = crop,
            )
        assertTrue(
            mono.valueAfter("-vf")!!.startsWith(
                "crop=1280:360:0:180,crop=iw/2:ih:0:0,",
            ),
        )
        // Half-SBS 16:9 frames are already squeezed; never apply the full-SBS bar crop.
        val hsbs = xcodeArgs(layout = Input3DFormat.SBS_HALF, letterboxCrop = crop)
        assertEquals("scale=800:240:force_divisible_by=2,setsar=1/2,sidedata=mode=delete:type=STEREO3D", hsbs.valueAfter("-vf"))
        // No measured bars => no crop.
        val plain = xcodeArgs(layout = Input3DFormat.SBS)
        assertEquals("scale=800:240:force_divisible_by=2,setsar=1/2,sidedata=mode=delete:type=STEREO3D", plain.valueAfter("-vf"))
    }
}
