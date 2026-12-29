package com.terry2010.retrovid.engine.detect

import com.terry2010.retrovid.model.Input3DFormat
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class DetectParams(
    val gridWidth: Int = 96,
    val peakMin: Float = 0.55f,
    val marginMin: Float = 0.10f,
    val maxDisparityFrac: Float = 0.06f,
    val searchFrac: Float = 0.12f,
    val minSigma: Float = 8.0f,
    val minGradRatio: Float = 0.01f,
    val barLevel: Int = 16,
    val barFrac: Float = 0.02f,
    val maxCropFrac: Float = 0.40f,
    val monoPeakMax: Float = 0.30f,
    val seamVetoRatio: Float = 3.5f,
    val ouPeakMin: Float = 0.55f,
    val ouMonoPeakMax: Float = 0.30f,
    val ouSeamVetoRatio: Float = 3.5f,
    val matteGuardFrac: Float = 0.50f,
)

enum class AxisVerdict { STEREO, MONO, UNDECIDED, ABSTAIN }

data class AxisAnalysis(
    val verdict: AxisVerdict,
    val peak: Float = 0f,
    val baseline: Float = 0f,
    val margin: Float = 0f,
    val bestD: Int = 0,
    val seam: Float = 0f,
    val sigmaMin: Float = 0f,
    val gradMin: Float = 0f,
    val confidence: Float = 0f,
    val activeAspect: Float = 0f,
    val reason: String = "",
)

enum class FrameVerdict { SBS_FULL, SBS_HALF, OU_FULL, OU_HALF, MONO, UNDECIDED, ABSTAIN }

data class FrameAnalysis(
    val lr: AxisAnalysis,
    val tb: AxisAnalysis,
    val verdict: FrameVerdict,
    val confidence: Float,
)

private data class Rect(
    val x0: Int,
    val y0: Int,
    val x1: Int,
    val y1: Int,
) {
    val w: Int get() = x1 - x0
    val h: Int get() = y1 - y0
}

private class Grid(
    val v: FloatArray,
    val w: Int,
    val h: Int,
) {
    fun at(
        x: Int,
        y: Int,
    ): Float = v[y * w + x]
}

private fun clamp01(v: Float): Float = max(0f, min(1f, v))

private fun scanBars(
    at: (Int, Int) -> Float,
    r0: Rect,
    p: DetectParams,
): Rect {
    val sx = max(1, r0.w / 512)
    val sy = max(1, r0.h / 512)

    fun rowIsBar(y: Int): Boolean {
        var lit = 0
        var total = 0
        var x = r0.x0
        while (x < r0.x1) {
            total++
            if (at(x, y) > p.barLevel) lit++
            x += sx
        }
        return total > 0 && lit < p.barFrac * total
    }

    fun colIsBar(x: Int): Boolean {
        var lit = 0
        var total = 0
        var y = r0.y0
        while (y < r0.y1) {
            total++
            if (at(x, y) > p.barLevel) lit++
            y += sy
        }
        return total > 0 && lit < p.barFrac * total
    }
    var r = r0
    while (r.y0 < r.y1 && rowIsBar(r.y0)) r = r.copy(y0 = r.y0 + 1)
    while (r.y1 > r.y0 && rowIsBar(r.y1 - 1)) r = r.copy(y1 = r.y1 - 1)
    while (r.x0 < r.x1 && colIsBar(r.x0)) r = r.copy(x0 = r.x0 + 1)
    while (r.x1 > r.x0 && colIsBar(r.x1 - 1)) r = r.copy(x1 = r.x1 - 1)
    if (r.h < ((1.0f - p.maxCropFrac) * r0.h).toInt()) r = r.copy(y0 = r0.y0, y1 = r0.y1)
    if (r.w < ((1.0f - p.maxCropFrac) * r0.w).toInt()) r = r.copy(x0 = r0.x0, x1 = r0.x1)
    return r
}

