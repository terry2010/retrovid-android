package com.terry2010.retrovid.ui

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Forward5
import androidx.compose.material.icons.outlined.Replay5
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import com.terry2010.retrovid.AppContainer
import com.terry2010.retrovid.RemotePreviewSource
import com.terry2010.retrovid.data.queue.PreviewResult
import com.terry2010.retrovid.engine.command.withSourceDimensions
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.model.JobKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private sealed interface TestUiState {
    data object Idle : TestUiState

    data class Running(
        val progress: Float,
    ) : TestUiState

    data class Done(
        val file: File,
    ) : TestUiState

    data class Failed(
        val message: String,
        val logTail: String,
    ) : TestUiState
}

@Composable
private fun TestVideoPane(
    title: String,
    player: ExoPlayer,
    hasSource: Boolean,
    isResult: Boolean,
    state: TestUiState,
    emptyText: String,
    onlineInfo: String,
    playCd: String,
    pauseCd: String,
    rewindCd: String,
    forwardCd: String,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier = modifier, contentPadding = PaddingValues(12.dp)) {
        run {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            when {
                isResult && state !is TestUiState.Done -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            emptyText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                !hasSource -> {
                    Text(
                        onlineInfo,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                this.player = player
                                useController = true
                            }
                        },
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        IconButton(onClick = { if (player.isPlaying) player.pause() else player.play() }) {
                            Icon(
                                if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (player.isPlaying) pauseCd else playCd,
                            )
                        }
                        IconButton(onClick = { player.seekTo((player.currentPosition - 5000).coerceAtLeast(0)) }) {
                            Icon(Icons.Outlined.Replay5, contentDescription = rewindCd)
                        }
                        IconButton(onClick = { player.seekTo(player.currentPosition + 5000) }) {
                            Icon(Icons.Outlined.Forward5, contentDescription = forwardCd)
                        }
                        Text(
                            formatClock(player.currentPosition),
                            style = MaterialTheme.typography.labelSmall.tabular,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun TestConversionScreen(
    container: AppContainer,
    lang: String,
    jobId: Long,
    onBack: () -> Unit,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val jobs by container.queueController.jobs.collectAsState()
    val job = jobs.firstOrNull { it.id == jobId }
    if (job == null) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(tr("error_no_output"))
            Button(onClick = onBack) { Text(tr("back")) }
        }
        return
    }
    val probe = remember(job.probeJson) { job.probeJson?.let { ProbeParser.parse(it) } }
    val preset =
        (container.presets.get(job.presetId) ?: container.presets.get("3ds-sbs"))
            ?.let { it.withSourceDimensions(probe) }
    val totalDuration = probe?.durationSecs ?: job.remoteDurationSecs?.toDouble() ?: 0.0
    val maxStart = if (totalDuration > 1.0) (totalDuration - 1.0).toFloat() else 1f
    var state by remember { mutableStateOf<TestUiState>(TestUiState.Idle) }
    var startSecs by remember { mutableStateOf(0f) }
    var durationSecs by remember { mutableStateOf(10) }
    var customDurationText by remember { mutableStateOf("10") }
    var showCancelConfirm by remember { mutableStateOf(false) }
    val running = state is TestUiState.Running

    val originalExo = remember { ExoPlayer.Builder(context).build() }
    val resultExo = remember { ExoPlayer.Builder(context).build() }
    val originalPath = if (job.kind == JobKind.LOCAL) job.stagedPath else null
    val resultUri = (state as? TestUiState.Done)?.file?.let { Uri.fromFile(it) }
    val remotePreviewHolder = remember { arrayOfNulls<RemotePreviewSource>(1) }
    var remotePreview by remember(job.id) { mutableStateOf<RemotePreviewSource?>(null) }
    var remotePreviewFailed by remember(job.id) { mutableStateOf(false) }

    LaunchedEffect(job.id, originalPath) {
        if (job.kind == JobKind.REMOTE) {
            val pv = withContext(Dispatchers.IO) { container.prepareRemotePreview(job.id) }
            if (pv != null) {
                container.releaseRemotePreview(remotePreviewHolder[0])
                remotePreviewHolder[0] = pv
                remotePreview = pv
                remotePreviewFailed = false
            } else {
                remotePreviewFailed = true
            }
        }
    }
    LaunchedEffect(originalPath, remotePreview) {
        try {
            if (!originalPath.isNullOrBlank() && File(originalPath).exists()) {
                originalExo.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(originalPath))))
                originalExo.prepare()
            } else {
                val pv = remotePreview ?: return@LaunchedEffect
                val httpFactory =
                    DefaultHttpDataSource
                        .Factory()
                        .setUserAgent("RetroVid/${com.terry2010.retrovid.BuildConfig.VERSION_NAME}")
                        .setConnectTimeoutMs(15_000)
                        .setReadTimeoutMs(30_000)
                        .setAllowCrossProtocolRedirects(true)
                val factory = ProgressiveMediaSource.Factory(httpFactory)
                val vSource = factory.createMediaSource(MediaItem.fromUri(Uri.parse(pv.videoUrl)))
                val source: MediaSource =
                    if (!pv.audioUrl.isNullOrBlank()) {
                        val aSource = factory.createMediaSource(MediaItem.fromUri(Uri.parse(pv.audioUrl)))
                        MergingMediaSource(vSource, aSource)
                    } else {
                        vSource
                    }
                originalExo.setMediaSource(source)
                originalExo.prepare()
            }
        } catch (_: Exception) {
            if (job.kind == JobKind.REMOTE) remotePreviewFailed = true
        }
    }
    LaunchedEffect(resultUri) {
        if (resultUri != null) {
            try {
                resultExo.setMediaItem(MediaItem.fromUri(resultUri))
                resultExo.prepare()
            } catch (_: Exception) {
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            container.queueController.cancelPreview()
            container.releaseRemotePreview(remotePreviewHolder[0])
            remotePreviewHolder[0] = null
            originalExo.release()
            resultExo.release()
        }
    }
    // Keep "Test start" in sync with the original preview: a scrub/seek
    // (native PlayerView bar, -5s/+5s buttons) or regular playback updates
    // the start position used by Start test conversion.
    DisposableEffect(originalExo, job.id) {
        val listener =
            object : Player.Listener {
                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                        startSecs = (newPosition.positionMs / 1000.0).toFloat().coerceAtLeast(0f)
                    }
                }
            }
        originalExo.addListener(listener)
        onDispose { originalExo.removeListener(listener) }
    }
    LaunchedEffect(job.id, running) {
        if (running) return@LaunchedEffect
        while (true) {
            delay(200)
            if (!running && originalExo.isPlaying) {
                startSecs = (originalExo.currentPosition / 1000.0).toFloat().coerceAtLeast(0f)
            }
        }
    }
    BackHandler {
        if (running) showCancelConfirm = true else onBack()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(
            title = tr("test_title"),
            backLabel = tr("back"),
            onBack = { if (running) showCancelConfirm = true else onBack() },
        )
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Text(job.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            Text(
                "${preset?.meta?.name ?: job.presetId} · ${job.subtitleMode} · audio=${job.audioTrackIndex ?: "auto"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))

            val originalHasSource =
                if (job.kind == JobKind.LOCAL) {
                    originalPath != null && File(originalPath).exists()
                } else {
                    remotePreview != null
                }
            val originalHint =
                if (job.kind == JobKind.REMOTE) {
                    if (remotePreviewFailed) tr("test_preview_failed") else tr("test_preview_loading")
                } else {
                    tr("detail_input_removed")
                }
            val playCd = tr("play")
            val pauseCd = tr("pause")
            val rewindCd = tr("rewind_5")
            val forwardCd = tr("forward_5")
            TestVideoPane(
                tr("test_original"),
                originalExo,
                originalHasSource,
                false,
                state,
                "",
                originalHint,
                playCd,
                pauseCd,
                rewindCd,
                forwardCd,
                Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            TestVideoPane(
                tr("test_result"),
                resultExo,
                true,
                true,
                state,
                tr("test_not_yet"),
                tr("test_online_preview_info"),
                playCd,
                pauseCd,
                rewindCd,
                forwardCd,
                Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
            val clampedStart = startSecs.coerceIn(0f, maxStart)
            Text("${tr("test_start")}: ${formatClock((clampedStart * 1000).toLong())}", style = MaterialTheme.typography.bodySmall.tabular)
            Slider(
                value = clampedStart,
                onValueChange = { startSecs = it },
                onValueChangeFinished = {
                    // Seek the original preview to the chosen test start position
                    // (and when the original was seeked, it already updated startSecs).
                    val target = startSecs.coerceIn(0f, maxStart)
                    try {
                        if (originalExo.isCurrentMediaItemSeekable) {
                            originalExo.seekTo((target * 1000).toLong())
                        }
                    } catch (_: Exception) {
                    }
                },
                valueRange = 0f..maxStart,
                enabled = totalDuration > 0.0 && !running,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("test_duration"), style = MaterialTheme.typography.bodySmall)
                for (d in listOf(3, 5, 10, 30)) {
                    if (durationSecs == d) {
                        Button(
                            enabled = !running,
                            onClick = { durationSecs = d },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) { Text("${d}s") }
                    } else {
                        OutlinedButton(
                            enabled = !running,
                            onClick = { durationSecs = d },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) { Text("${d}s") }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${tr("test_custom")}: ", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = customDurationText,
                    onValueChange = { v ->
                        customDurationText = v.filter { it.isDigit() }.take(4)
                        val n = customDurationText.toIntOrNull()
                        if (n != null && n in 1..600) durationSecs = n
                    },
                    singleLine = true,
                    enabled = !running && totalDuration > 0.0,
                    modifier = Modifier.width(80.dp).padding(horizontal = 4.dp),
                )
                Text(tr("test_seconds"), style = MaterialTheme.typography.bodySmall)
            }

            when (val st = state) {
                is TestUiState.Running -> {
                    LinearProgressIndicator(
                        progress = { st.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        drawStopIndicator = {},
                    )
                    Text("${(st.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall.tabular)
                }
                is TestUiState.Failed -> {
                    Text(st.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    if (st.logTail.isNotBlank()) {
                        Text(
                            st.logTail.takeLast(800),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                else -> Unit
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (!running) {
                    Button(
                        modifier = Modifier.weight(1f),
                        enabled = totalDuration > 0.0 || job.kind == JobKind.REMOTE,
                        onClick = {
                            val handler = Handler(Looper.getMainLooper())
                            val seek = startSecs.coerceIn(0f, maxStart).toDouble()
                            val dur = durationSecs.coerceIn(1, 600).toDouble()
                            state = TestUiState.Running(0f)
                            container.scope.launch(Dispatchers.IO) {
                                val res =
                                    container.queueController.runTestConversion(jobId, seek, dur) { p ->
                                        handler.post { if (state is TestUiState.Running) state = TestUiState.Running(p) }
                                    }
                                handler.post {
                                    state =
                                        when (res) {
                                            is PreviewResult.Ok -> TestUiState.Done(res.file)
                                            PreviewResult.Cancelled -> TestUiState.Idle
                                            is PreviewResult.Failed -> TestUiState.Failed(res.message, res.logTail)
                                        }
                                }
                            }
                        },
                    ) { Text(if (state is TestUiState.Failed) tr("retry") else tr("test_start_btn")) }
                } else {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { container.queueController.cancelPreview() },
                    ) { Text(tr("cancel")) }
                }
                OutlinedButton(
                    enabled = state is TestUiState.Done,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    onClick = {
                        val done = state as? TestUiState.Done ?: return@OutlinedButton
                        container.scope.launch(Dispatchers.IO) {
                            val published = container.queueController.savePreviewToLibrary(jobId, done.file, job.presetId)
                            Handler(Looper.getMainLooper()).post {
                                if (published != null) {
                                    container.showToast(tr("test_saved"))
                                    shareUri(
                                        context,
                                        published.uri,
                                        mimeForName(published.displayName),
                                        published.displayName,
                                    )
                                } else {
                                    container.showToast(tr("test_save_failed"))
                                }
                            }
                        }
                    },
                ) { Text(tr("test_save_share")) }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showCancelConfirm) {
        ConfirmDialog(
            title = tr("test_title"),
            text = tr("test_cancel_confirm"),
            confirmLabel = tr("ok"),
            dismissLabel = tr("cancel"),
            onConfirm = {
                showCancelConfirm = false
                container.queueController.cancelPreview()
                state = TestUiState.Idle
                onBack()
            },
            onDismiss = { showCancelConfirm = false },
        )
    }
}
