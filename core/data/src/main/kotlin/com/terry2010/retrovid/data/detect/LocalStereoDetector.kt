package com.terry2010.retrovid.data.detect

import com.terry2010.retrovid.engine.detect.DetectPolicy
import com.terry2010.retrovid.engine.detect.StereoDetect
import com.terry2010.retrovid.engine.detect.StereoVote
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.SpawnSpec

data class DetectResult(
    val format: Input3DFormat,
    val source: String,
)

/**
 * Local three-layer detection: metadata → filename (short-circuits pixels)
 * → pixel content voting. Unresolved/failed stays undetected (never errors).
 */
class LocalStereoDetector(
    private val supervisor: ProcessSupervisor,
    private val ffmpegPath: String,
    private val env: Map<String, String>,
) {
    suspend fun detect(
        displayName: String,
        probe: ProbeSummary,
        inputPath: String,
    ): DetectResult? {
        probe.stereoHint?.let { return DetectResult(it, "metadata") }
        Input3DFormat.fromFilename(displayName)?.let { return DetectResult(it, "filename") }
        if (!DetectPolicy.localEligible(probe.width, probe.height, probe.durationSecs)) return null
        val vote = StereoVote()
        for (t in DetectPolicy.sampleTimes(probe.durationSecs)) {
            val res =
                supervisor.captureBytes(
                    SpawnSpec(
                        ffmpegPath,
                        listOf(
                            "-v",
                            "error",
                            "-ss",
                            String.format(java.util.Locale.US, "%.3f", t),
                            "-i",
                            inputPath,
                            "-frames:v",
                            "1",
                            "-vf",
                            "scale=320:-2,format=gray",
                            "-f",
                            "rawvideo",
                            "pipe:1",
                        ),
                        null,
                        env,
                    ),
                    Constants.LOCAL_FRAME_TIMEOUT_MS,
                )
            if (res.exitCode != 0 || res.bytes.isEmpty()) continue
            val width = 320
            val height = res.bytes.size / width
            if (height < 4 || height * width != res.bytes.size) continue
            val analysis = StereoDetect.analyzeFrame(res.bytes, width, height)
            vote.add(analysis)
            if (vote.sufficient() && vote.unanimous()) break
        }
        val fmt = vote.detectedFormat() ?: return null
        return DetectResult(fmt, "pixel")
    }
}
