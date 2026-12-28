package com.terry2010.retrovid.model

data class PresetMeta(
    val id: String = "",
    val name: String = "",
    val description: String = "",
    val category: String = "",
    val requiresSbs: Boolean = false,
)

data class VideoSpec(
    val codec: String = "libx264",
    val preset: String? = null,
    val crf: Int? = null,
    val bitrate: String? = null,
    val profile: String? = null,
    val level: String? = null,
    val pixFmt: String? = null,
    val fps: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val filterComplex: String? = null,
    val vf: String? = null,
    val x264Params: String? = null,
    val colorPrimaries: String? = null,
    val colorTrc: String? = null,
    val colorspace: String? = null,
    val stereoMode: String? = null,
)

data class AudioSpec(
    val codec: String = "aac",
    val bitrate: String = "128k",
    val sampleRate: Int = 48000,
    val channels: Int = 2,
    val loudnorm: Boolean = true,
)

data class ContainerSpec(
    val format: String = "mp4",
    val movflags: String? = null,
    val extension: String = "mp4",
)

data class OutputSpec(
    val subdir: String = "",
)

data class SubtitleSpec(
    val defaultMode: String = "burn",
    val fontSize: Int = 32,
    val fontName: String = "sans-serif",
    val primaryColor: String = "&H00FFFFFF",
    val outlineColor: String = "&H00000000",
    val outlineWidth: Double = 2.0,
    val marginV: Int = 20,
    val bold: Boolean = true,
)

data class Preset(
    val meta: PresetMeta = PresetMeta(),
    val video: VideoSpec = VideoSpec(),
    val audio: AudioSpec = AudioSpec(),
    val container: ContainerSpec = ContainerSpec(),
    val output: OutputSpec = OutputSpec(),
    val subtitle: SubtitleSpec = SubtitleSpec(),
    val isUser: Boolean = false,
    val sourcePath: String? = null,
) {
    val id: String get() = meta.id
}

/** Result of TOML parse / validation; failure carries a human-readable reason. */
sealed interface PresetLoadResult {
    data class Ok(
        val preset: Preset,
    ) : PresetLoadResult

    data class Err(
        val reason: String,
    ) : PresetLoadResult
}