private fun buildGrid(
    at: (Int, Int) -> Float,
    r: Rect,
    gw: Int,
    gh: Int,
): Grid {
    val v = FloatArray(gw * gh)
    for (cy in 0 until gh) {
        val y0 = r.y0 + (cy.toLong() * r.h / gh).toInt()
        val y1 = max(y0 + 1, r.y0 + ((cy + 1).toLong() * r.h / gh).toInt())
        for (cx in 0 until gw) {
            val x0 = r.x0 + (cx.toLong() * r.w / gw).toInt()
            val x1 = max(x0 + 1, r.x0 + ((cx + 1).toLong() * r.w / gw).toInt())
            var acc = 0.0
            var n = 0
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    acc += at(x, y)
                    n++
                }
            }
            v[cy * gw + cx] = if (n > 0) (acc / n).toFloat() else 0f
        }
    }
    return Grid(v, gw, gh)
}

private fun prefilterSobelX(input: Grid): Grid {
    if (input.w < 3 || input.h < 3) return Grid(input.v.copyOf(), input.w, input.h)
    val out = Grid(FloatArray(input.v.size), input.w, input.h)

    fun sat(
        x: Int,
        y: Int,
    ): Float = input.at(x.coerceIn(0, input.w - 1), y.coerceIn(0, input.h - 1))
    for (y in 0 until input.h) {
        for (x in 0 until input.w) {
            out.v[y * input.w + x] =
                (sat(x + 1, y - 1) + 2.0f * sat(x + 1, y) + sat(x + 1, y + 1)) -
                (sat(x - 1, y - 1) + 2.0f * sat(x - 1, y) + sat(x - 1, y + 1))
        }
    }
    return out
}

private data class GridStats(
    val mean: Float,
    val sigma: Float,
    val grad: Float,
)

private fun gridStats(g: Grid): GridStats {
    val n = g.v.size
    if (n == 0) return GridStats(0f, 0f, 0f)
    var sum = 0.0
    var sumSq = 0.0
    for (f in g.v) {
        sum += f
        sumSq += f.toDouble() * f
    }
    val mean = (sum / n).toFloat()
    val variance = max(0.0, sumSq / n - mean.toDouble() * mean)
    val sigma = sqrt(variance).toFloat()
    var gradAcc = 0.0
    var gradN = 0
    for (y in 0 until g.h) {
        for (x in 0 until g.w - 1) {
            gradAcc += abs(g.at(x + 1, y) - g.at(x, y))
            gradN++
        }
    }
    val grad = if (gradN > 0) (gradAcc / gradN).toFloat() else 0f
    return GridStats(mean, sigma, grad)
}

private fun ncc(
    l: Grid,
    r: Grid,
    d: Int,
): Float {
    val x0 = max(0, -d)
    val x1 = min(l.w, l.w - d)
    if (x1 - x0 < 2) return 0f
    var sl = 0.0
    var sr = 0.0
    var sll = 0.0
    var srr = 0.0
    var slr = 0.0
    var n = 0L
    for (y in 0 until l.h) {
        for (x in x0 until x1) {
            val lv = l.at(x, y).toDouble()
            val rv = r.at(x + d, y).toDouble()
            sl += lv
            sr += rv
            sll += lv * lv
            srr += rv * rv
            slr += lv * rv
            n++
        }
    }
    if (n == 0L) return 0f
    val nf = n.toDouble()
    val cov = slr - sl * sr / nf
    val vl = sll - sl * sl / nf
    val vr = srr - sr * sr / nf
    val den = sqrt(vl * vr)
    if (den < 1e-6) return 0f
    return (cov / den).toFloat()
}

private fun medianRatio(
    d: List<Float>,
    seamIdx: Int,
): Float {
    if (seamIdx < 0 || d.size < 8) return 0f
    val seam = d[seamIdx]
    val rest = d.filterIndexed { i, _ -> i != seamIdx }.sorted()
    if (rest.isEmpty()) return 0f
    val med = rest[rest.size / 2]
    if (med < 0.5f || seam < 2.0f) return 0f
    return seam / med
}

