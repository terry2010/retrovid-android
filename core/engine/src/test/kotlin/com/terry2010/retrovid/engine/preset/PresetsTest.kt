package com.terry2010.retrovid.engine.preset

import com.terry2010.retrovid.model.ContainerSpec
import com.terry2010.retrovid.model.OutputSpec
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.PresetLoadResult
import com.terry2010.retrovid.model.PresetMeta
import com.terry2010.retrovid.model.VideoSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PresetsTest {
    private fun loadPreset(id: String): Preset {
        val f = File("../../app/src/main/assets/presets/$id.toml")
        assertTrue("missing preset ${f.absolutePath}", f.exists())
        val r = PresetToml.parse(f.readText())
        assertTrue("preset $id failed: ${(r as? PresetLoadResult.Err)?.reason}", r is PresetLoadResult.Ok)
        return (r as PresetLoadResult.Ok).preset
    }

    @Test
    fun builtInPresetsMatchDesktopValues() {
        val names =
            File("../../app/src/main/assets/presets")
                .listFiles { f -> f.name.endsWith(".toml") }
                ?.map { it.name }
                ?.sorted()
        assertEquals(
            listOf(
                "3d-convert.toml",
                "3ds-2d.toml",
                "3ds-sbs.toml",
                "o3ds-2d.toml",
                "o3ds-sbs.toml",
                "psp.toml",
                "psvita.toml",
            ),
            names,
        )
        val sbs = loadPreset("3ds-sbs")
        assertEquals("3DS (SBS 3D)", sbs.meta.name)
        assertTrue(sbs.meta.requiresSbs)
        assertEquals("libx264", sbs.video.codec)
        assertEquals("slow", sbs.video.preset)
        assertEquals(16, sbs.video.crf)
        assertEquals("high", sbs.video.profile)
        assertEquals("3.1", sbs.video.level)
        assertEquals(24, sbs.video.fps)
        assertEquals(800, sbs.video.width)
        assertEquals(240, sbs.video.height)
        assertEquals(
            "[0:V]{SPLIT_TO_EYES};{STACK},format=yuv420p,setsar=1{SUBS}[v]",
            sbs.video.filterComplex,
        )
        assertEquals("aq-mode=3:aq-strength=1.0:qcomp=0.65:ref=4:bframes=4:no-fast-pskip=1", sbs.video.x264Params)
        assertEquals("bt709", sbs.video.colorPrimaries)
        assertEquals("bt709", sbs.video.colorTrc)
        assertEquals("bt709", sbs.video.colorspace)
        assertTrue(sbs.audio.loudnorm)
        assertEquals("libvorbis", sbs.audio.codec)
        assertEquals("128k", sbs.audio.bitrate)
        assertEquals(48000, sbs.audio.sampleRate)
        assertEquals(2, sbs.audio.channels)
        assertEquals("matroska", sbs.container.format)
        assertEquals("mkv", sbs.container.extension)
        assertEquals("3DS/", sbs.output.subdir)
        assertEquals("burn", sbs.subtitle.defaultMode)
        assertEquals(30, sbs.subtitle.fontSize)
        assertEquals(2.0, sbs.subtitle.outlineWidth, 0.0001)

        val d2 = loadPreset("3ds-2d")
        assertFalse(d2.meta.requiresSbs)
        assertEquals("faststart", d2.container.movflags)
        assertEquals("mp4", d2.container.extension)
        assertEquals(38, d2.subtitle.fontSize)
        assertEquals("aac", d2.audio.codec)
        assertEquals(30, d2.video.fps)

        val psp = loadPreset("psp")
        assertEquals("baseline", psp.video.profile)
        assertEquals("2.1", psp.video.level)
        assertNull(psp.video.x264Params)
        assertEquals("128k", psp.audio.bitrate)
        assertEquals(24, psp.subtitle.fontSize)
        assertEquals(1.5, psp.subtitle.outlineWidth, 0.0001)
        assertEquals(14, psp.subtitle.marginV)

        val vita = loadPreset("psvita")
        assertEquals("3.2", vita.video.level)
        assertEquals("mux", vita.subtitle.defaultMode)
        assertEquals(50, vita.subtitle.fontSize)
        assertEquals("matroska", vita.container.format)

        val oSbs = loadPreset("o3ds-sbs")
        assertEquals("mpeg4", oSbs.video.codec)
        assertEquals(5, oSbs.video.crf)
        assertEquals(400, oSbs.video.width)
        assertEquals(24, oSbs.video.fps)
        assertNull(oSbs.video.preset)
        assertTrue(oSbs.meta.requiresSbs)

        val o2d = loadPreset("o3ds-2d")
        assertEquals("mpeg4", o2d.video.codec)
        assertFalse(o2d.meta.requiresSbs)
        assertTrue(o2d.video.vf!!.contains("scale=400:240"))

        val conv = loadPreset("3d-convert")
        assertTrue(conv.meta.requiresSbs)
        assertEquals(0, conv.video.fps)
        assertEquals(0, conv.video.width)
        assertEquals(0, conv.video.height)
        assertEquals("copy", conv.audio.codec)
        assertFalse(conv.audio.loudnorm)
        assertEquals("3DConvert/", conv.output.subdir)
    }

    @Test
    fun missingFieldsUseDefaultsAndUnknownFieldsIgnored() {
        val text =
            """
            [meta]
            id = "minimal"
            unknown_x = 42
            [video]
            codec = "libx264"
            unknown_video = "x"
            [extra]
            foo = "bar"
            """.trimIndent()
        val r = PresetToml.parse(text)
        assertTrue(r is PresetLoadResult.Ok)
        val p = (r as PresetLoadResult.Ok).preset
        assertEquals("minimal", p.id)
        assertEquals(0, p.video.fps)
        assertEquals(128, 128) // no-op guard
        assertEquals("aac", p.audio.codec)
        assertEquals(48000, p.audio.sampleRate)
        assertTrue(p.audio.loudnorm)
        assertEquals("mp4", p.container.extension)
        assertEquals(32, p.subtitle.fontSize)
        assertEquals(20, p.subtitle.marginV)
        assertEquals("sans-serif", p.subtitle.fontName)
        assertTrue(p.subtitle.bold)
        assertEquals("", p.output.subdir)
    }

    @Test
    fun malformedTomlRejected() {
        assertTrue(PresetToml.parse("[meta]\nid = \"x\"\nbogus = \n") is PresetLoadResult.Err)
        assertTrue(PresetToml.parse("[meta]\nid = 5\n") is PresetLoadResult.Err)
        assertTrue(PresetToml.parse("[video]\ncrf = \"high\"\n[meta]\nid=\"x\"\n") is PresetLoadResult.Err)
        assertTrue(PresetToml.parse("not toml at all") is PresetLoadResult.Err)
        assertTrue(PresetToml.parse("[meta]\nname = \"no id\"\n") is PresetLoadResult.Err)
    }

    @Test
    fun pathologicalPathFieldsRejectedAndLegalAccepted() {
        fun preset(
            id: String = "ok",
            subdir: String = "3DS/",
            ext: String = "mkv",
        ) = Preset(
            meta = PresetMeta(id = id),
            video = VideoSpec(),
            container = ContainerSpec(extension = ext),
            output = OutputSpec(subdir = subdir),
        )
        val pathological =
            listOf(
                preset(subdir = "../evil"),
                preset(subdir = "/tmp/evil"),
                preset(subdir = "..\\..\\evil"),
                preset(subdir = "a/./b"),
                preset(subdir = "a:b"),
                preset(ext = "mkv/../../x"),
                preset(ext = ".mkv"),
                preset(id = "a/b"),
                preset(id = "a\\b"),
            )
        for (p in pathological) {
            assertNotNull("expected rejection: $p", PresetValidator.validatePathFields(p))
        }
        assertNotNull(PresetValidator.validatePathFields(preset(id = "")))
        assertNotNull(PresetValidator.validatePathFields(preset(id = "x".repeat(65))))
        assertNotNull(PresetValidator.validatePathFields(preset(id = "a\nb")))
        assertNotNull(PresetValidator.validatePathFields(preset(subdir = "x".repeat(65))))
        assertNotNull(PresetValidator.validatePathFields(preset(ext = "")))

        val legal =
            listOf(
                preset(subdir = "中文/目录"),
                preset(subdir = ""),
                preset(subdir = "a/b/"),
                preset(ext = "m4v1"),
                preset(id = "My Preset"),
                preset(id = "中文 ID"),
                preset(id = "a.b"),
            )
        for (p in legal) {
            assertNull("expected legal: $p", PresetValidator.validatePathFields(p))
        }
    }
}
