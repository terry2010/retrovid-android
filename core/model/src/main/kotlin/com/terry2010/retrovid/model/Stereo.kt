package com.terry2010.retrovid.model

enum class Input3DFormat(
    val key: String,
    val label: String,
) {
    AUTO("auto", "Auto"),
    FLAT_2D("flat2d", "2D (flat)"),
    SBS("sbs", "SBS"),
    SBS_REVERSED("sbs_reversed", "SBS Reversed"),
    SBS_HALF("sbs_half", "HSBS"),
    SBS_HALF_REVERSED("sbs_half_reversed", "HSBS Reversed"),
    OU("ou", "OU"),
    OU_REVERSED("ou_reversed", "OU Reversed"),
    OU_HALF("ou_half", "HOU"),
    OU_HALF_REVERSED("ou_half_reversed", "HOU Reversed"),
    ANAGLYPH_RED_CYAN("anaglyph_red_cyan", "Red-Cyan"),
    ANAGLYPH_RED_BLUE("anaglyph_red_blue", "Red-Blue"),
    ANAGLYPH_RED_GREEN("anaglyph_red_green", "Red-Green"),
    INTERLEAVE_ROWS("interleave_rows", "Interlaced rows"),
    INTERLEAVE_COLS("interleave_cols", "Interlaced cols"),
    ;

    val isPackedStereo: Boolean
        get() = this in PACKED_STEREO

    val isOuFamily: Boolean
        get() = this in OU_FAMILY

    val isAnaglyph: Boolean
        get() = this in ANAGLYPH_FAMILY

    val isStereo: Boolean
        get() = this != AUTO && this != FLAT_2D

    val isFlat: Boolean
        get() = this == FLAT_2D

    val i18nKey: String
        get() = "stereo_in_$key"

    fun eyeFrameDims(
        frameW: Int,
        frameH: Int,
    ): Pair<Int, Int> =
        when (this) {
            SBS, SBS_REVERSED -> (frameW / 2) to frameH
            OU, OU_REVERSED -> frameW to (frameH / 2)
            else -> frameW to frameH
        }

    fun unsquishFactors(): Pair<Double, Double> =
        when (this) {
            SBS_HALF, SBS_HALF_REVERSED -> 2.0 to 1.0
            OU_HALF, OU_HALF_REVERSED -> 1.0 to 2.0
            else -> 1.0 to 1.0
        }

    fun stereoModeMetadata(): String? =
        when (this) {
            SBS, SBS_HALF -> "left_right"
            SBS_REVERSED, SBS_HALF_REVERSED -> "right_left"
            OU, OU_HALF -> "top_bottom"
            OU_REVERSED, OU_HALF_REVERSED -> "bottom_top"
            else -> null
        }

    companion object {
        val ALL: List<Input3DFormat> = entries
        private val PACKED_STEREO =
            setOf(
                SBS,
                SBS_REVERSED,
                SBS_HALF,
                SBS_HALF_REVERSED,
                OU,
                OU_REVERSED,
                OU_HALF,
                OU_HALF_REVERSED,
            )
        private val OU_FAMILY = setOf(OU, OU_REVERSED, OU_HALF, OU_HALF_REVERSED)
        private val ANAGLYPH_FAMILY = setOf(ANAGLYPH_RED_CYAN, ANAGLYPH_RED_BLUE, ANAGLYPH_RED_GREEN)

        fun fromKey(key: String?): Input3DFormat = entries.firstOrNull { it.key == key } ?: AUTO

        fun fromStereoMode(mode: String?): Input3DFormat? =
            when (mode?.lowercase()) {
                "left_right", "sbs", "side_by_side", "side by side" -> SBS
                "right_left" -> SBS_REVERSED
                "top_bottom", "top-bottom", "top and bottom" -> OU
                "bottom_top" -> OU_REVERSED
                "2d" -> FLAT_2D
                else -> null
            }

        /**
         * Filename heuristic (layer 2). Token-boundary matching avoids false
         * positives such as "hou" inside "House" or "3d" inside "3days".
         */
        fun fromFilename(name: String): Input3DFormat? {
            val n = name.lowercase()

            fun hasToken(tok: String): Boolean {
                var from = 0
                while (true) {
                    val i = n.indexOf(tok, from)
                    if (i < 0) return false
                    val first = tok.first()
                    val last = tok.last()
                    val leftOk =
                        i == 0 ||
                            !first.isLetterOrDigit() ||
                            !(n[i - 1].isLetterOrDigit())
                    val after = n.substring(i + tok.length)
                    val rightOk =
                        after.isEmpty() ||
                            !last.isLetterOrDigit() ||
                            !after[0].isLetterOrDigit()
                    if (leftOk && rightOk) return true
                    from = i + 1
                }
            }
            if (hasToken("hsbs") ||
                hasToken("half.sbs") ||
                hasToken("half-sbs") ||
                hasToken("h-sbs") ||
                hasToken("halfsbs")
            ) {
                return SBS_HALF
            }
            if (hasToken("hou") ||
                hasToken("half.ou") ||
                hasToken("half-ou") ||
                hasToken("halfou") ||
                hasToken("htab")
            ) {
                return OU_HALF
            }
            if (hasToken("sbs") ||
                hasToken("side.by.side") ||
                hasToken("side-by-side") ||
                hasToken("side_by_side") ||
                hasToken("3d.lr")
            ) {
                return SBS
            }
            if (hasToken("top.bottom") ||
                hasToken("top-bottom") ||
                hasToken(".ou.") ||
                hasToken("_ou_") ||
                hasToken("3d.ou") ||
                hasToken("overunder") ||
                hasToken("over-under") ||
                hasToken("3d.tb") ||
                hasToken("tab.")
            ) {
                return OU
            }
            if (hasToken("anaglyph") ||
                hasToken("红蓝") ||
                hasToken("redcyan") ||
                hasToken("red-cyan") ||
                hasToken("red_cyan")
            ) {
                return ANAGLYPH_RED_CYAN
            }
            if (hasToken("3d")) return SBS
            return null
        }

        /** Effective local input format: manual choice always overrides detection. */
        fun resolve(
            input: Input3DFormat,
            detected: Input3DFormat?,
        ): Input3DFormat = if (input == AUTO) detected ?: AUTO else input
    }
}