private fun seamScoreVertical(
    at: (Int, Int) -> Float,
    w: Int,
    mid: Int,
    rows: Rect,
): Float {
    val k = min(48, min(mid - 2, w - mid - 2))
    if (k < 8 || rows.h < 8) return 0f
    val ystep = max(1, rows.h / 256)
    val d = ArrayList<Float>()
    var seamIdx = -1
    for (x in (mid - k) until (mid + k)) {
        if (x < 0 || x + 1 >= w) continue
        var acc = 0.0
        var n = 0
        var y = rows.y0
        while (y < rows.y1) {
            acc += abs(at(x + 1, y) - at(x, y))
            n++
            y += ystep
        }
        if (n == 0) continue
        if (x == mid - 1) seamIdx = d.size
        d.add((acc / n).toFloat())
    }
    return medianRatio(d, seamIdx)
}

private fun seamScoreHorizontal(
    at: (Int, Int) -> Float,
    h: Int,
    mid: Int,
    cols: Rect,
): Float {
    val k = min(48, min(mid - 2, h - mid - 2))
    if (k < 8 || cols.w < 8) return 0f
    val xstep = max(1, cols.w / 256)
    val d = ArrayList<Float>()
    var seamIdx = -1
    for (y in (mid - k) until (mid + k)) {
        if (y < 0 || y + 1 >= h) continue
        var acc = 0.0
        var n = 0
        var x = cols.x0
        while (x < cols.x1) {
            acc += abs(at(x, y + 1) - at(x, y))
            n++
            x += xstep
        }
        if (n == 0) continue
        if (y == mid - 1) seamIdx = d.size
        d.add((acc / n).toFloat())
    }
    return medianRatio(d, seamIdx)
}

private fun analyzeAxis(
    at: (Int, Int) -> Float,
    w: Int,
    h: Int,
    splitVertical: Boolean,
    peakMin: Float,
    monoPeakMax: Float,
    seamVetoRatio: Float,
    p: DetectParams,
): AxisAnalysis {
    if (w < 32 || h < 16) return AxisAnalysis(AxisVerdict.ABSTAIN, reason = "too small")
    val mid = if (splitVertical) w / 2 else h / 2
    val fw = if (splitVertical) w / 2 else w
    val fh = if (splitVertical) h else h / 2
    val atA: (Int, Int) -> Float = { x, y -> at(x, y) }
    val atB: (Int, Int) -> Float = { x, y -> if (splitVertical) at(x + mid, y) else at(x, y + mid) }
    val full = Rect(0, 0, fw, fh)
    val ra = scanBars(atA, full, p)
    val rb = scanBars(atB, full, p)
    var act = Rect(max(ra.x0, rb.x0), max(ra.y0, rb.y0), min(ra.x1, rb.x1), min(ra.y1, rb.y1))
    if (act.w < 16 || act.h < 8) act = full
    val activeAspect =
        if (splitVertical) {
            (2 * act.w).toFloat() / act.h
        } else {
            act.w.toFloat() / (2 * act.h)
        }
    val gw = min(p.gridWidth, act.w)
    if (gw < 8) return AxisAnalysis(AxisVerdict.ABSTAIN, reason = "active area too narrow")
    var gh = (gw.toDouble() * act.h / act.w).roundToInt()
    gh = gh.coerceIn(16, 256).coerceAtMost(act.h)
    if (gh < 4) return AxisAnalysis(AxisVerdict.ABSTAIN, reason = "active area too short")

    val rawA = buildGrid(atA, act, gw, gh)
    val rawB = buildGrid(atB, act, gw, gh)
    val sa = gridStats(rawA)
    val sb = gridStats(rawB)
    val sigmaMin = min(sa.sigma, sb.sigma)
    val gradMin = min(sa.grad, sb.grad)
    if (sigmaMin < p.minSigma) return AxisAnalysis(AxisVerdict.ABSTAIN, reason = "low variance")
    if (gradMin < p.minGradRatio * sigmaMin) {
        return AxisAnalysis(AxisVerdict.ABSTAIN, reason = "no horizontal texture")
    }
    val seam = if (splitVertical) seamScoreVertical(at, w, mid, act) else seamScoreHorizontal(at, h, mid, act)
    val ga = prefilterSobelX(rawA)
    val gb = prefilterSobelX(rawB)
    val search = max(1, (p.searchFrac * gw).roundToInt())
    var peak = -2f
    var bestD = 0
    for (d in -search..search) {
        val v = ncc(ga, gb, d)
        if (v > peak) {
            peak = v
            bestD = d
        }
    }
    val far = ArrayList<Float>()
    val lo = max(2, (0.20f * gw).roundToInt())
    val hi = max(lo + 1, (0.48f * gw).roundToInt())
    var d = lo
    while (d <= hi && d < gw - 1) {
        far.add(ncc(ga, gb, d))
        far.add(ncc(ga, gb, -d))
        d++
    }
    val baseline =
        if (far.size >= 2) {
            far.sortDescending()
            far[1]
        } else if (far.size == 1) {
            far[0]
        } else {
            0f
        }
    val margin = peak - baseline
    val maxD = max(1, (p.maxDisparityFrac * gw).roundToInt())
    val strong = peak >= peakMin
    val sharp = margin >= p.marginMin
    val close = abs(bestD) <= maxD

    var verdict = AxisVerdict.ABSTAIN
    var confidence = 0f
    var reason = ""
    if (strong && sharp && close) {
        verdict = AxisVerdict.STEREO
        confidence =
            clamp01(
                0.5f * (peak - peakMin) / max(1f - peakMin, 0.01f) +
                    0.5f * min(margin / 0.25f, 1f),
            )
        reason = "stereo"
    } else if (peak < monoPeakMax && seam < seamVetoRatio) {
        verdict = AxisVerdict.MONO
        confidence = clamp01(1f - peak / max(monoPeakMax, 0.01f))
        reason = "unrelated halves, no mid-frame seam"
    } else {
        verdict = AxisVerdict.UNDECIDED
        reason =
            when {
                !close -> "peak at implausible disparity"
                peak < monoPeakMax -> "weak match but a mid-frame seam"
                else -> "inconclusive"
            }
    }
    return AxisAnalysis(verdict, peak, baseline, margin, bestD, seam, sigmaMin, gradMin, confidence, activeAspect, reason)
}

