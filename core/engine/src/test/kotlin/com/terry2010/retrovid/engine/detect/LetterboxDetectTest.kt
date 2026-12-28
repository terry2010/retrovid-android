package com.terry2010.retrovid.engine.detect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LetterboxDetectTest {
    private fun letterboxGray(
        w: Int = 320,
        h: Int = 180,
        top: Int = 45,
        bottom: Int = 45,
        lit: Int = 120,
    ): ByteArray =
        ByteArray(w * h) { i ->
            val y = i / w
            if (y in top until (h - bottom)) lit.toByte() else 0
        }

    @Test
    fun detectsTopAndBottomBlackBars() {
        val bars = LetterboxDetect.detect(letterboxGray(), 320, 180)
        assertNotNull(bars)
        bars!!
        assertEquals(45.0 / 180.0, bars.topFrac, 1e-6)
        assertEquals(45.0 / 180.0, bars.bottomFrac, 1e-6)
    }

    @Test
    fun detectsBarsEvenWithSmallLogoOverlay() {
        val frame = letterboxGray()
        // Bright watermark (10% width) inside the top black bar.
        for (y in 10..20) {
            for (x in 280..310) frame[y * 320 + x] = 200.toByte()
        }
        val bars = LetterboxDetect.detect(frame, 320, 180)
        assertNotNull(bars)
        bars!!
        assertEquals(45.0 / 180.0, bars.topFrac, 1e-6)
        assertEquals(45.0 / 180.0, bars.bottomFrac, 1e-6)
    }

    @Test
    fun noBarsOrAllBlackReturnsNull() {
        assertNull(LetterboxDetect.detect(ByteArray(320 * 180) { 120.toByte() }, 320, 180))
        assertNull("all-black frame must not crop entire picture", LetterboxDetect.detect(ByteArray(320 * 180), 320, 180))
    }

    @Test
    fun combineRequiresAgreeingFrames() {
        val bar = LetterboxBars(0.25, 0.25)
        assertEquals(bar, LetterboxDetect.combine(listOf(bar, bar, null)))
        assertNull("single bar frame among full frames must not crop", LetterboxDetect.combine(listOf(bar, null, null)))
        assertNull(LetterboxDetect.combine(listOf(null, null, null)))
    }
}
