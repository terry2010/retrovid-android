package com.terry2010.retrovid.engine.detect

import com.terry2010.retrovid.model.Input3DFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoDetectTest {
    private val w = 320
    private val h = 180

    private fun prng(seed: Long): Long {
        var s = seed
        s = s * 6364136223846793005L + 1442695040888963407L
        return s ushr 33
    }

    private fun texturedBase(
        width: Int,
        height: Int,
        seed: Long,
    ): ByteArray {
        var s = seed
        var img = FloatArray(width * height)
        for (i in img.indices) {
            s = s * 6364136223846793005L + 1442695040888963407L
            img[i] = (s ushr 33 and 0xFF).toFloat()
        }
        repeat(2) {
            val next = FloatArray(width * height)
            for (y in 0 until height) {
                for (x in 0 until width) {
                    var acc = 0f
                    var n = 0
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            val xx = x + dx
                            val yy = y + dy
                            if (xx in 0 until width && yy in 0 until height) {
                                acc += img[yy * width + xx]
                                n++
                            }
                        }
                    }
                    next[y * width + x] = acc / n
                }
            }
            img = next
        }
        val out = ByteArray(width * height)
        for (i in out.indices) {
            s = s * 6364136223846793005L + 1442695040888963407L
            val noise = ((s ushr 33) % 24).toFloat() - 12f
            out[i] = (img[i] + noise).coerceIn(0f, 255f).toInt().toByte()
        }
        return out
    }

    private fun monoFrame(): ByteArray = texturedBase(w, h, 42L)

    private fun sbsFrame(
        d: Int,
        innerBars: Int = 0,
    ): ByteArray {
        val half = w / 2
        val base = texturedBase(half, h, 7L)
        val frame = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until half) {
                frame[y * w + x] = base[y * half + x]
                val sx = x + d
                frame[y * w + half + x] = if (sx < half) base[y * half + sx] else base[y * half + half - 1]
            }
            for (i in 0 until innerBars) {
                frame[y * w + half - 1 - i] = 0
                frame[y * w + half + i] = 0
            }
        }
        return frame
    }

    private fun ouFrame(d: Int): ByteArray {
        val halfH = h / 2
        val base = texturedBase(w, halfH, 9L)
        val frame = ByteArray(w * h)
        for (y in 0 until halfH) {
            for (x in 0 until w) {
                frame[y * w + x] = base[y * w + x]
                val sx = x + d
                frame[(y + halfH) * w + x] = if (sx < w) base[y * w + sx] else base[y * w + w - 1]
            }
        }
        return frame
    }

    private fun isStereo(v: FrameVerdict): Boolean =
        v in
            setOf(
                FrameVerdict.SBS_FULL,
                FrameVerdict.SBS_HALF,
                FrameVerdict.OU_FULL,
                FrameVerdict.OU_HALF,
            )

    @Test
    fun shiftedPairDetectsSbs() {
        val a = StereoDetect.analyzeFrame(sbsFrame(4), w, h)
        assertTrue(
            "expected SBS got ${a.verdict} lr=${a.lr.verdict}/${a.lr.reason} tb=${a.tb.verdict}/${a.tb.reason}",
            a.verdict == FrameVerdict.SBS_FULL || a.verdict == FrameVerdict.SBS_HALF,
        )
        assertTrue(a.lr.peak >= 0.55f)
        assertTrue(a.lr.margin >= 0.10f)
    }

    @Test
    fun monoFrameIsNotStereo() {
        val a = StereoDetect.analyzeFrame(monoFrame(), w, h)
        assertFalse("mono flagged stereo: ${a.verdict} lr_peak=${a.lr.peak}", isStereo(a.verdict))
    }

    @Test
    fun shiftedPairDetectsOu() {
        val a = StereoDetect.analyzeFrame(ouFrame(4), w, h)
        assertTrue(
            "expected OU got ${a.verdict} lr=${a.lr.verdict}/${a.lr.reason} tb=${a.tb.verdict}/${a.tb.reason}",
            a.verdict == FrameVerdict.OU_FULL || a.verdict == FrameVerdict.OU_HALF,
        )
    }

    @Test
    fun sbsWithInnerPillarboxStillDetected() {
        val a = StereoDetect.analyzeFrame(sbsFrame(4, innerBars = 8), w, h)
        assertTrue(a.verdict == FrameVerdict.SBS_FULL || a.verdict == FrameVerdict.SBS_HALF)
    }

    @Test
    fun fullOrHalfAspectArbitration() {
        assertEquals(FrameVerdict.SBS_FULL, chooseSbsFullOrHalf(3.1f))
        assertEquals(FrameVerdict.SBS_HALF, chooseSbsFullOrHalf(1.3f))
        assertEquals(FrameVerdict.SBS_FULL, chooseSbsFullOrHalf(3.2f)) // 3.2/2=1.6 full
        assertEquals(FrameVerdict.SBS_FULL, chooseSbsFullOrHalf(1.6f * 2)) // ratio 3.2 full
        assertEquals(FrameVerdict.SBS_HALF, chooseSbsFullOrHalf(1.6f))
        assertEquals(FrameVerdict.OU_HALF, chooseOuFullOrHalf(2.3f))
        assertEquals(FrameVerdict.OU_FULL, chooseOuFullOrHalf(0.8f))
        assertEquals(FrameVerdict.OU_HALF, chooseOuFullOrHalf(1.2f * 1.33f))
        assertEquals(FrameVerdict.OU_FULL, chooseOuFullOrHalf(0.75f))
    }

    @Test
    fun voteRequiresThreeSamplesAndMajority() {
        val sbsFrameAnalysis = StereoDetect.analyzeFrame(sbsFrame(4), w, h)
        val monoAnalysis = StereoDetect.analyzeFrame(monoFrame(), w, h)
        val vote = StereoVote()
        vote.add(sbsFrameAnalysis)
        vote.add(sbsFrameAnalysis)
        assertFalse(vote.sufficient())
        assertNull(vote.result())
        assertNull(vote.detectedFormat())
        vote.add(sbsFrameAnalysis)
        assertTrue(vote.sufficient())
        assertTrue(vote.unanimous())
        val res = vote.result()
        assertNotNull(res)
        assertTrue(res == Input3DFormat.SBS || res == Input3DFormat.SBS_HALF)

        val monoVote = StereoVote()
        repeat(4) { monoVote.add(monoAnalysis) }
        assertTrue(monoVote.sufficient())
        assertNull("mono result is null (undetected)", monoVote.result())
        assertTrue(monoVote.mono())
        assertEquals(Input3DFormat.FLAT_2D, monoVote.detectedFormat())
    }

    @Test
    fun metadataAndFilenameLayerPrecedence() {
        assertEquals(Input3DFormat.SBS, DetectPolicy.metadataOrFilename("left_right", "movie.sbs.mkv"))
        assertEquals(Input3DFormat.SBS, DetectPolicy.metadataOrFilename(null, "Movie.2019.SBS.mkv"))
        assertEquals(Input3DFormat.SBS_HALF, DetectPolicy.metadataOrFilename(null, "movie.hsbs.mp4"))
        assertEquals(Input3DFormat.OU, DetectPolicy.metadataOrFilename(null, "movie.ou.mkv"))
        assertEquals(Input3DFormat.OU_HALF, DetectPolicy.metadataOrFilename(null, "movie.hou.mkv"))
        assertEquals(Input3DFormat.ANAGLYPH_RED_CYAN, DetectPolicy.metadataOrFilename(null, "movie.anaglyph.mkv"))
        assertEquals(Input3DFormat.SBS, DetectPolicy.metadataOrFilename(null, "movie.3D.mkv"))
        assertNull("House.of.Cards must not match hou", DetectPolicy.metadataOrFilename(null, "House.of.Cards.S01E01.mkv"))
        assertNull("3days must not match 3d", DetectPolicy.metadataOrFilename(null, "3days.mkv"))
        assertNull(DetectPolicy.metadataOrFilename(null, "plain.mkv"))
        assertTrue(DetectPolicy.localEligible(640, 240, 1.0))
        assertFalse(DetectPolicy.localEligible(639, 240, 5.0))
        assertFalse(DetectPolicy.localEligible(640, 239, 5.0))
        assertFalse(DetectPolicy.localEligible(640, 240, 0.9))
        assertTrue(DetectPolicy.remoteEligible(4.0))
        assertFalse(DetectPolicy.remoteEligible(3.99))
        assertEquals(listOf(0.30, 0.42, 0.50, 0.618, 0.70, 0.80).map { it * 10.0 }, DetectPolicy.sampleTimes(10.0))
    }

    @Test
    fun tinyAndFlatInputsAbstainSafely() {
        val flat = ByteArray(320 * 180) { 100 }
        val a = StereoDetect.analyzeFrame(flat, 320, 180)
        assertFalse(isStereo(a.verdict))
        val small = StereoDetect.analyzeFrame(ByteArray(32 * 16), 32, 16)
        assertFalse(isStereo(small.verdict))
    }
}