private fun constantBlackMask(
    at: (Int, Int) -> Float,
    len: Int,
    span: Int,
    vertical: Boolean,
    level: Float,
): Pair<BooleanArray, Boolean> {
    val mask = BooleanArray(len)
    val step = max(1, span / 256)
    var hits = 0
    for (i in 0 until len) {
        var dark = 0
        var total = 0
        var j = 0
        while (j < span) {
            val v = if (vertical) at(i, j) else at(j, i)
            if (v <= level) dark++
            total++
            j += step
        }
        if (total > 0 && dark >= 0.98f * total) {
            mask[i] = true
            hits++
        }
    }
    val active = hits > 0 && hits <= 0.20f * len
    return mask to active
}

private fun remapIndex(mask: BooleanArray): List<Int>? {
    if (!mask.any { it }) return null
    val map = ArrayList<Int>(mask.size)
    for ((i, m) in mask.withIndex()) if (!m) map.add(i)
    return map
}

private fun matteBlackWhite(
    at: (Int, Int) -> Float,
    w: Int,
    h: Int,
): Pair<Float, Float> {
    val mid = h / 2
    val stepX = max(1, w / 64)
    val stepY = max(1, (h - mid) / 32)
    var black = 0
    var white = 0
    var total = 0
    var y = mid
    while (y < h) {
        var x = 0
        while (x < w) {
            val v = at(x, y)
            if (v <= 16f) black++
            if (v >= 240f) white++
            total++
            x += stepX
        }
        y += stepY
    }
    if (total == 0) return 0f to 0f
    return (black.toFloat() / total) to (white.toFloat() / total)
}

private val MONO_ASPECTS = floatArrayOf(1.0f, 1.25f, 1.3333f, 1.5f, 1.6f, 1.7778f, 1.85f, 2.0f, 2.3333f, 2.39f)

private fun aspectCost(x: Float): Float {
    if (x <= 0f) return 1e30f
    var best = 1e30f
    for (m in MONO_ASPECTS) {
        val c = abs(ln(x) - ln(m))
        if (c < best) best = c
    }
    return best
}

internal fun chooseSbsFullOrHalf(activeAspect: Float): FrameVerdict {
    if (activeAspect >= 3.0f) return FrameVerdict.SBS_FULL
    if (activeAspect <= 1.4f) return FrameVerdict.SBS_HALF
    val costFull = aspectCost(activeAspect * 0.5f)
    val costHalf = aspectCost(activeAspect)
    if (abs(costFull - costHalf) < 0.03f) return FrameVerdict.SBS_FULL
    return if (costFull <= costHalf) FrameVerdict.SBS_FULL else FrameVerdict.SBS_HALF
}

