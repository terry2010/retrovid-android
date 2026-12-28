package com.terry2010.retrovid.data.probe

import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.engine.probe.ProbeSummary
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.ProcessSupervisor
import com.terry2010.retrovid.model.SpawnSpec

data class ProbeOutcome(
    val summary: ProbeSummary?,
    val timedOut: Boolean = false,
    val stderr: String = "",
)

class ProbeRunner(
    private val supervisor: ProcessSupervisor,
    private val ffprobePath: String,
    private val env: Map<String, String>,
) {
    suspend fun probe(path: String): ProbeOutcome {
        val res =
            supervisor.capture(
                SpawnSpec(
                    ffprobePath,
                    listOf("-v", "error", "-print_format", "json", "-show_format", "-show_streams", path),
                    null,
                    env,
                ),
                Constants.PROBE_TIMEOUT_MS,
            )
        if (res.timedOut) return ProbeOutcome(null, timedOut = true, stderr = res.stderr)
        if (res.exitCode != 0) return ProbeOutcome(null, stderr = res.stderr)
        val summary = ProbeParser.parse(res.stdout)
        if (summary == null || !summary.hasVideo) {
            return ProbeOutcome(null, stderr = res.stderr.ifEmpty { "no video stream" })
        }
        return ProbeOutcome(summary)
    }
}