enum class Output3DFormat(
    val key: String,
    val label: String,
) {
    AUTO("auto", "Auto"),
    SBS("sbs", "SBS"),
    SBS_REVERSED("sbs_reversed", "SBS Reversed"),
    SBS_HALF("sbs_half", "HSBS"),
    SBS_HALF_REVERSED("sbs_half_reversed", "HSBS Reversed"),
    OU("ou", "OU"),
    OU_REVERSED("ou_reversed", "OU Reversed"),
    OU_HALF("ou_half", "HOU"),
    OU_HALF_REVERSED("ou_half_reversed", "HOU Reversed"),
    MONO2D("mono2d", "2D (mono)"),
    ANAGLYPH_RED_CYAN("anaglyph_red_cyan", "Red-Cyan glasses"),
    ANAGLYPH_GREEN_MAGENTA("anaglyph_green_magenta", "Green-Magenta glasses"),
    ANAGLYPH_AMBER_BLUE("anaglyph_amber_blue", "Amber-Blue glasses"),
    INTERLEAVE_ROWS("interleave_rows", "Interlaced rows"),
    INTERLEAVE_COLS("interleave_cols", "Interlaced cols"),
    ;

    val isMono: Boolean get() = this == MONO2D
    val isPackedStereo: Boolean
        get() =
            this in
                setOf(
                    SBS,
                    SBS_REVERSED,
                    SBS_HALF,
                    SBS_HALF_REVERSED,
                    OU,
                    OU_REVERSED,
                    OU_HALF,
                    OU_HALF_REVERSED,
                )
    val i18nKey: String get() = "stereo_out_$key"

    /** Full-frame eye geometry (anaglyph / interleave), otherwise half-width. */
    fun eyeIsFullFrame(): Boolean = this in ANAGLYPH_OR_INTERLEAVE

    fun stereoModeMetadata(): String? =
        when (this) {
            SBS, SBS_HALF -> "left_right"
            SBS_REVERSED, SBS_HALF_REVERSED -> "right_left"
            OU, OU_HALF -> "top_bottom"
            OU_REVERSED, OU_HALF_REVERSED -> "bottom_top"
            else -> null
        }

    /** Output layout exposed to the streaming transcoder (layout of produced file). */
    fun asInput3d(): Input3DFormat =
        when (this) {
            SBS, SBS_REVERSED, SBS_HALF, SBS_HALF_REVERSED -> Input3DFormat.SBS
            OU -> Input3DFormat.OU
            OU_REVERSED -> Input3DFormat.OU_REVERSED
            OU_HALF -> Input3DFormat.OU_HALF
            OU_HALF_REVERSED -> Input3DFormat.OU_HALF_REVERSED
            else -> Input3DFormat.FLAT_2D
        }

    fun resolve(presetRequiresSbs: Boolean): Output3DFormat =
        when (this) {
            AUTO -> if (presetRequiresSbs) SBS else MONO2D
            else -> this
        }

    fun i18nLabelKey(): String = i18nKey

    companion object {
        val ALL: List<Output3DFormat> = entries
        private val ANAGLYPH_OR_INTERLEAVE =
            setOf(
                ANAGLYPH_RED_CYAN,
                ANAGLYPH_GREEN_MAGENTA,
                ANAGLYPH_AMBER_BLUE,
                INTERLEAVE_ROWS,
                INTERLEAVE_COLS,
            )

        fun fromKey(key: String?): Output3DFormat = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/**
 * Output formats that make sense for a preset:
 * - 2D presets: fixed Mono2D (stereo sources extract one eye);
 * - 3D Format Converter: every concrete 3D layout;
 * - device SBS presets: SBS 3D or 2D single-eye extraction.
 */
fun allowedOutput3dFormats(
    presetRequiresSbs: Boolean,
    presetId: String?,
): List<Output3DFormat> =
    when {
        !presetRequiresSbs -> listOf(Output3DFormat.MONO2D)
        presetId == "3d-convert" -> Output3DFormat.ALL.filter { it != Output3DFormat.AUTO }
        else -> listOf(Output3DFormat.SBS, Output3DFormat.MONO2D)
    }

/**
 * Resolve effective output format. A flat 2D source always stays 2D
 * (never forced into 3D by an SBS preset); stereo sources follow the
 * selected output + preset requirement.
 */
fun resolveOutput3d(
    presetRequiresSbs: Boolean,
    resolvedInput: Input3DFormat,
    selected: Output3DFormat,
): Output3DFormat =
    if (resolvedInput == Input3DFormat.FLAT_2D || resolvedInput == Input3DFormat.AUTO) {
        Output3DFormat.MONO2D
    } else {
        selected.resolve(presetRequiresSbs)
    }