internal fun chooseOuFullOrHalf(activeAspect: Float): FrameVerdict {
    if (activeAspect >= 2.2f) return FrameVerdict.OU_HALF
    if (activeAspect <= 0.9f) return FrameVerdict.OU_FULL
    val costFull = aspectCost(activeAspect * 2.0f)
    val costHalf = aspectCost(activeAspect)
    if (abs(costFull - costHalf) < 0.03f) return FrameVerdict.OU_HALF
    return if (costFull <= costHalf) FrameVerdict.OU_FULL else FrameVerdict.OU_HALF
}

object StereoDetect {
    fun analyzeFrame(
        gray: ByteArray,
        w: Int,
        h: Int,
        p: DetectParams = DetectParams(),
    ): FrameAnalysis {
        fun at(
            x: Int,
            y: Int,
        ): Float = if (x < 0 || y < 0 || x >= w || y >= h) 0f else (gray[y * w + x].toInt() and 0xFF).toFloat()

        val (rowMask, rowActive) = constantBlackMask(::at, h, w, false, p.barLevel.toFloat())
        val (colMask, colActive) = constantBlackMask(::at, w, h, true, p.barLevel.toFloat())
        val rowMap = if (rowActive) remapIndex(rowMask) else null
        val colMap = if (colActive) remapIndex(colMask) else null

        val lr =
            if (rowMap != null) {
                val h2 = rowMap.size
                val at2: (Int, Int) -> Float = { x, y -> if (x < 0 || y < 0 || x >= w || y >= h2) 0f else at(x, rowMap[y]) }
                analyzeAxis(at2, w, h2, true, p.peakMin, p.monoPeakMax, p.seamVetoRatio, p)
            } else {
                analyzeAxis(::at, w, h, true, p.peakMin, p.monoPeakMax, p.seamVetoRatio, p)
            }

        var tb =
            if (colMap != null) {
                val w2 = colMap.size
                val at2: (Int, Int) -> Float = { x, y -> if (x < 0 || y < 0 || x >= w2 || y >= h) 0f else at(colMap[x], y) }
                analyzeAxis(at2, w2, h, false, p.ouPeakMin, p.ouMonoPeakMax, p.ouSeamVetoRatio, p)
            } else {
                analyzeAxis(::at, w, h, false, p.ouPeakMin, p.ouMonoPeakMax, p.ouSeamVetoRatio, p)
            }

        if (tb.verdict == AxisVerdict.STEREO) {
            val (black, white) = matteBlackWhite(::at, w, h)
            if (black + white > p.matteGuardFrac && black > 0.15f && white > 0.05f) {
                tb = tb.copy(verdict = AxisVerdict.UNDECIDED, reason = "alpha matte bimodal lower half")
            }
        }
        val (verdict, conf) = combineAxes(lr, tb)
        return FrameAnalysis(lr, tb, verdict, conf)
    }

    private fun combineAxes(
        lr: AxisAnalysis,
        tb: AxisAnalysis,
    ): Pair<FrameVerdict, Float> {
        val lrS = lr.verdict == AxisVerdict.STEREO
        val tbS = tb.verdict == AxisVerdict.STEREO
        if (lrS && !tbS) return chooseSbsFullOrHalf(lr.activeAspect) to lr.confidence
        if (!lrS && tbS) return chooseOuFullOrHalf(tb.activeAspect) to tb.confidence
        if (lrS && tbS) return FrameVerdict.UNDECIDED to 0f
        val mono = lr.verdict == AxisVerdict.MONO || tb.verdict == AxisVerdict.MONO
        if (mono) {
            val conf = if (lr.verdict == AxisVerdict.MONO) lr.confidence else tb.confidence
            return FrameVerdict.MONO to conf
        }
        if (lr.verdict == AxisVerdict.ABSTAIN && tb.verdict == AxisVerdict.ABSTAIN) {
            return FrameVerdict.ABSTAIN to 0f
        }
        return FrameVerdict.UNDECIDED to 0f
    }
}

