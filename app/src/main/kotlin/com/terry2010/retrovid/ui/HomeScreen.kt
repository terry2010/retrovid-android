package com.terry2010.retrovid.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.terry2010.retrovid.AppContainer
import com.terry2010.retrovid.ConversionService
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.RemoteUrls
import com.terry2010.retrovid.model.Site
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job as CoroutineJob

@Composable
fun HomeScreen(
    container: AppContainer,
    lang: String,
    onOpenDetail: (Long) -> Unit,
    onPickFiles: () -> Unit,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val jobs by container.queueController.jobs.collectAsState()
    val resolving by container.resolvingUrl.collectAsState()
    val urlError by container.urlError.collectAsState()
    var urlText by remember { mutableStateOf("") }
    var showUrlDialog by remember { mutableStateOf(false) }
    val revealedJobIdState = remember { mutableStateOf<Long?>(null) }
    val revealedJobId = revealedJobIdState.value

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

    fun openUrlDialog() {
        revealedJobIdState.value = null
        container.clearUrlError()
        showUrlDialog = true
    }

    fun pasteFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val txt =
            cm
                ?.primaryClip
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
        if (!txt.isNullOrBlank()) {
            urlText = RemoteUrls.extractFirstUrl(txt) ?: txt.trim()
        }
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
        if (jobs.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = {
                        focusManager.clearFocus()
                        openUrlDialog()
                    },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("paste_video_url"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                FilledTonalButton(
                    onClick = { pickFiles() },
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("add_videos"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (jobs.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Outlined.VideoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(64.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(tr("empty_title"), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus()
                            openUrlDialog()
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("paste_video_url"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onPickFiles()
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("add_videos"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(jobs, key = { it.id }) { job ->
                JobCard(
                    container,
                    lang,
                    job,
                    revealedJobId = revealedJobId,
                    onReveal = { revealedJobIdState.value = it },
                    onOpenDetail = { onOpenDetail(job.id) },
                )
            }
        }
    }

    if (showUrlDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!resolving) {
                    container.clearUrlError()
                    showUrlDialog = false
                }
            },
            title = { Text(tr("paste_video_url")) },
            text = {
                Column {
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        placeholder = { Text(tr("url_hint"), maxLines = 1) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitUrl() }),
                    )
                    if (urlError != null) {
                        Text(
                            urlError ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Row(modifier = Modifier.padding(top = 8.dp)) {
                        OutlinedButton(
                            onClick = { pasteFromClipboard() },
                            enabled = !resolving,
                        ) {
                            Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("paste"))
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !resolving && urlText.isNotBlank(),
                    onClick = { submitUrl() },
                ) {
                    if (resolving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("resolving"))
                    } else {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("add"))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !resolving,
                    onClick = {
                        container.clearUrlError()
                        showUrlDialog = false
                    },
                ) { Text(tr("cancel")) }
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
    val scope = rememberCoroutineScope()
    val animationJob = remember(job.id) { mutableStateOf<CoroutineJob?>(null) }
    val revealSpring =
        remember {
            spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
            )
        }

    fun settleOffset(target: Float) {
        animationJob.value?.cancel()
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
        if (revealedJobId != job.id && offsetX != 0f) {
            animationJob.value?.cancel()
            animate(
                initialValue = offsetX,
                targetValue = 0f,
                animationSpec = revealSpring,
            ) { value, _ -> offsetX = value }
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
    val statusColor =
        when (job.status) {
            JobStatus.RUNNING -> MaterialTheme.colorScheme.primary
            JobStatus.DONE -> Color(0xFF4CAF50)
            JobStatus.FAILED -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    val preset = container.presets.get(job.presetId)
    val presetName = preset?.meta?.name?.ifEmpty { job.presetId } ?: job.presetId
    val inputFormatLabel =
        if (job.input3dEnum == Input3DFormat.AUTO) {
            I18n.autoInputLabel(lang, job.detected3dEnum)
        } else {
            I18n.cardInputFormatLabel(lang, job.input3dEnum)
        }
    val outputFormatLabel =
        I18n.outputTargetLabel(lang, presetName, job.resolvedOutput3d(preset?.meta?.requiresSbs ?: false))
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.matchParentSize().clip(MaterialTheme.shapes.medium),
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
        Card(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(offsetX.roundToInt(), 0) }
                    .pointerInput(job.id, actionWidthPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val startMs = System.nanoTime() / 1_000_000L
                            val longPressMs = viewConfiguration.longPressTimeoutMillis
                            val touchSlop = viewConfiguration.touchSlop
                            var lastX = down.position.x
                            var dragging = false
                            var longPressed = false
                            var cancelled = false
                            while (true) {
                                val event =
                                    if (!dragging && !longPressed && !cancelled) {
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
                                    if (!dragging && !longPressed && !cancelled) {
                                        longPressed = true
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
                                    } else if (dragging) {
                                        val target = if (offsetX < -actionWidthPx * 0.35f) -actionWidthPx else 0f
                                        settleOffset(target)
                                        currentOnReveal(if (target < -1f) job.id else null)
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
                                if (dragging) {
                                    val dx = change.position.x - lastX
                                    lastX = change.position.x
                                    change.consume()
                                    offsetX = (offsetX + dx).coerceIn(-actionWidthPx, 0f)
                                    continue
                                }
                                val totalDx = change.position.x - down.position.x
                                val totalDy = change.position.y - down.position.y
                                if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) {
                                    dragging = true
                                    lastX = change.position.x
                                    animationJob.value?.cancel()
                                    currentOnReveal(job.id)
                                    change.consume()
                                    offsetX = (offsetX + totalDx).coerceIn(-actionWidthPx, 0f)
                                } else if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx)) {
                                    cancelled = true
                                }
                            }
                        }
                    },
            colors = CardDefaults.cardColors(),
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        if (job.kind == JobKind.REMOTE) Icons.Outlined.Language else Icons.Outlined.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp).size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            job.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    if (job.status == JobStatus.QUEUED ||
                        job.status == JobStatus.FAILED ||
                        job.status == JobStatus.CANCELLED
                    ) {
                        FilledTonalButton(
                            onClick = {
                                container.scope.launch {
                                    container.queueController.startJob(job.id)
                                    ConversionService.start(context)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(2.dp))
                            Text(tr("start"), maxLines = 1)
                        }
                    } else {
                        Text(statusLabel, color = statusColor, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                Text(
                    tr("card_format_chain", inputFormatLabel, outputFormatLabel),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                val tags = ArrayList<String>()
                if (job.demo) tags.add(tr("demo_badge"))
                if (job.interrupted) tags.add(tr("interrupted"))
                if (job.subtitleSource != "none") tags.add("CC")
                if (tags.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 6.dp)) {
                        for (t in tags) InfoTag(t)
                    }
                }
                if (job.status == JobStatus.RUNNING) {
                    LinearProgressIndicator(
                        progress = { job.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
                if (job.status == JobStatus.FAILED) {
                    Text(
                        job.errorMessage?.takeIf { it.isNotBlank() } ?: tr("status_failed"),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else if (job.status == JobStatus.CANCELLED) {
                    Text(
                        tr("status_cancelled"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                when (job.status) {
                    JobStatus.QUEUED, JobStatus.FAILED, JobStatus.CANCELLED -> Unit
                    JobStatus.RUNNING -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { container.queueController.cancelRunning() },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr("cancel"))
                            }
                        }
                    }
                    JobStatus.DONE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalButton(
                                onClick = { showOpenOutput = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr("open"))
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
