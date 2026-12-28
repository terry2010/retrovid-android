package com.terry2010.retrovid.engine.stereo

import com.terry2010.retrovid.engine.geometry.legacyPostChain
import com.terry2010.retrovid.engine.geometry.zimgPostChain
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Output3DFormat

/** Left-eye extraction filter for Mono2D (05 §4.1). */
fun monoEyeFilter(input: Input3DFormat): String =
    when (input) {
        Input3DFormat.SBS, Input3DFormat.AUTO -> "crop=iw/2:ih:0:0"
        Input3DFormat.SBS_REVERSED -> "crop=iw/2:ih:iw/2:0"
        Input3DFormat.SBS_HALF -> "crop=iw/2:ih:0:0,scale=iw*2:ih"
        Input3DFormat.SBS_HALF_REVERSED -> "crop=iw/2:ih:iw/2:0,scale=iw*2:ih"
        Input3DFormat.OU -> "crop=iw:ih/2:0:0"
        Input3DFormat.OU_REVERSED -> "crop=iw:ih/2:0:ih/2"
        Input3DFormat.OU_HALF -> "crop=iw:ih/2:0:0,scale=iw:ih*2"
        Input3DFormat.OU_HALF_REVERSED -> "crop=iw:ih/2:0:ih/2,scale=iw:ih*2"
        Input3DFormat.INTERLEAVE_ROWS -> "stereo3d=irl:sbsl,crop=iw/2:ih:0:0,scale=iw:ih*2"
        Input3DFormat.INTERLEAVE_COLS -> "stereo3d=icl:sbsl,crop=iw/2:ih:0:0,scale=iw*2:ih"
        else -> "null"
    }

/**
 * Split chain producing [Leye_raw][Reye_raw]. eyeInDims = post-rotation input frame
 * dims (null when unknown → legacy swscale fallback).
 */
fun splitFilterChainSized(
    input: Input3DFormat,
    eyeW: Int,
    eyeH: Int,
    eyeInDims: Pair<Int, Int>?,
): String {
    val eyePost =
        if (eyeInDims != null) {
            zimgPostChain(eyeInDims.first, eyeInDims.second, eyeW, eyeH) ?: legacyPostChain(eyeW, eyeH)
        } else {
            legacyPostChain(eyeW, eyeH)
        }

    fun eye(
        pre: String,
        label: String,
    ): String = if (pre.isEmpty()) "$pre$eyePost[$label]" else "$pre,$eyePost[$label]"

    fun splitPair(
        a: String,
        b: String,
    ): String = "split=2[l0][r0];[l0]crop=iw/2:ih:0:0,$a;\n[r0]crop=iw/2:ih:iw/2:0,$b"

    fun splitOu(
        a: String,
        b: String,
    ): String = "split=2[t0][b0];[t0]crop=iw:ih/2:0:0,$a;\n[b0]crop=iw:ih/2:0:ih/2,$b"

    return when (input) {
        Input3DFormat.SBS, Input3DFormat.AUTO ->
            splitPair(eye("", "Leye_raw"), eye("", "Reye_raw"))
        Input3DFormat.SBS_REVERSED ->
            splitPair(eye("", "Reye_raw"), eye("", "Leye_raw"))
        Input3DFormat.SBS_HALF ->
            splitPair(eye("scale=iw*2:ih", "Leye_raw"), eye("scale=iw*2:ih", "Reye_raw"))
        Input3DFormat.SBS_HALF_REVERSED ->
            splitPair(eye("scale=iw*2:ih", "Reye_raw"), eye("scale=iw*2:ih", "Leye_raw"))
        Input3DFormat.OU ->
            splitOu(eye("", "Leye_raw"), eye("", "Reye_raw"))
        Input3DFormat.OU_REVERSED ->
            splitOu(eye("", "Reye_raw"), eye("", "Leye_raw"))
        Input3DFormat.OU_HALF ->
            splitOu(eye("scale=iw:ih*2", "Leye_raw"), eye("scale=iw:ih*2", "Reye_raw"))
        Input3DFormat.OU_HALF_REVERSED ->
            splitOu(eye("scale=iw:ih*2", "Reye_raw"), eye("scale=iw:ih*2", "Leye_raw"))
        Input3DFormat.ANAGLYPH_RED_CYAN ->
            anaglyphChain("1", "0", "0", "0", "0.5", "0.5", eyePost)
        Input3DFormat.ANAGLYPH_RED_BLUE ->
            anaglyphChain("1", "0", "0", "0", "0", "1", eyePost)
        Input3DFormat.ANAGLYPH_RED_GREEN ->
            anaglyphChain("1", "0", "0", "0", "1", "0", eyePost)
        Input3DFormat.INTERLEAVE_ROWS ->
            "stereo3d=irl:sbsl," + splitPair(eye("scale=iw:ih*2", "Leye_raw"), eye("scale=iw:ih*2", "Reye_raw"))
        Input3DFormat.INTERLEAVE_COLS ->
            "stereo3d=icl:sbsl," + splitPair(eye("scale=iw*2:ih", "Leye_raw"), eye("scale=iw*2:ih", "Reye_raw"))
        Input3DFormat.FLAT_2D ->
            "split=2[l0][r0];[l0]${eye("", "Leye_raw")};[r0]${eye("", "Reye_raw")}"
    }
}

