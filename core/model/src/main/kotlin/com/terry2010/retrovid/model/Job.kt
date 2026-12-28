package com.terry2010.retrovid.model

import kotlinx.serialization.Serializable

enum class JobKind { LOCAL, REMOTE }

enum class JobStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

enum class SubtitleMode(
    val key: String,
) {
    DEFAULT("default"),
    BURN("burn"),
    MUX("mux"),
    ;

    companion object {
        fun fromKey(k: String?): SubtitleMode = entries.firstOrNull { it.key == k } ?: DEFAULT
    }
}

sealed interface SubtitleSource {
    data object None : SubtitleSource

    data class Embedded(
        val track: Int,
    ) : SubtitleSource

    data class External(
        val path: String,
    ) : SubtitleSource

    data class Platform(
        val lang: String?,
    ) : SubtitleSource

    fun encode(): String =
        when (this) {
            None -> "none"
            is Embedded -> "embedded:$track"
            is External -> "external:$path"
            is Platform -> "platform:${lang ?: ""}"
        }

    companion object {
        fun decode(value: String?): SubtitleSource {
            if (value.isNullOrBlank() || value == "none") return None
            return when {
                value.startsWith("embedded:") -> Embedded(value.removePrefix("embedded:").toIntOrNull() ?: 0)
                value.startsWith("external:") -> External(value.removePrefix("external:"))
                value.startsWith("platform:") -> Platform(value.removePrefix("platform:").ifEmpty { null })
                else -> None
            }
        }
    }
}

@Serializable
data class SubtitleStyleOverride(
    val fontSize: Int? = null,
    val fontName: String? = null,
    val primaryColor: String? = null,
    val outlineColor: String? = null,
    val outlineWidth: Double? = null,
    val marginV: Int? = null,
    val bold: Boolean? = null,
    val depth: Double? = null,
    val stylePresetName: String? = null,
)

@Serializable
data class CustomSubtitleStyle(
    val name: String,
    val primaryColor: String = "&H00FFFFFF",
    val outlineColor: String = "&H00000000",
)

data class Job(
    val id: Long = 0,
    val kind: JobKind = JobKind.LOCAL,
    val displayName: String = "",
    val sourceKey: String = "",
    val stagedPath: String? = null,
    val originalUri: String? = null,
    val sizeBytes: Long = 0,
    val remoteSite: String? = null,
    val remoteVid: String? = null,
    val remotePageUrl: String? = null,
    val remoteUploader: String? = null,
    val remoteDurationSecs: Long? = null,
    val presetId: String = "3ds-sbs",
    val subtitleSource: String = "none",
    val subtitleMode: String = "default",
    val subtitleStyleJson: String? = null,
    val audioTrackIndex: Int? = null,
    val input3d: String = "auto",
    val output3d: String = "auto",
    val status: JobStatus = JobStatus.QUEUED,
    val interrupted: Boolean = false,
    val progress: Float = 0f,
    val outputUri: String? = null,
    val outputDisplayName: String? = null,
    val outputRelPath: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val logTail: String? = null,
    val probeJson: String? = null,
    val detected3d: String? = null,
    val detectSource: String? = null,
    val remoteRvJson: String? = null,
    val remoteHeadersJson: String? = null,
    val createdAt: Long = 0,
    val finishedAt: Long? = null,
    val orderKey: Long = 0,
    /** Demo (Test 10s) job marker: isolated demo output, never published to MediaStore. */
    val demo: Boolean = false,
    /** Demo/test conversion range (seconds); null on normal full conversions. */
    val seekSecs: Double? = null,
    val durationSecs: Double? = null,
) {
    val input3dEnum: Input3DFormat get() = Input3DFormat.fromKey(input3d)
    val output3dEnum: Output3DFormat get() = Output3DFormat.fromKey(output3d)
    val detected3dEnum: Input3DFormat? get() = detected3d?.let { Input3DFormat.fromKey(it) }

    /** Manual selection always wins over auto detection; unresolved auto = Flat2D. */
    fun resolvedInput3d(): Input3DFormat =
        when (val i = input3dEnum) {
            Input3DFormat.AUTO -> detected3dEnum ?: Input3DFormat.FLAT_2D
            else -> i
        }

    fun isStereoInput(): Boolean =
        when (input3dEnum) {
            Input3DFormat.AUTO -> detected3dEnum?.isStereo ?: false
            Input3DFormat.FLAT_2D -> false
            else -> true
        }

    fun resolvedOutput3d(presetRequiresSbs: Boolean): Output3DFormat =
        resolveOutput3d(presetRequiresSbs, resolvedInput3d(), output3dEnum)
}
