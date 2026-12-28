package com.terry2010.retrovid

import com.terry2010.retrovid.data.log.AppLog
import com.terry2010.retrovid.data.probe.ProbeRunner
import com.terry2010.retrovid.data.queue.RemoteInputs
import com.terry2010.retrovid.data.queue.RemoteJobPreparer
import com.terry2010.retrovid.data.queue.RemotePrepareResult
import com.terry2010.retrovid.data.queue.RemoteStreamInputs
import com.terry2010.retrovid.data.queue.RemoteStreamResult
import com.terry2010.retrovid.data.settings.SettingsRepository
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.RemoteErrorKind
import com.terry2010.retrovid.model.RemoteException
import com.terry2010.retrovid.model.RemoteVideo
import com.terry2010.retrovid.relay.ProxyPolicy
import com.terry2010.retrovid.relay.RemoteResolver
import com.terry2010.retrovid.relay.UpstreamBridge
import com.terry2010.retrovid.relay.UpstreamTarget
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Online conversion temporary download: fresh resolve -> sequential 1 MiB
 * bridge windows into cache/relay-dl/<jobId>/ -> caller transcodes local files
 * -> QueueController deletes directory in finally (evaporation red line).
 */
class AppRemotePreparer(
    private val resolverProvider: () -> RemoteResolver?,
    private val settingsRepo: SettingsRepository,
    private val bridge: UpstreamBridge,
    private val probeRunner: ProbeRunner,
    private val loopback: LoopbackBridgeServer,
    private val log: AppLog,
) : RemoteJobPreparer {
    override suspend fun prepare(
        job: Job,
        destDir: File,
        cancel: AtomicBoolean,
        onProgress: (Long, Long?) -> Unit,
    ): RemotePrepareResult {
        val resolver =
            resolverProvider()
                ?: return RemotePrepareResult.Failed("resolver_unavailable", "Online resolver unavailable")
        val pageUrl =
            job.remotePageUrl
                ?: return RemotePrepareResult.Failed("invalid_source", "Missing page URL")
        val rv: RemoteVideo =
            try {
                resolver.resolve(pageUrl)
            } catch (e: RemoteException) {
                val msg =
                    when (e.kind) {
                        RemoteErrorKind.VIDEO_UNAVAILABLE -> "Video unavailable"
                        RemoteErrorKind.REGION_OR_AGE -> "Region or age restricted"
                        RemoteErrorKind.VERIFICATION_REQUIRED -> "Verification required"
                        RemoteErrorKind.NETWORK -> "Network error"
                    }
                return RemotePrepareResult.Failed("online_${e.kind.code}", msg)
            } catch (e: Exception) {
                return RemotePrepareResult.Failed("online_network", e.message ?: "Resolve failed")
            }
        if (cancel.get()) return RemotePrepareResult.Cancelled
        val settings = settingsRepo.state.value
        val proxy = ProxyPolicy.forSite(settings, rv.entry.site)
        val headers = rv.headerPairs()
        val vKey = bridge.register(UpstreamTarget(rv.videoUrl, headers, proxy))
        val aKey = rv.audioUrl?.let { bridge.register(UpstreamTarget(it, headers, proxy)) }
        val keys = listOfNotNull(vKey, aKey)
        try {
            destDir.mkdirs()
            // Space precheck using best-effort threshold: need at least 32 MiB free.
            if (destDir.usableSpace > 0 && destDir.usableSpace < 32L * 1024 * 1024) {
                return RemotePrepareResult.Failed("out_of_space", "Not enough storage space")
            }
            val videoFile = File(destDir, "dl_video.mp4")
            val vTarget = UpstreamTarget(rv.videoUrl, headers, proxy)
            val vRes = bridge.downloadToFile(vTarget, videoFile, cancel, onProgress)
            when (vRes) {
                is UpstreamBridge.DownloadOutcome.Cancelled -> return RemotePrepareResult.Cancelled
                is UpstreamBridge.DownloadOutcome.Failed -> {
                    log.warn("relay", "video download failed job=${job.id}: ${vRes.reason}")
                    return RemotePrepareResult.Failed("online_network", vRes.reason)
                }
                is UpstreamBridge.DownloadOutcome.Ok -> Unit
            }
            var audioFile: File? = null
            val aUrl = rv.audioUrl
            if (aUrl != null) {
                if (cancel.get()) return RemotePrepareResult.Cancelled
                val af = File(destDir, "dl_audio.m4a")
                val aTarget = UpstreamTarget(aUrl, headers, proxy)
                val aRes = bridge.downloadToFile(aTarget, af, cancel) { _, _ -> }
                when (aRes) {
                    is UpstreamBridge.DownloadOutcome.Cancelled -> return RemotePrepareResult.Cancelled
                    is UpstreamBridge.DownloadOutcome.Failed -> {
                        log.warn("relay", "audio download failed job=${job.id}: ${aRes.reason}")
                        return RemotePrepareResult.Failed("online_network", aRes.reason)
                    }
                    is UpstreamBridge.DownloadOutcome.Ok -> audioFile = af
                }
            }
            if (cancel.get()) return RemotePrepareResult.Cancelled
            val probe = probeRunner.probe(videoFile.absolutePath).summary
            return RemotePrepareResult.Ok(RemoteInputs(videoFile, audioFile, probe))
        } catch (e: Exception) {
            log.warn("relay", "prepare failed job=${job.id}: ${e.message}")
            return if (cancel.get()) {
                RemotePrepareResult.Cancelled
            } else {
                RemotePrepareResult.Failed("online_network", e.message ?: "Download failed")
            }
        } finally {
            for (k in keys) bridge.unregister(k)
        }
    }

    /**
     * Stream-only remote input for test/demo conversions: resolve fresh,
     * register upstream targets with proxy/headers in the loopback bridge,
     * and let ffmpeg range-read only the requested -ss/-t window. No full
     * download; caller invokes cleanup in finally.
     */
    override suspend fun prepareStream(
        job: Job,
        cancel: AtomicBoolean,
    ): RemoteStreamResult? {
        val resolver =
            resolverProvider()
                ?: return RemoteStreamResult.Failed("resolver_unavailable", "Online resolver unavailable")
        val pageUrl =
            job.remotePageUrl
                ?: return RemoteStreamResult.Failed("invalid_source", "Missing page URL")
        val rv: RemoteVideo =
            try {
                resolver.resolve(pageUrl)
            } catch (e: RemoteException) {
                val msg =
                    when (e.kind) {
                        RemoteErrorKind.VIDEO_UNAVAILABLE -> "Video unavailable"
                        RemoteErrorKind.REGION_OR_AGE -> "Region or age restricted"
                        RemoteErrorKind.VERIFICATION_REQUIRED -> "Verification required"
                        RemoteErrorKind.NETWORK -> "Network error"
                    }
                return RemoteStreamResult.Failed("online_${e.kind.code}", msg)
            } catch (e: Exception) {
                return RemoteStreamResult.Failed("online_network", e.message ?: "Resolve failed")
            }
        if (cancel.get()) return RemoteStreamResult.Cancelled
        val settings = settingsRepo.state.value
        val proxy = ProxyPolicy.forSite(settings, rv.entry.site)
        val headers = rv.headerPairs()
        val keys = ArrayList<String>()
        var cleaned = false
        fun cleanup() {
            if (cleaned) return
            cleaned = true
            for (k in keys) {
                try {
                    bridge.unregister(k)
                } catch (_: Exception) {
                }
            }
        }
        try {
            val vKey = bridge.register(UpstreamTarget(rv.videoUrl, headers, proxy))
            keys.add(vKey)
            val aKey =
                rv.audioUrl?.takeIf { it.isNotBlank() }?.let { a ->
                    bridge.register(UpstreamTarget(a, headers, proxy)).also { keys.add(it) }
                }
            val port = loopback.start()
            val videoUrl = "http://127.0.0.1:$port/relay/up/$vKey"
            val audioUrl = aKey?.let { "http://127.0.0.1:$port/relay/up/$it" }
            val cachedProbe = job.probeJson?.let { ProbeParser.parse(it) }?.takeIf { it.hasVideo }
            val probe = cachedProbe ?: probeRunner.probe(videoUrl).summary
            if (cancel.get()) {
                cleanup()
                return RemoteStreamResult.Cancelled
            }
            if (probe == null || !probe.hasVideo) {
                cleanup()
                return RemoteStreamResult.Failed("probe_failed", "Cannot probe online source")
            }
            return RemoteStreamResult.Ok(
                RemoteStreamInputs(videoUrl, audioUrl, probe) { cleanup() },
            )
        } catch (e: Exception) {
            cleanup()
            log.warn("relay", "stream prepare failed job=${job.id}: ${e.message}")
            return RemoteStreamResult.Failed("online_network", e.message ?: "Stream prepare failed")
        }
    }
}