class StereoVote {
    private val counts = IntArray(3)
    private val confs = FloatArray(3)
    var samples: Int = 0
        private set
    private val aspects = Array(3) { ArrayList<Float>() }

    fun add(f: FrameAnalysis) {
        val i =
            when (f.verdict) {
                FrameVerdict.MONO -> 0
                FrameVerdict.SBS_FULL, FrameVerdict.SBS_HALF -> 1
                FrameVerdict.OU_FULL, FrameVerdict.OU_HALF -> 2
                else -> return
            }
        counts[i]++
        confs[i] += f.confidence
        samples++
        val a =
            when (i) {
                1 -> f.lr.activeAspect
                2 -> f.tb.activeAspect
                else -> 0f
            }
        if (a > 0.1f) aspects[i].add(a)
    }

    fun sufficient(): Boolean = samples >= VOTE_MIN

    fun unanimous(): Boolean {
        val kinds = counts.count { it > 0 }
        return kinds == 1 && samples > 0
    }

    fun result(): Input3DFormat? {
        if (!sufficient()) return null
        var win = 0
        for (i in 1 until 3) {
            if (counts[i] > counts[win] ||
                (
                    counts[i] == counts[win] &&
                        counts[i] > 0 &&
                        confs[i] / counts[i] > confs[win] / counts[win]
                )
            ) {
                win = i
            }
        }
        val tied =
            (0 until 3).any { i ->
                i != win &&
                    counts[i] == counts[win] &&
                    counts[i] > 0 &&
                    abs(confs[i] / counts[i] - confs[win] / counts[win]) < 1e-6f
            }
        if (tied || counts[win] == 0) return null
        if (win == 0) return null
        val asp = aspects[win]
        if (asp.isEmpty()) return null
        val sorted = asp.sorted()
        val median = sorted[sorted.size / 2]
        val v = if (win == 1) chooseSbsFullOrHalf(median) else chooseOuFullOrHalf(median)
        return when (v) {
            FrameVerdict.SBS_FULL -> Input3DFormat.SBS
            FrameVerdict.SBS_HALF -> Input3DFormat.SBS_HALF
            FrameVerdict.OU_FULL -> Input3DFormat.OU
            FrameVerdict.OU_HALF -> Input3DFormat.OU_HALF
            else -> null
        }
    }

    /** Enough samples voted and MONO is the strict winner (negative stereo evidence). */
    fun mono(): Boolean {
        if (!sufficient()) return false
        return counts[0] >= VOTE_MIN && counts[0] > counts[1] && counts[0] > counts[2]
    }

    /**
     * Concrete input format for UI state: stereo format when proven, FLAT_2D when
     * enough frames voted MONO, null when inconclusive/insufficient. Keeps
     * [result] stereo-only for backwards compatibility while letting callers
     * finalise normal 2D videos instead of leaving them "detecting…" forever.
     */
    fun detectedFormat(): Input3DFormat? = result() ?: if (mono()) Input3DFormat.FLAT_2D else null

    companion object {
        const val VOTE_MIN = 3
    }
}

/** Sampling schedule and eligibility rules shared by local and remote detection. */
object DetectPolicy {
    val SAMPLE_FRACTIONS = doubleArrayOf(0.30, 0.42, 0.50, 0.618, 0.70, 0.80)

    fun localEligible(
        width: Int,
        height: Int,
        durationSecs: Double,
    ): Boolean = width >= 640 && height >= 240 && durationSecs >= 1.0

    fun remoteEligible(durationSecs: Double): Boolean = durationSecs >= 4.0

    /** Layer 1 metadata, layer 2 filename (short-circuits pixel layer). */
    fun metadataOrFilename(
        stereoMode: String?,
        filename: String?,
    ): Input3DFormat? {
        Input3DFormat.fromStereoMode(stereoMode)?.let { return it }
        if (filename != null) {
            Input3DFormat.fromFilename(filename)?.let { return it }
        }
        return null
    }

    fun sampleTimes(durationSecs: Double): List<Double> =
        SAMPLE_FRACTIONS.map { it * durationSecs }.filter { it >= 0.0 && it < durationSecs }
}
