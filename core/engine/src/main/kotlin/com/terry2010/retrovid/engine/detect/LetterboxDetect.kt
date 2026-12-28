package com.terry2010.retrovid.engine.detect

import kotlin.math.abs

/** Normalized top/bottom black-bar fractions measured from sampled frames. */
data class LetterboxBars(
    val topFrac: Double,
    val bottomFrac: Double,
)

object LetterboxDetect {
    private const val BAR_LEVEL = 16
    // Allow small persistent logos/watermarks inside letterbox bars.

    private const val BAR_FRAC = 0.25f
    private const val MIN_TOTAL_CROP = 0.05
    private const val MAX_TOTAL_CROP = 0.60
    private const val AGREE_TOL = 0.03

    /**
     * Scan top/bottom rows of a grayscale frame for uniform black letterbox
     * bars. Returns null when no meaningful bars are present or when bars
     * would consume an implausible portion of the frame.
     */
    fun detect(
        gray: ByteArray,
        w: Int,
        h: Int,
        maxTotalCrop: Double = MAX_TOTAL_CROP,
    ): LetterboxBars? {
        if (w < 16 || h < 8 || gray.size != w * h) return null
        val stepX = maxOf(1, w / 640)

        fun rowIsBar(y: Int): Boolean {
            var lit = 0
            var total = 0
            var x = 0
            while (x < w) {
                total++
                if ((gray[y * w + x].toInt() and 0xFF) > BAR_LEVEL) lit++
                x += stepX
            }
            return total > 0 && lit < BAR_FRAC * total
        }

        var top = 0
        while (top < h && rowIsBar(top)) top++
        var bottom = 0
        while (bottom < h - top && rowIsBar(h - 1 - bottom)) bottom++
        val totalFrac = (top + bottom).toDouble() / h
        if (totalFrac < MIN_TOTAL_CROP || totalFrac > maxTotalCrop) return null
        return LetterboxBars(top.toDouble() / h, bottom.toDouble() / h)
    }

    /**
     * Combine sampled frames: require agreeing bars in at least two frames
     * (or one when only one frame sampled) so a single dark scene/black frame
     * cannot trigger a false crop. A frame with no bars is a real null vote.
     */
    fun combine(
        samples: List<LetterboxBars?>,
        minAgree: Int = if (samples.size <= 1) 1 else 2,
    ): LetterboxBars? {
        val valid = samples.filterNotNull()
        if (valid.isEmpty()) return null
        var best: List<LetterboxBars>? = null
        for (c in valid) {
            val group =
                valid.filter {
                    abs(it.topFrac - c.topFrac) <= AGREE_TOL &&
                        abs(it.bottomFrac - c.bottomFrac) <= AGREE_TOL
                }
            if (best == null || group.size > best.size) best = group
        }
        val g = best ?: return null
        if (g.size < minAgree) return null
        val top = g.map { it.topFrac }.sorted()[g.size / 2]
        val bottom = g.map { it.bottomFrac }.sorted()[g.size / 2]
        return LetterboxBars(top, bottom)
    }
}