private fun anaglyphChain(
    lr: String,
    lg: String,
    lb: String,
    rr: String,
    rg: String,
    rb: String,
    eyePost: String,
): String {
    fun mixer(
        wr: String,
        wg: String,
        wb: String,
    ): String = "colorchannelmixer=rr=$wr:rg=$wg:rb=$wb:gr=$wr:gg=$wg:gb=$wb:br=$wr:bg=$wg:bb=$wb,format=gray"
    return "split=2[a0][a1];[a0]${mixer(lr, lg, lb)},$eyePost[Leye_raw];" +
        "[a1]${mixer(rr, rg, rb)},$eyePost[Reye_raw]"
}

/** Stack filter consuming [Leye_raw][Reye_raw]. */
fun stackFilter(out: Output3DFormat): String =
    when (out) {
        Output3DFormat.SBS, Output3DFormat.AUTO -> "[Leye_raw][Reye_raw]hstack"
        Output3DFormat.SBS_HALF -> "[Leye_raw][Reye_raw]hstack,scale=iw/2:ih:force_divisible_by=2"
        Output3DFormat.SBS_REVERSED -> "[Reye_raw][Leye_raw]hstack"
        Output3DFormat.SBS_HALF_REVERSED -> "[Reye_raw][Leye_raw]hstack,scale=iw/2:ih:force_divisible_by=2"
        Output3DFormat.OU -> "[Leye_raw][Reye_raw]vstack"
        Output3DFormat.OU_HALF -> "[Leye_raw][Reye_raw]vstack,scale=iw:ih/2:force_divisible_by=2"
        Output3DFormat.OU_REVERSED -> "[Reye_raw][Leye_raw]vstack"
        Output3DFormat.OU_HALF_REVERSED -> "[Reye_raw][Leye_raw]vstack,scale=iw:ih/2:force_divisible_by=2"
        Output3DFormat.MONO2D -> "[Leye_raw]null"
        Output3DFormat.ANAGLYPH_RED_CYAN -> "[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:arcd"
        Output3DFormat.ANAGLYPH_GREEN_MAGENTA -> "[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:agmd"
        Output3DFormat.ANAGLYPH_AMBER_BLUE -> "[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:aybd"
        Output3DFormat.INTERLEAVE_ROWS -> "[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:irl"
        Output3DFormat.INTERLEAVE_COLS -> "[Leye_raw][Reye_raw]hstack,stereo3d=sbsl:icl"
    }

/** Streaming-only vf (always outputs SBS for packed stereo; setsar=1/2; no SEI here). */
fun streamingStereoVf(
    layout: Input3DFormat,
    maxW: Int,
    maxH: Int,
): String =
    when (layout) {
        Input3DFormat.OU -> "stereo3d=abl:sbsl,scale=$maxW:$maxH:force_divisible_by=2,setsar=1/2"
        Input3DFormat.OU_REVERSED -> "stereo3d=abr:sbsl,scale=$maxW:$maxH:force_divisible_by=2,setsar=1/2"
        Input3DFormat.OU_HALF -> "stereo3d=abl:sbsl,scale=iw:ih*2:force_divisible_by=2,scale=$maxW:$maxH:force_divisible_by=2,setsar=1/2"
        Input3DFormat.OU_HALF_REVERSED -> "stereo3d=abr:sbsl,scale=iw:ih*2:force_divisible_by=2,scale=$maxW:$maxH:force_divisible_by=2,setsar=1/2"
        Input3DFormat.SBS, Input3DFormat.SBS_REVERSED, Input3DFormat.SBS_HALF, Input3DFormat.SBS_HALF_REVERSED ->
            "scale=$maxW:$maxH:force_divisible_by=2,setsar=1/2"
        else -> "scale=$maxW:$maxH:force_original_aspect_ratio=decrease:force_divisible_by=2,pad=$maxW:$maxH:(ow-iw)/2:(oh-ih)/2"
    }
