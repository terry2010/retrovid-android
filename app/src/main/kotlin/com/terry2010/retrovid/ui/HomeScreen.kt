package com.terry2010.retrovid.ui

import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.terry2010.retrovid.AppContainer
import com.terry2010.retrovid.ConversionService
import com.terry2010.retrovid.StreamServerService
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.engine.subtitle.SubtitleLabels
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.RemoteUrls
import com.terry2010.retrovid.model.Site
import com.terry2010.retrovid.model.SubtitleSource
import com.terry2010.retrovid.model.allowedOutput3dFormats
import com.terry2010.retrovid.platform.hotspot.HotspotGuidance
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job as CoroutineJob

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    container: AppContainer,
    lang: String,
    onOpenDetail: (Long) -> Unit,
    onOpenTest: (Long) -> Unit,
    onPickFiles: () -> Unit,
    topBar: @Composable () -> Unit,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val jobs by container.queueController.jobs.collectAsState()
    val serverStatus by container.serverStatus.collectAsState()
    val resolving by container.resolvingUrl.collectAsState()
    val urlError by container.urlError.collectAsState()
    val pendingSharedUrl by container.pendingSharedUrl.collectAsState()
    var urlText by remember { mutableStateOf("") }
    var showUrlDialog by remember { mutableStateOf(false) }
    val revealedJobIdState = remember { mutableStateOf<Long?>(null) }
    val revealedJobId = revealedJobIdState.value
    val jobListState = rememberLazyListState()
    val backdrop = backdropSpec()
    val backdropRoot = LocalBackdropRoot.current
    var streamHeaderTopPx by remember { mutableStateOf(0f) }

    // Starting the stream prepends the sticky QR panel below the top bar and
    // action row; scroll to the top so the panel is visible immediately instead
    // of staying above the list's previous anchor.
    LaunchedEffect(serverStatus.running) {
        if (serverStatus.running) jobListState.scrollToItem(0)
    }

    // Cancelled/Failed labels are transient: leaving the Home view clears them.
    DisposableEffect(Unit) {
        onDispose {
            container.scope.launch { container.queueController.clearTransientStatuses() }
        }
    }
    LaunchedEffect(serverStatus.running) {
        if (serverStatus.running) {
            container.refreshAddresses()
            while (true) {
                delay(1000)
                container.refreshAddresses()
            }
        }
    }

    // Shared Bilibili/YouTube links from other apps open the same paste dialog
    // prefilled, so resolution/errors match the paste-URL flow.
    LaunchedEffect(pendingSharedUrl) {
        val shared = pendingSharedUrl ?: return@LaunchedEffect
        revealedJobIdState.value = null
        container.clearUrlError()
        container.consumePendingSharedUrl()
        urlText = shared
        showUrlDialog = true
    }

    fun pickFiles() {
        revealedJobIdState.value = null
        focusManager.clearFocus()
        onPickFiles()
    }

    fun submitUrl() {
        val submitted = urlText
        if (submitted.isBlank() || resolving) return
        focusManager.clearFocus()
        container.scope.launch {
            if (container.addUrlToQueue(submitted)) {
                urlText = ""
                showUrlDialog = false
            }
        }
    }

    fun clipboardSupportedUrl(): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val txt =
            cm
                ?.primaryClip
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
        if (txt.isNullOrBlank()) return null
        return RemoteUrls.extractSupportedVideoUrl(txt)
    }

    fun openUrlDialog() {
        revealedJobIdState.value = null
        container.clearUrlError()
        // Top "Paste video URL" entry: if the clipboard already holds a supported
        // Bilibili/YouTube link or short link, prefill it when the dialog opens.
        urlText = clipboardSupportedUrl() ?: ""
        showUrlDialog = true
    }

    fun pasteFromClipboard() {
        clipboardSupportedUrl()?.let { urlText = it }
    }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var consumed = down.isConsumed
                        var moved = false
                        var released = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) consumed = true
                            if (!change.pressed) {
                                released = true
                                break
                            }
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                moved = true
                                break
                            }
                        }
                        if (released && !moved && !consumed && revealedJobIdState.value != null) {
                            revealedJobIdState.value = null
                        }
                    }
                },
    ) {
        if (jobs.isEmpty()) {
            topBar()
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(72.dp)
                                .glass(RoundedCornerShape(22.dp), elevation = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        tr("empty_title"),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("app_tagline"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(24.dp))
                    HomeActionRow(
                        container = container,
                        lang = lang,
                        running = serverStatus.running,
                        onPaste = {
                            focusManager.clearFocus()
                            openUrlDialog()
                        },
                        onAdd = {
                            focusManager.clearFocus()
                            onPickFiles()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (serverStatus.running) {
                        Spacer(Modifier.height(10.dp))
                        HomeStreamPanel(container, lang, Modifier.fillMaxWidth())
                    }
                }
            }
        } else {
            LazyColumn(
                state = jobListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 112.dp),
            ) {
                item(key = "home_top_bar") { topBar() }
                item(key = "home_action_row") {
                    HomeActionRow(
                        container = container,
                        lang = lang,
                        running = serverStatus.running,
                        onPaste = {
                            focusManager.clearFocus()
                            openUrlDialog()
                        },
                        onAdd = { pickFiles() },
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                    )
                }
                if (serverStatus.running) {
                    stickyHeader(key = "home_stream_panel") {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .onGloballyPositioned { streamHeaderTopPx = it.positionInRoot().y }
                                    .drawBehind { drawBackdropSlice(backdrop, backdropRoot, streamHeaderTopPx) }
                                    .padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                        ) {
                            HomeStreamPanel(container, lang, Modifier.fillMaxWidth())
                        }
                    }
                }
                items(jobs, key = { it.id }) { job ->
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    ) {
                        JobCard(
                            container,
                            lang,
                            job,
                            revealedJobId = revealedJobId,
                            onReveal = { revealedJobIdState.value = it },
                            onOpenDetail = { onOpenDetail(job.id) },
                            onOpenTest = { onOpenTest(job.id) },
                        )
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        fun closeDialog() {
            container.clearUrlError()
            urlText = ""
            showUrlDialog = false
        }
        AlertDialog(
            onDismissRequest = {
                if (!resolving) closeDialog()
            },
            shape = MaterialTheme.shapes.large,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(tr("paste_video_url"), style = MaterialTheme.typography.titleLarge) },
            text = {
                Column {
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        placeholder = { Text(tr("url_hint"), maxLines = 1) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.small,
                        colors = glassTextFieldColors(),
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitUrl() }),
                        trailingIcon = {
                            if (urlText.isNotEmpty()) {
                                IconButton(
                                    onClick = { urlText = "" },
                                    enabled = !resolving,
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = tr("clear_input"),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        },
                    )
                    if (urlError != null) {
                        Text(
                            urlError ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            },
            confirmButton = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OutlinedButton(
                        onClick = { pasteFromClipboard() },
                        enabled = !resolving,
                        shape = ButtonShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.hairline),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(tr("paste"), maxLines = 1)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        enabled = !resolving,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        onClick = { closeDialog() },
                    ) { Text(tr("cancel"), maxLines = 1) }
                    Button(
                        enabled = !resolving && urlText.isNotBlank(),
                        shape = ButtonShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        onClick = { submitUrl() },
                    ) {
                        if (resolving) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(tr("resolving"), maxLines = 1)
                        } else {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(tr("add"), maxLines = 1)
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun JobCard(
    container: AppContainer,
    lang: String,
    job: Job,
    revealedJobId: Long?,
    onReveal: (Long?) -> Unit,
    onOpenDetail: () -> Unit,
    onOpenTest: () -> Unit,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    var showOpenOutput by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    val currentRevealedJobId by rememberUpdatedState(revealedJobId)
    val currentOnReveal by rememberUpdatedState(onReveal)
    val currentOnOpenDetail by rememberUpdatedState(onOpenDetail)

    // Swipe-left reveals Settings and Delete actions behind the card.
    val actionPanelWidth = 168.dp
    val actionWidthPx = with(LocalDensity.current) { actionPanelWidth.toPx() }
    var offsetX by remember(job.id) { mutableFloatStateOf(0f) }
    var targetOffset by remember(job.id) { mutableFloatStateOf(0f) }
    var draggingActive by remember(job.id) { mutableStateOf(false) }
    var longPressedActive by remember(job.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val animatorsEnabled = remember { ValueAnimator.areAnimatorsEnabled() }
    val animationJob = remember(job.id) { mutableStateOf<CoroutineJob?>(null) }
    var previousStatus by remember(job.id) { mutableStateOf(job.status) }
    LaunchedEffect(job.status) {
        if (job.status == JobStatus.DONE && previousStatus != JobStatus.DONE) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
        previousStatus = job.status
    }
    val revealSpring =
        remember {
            spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        }

    fun settleOffset(target: Float) {
        animationJob.value?.cancel()
        targetOffset = target
        if (!animatorsEnabled || abs(offsetX - target) < 0.5f) {
            offsetX = target
            return
        }
        animationJob.value =
            scope.launch {
                animate(
                    initialValue = offsetX,
                    targetValue = target,
                    animationSpec = revealSpring,
                ) { value, _ -> offsetX = value }
            }
    }

    LaunchedEffect(revealedJobId, job.id) {
        // External close (blank tap / another card) is the only path here; the
        // owning gesture already settles its own target. Never launch a second
        // animation against an in-flight one or the card oscillates/ghosts.
        if (!draggingActive && revealedJobId != job.id && offsetX != 0f && targetOffset != 0f) {
            settleOffset(0f)
        }
    }

    val statusLabel =
        when (job.status) {
            JobStatus.QUEUED -> ""
            JobStatus.RUNNING -> "${tr("status_running")} ${(job.progress * 100).toInt()}%"
            JobStatus.DONE -> tr("status_done")
            JobStatus.FAILED -> tr("status_failed")
            JobStatus.CANCELLED -> tr("status_cancelled")
        }
    val statusTone =
        when (job.status) {
            JobStatus.RUNNING -> MaterialTheme.colorScheme.runInk
            JobStatus.DONE -> MaterialTheme.colorScheme.okInk
            JobStatus.FAILED -> MaterialTheme.colorScheme.badInk
            else -> MaterialTheme.colorScheme.neutralInk
        }
    val preset = container.presets.get(job.presetId)
    val presetName = preset?.meta?.name?.ifEmpty { job.presetId } ?: job.presetId
    val inputFormatLabel =
        if (job.input3dEnum == Input3DFormat.AUTO) {
            I18n.autoInputLabel(lang, job.detected3dEnum)
        } else {
            I18n.cardInputFormatLabel(lang, job.input3dEnum)
        }
    val presetRequiresSbs = preset?.meta?.requiresSbs ?: false
    val resolvedOutput = job.resolvedOutput3d(presetRequiresSbs)
    val outputFormatLabel = I18n.outputTargetLabel(lang, presetName, resolvedOutput)
    val probe = remember(job.probeJson) { job.probeJson?.let { ProbeParser.parse(it) } }
    val autoInputOption =
        if (job.detected3dEnum != null) {
            tr("detail_auto_option", I18n.cardInputFormatLabel(lang, job.detected3dEnum!!))
        } else {
            tr("detail_auto_pending_option")
        }
    val inputOptions =
        listOf(Input3DFormat.AUTO.key to autoInputOption) +
            Input3DFormat.ALL
                .filter { it != Input3DFormat.AUTO }
                .map { it.key to I18n.cardInputFormatLabel(lang, it) }
    val allowedOutputs = allowedOutput3dFormats(presetRequiresSbs, job.presetId)
    fun outputOptionLabel(fmt: Output3DFormat): String =
        if (job.presetId == "3d-convert") {
            if (fmt == Output3DFormat.MONO2D) tr("output_mono2d") else I18n.output3dLabel(lang, fmt)
        } else {
            I18n.outputTargetLabel(lang, presetName, fmt)
        }
    val outputOptions =
        listOf(Output3DFormat.AUTO.key to tr("detail_output_auto_follow")) +
            allowedOutputs.map { it.key to outputOptionLabel(it) }
    val selectedOutputKey =
        if (job.output3dEnum == Output3DFormat.AUTO || job.output3dEnum !in allowedOutputs) {
            Output3DFormat.AUTO.key
        } else {
            job.output3d
        }
    val audioOptions =
        buildList {
            add("" to tr("audio_default"))
            probe?.audioStreams?.forEach { add(it.index.toString() to it.label()) }
        }
    val audioValue =
        job.audioTrackIndex?.let { idx -> probe?.audioStreams?.firstOrNull { it.index == idx }?.label() }
            ?: tr("card_audio_auto")
    val subSource = SubtitleSource.decode(job.subtitleSource)
    val subtitleOptions = ArrayList<Pair<String, String>>()
    subtitleOptions.add("none" to tr("subtitle_none"))
    probe?.subtitleStreams?.forEach { s ->
        val label =
            SubtitleLabels.embeddedLabel(s.language, s.title, s.index) +
                if (s.isImage) " [${tr("sub_image_warning")}]" else ""
        subtitleOptions.add("embedded:${s.index}" to "Track ${s.index + 1}: $label")
    }
    if (job.kind == JobKind.REMOTE) subtitleOptions.add("platform:" to tr("sub_platform"))
    if (subSource is SubtitleSource.External) {
        subtitleOptions.add(job.subtitleSource to subSource.path.substringAfterLast('/'))
    }
    val subtitleKey =
        when (subSource) {
            SubtitleSource.None -> "none"
            is SubtitleSource.Embedded -> "embedded:${subSource.track}"
            is SubtitleSource.Platform -> "platform:"
            is SubtitleSource.External -> job.subtitleSource
        }
    val subtitleValue =
        when (subSource) {
            SubtitleSource.None -> tr("card_none")
            is SubtitleSource.Embedded ->
                probe?.subtitleStreams?.firstOrNull { it.index == subSource.track }?.let {
                    SubtitleLabels.embeddedLabel(it.language, it.title, it.index)
                } ?: "Track ${subSource.track + 1}"
            is SubtitleSource.Platform -> tr("sub_platform_short")
            is SubtitleSource.External -> subSource.path.substringAfterLast('/')
        }
    val working = job.status == JobStatus.RUNNING
    val inputAvailable =
        job.kind != JobKind.LOCAL ||
            (!job.stagedPath.isNullOrEmpty() && File(job.stagedPath).exists())
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                // Initial-pass drag handler: wins horizontal drags that start on
                // clickable chips/buttons without consuming taps or vertical scrolls.
                .pointerInput(job.id, actionWidthPx) {
                    awaitEachGesture {
                        draggingActive = false
                        longPressedActive = false
                        try {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (offsetX < -0.5f && down.position.x >= size.width + offsetX - 0.5f) {
                                return@awaitEachGesture
                            }
                            val touchSlop = viewConfiguration.touchSlop
                            var lastX = down.position.x
                            var dragging = false
                            var ignored = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (dragging) {
                                        change.consume()
                                        draggingActive = false
                                        val target = if (offsetX < -actionWidthPx * 0.35f) -actionWidthPx else 0f
                                        settleOffset(target)
                                        currentOnReveal(if (target < -1f) job.id else null)
                                    }
                                    break
                                }
                                if (longPressedActive || ignored || change.isConsumed) {
                                    if (dragging) change.consume()
                                    continue
                                }
                                if (dragging) {
                                    val dx = change.position.x - lastX
                                    lastX = change.position.x
                                    change.consume()
                                    offsetX = (offsetX + dx).coerceIn(-actionWidthPx, 0f)
                                    targetOffset = offsetX
                                    continue
                                }
                                val totalDx = change.position.x - down.position.x
                                val totalDy = change.position.y - down.position.y
                                if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) {
                                    dragging = true
                                    draggingActive = true
                                    lastX = change.position.x
                                    animationJob.value?.cancel()
                                    currentOnReveal(job.id)
                                    change.consume()
                                    offsetX = (offsetX + totalDx).coerceIn(-actionWidthPx, 0f)
                                    targetOffset = offsetX
                                } else if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx)) {
                                    ignored = true
                                }
                            }
                        } finally {
                            draggingActive = false
                        }
                    }
                }
                // Main-pass handler: taps open detail, long-press reveals actions.
                .pointerInput(job.id, actionWidthPx) {
                    awaitEachGesture {
                        longPressedActive = false
                        try {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (offsetX < -0.5f && down.position.x >= size.width + offsetX - 0.5f) {
                                return@awaitEachGesture
                            }
                            val startMs = System.nanoTime() / 1_000_000L
                            val longPressMs = viewConfiguration.longPressTimeoutMillis
                            val touchSlop = viewConfiguration.touchSlop
                            var longPressed = false
                            var cancelled = false
                            while (true) {
                                val event =
                                    if (!longPressed && !cancelled) {
                                        val elapsed = (System.nanoTime() / 1_000_000L) - startMs
                                        val remaining = longPressMs - elapsed
                                        if (remaining > 0L) {
                                            withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                        } else {
                                            null
                                        }
                                    } else {
                                        awaitPointerEvent()
                                    }
                                if (event == null) {
                                    if (!longPressed && !cancelled) {
                                        longPressed = true
                                        longPressedActive = true
                                        currentOnReveal(job.id)
                                        settleOffset(-actionWidthPx)
                                    }
                                    continue
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (longPressed) {
                                        settleOffset(0f)
                                        currentOnReveal(null)
                                    } else if (!cancelled && !change.isConsumed) {
                                        if (currentRevealedJobId != null || offsetX < -1f) {
                                            settleOffset(0f)
                                            currentOnReveal(null)
                                        } else {
                                            currentOnOpenDetail()
                                        }
                                    }
                                    break
                                }
                                if (change.isConsumed) {
                                    cancelled = true
                                    continue
                                }
                                if (cancelled) continue
                                if (longPressed) {
                                    change.consume()
                                    continue
                                }
                                val totalDx = change.position.x - down.position.x
                                val totalDy = change.position.y - down.position.y
                                if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx)) {
                                    cancelled = true
                                }
                            }
                        } finally {
                            longPressedActive = false
                        }
                    }
                },
    ) {
        if (offsetX < -0.5f) {
            Row(
                modifier = Modifier.matchParentSize().clip(MaterialTheme.shapes.large),
                horizontalArrangement = Arrangement.End,
            ) {
                SwipeActionButton(
                    label = tr("nav_settings"),
                    icon = Icons.Outlined.Settings,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.width(actionPanelWidth / 2),
                    onClick = {
                        settleOffset(0f)
                        onReveal(null)
                        onOpenDetail()
                    },
                )
                SwipeActionButton(
                    label = tr("delete"),
                    icon = Icons.Outlined.Delete,
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.width(actionPanelWidth / 2),
                    onClick = {
                        settleOffset(0f)
                        onReveal(null)
                        showRemoveConfirm = true
                    },
                )
            }
        }
        AppCard(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetX.roundToInt(), 0) },
            contentPadding = PaddingValues(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SourceLogo(job.kind, job.remoteSite, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    job.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (job.status == JobStatus.RUNNING || job.status == JobStatus.DONE) {
                    Spacer(Modifier.width(8.dp))
                    StatusPill(
                        text = statusLabel,
                        containerColor =
                            when (job.status) {
                                JobStatus.RUNNING -> MaterialTheme.colorScheme.runFill
                                JobStatus.DONE -> MaterialTheme.colorScheme.okFill
                                JobStatus.FAILED -> MaterialTheme.colorScheme.badFill
                                else -> MaterialTheme.colorScheme.neutralFill
                            },
                        contentColor = statusTone,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OptionChip(
                    text = inputFormatLabel,
                    title = tr("detail_3d_input"),
                    selectedKey = job.input3d,
                    options = inputOptions,
                    modifier = Modifier.weight(1f),
                    onSelect = { key ->
                        container.scope.launch {
                            container.queueController.updateJob(job.id) { it.copy(input3d = key) }
                        }
                    },
                )
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = tr("card_format_arrow"),
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(16.dp),
                )
                OptionChip(
                    text = outputFormatLabel,
                    title = tr("detail_3d_output"),
                    selectedKey = selectedOutputKey,
                    options = outputOptions,
                    modifier = Modifier.weight(1f),
                    onSelect = { key ->
                        container.scope.launch {
                            container.queueController.updateJob(job.id) { it.copy(output3d = key) }
                        }
                    },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OptionChip(
                    text = tr("card_audio", audioValue),
                    title = tr("detail_audio"),
                    selectedKey = job.audioTrackIndex?.toString() ?: "",
                    options = audioOptions,
                    modifier = Modifier.weight(1f),
                    onSelect = { key ->
                        container.scope.launch {
                            container.queueController.updateJob(job.id) {
                                it.copy(audioTrackIndex = key.toIntOrNull())
                            }
                        }
                    },
                )
                OptionChip(
                    text = tr("card_subtitle", subtitleValue),
                    title = tr("sub_source"),
                    selectedKey = subtitleKey,
                    options = subtitleOptions,
                    modifier = Modifier.weight(1f),
                    onSelect = { key ->
                        when {
                            key == "none" -> {
                                container.scope.launch {
                                    container.queueController.updateJob(job.id) { it.copy(subtitleSource = "none") }
                                }
                            }
                            key == "platform:" -> {
                                container.scope.launch {
                                    val ok = container.fetchPlatformSubtitles(job.id)
                                    container.queueController.reload()
                                    container.showToast(if (ok) tr("copied") else tr("sub_platform_none"))
                                }
                            }
                            key.startsWith("embedded:") || key.startsWith("external:") -> {
                                container.scope.launch {
                                    container.queueController.updateJob(job.id) { it.copy(subtitleSource = key) }
                                }
                            }
                        }
                    },
                )
            }
            val tags = ArrayList<String>()
            if (job.demo) tags.add(tr("demo_badge"))
            if (job.interrupted) tags.add(tr("interrupted"))
            if (job.subtitleSource != "none") tags.add("CC")
            if (tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    for (t in tags) InfoTag(t)
                }
            }
            if (job.status == JobStatus.RUNNING) {
                LinearProgressIndicator(
                    progress = { job.progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).height(5.dp).clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    drawStopIndicator = {},
                )
            }
            if (job.status == JobStatus.FAILED) {
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) {
                    Text(
                        job.errorMessage?.takeIf { it.isNotBlank() } ?: tr("status_failed"),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            } else if (job.status == JobStatus.CANCELLED) {
                Text(
                    tr("status_cancelled"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onOpenTest,
                    enabled = !working && inputAvailable,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(tr("action_test_page"), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                }
                Spacer(Modifier.weight(1f))
                when (job.status) {
                    JobStatus.RUNNING -> {
                        OutlinedButton(
                            onClick = { container.queueController.cancelRunning() },
                            shape = ButtonShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.hairline),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("cancel"), maxLines = 1)
                        }
                    }
                    JobStatus.DONE -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = { showOpenOutput = true },
                                shape = ButtonShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(tr("open"), maxLines = 1)
                            }
                            IconButton(
                                onClick = {
                                    job.outputUri?.let { uri ->
                                        val shareName = jobOutputName(job)
                                        shareUri(context, uri, mimeForName(shareName), shareName)
                                    }
                                },
                                enabled = job.outputUri != null,
                            ) {
                                Icon(Icons.Outlined.Share, contentDescription = tr("share"))
                            }
                        }
                    }
                    JobStatus.QUEUED, JobStatus.FAILED, JobStatus.CANCELLED -> {
                        TonalGlassButton(
                            onClick = {
                                container.scope.launch {
                                    container.queueController.startJob(job.id)
                                    ConversionService.start(context)
                                }
                            },
                            shape = ButtonShape,
                            contentPadding = PaddingValues(horizontal = 12.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(tr("start"), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    if (showOpenOutput) {
        job.outputUri?.let { uri ->
            OutputOpenDialog(
                lang = lang,
                uriString = uri,
                displayName = jobOutputName(job),
                relPath = job.outputRelPath,
                onDismiss = { showOpenOutput = false },
                onToast = { container.showToast(it) },
            )
        }
    }
    if (showRemoveConfirm) {
        ConfirmDialog(
            title = tr("delete"),
            text = tr("remove_confirm_body"),
            confirmLabel = tr("delete"),
            dismissLabel = tr("cancel"),
            onConfirm = {
                showRemoveConfirm = false
                container.scope.launch { container.queueController.removeJob(job.id) }
            },
            onDismiss = { showRemoveConfirm = false },
        )
    }
}

@Composable
private fun HomeActionRow(
    container: AppContainer,
    lang: String,
    running: Boolean,
    onPaste: () -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val actionLabel = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp)
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedButton(
            onClick = onPaste,
            modifier = Modifier.weight(0.9f).height(44.dp).testTag("home_paste_button"),
            shape = ButtonShape,
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
            Text(tr("paste_link"), style = actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
            onClick = onAdd,
            modifier = Modifier.weight(1.25f).height(44.dp).testTag("home_add_button"),
            shape = ButtonShape,
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(2.dp))
            Text(tr("add_videos"), style = actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (running) {
            Button(
                onClick = { StreamServerService.stop(context) },
                modifier = Modifier.weight(1f).height(44.dp).testTag("home_stream_toggle"),
                shape = ButtonShape,
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text(tr("stream_toggle_stop"), style = actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Button(
                onClick = {
                    container.refreshAddresses()
                    StreamServerService.start(context)
                },
                modifier = Modifier.weight(1f).height(44.dp).testTag("home_stream_toggle"),
                shape = ButtonShape,
                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Outlined.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(2.dp))
                Text(tr("nav_stream"), style = actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun HomeStreamPanel(
    container: AppContainer,
    lang: String,
    modifier: Modifier = Modifier,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val status by container.serverStatus.collectAsState()
    val primary = status.primaryAddress
    val url = status.primaryUrl
    val qr = remember(url) { url?.let { generateQrBitmap(it, 512) } }
    AppCard(
        modifier = modifier.fillMaxWidth().testTag("home_stream_panel"),
        contentPadding = PaddingValues(12.dp),
        strong = true,
    ) {
        if (primary != null && url != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(160.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qr != null) {
                        Image(
                            bitmap = qr.asImageBitmap(),
                            contentDescription = tr("stream_qr_content", url),
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.None,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val selectable = status.hotspotAddresses + status.wifiAddresses + status.otherAddresses
                    Surface(
                        shape = ButtonShape,
                        color = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier =
                            Modifier
                                .glassField(ButtonShape)
                                .height(30.dp)
                                .testTag("home_stream_address_cycle")
                                .clickable(role = Role.Button) {
                                    container.selectAddress(nextStreamAddress(primary, selectable).ip)
                                },
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "${streamAddressRoleLabel(primary) { key -> tr(key) }} · ${primary.interfaceName}",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            url,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                try {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("url", url))
                                    container.showToast(tr("copied"))
                                } catch (_: Exception) {
                                }
                            },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = tr("stream_copy_address"),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        Text(
                            tr("stream_step1_title"),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Surface(
                            shape = PillShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.86f),
                            contentColor = MaterialTheme.colorScheme.primary,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            modifier =
                                Modifier
                                    .height(24.dp)
                                    .clickable(role = Role.Button) {
                                        if (!HotspotGuidance.openHotspotSettings(context)) {
                                            container.showToast(tr("hotspot_settings_unavailable"))
                                        }
                                    },
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    tr("hotspot_launch"),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Text(
                        tr("stream_step2_title"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        } else {
            Text(
                tr("stream_no_address"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (status.error != null) {
            Text(
                status.error ?: "",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun SourceLogo(
    kind: JobKind,
    remoteSite: String?,
    modifier: Modifier = Modifier,
) {
    val bili = kind == JobKind.REMOTE && remoteSite.equals("bilibili", ignoreCase = true)
    val yt = kind == JobKind.REMOTE && remoteSite.equals("youtube", ignoreCase = true)
    when {
        bili -> {
            Canvas(
                modifier =
                    modifier
                        .semantics { contentDescription = "Bilibili" },
            ) {
                val w = size.width
                val h = size.height
                val pink = Color(0xFFFB7299)
                val antenna = Stroke(width = w * 0.10f, cap = StrokeCap.Round)
                drawLine(pink, Offset(w * 0.34f, h * 0.20f), Offset(w * 0.24f, h * 0.05f), antenna.width, StrokeCap.Round)
                drawLine(pink, Offset(w * 0.66f, h * 0.20f), Offset(w * 0.76f, h * 0.05f), antenna.width, StrokeCap.Round)
                drawRoundRect(
                    color = pink,
                    topLeft = Offset(0f, h * 0.24f),
                    size = Size(w, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.18f),
                )
                // Neutral play glyph inside the pink TV (replaces the old slanted
                // "eye" lines that read as an offensive caricature).
                val play =
                    Path().apply {
                        moveTo(w * 0.42f, h * 0.43f)
                        lineTo(w * 0.64f, h * 0.60f)
                        lineTo(w * 0.42f, h * 0.77f)
                        close()
                    }
                drawPath(play, Color.White)
            }
        }
        yt -> {
            Canvas(
                modifier =
                    modifier
                        .semantics { contentDescription = "YouTube" },
            ) {
                val w = size.width
                val h = size.height
                drawRoundRect(
                    color = Color(0xFFFF0033),
                    topLeft = Offset(0f, h * 0.14f),
                    size = Size(w, h * 0.72f),
                    cornerRadius = CornerRadius(w * 0.18f),
                )
                val triangle =
                    Path().apply {
                        moveTo(w * 0.40f, h * 0.33f)
                        lineTo(w * 0.68f, h * 0.50f)
                        lineTo(w * 0.40f, h * 0.67f)
                        close()
                    }
                drawPath(triangle, Color.White)
            }
        }
        else -> {
            Icon(
                if (kind == JobKind.REMOTE) Icons.Outlined.Language else Icons.Outlined.Movie,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = PillShape,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.18f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(contentColor),
            )
            Spacer(Modifier.width(5.dp))
            Text(text, style = MaterialTheme.typography.labelSmall.tabular, maxLines = 1)
        }
    }
}

@Composable
private fun SwipeActionButton(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .background(containerColor)
                .clickable(onClick = onClick)
                .padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = contentColor,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ProxyDialog(
    container: AppContainer,
    lang: String,
    onDismiss: () -> Unit,
    initialSite: Site? = null,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val settings by container.settingsRepo.state.collectAsState()
    val focusManager = LocalFocusManager.current
    var ytMode by remember { mutableStateOf(modeOf(settings.proxyYoutube)) }
    var ytUrl by remember { mutableStateOf(if (isUrl(settings.proxyYoutube)) settings.proxyYoutube else "") }
    var blMode by remember { mutableStateOf(modeOf(settings.proxyBilibili)) }
    var blUrl by remember { mutableStateOf(if (isUrl(settings.proxyBilibili)) settings.proxyBilibili else "") }
    var error by remember { mutableStateOf<String?>(null) }

    fun valueFor(
        mode: I18nProxyMode,
        url: String,
    ): String =
        when (mode) {
            I18nProxyMode.AUTO -> "auto"
            I18nProxyMode.DIRECT -> "direct"
            I18nProxyMode.CUSTOM -> url.trim()
        }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("proxy_title")) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (error != null) {
                    Text(error ?: "", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                val modeOptions =
                    listOf(
                        "auto" to tr("proxy_auto"),
                        "direct" to tr("proxy_direct"),
                        "custom" to tr("proxy_custom"),
                    )
                Text("YouTube", style = MaterialTheme.typography.titleSmall)
                DropdownSelect(
                    label = "",
                    selectedKey = modeKey(ytMode),
                    options = modeOptions,
                    onSelect = { ytMode = parseProxyMode(it) },
                )
                if (ytMode == I18nProxyMode.CUSTOM) {
                    OutlinedTextField(
                        value = ytUrl,
                        onValueChange = { ytUrl = it },
                        placeholder = { Text("http://127.0.0.1:7890") },
                        singleLine = true,
                        colors = glassTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("Bilibili", style = MaterialTheme.typography.titleSmall)
                DropdownSelect(
                    label = "",
                    selectedKey = modeKey(blMode),
                    options = modeOptions,
                    onSelect = { blMode = parseProxyMode(it) },
                )
                if (blMode == I18nProxyMode.CUSTOM) {
                    OutlinedTextField(
                        value = blUrl,
                        onValueChange = { blUrl = it },
                        placeholder = { Text("http://127.0.0.1:7890") },
                        singleLine = true,
                        colors = glassTextFieldColors(),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val ytValue = valueFor(ytMode, ytUrl)
                val blValue = valueFor(blMode, blUrl)
                val valid =
                    com.terry2010.retrovid.model.ProxySettings.isValid(ytValue) &&
                        com.terry2010.retrovid.model.ProxySettings.isValid(blValue)
                if (!valid) {
                    error = tr("proxy_url_invalid")
                } else {
                    error = null
                    focusManager.clearFocus()
                    container.scope.launch {
                        container.updateProxy(Site.YOUTUBE, ytValue)
                        container.updateProxy(Site.BILIBILI, blValue)
                        onDismiss()
                    }
                }
            }) { Text(tr("save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("cancel")) } },
    )
}

private enum class I18nProxyMode { AUTO, DIRECT, CUSTOM }

private fun modeOf(value: String): I18nProxyMode =
    when (value) {
        "auto" -> I18nProxyMode.AUTO
        "direct" -> I18nProxyMode.DIRECT
        else -> I18nProxyMode.CUSTOM
    }

private fun modeKey(mode: I18nProxyMode): String =
    when (mode) {
        I18nProxyMode.AUTO -> "auto"
        I18nProxyMode.DIRECT -> "direct"
        I18nProxyMode.CUSTOM -> "custom"
    }

private fun parseProxyMode(key: String): I18nProxyMode =
    when (key) {
        "auto" -> I18nProxyMode.AUTO
        "direct" -> I18nProxyMode.DIRECT
        else -> I18nProxyMode.CUSTOM
    }

private fun isUrl(value: String): Boolean = value != "auto" && value != "direct"
