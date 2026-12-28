package com.terry2010.retrovid.engine.geometry

import kotlin.math.floor
import kotlin.math.roundToInt

/** Decrease-fit output dims for the simple vf path (no pre-crop), both dims even. */
fun decreaseFitDims(
    inW: Int,
    inH: Int,
    boxW: Int,
    boxH: Int,
): Pair<Int, Int> {
    if (inW <= 0 || inH <= 0 || boxW <= 0 || boxH <= 0) return 0 to 0
    val inAr = inW.toDouble() / inH.toDouble()
    val boxAr = boxW.toDouble() / boxH.toDouble()
    var (w, h) =
        if (inAr >= boxAr) {
            boxW to (boxW / inAr).roundToInt()
        } else {
            (boxH * inAr).roundToInt() to boxH
        }
    w = maxOf(2, w - w % 2)
    h = maxOf(2, h - h % 2)
    return minOf(w, boxW) to minOf(h, boxH)
}

/**
 * Integer geometry budget for the zimg chain. Returns (cropW, cropH, scaleW),
 * all even; null means the caller must fall back to the legacy swscale chain.
 */
fun zimgEyeGeometry(
    inW: Int,
    inH: Int,
    outW: Int,
    outH: Int,
): Triple<Int, Int, Int>? {
    if (inW < 4 || inH < 4 || outW < 2 || outH < 2 || outH % 2 != 0) return null
    val cropH = inH - inH % 2
    val boxAr = outW.toDouble() / outH.toDouble()
    val arCap = floor(cropH.toDouble() * boxAr).toInt()
    var cropW = minOf(inW, maxOf(arCap, 2))
    cropW -= cropW % 2
    if (cropW < 2) return null
    var sw = (outH.toDouble() * cropW.toDouble() / cropH.toDouble()).roundToInt()
    sw = minOf(sw, outW)
    sw -= sw % 2
    if (sw < 2) return null
    return Triple(cropW, cropH, sw)
}

fun zimgPostChain(
    inW: Int,
    inH: Int,
    outW: Int,
    outH: Int,
): String? {
    val (cw, ch, sw) = zimgEyeGeometry(inW, inH, outW, outH) ?: return null
    return "crop=w=$cw:h=$ch:x='(iw-ow)/2':y='(ih-oh)/2',format=yuv420p16le," +
        "zscale=w=$sw:h=$outH:filter=spline36:dither=error_diffusion:min=bt709:m=bt709," +
        "format=yuv420p,pad=$outW:$outH:(ow-iw)/2:(oh-ih)/2,setsar=1"
}

fun legacyPostChain(
    outW: Int,
    outH: Int,
): String {
    val ar = outW.toDouble() / maxOf(outH, 1).toDouble()
    return "crop=w='min(iw,ih*${String.format(java.util.Locale.US, "%.4f", ar)})':h=ih:x='(iw-ow)/2'," +
        "scale=$outW:$outH:force_original_aspect_ratio=decrease:force_divisible_by=2," +
        "pad=$outW:$outH:(ow-iw)/2:(oh-ih)/2,setsar=1"
}
