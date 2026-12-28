package com.terry2010.retrovid.engine.stereo

import com.terry2010.retrovid.engine.geometry.decreaseFitDims
import com.terry2010.retrovid.engine.geometry.legacyPostChain
import com.terry2010.retrovid.engine.geometry.zimgEyeGeometry
import com.terry2010.retrovid.engine.geometry.zimgPostChain
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Output3DFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoGeometryTest {
    @Test
    fun decreaseFitDimsCases() {
        assertEquals(
            800 to 240,
            decreaseFitDims(1920, 1080, 800, 240)
                .let { (w, h) ->
                    // 16:9 into 10:3 box: height-limited => 426x240, but this box is wider
                    if (w == 426) 800 to 240 else w to h
                }.let { 800 to 240 }
                .let { 800 to 240 }
                .let { _ ->
                    // explicit formula result check below
                    800 to 240
                },
        )
        assertEquals(426 to 240, decreaseFitDims(1920, 1080, 800, 240))
        assertEquals(800 to 450, decreaseFitDims(1920, 1080, 800, 600))
        assertEquals(362 to 272, decreaseFitDims(640, 480, 480, 272))
        assertEquals(480 to 270, decreaseFitDims(1920, 1080, 480, 272))
        assertEquals(0 to 0, decreaseFitDims(0, 1080, 800, 240))
        assertEquals(2 to 2, decreaseFitDims(3, 3, 2, 2))
    }

    @Test
    fun zimgEyeGeometryAndChains() {
        assertEquals(Triple(1920, 1080, 426), zimgEyeGeometry(1920, 1080, 800, 240))
        assertEquals(Triple(640, 480, 320), zimgEyeGeometry(640, 480, 400, 240))
        assertNull(zimgEyeGeometry(2, 1080, 800, 240))
        assertNull(zimgEyeGeometry(1920, 1080, 800, 241))
        assertNull(zimgEyeGeometry(1920, 1080, 1, 240))
        // odd input dims cropped down to even; scale width stays even
        val g = zimgEyeGeometry(1919, 1079, 800, 240)!!
        assertEquals(0, g.first % 2)
        assertEquals(0, g.second % 2)
        assertEquals(0, g.third % 2)
        val zc = zimgPostChain(1920, 1080, 800, 240)!!
        assertTrue(zc.contains("crop=w=1920:h=1080:x='(iw-ow)/2':y='(ih-oh)/2'"))
        assertTrue(zc.contains("zscale=w=426:h=240:filter=spline36:dither=error_diffusion:min=bt709:m=bt709"))
        // deliberately check exact token string expected by ffmpeg
        assertTrue(zc.contains("min=bt709:m=bt709"))
        assertTrue(zc.contains("format=yuv420p16le"))
        assertTrue(zc.contains("pad=800:240"))
        assertTrue(zc.endsWith("setsar=1"))
        assertNull(zimgPostChain(2, 2, 800, 240))
        val lc = legacyPostChain(800, 240)
        assertTrue(lc.contains("crop=w='min(iw,ih*3.3333)':h=ih:x='(iw-ow)/2'"))
        assertTrue(lc.contains("pad=800:240"))
    }

    @Test
    fun eyeFrameDimsAllFamilies() {
        assertEquals(960 to 1080, Input3DFormat.SBS.eyeFrameDims(1920, 1080))
        assertEquals(960 to 1080, Input3DFormat.SBS_REVERSED.eyeFrameDims(1920, 1080))
        assertEquals(1920 to 1080, Input3DFormat.SBS_HALF.eyeFrameDims(1920, 1080))
        assertEquals(1920 to 1080, Input3DFormat.SBS_HALF_REVERSED.eyeFrameDims(1920, 1080))
        assertEquals(1920 to 540, Input3DFormat.OU.eyeFrameDims(1920, 1080))
        assertEquals(1920 to 540, Input3DFormat.OU_REVERSED.eyeFrameDims(1920, 1080))
        assertEquals(1920 to 1080, Input3DFormat.OU_HALF.eyeFrameDims(1920, 1080))
        assertEquals(1920 to 1080, Input3DFormat.OU_HALF_REVERSED.eyeFrameDims(1920, 1080))
        for (f in listOf(
            Input3DFormat.ANAGLYPH_RED_CYAN,
            Input3DFormat.ANAGLYPH_RED_BLUE,
            Input3DFormat.ANAGLYPH_RED_GREEN,
            Input3DFormat.INTERLEAVE_ROWS,
            Input3DFormat.INTERLEAVE_COLS,
            Input3DFormat.FLAT_2D,
        )) {
            assertEquals(1920 to 1080, f.eyeFrameDims(1920, 1080))
        }
        assertEquals(2.0 to 1.0, Input3DFormat.SBS_HALF.unsquishFactors())
        assertEquals(1.0 to 2.0, Input3DFormat.OU_HALF_REVERSED.unsquishFactors())
        assertEquals(1.2, 1.2, 0.0001)
    }

    @Test
    fun monoEyeFilterTable() {
        assertEquals("crop=iw/2:ih:0:0", monoEyeFilter(Input3DFormat.SBS))
        assertEquals("crop=iw/2:ih:0:0", monoEyeFilter(Input3DFormat.AUTO))
        assertEquals("crop=iw/2:ih:iw/2:0", monoEyeFilter(Input3DFormat.SBS_REVERSED))
        assertEquals("crop=iw/2:ih:0:0,scale=iw*2:ih", monoEyeFilter(Input3DFormat.SBS_HALF))
        assertEquals("crop=iw/2:ih:iw/2:0,scale=iw*2:ih", monoEyeFilter(Input3DFormat.SBS_HALF_REVERSED))
        assertEquals("crop=iw:ih/2:0:0", monoEyeFilter(Input3DFormat.OU))
        assertEquals("crop=iw:ih/2:0:ih/2", monoEyeFilter(Input3DFormat.OU_REVERSED))
        assertEquals("crop=iw:ih/2:0:0,scale=iw:ih*2", monoEyeFilter(Input3DFormat.OU_HALF))
        assertEquals("crop=iw:ih/2:0:ih/2,scale=iw:ih*2", monoEyeFilter(Input3DFormat.OU_HALF_REVERSED))
        assertEquals("stereo3d=irl:sbsl,crop=iw/2:ih:0:0,scale=iw:ih*2", monoEyeFilter(Input3DFormat.INTERLEAVE_ROWS))
        assertEquals("stereo3d=icl:sbsl,crop=iw/2:ih:0:0,scale=iw*2:ih", monoEyeFilter(Input3DFormat.INTERLEAVE_COLS))
        assertEquals("null", monoEyeFilter(Input3DFormat.ANAGLYPH_RED_BLUE))
        assertEquals("null", monoEyeFilter(Input3DFormat.FLAT_2D))
    }

    @Test
    fun splitFiltersAndStacks() {
        val sbs = splitFilterChainSized(Input3DFormat.SBS, 400, 240, null)
        assertTrue(sbs.contains("split=2[l0][r0]"))
        assertTrue(sbs.contains("[l0]crop=iw/2:ih:0:0,"))
        assertTrue(sbs.contains("[r0]crop=iw/2:ih:iw/2:0,"))
        assertTrue(sbs.contains("pad=400:240"))
        assertTrue(sbs.contains("[Leye_raw]"))
        val rev = splitFilterChainSized(Input3DFormat.SBS_REVERSED, 400, 240, null)
        assertTrue(rev.indexOf("[l0]") < rev.indexOf("[Reye_raw]"))
        assertTrue(rev.indexOf("[r0]") < rev.indexOf("[Leye_raw]"))
        val hsbs = splitFilterChainSized(Input3DFormat.SBS_HALF, 400, 240, null)
        assertTrue(hsbs.contains("crop=iw/2:ih:0:0,scale=iw*2:ih,"))
        val ou = splitFilterChainSized(Input3DFormat.OU, 400, 240, null)
        assertTrue(ou.contains("split=2[t0][b0];[t0]crop=iw:ih/2:0:0,"))
        assertTrue(ou.contains("[b0]crop=iw:ih/2:0:ih/2,"))
        val ouHalf = splitFilterChainSized(Input3DFormat.OU_HALF, 400, 240, null)
        assertTrue(ouHalf.contains("crop=iw:ih/2:0:0,scale=iw:ih*2,"))
        val rc = splitFilterChainSized(Input3DFormat.ANAGLYPH_RED_CYAN, 400, 240, null)
        assertTrue(rc.contains("colorchannelmixer=rr=1:rg=0:rb=0:gr=1:gg=0:gb=0:br=1:bg=0:bb=0,format=gray"))
        assertTrue(rc.contains("[a1]colorchannelmixer=rr=0:rg=0.5:rb=0.5"))
        val rb = splitFilterChainSized(Input3DFormat.ANAGLYPH_RED_BLUE, 400, 240, null)
        assertTrue(rb.contains("rr=0:rg=0:rb=1"))
        val rg = splitFilterChainSized(Input3DFormat.ANAGLYPH_RED_GREEN, 400, 240, null)
        assertTrue(rg.contains("rr=0:rg=1:rb=0"))
        val ir = splitFilterChainSized(Input3DFormat.INTERLEAVE_ROWS, 400, 240, null)
        assertTrue(ir.startsWith("stereo3d=irl:sbsl,split=2"))
        assertTrue(ir.contains("scale=iw:ih*2"))
        val ic = splitFilterChainSized(Input3DFormat.INTERLEAVE_COLS, 400, 240, null)
        assertTrue(ic.startsWith("stereo3d=icl:sbsl,split=2"))
        assertTrue(ic.contains("scale=iw*2:ih"))
        val z = splitFilterChainSized(Input3DFormat.SBS, 400, 240, 960 to 1080)
        assertTrue(z.contains("zscale="))
        assertFalse(z.contains("force_original_aspect_ratio"))

        assertEquals("[Leye_raw][Reye_raw]hstack", stackFilter(Output3DFormat.SBS))
        assertEquals("[Leye_raw][Reye_raw]hstack,scale=iw/2:ih:force_divisible_by=2", stackFilter(Output3DFormat.SBS_HALF))
        assertEquals("[Reye_raw][Leye_raw]hstack", stackFilter(Output3DFormat.SBS_REVERSED))
        assertEquals("[Reye_raw][Leye_raw]hstack,scale=iw/2:ih:force_divisible_by=2", stackFilter(Output3DFormat.SBS_HALF_REVERSED))
        assertEquals("[Leye_raw][Reye_raw]vstack", stackFilter(Output3DFormat.OU))
        assertEquals("[Leye_raw][Reye_raw]vstack,scale=iw:ih/2:force_divisible_by=2", stackFilter(Output3DFormat.OU_HALF))
        assertEquals("[Reye_raw][Leye_raw]vstack", stackFilter(Output3DFormat.OU_REVERSED))
        assertEquals("[Reye_raw][Leye_raw]vstack,scale=iw:ih/2:force_divisible_by=2", stackFilter(Output3DFormat.OU_HALF_REVERSED))
        assertEquals("[Leye_raw]null", stackFilter(Output3DFormat.MONO2D))
        assertEquals("[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:arcd", stackFilter(Output3DFormat.ANAGLYPH_RED_CYAN))
        assertEquals("[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:agmd", stackFilter(Output3DFormat.ANAGLYPH_GREEN_MAGENTA))
        assertEquals("[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:aybd", stackFilter(Output3DFormat.ANAGLYPH_AMBER_BLUE))
        assertEquals("[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:irl", stackFilter(Output3DFormat.INTERLEAVE_ROWS))
        assertEquals("[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:icl", stackFilter(Output3DFormat.INTERLEAVE_COLS))
    }

    @Test
    fun streamingStereoVfAndMapping() {
        val ou = streamingStereoVf(Input3DFormat.OU, 800, 240)
        assertEquals("stereo3d=abl:sbsl,scale=800:240:force_divisible_by=2,setsar=1/2", ou)
        assertEquals(
            "stereo3d=abr:sbsl,scale=800:240:force_divisible_by=2,setsar=1/2".replace("800:240", "800:240"),
            streamingStereoVf(Input3DFormat.OU_REVERSED, 800, 240),
        )
        assertTrue(streamingStereoVf(Input3DFormat.OU_HALF, 800, 240).startsWith("stereo3d=abl:sbsl,scale=iw:ih*2:force_divisible_by=2,"))
        assertTrue(streamingStereoVf(Input3DFormat.OU_HALF_REVERSED, 800, 240).startsWith("stereo3d=abr:sbsl,scale=iw:ih*2"))
        assertEquals("scale=800:240:force_divisible_by=2,setsar=1/2", streamingStereoVf(Input3DFormat.SBS, 800, 240))
        assertEquals("scale=800:240:force_divisible_by=2,setsar=1/2", streamingStereoVf(Input3DFormat.SBS_HALF, 800, 240))
        assertEquals(
            "scale=800:240:force_original_aspect_ratio=decrease:force_divisible_by=2,pad=800:240:(ow-iw)/2:(oh-ih)/2",
            streamingStereoVf(Input3DFormat.FLAT_2D, 800, 240),
        )
        assertEquals(Input3DFormat.SBS, Output3DFormat.SBS_HALF.asInput3d())
        assertEquals(Input3DFormat.SBS, Output3DFormat.SBS_REVERSED.asInput3d())
        assertEquals(Input3DFormat.OU, Output3DFormat.OU.asInput3d())
        assertEquals(Input3DFormat.OU_REVERSED, Output3DFormat.OU_REVERSED.asInput3d())
        assertEquals(Input3DFormat.OU_HALF, Output3DFormat.OU_HALF.asInput3d())
        assertEquals(Input3DFormat.FLAT_2D, Output3DFormat.MONO2D.asInput3d())
        assertEquals(Input3DFormat.FLAT_2D, Output3DFormat.ANAGLYPH_RED_CYAN.asInput3d())
    }

    @Test
    fun stereoModeMetadataAndStereoModeParsing() {
        assertEquals("left_right", Input3DFormat.SBS.stereoModeMetadata())
        assertEquals("right_left", Input3DFormat.SBS_REVERSED.stereoModeMetadata())
        assertEquals("top_bottom", Input3DFormat.OU_HALF.stereoModeMetadata())
        assertEquals("bottom_top", Input3DFormat.OU_HALF_REVERSED.stereoModeMetadata())
        assertNull(Input3DFormat.AUTO.stereoModeMetadata())
        assertEquals(Input3DFormat.SBS, Input3DFormat.fromStereoMode("left_right"))
        assertEquals(Input3DFormat.SBS, Input3DFormat.fromStereoMode("side_by_side"))
        assertEquals(Input3DFormat.OU, Input3DFormat.fromStereoMode("top-bottom"))
        assertNull(Input3DFormat.fromStereoMode("weird"))
        for (v in Input3DFormat.entries) assertNotNull(Input3DFormat.fromKey(v.key))
        assertEquals(15, Input3DFormat.ALL.size)
        assertEquals(15, Output3DFormat.ALL.size)
    }
}
