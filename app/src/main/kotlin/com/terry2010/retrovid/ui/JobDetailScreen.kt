package com.terry2010.retrovid.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.terry2010.retrovid.AppContainer
import com.terry2010.retrovid.ConversionService
import com.terry2010.retrovid.data.subtitle.StyleMerger
import com.terry2010.retrovid.engine.command.withSourceDimensions
import com.terry2010.retrovid.engine.estimate.OutputNaming
import com.terry2010.retrovid.engine.probe.ProbeParser
import com.terry2010.retrovid.engine.subtitle.SubtitleLabels
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.model.CustomSubtitleStyle
import com.terry2010.retrovid.model.Input3DFormat
import com.terry2010.retrovid.model.Job
import com.terry2010.retrovid.model.JobKind
import com.terry2010.retrovid.model.JobStatus
import com.terry2010.retrovid.model.Output3DFormat
import com.terry2010.retrovid.model.SubtitleSource
import com.terry2010.retrovid.model.SubtitleStyleOverride
import com.terry2010.retrovid.model.allowedOutput3dFormats
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun JobDetailScreen(
    container: AppContainer,
    lang: String,
    jobId: Long,
    onBack: () -> Unit,
    onOpenTest: (Long) -> Unit,
    onPickSubtitle: (Long) -> Unit,
    onManagePresets: () -> Unit,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val jobs by container.queueController.jobs.collectAsState()
    val settings by container.settingsRepo.state.collectAsState()
    val job = jobs.firstOrNull { it.id == jobId }
    if (job == null) {
        Column(modifier = Modifier.fillMaxSize()) {
            AppTopBar(title = tr("detail_title"), backLabel = tr("back"), onBack = onBack)
            Column(modifier = Modifier.padding(16.dp)) {
                Text(tr("error_no_output"))
                Spacer(Modifier.height(8.dp))
                Button(onClick = onBack) { Text(tr("back")) }
            }
        }
        return
    }
    val probe = remember(job.probeJson) { job.probeJson?.let { ProbeParser.parse(it) } }
    val preset = (container.presets.get(job.presetId) ?: container.presets.get("3ds-sbs"))
        ?.let { it.withSourceDimensions(probe) }
    var showNewStyle by remember { mutableStateOf(false) }
    var showOpenOutput by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    var newStyleName by remember { mutableStateOf("") }
    var newStylePrimary by remember { mutableStateOf("&H00FFFFFF") }
    var newStyleOutline by remember { mutableStateOf("&H00000000") }
    var platformSubLoading by remember { mutableStateOf(false) }
    val styleOverride =
        remember(job.subtitleStyleJson) {
            StyleMerger.parseOverride(job.subtitleStyleJson) ?: SubtitleStyleOverride()
        }
    val finalStyle =
        StyleMerger.finalStyle(
            job,
            preset ?: com.terry2010.retrovid.model
                .Preset(),
            settings.customSubtitleStyles,
        )
    val depth = styleOverride.depth ?: 0.0

    fun update(transform: (Job) -> Job) {
        container.scope.launch { container.queueController.updateJob(jobId, transform) }
    }

    fun updateStyle(transform: (SubtitleStyleOverride) -> SubtitleStyleOverride) {
        val cur = StyleMerger.parseOverride(job.subtitleStyleJson) ?: SubtitleStyleOverride()
        update { it.copy(subtitleStyleJson = StyleMerger.encodeOverride(transform(cur))) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(title = job.displayName, backLabel = tr("back"), onBack = onBack)
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            val statusText =
                when (job.status) {
                    JobStatus.QUEUED -> tr("status_queued")
                    JobStatus.RUNNING -> "${tr("status_running")} ${(job.progress * 100).toInt()}%"
                    JobStatus.DONE -> tr("status_done")
                    JobStatus.FAILED -> tr("status_failed")
                    JobStatus.CANCELLED -> tr("status_cancelled")
                }
            val statusTone =
                when (job.status) {
                    JobStatus.FAILED -> MaterialTheme.colorScheme.error
                    JobStatus.DONE -> MaterialTheme.colorScheme.success
                    JobStatus.RUNNING -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(statusTone)
                Spacer(Modifier.width(8.dp))
                Text(
                    statusText,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (job.interrupted) InfoTag(tr("interrupted"))
            }
            if (job.status == JobStatus.RUNNING) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "${(job.progress * 100).toInt()}%",
                        style = MaterialTheme.typography.headlineLarge.tabular,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                    LinearProgressIndicator(
                        progress = { job.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.weight(1f).height(6.dp).clip(CircleShape),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        drawStopIndicator = {},
                    )
                }
            }
            val presetNameForChips = preset?.meta?.name?.ifEmpty { job.presetId } ?: job.presetId
            val inputChipText =
                if (job.input3dEnum == Input3DFormat.AUTO) {
                    I18n.autoInputLabel(lang, job.detected3dEnum)
                } else {
                    I18n.cardInputFormatLabel(lang, job.input3dEnum)
                }
            val outputChipText =
                if (job.input3dEnum == Input3DFormat.AUTO && job.detected3dEnum == null) {
                    tr("detecting")
                } else {
                    I18n.outputTargetLabel(lang, presetNameForChips, job.resolvedOutput3d(preset?.meta?.requiresSbs ?: false))
                }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PropertyChip(inputChipText)
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    contentDescription = tr("card_format_arrow"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                PropertyChip(outputChipText)
                PropertyChip(presetNameForChips)
            }

            SectionTitle(tr("detail_input"))
            Column(modifier = Modifier.fillMaxWidth()) {
                KeyValueRow("File", job.displayName)
                Hairline()
                KeyValueRow("Size", formatBytes(job.sizeBytes))
                Hairline()
                if (probe != null) {
                    KeyValueRow(
                        "Video",
                        "${probe.width}×${probe.height} · ${com.terry2010.retrovid.engine.probe.ProbeSummary.formatFps(
                            probe.fps,
                        )}fps · ${probe.videoCodec} · ${probe.videoPixFmt}",
                    )
                    Hairline()
                    KeyValueRow("Duration", formatDuration(probe.durationSecs))
                    Hairline()
                    KeyValueRow("Audio", "${probe.audioStreams.size} · " + probe.audioStreams.joinToString("; ") { it.label() })
                    Hairline()
                    KeyValueRow("Subtitles", "${probe.subtitleStreams.size} · " + probe.subtitleStreams.joinToString("; ") { it.label() })
                    Hairline()
                } else {
                    KeyValueRow("Probe", if (job.errorCode == "probe_failed") tr("probe_failed") else tr("probe_loading"))
                    Hairline()
                }
                val inputStatusText =
                    when {
                        job.input3dEnum != Input3DFormat.AUTO ->
                            tr("detail_input_manual_status", I18n.cardInputFormatLabel(lang, job.input3dEnum))
                        job.detected3dEnum != null ->
                            tr(
                                "detail_input_auto_status",
                                I18n.cardInputFormatLabel(lang, job.detected3dEnum!!),
                                I18n.detectSourceLabel(lang, job.detectSource),
                            )
                        else -> tr("detail_input_auto_pending_status")
                    }
                KeyValueRow("3D", inputStatusText)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(
                        onClick = {
                            container.scope.launch { container.reprobeJob(jobId) }
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) { Text(tr("probe_refresh")) }
                }
                if (job.kind == JobKind.LOCAL) {
                    Text(
                        tr("stream_local_info"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            SectionTitle(tr("detail_input_format_section"))
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    tr("detail_input_format_help"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                val autoOptionLabel =
                    if (job.detected3dEnum != null) {
                        tr("detail_auto_option", I18n.cardInputFormatLabel(lang, job.detected3dEnum!!))
                    } else {
                        tr("detail_auto_pending_option")
                    }
                val inputOptions =
                    listOf(Input3DFormat.AUTO.key to autoOptionLabel) +
                        Input3DFormat.ALL
                            .filter { it != Input3DFormat.AUTO }
                            .map { it.key to I18n.cardInputFormatLabel(lang, it) }
                DropdownSelect(
                    label = tr("detail_3d_input"),
                    selectedKey = job.input3d,
                    options = inputOptions,
                    onSelect = { key -> update { it.copy(input3d = key) } },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        container.scope.launch { container.redetectInput(jobId) }
                    },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                ) { Text(tr("detail_redetect_auto")) }
            }

            SectionTitle(
                tr("detail_output"),
                action = {
                    TextButton(
                        onClick = onManagePresets,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) { Text(tr("detail_manage_presets")) }
                },
            )
            if (preset != null) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    KeyValueRow("Container", "${preset.container.format.uppercase()} (.${preset.container.extension})")
                    Hairline()
                    KeyValueRow(
                        "Video",
                        "${preset.video.codec} ${preset.video.profile ?: ""}@${preset.video.level ?: ""} · ${preset.video.width}×${preset.video.height} · ${preset.video.fps}fps",
                    )
                    Hairline()
                    KeyValueRow(
                        "Quality",
                        (if (preset.video.crf != null) "CRF/q ${preset.video.crf}" else preset.video.bitrate ?: "-") +
                            (if (preset.video.preset != null) " · ${preset.video.preset}" else ""),
                    )
                    Hairline()
                    KeyValueRow(
                        "Audio",
                        "${preset.audio.codec} ${preset.audio.bitrate} ${preset.audio.sampleRate}Hz ${preset.audio.channels}ch" +
                            if (preset.audio.loudnorm) " · loudnorm" else "",
                    )
                    Hairline()
                    val est = probe?.durationSecs?.let { OutputNaming.estimateOutputSizeBytes(it, preset) }
                    KeyValueRow("Estimate", est?.let { "~${formatBytes(it)}" } ?: "—")
                }

                val presetName = preset.meta.name.ifEmpty { preset.id }
                val allowedOutputs = allowedOutput3dFormats(preset.meta.requiresSbs, preset.id)
                // Keep stale explicit overrides out of presets that do not support them.
                LaunchedEffect(job.id, job.presetId, job.output3d) {
                    if (job.output3dEnum != Output3DFormat.AUTO && job.output3dEnum !in allowedOutputs) {
                        update { it.copy(output3d = Output3DFormat.AUTO.key) }
                    }
                }
                val inputPending = job.input3dEnum == Input3DFormat.AUTO && job.detected3dEnum == null
                val inputStereo = job.isStereoInput()
                val resolvedOut = job.resolvedOutput3d(preset.meta.requiresSbs)
                val selectedOut = allowedOutputs.firstOrNull { it == resolvedOut } ?: allowedOutputs.first()
                val outputTargetText =
                    when {
                        inputPending -> tr("detecting")
                        else -> I18n.outputTargetLabel(lang, presetName, resolvedOut)
                    }
                fun outputOptionLabel(fmt: Output3DFormat): String =
                    if (preset.id == "3d-convert") {
                        if (fmt == Output3DFormat.MONO2D) tr("output_mono2d") else I18n.output3dLabel(lang, fmt)
                    } else {
                        I18n.outputTargetLabel(lang, presetName, fmt)
                    }

                SectionTitle(tr("detail_output_format_section"))
                Column(modifier = Modifier.fillMaxWidth()) {
                    run {
                        Text(
                            tr("detail_output_current", outputTargetText),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (job.output3dEnum == Output3DFormat.AUTO) {
                                tr("detail_output_auto_follow")
                            } else {
                                tr("detail_output_manual")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        when {
                            inputPending -> {
                                Text(tr("detail_output_pending"), style = MaterialTheme.typography.bodySmall)
                            }
                            !inputStereo -> {
                                Text(tr("detail_output_fixed_2d"), style = MaterialTheme.typography.bodySmall)
                            }
                            allowedOutputs.size > 1 -> {
                                DropdownSelect(
                                    label = tr("detail_3d_output"),
                                    selectedKey = selectedOut.key,
                                    options = allowedOutputs.map { it.key to outputOptionLabel(it) },
                                    onSelect = { key -> update { it.copy(output3d = key) } },
                                )
                                Text(
                                    if (preset.id == "3d-convert") {
                                        tr("detail_output_convert_help")
                                    } else {
                                        tr("detail_output_select_help")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                                if (job.output3dEnum != Output3DFormat.AUTO) {
                                    TextButton(
                                        onClick = { update { it.copy(output3d = Output3DFormat.AUTO.key) } },
                                    ) { Text(tr("detail_output_restore_auto")) }
                                }
                            }
                            else -> {
                                Text(tr("detail_output_fixed_by_preset"), style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    tr("detail_output_use_convert"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (inputStereo &&
                            job.resolvedInput3d().isAnaglyph &&
                            resolvedOut in listOf(Output3DFormat.SBS, Output3DFormat.SBS_HALF, Output3DFormat.OU, Output3DFormat.OU_HALF)
                        ) {
                            Text(
                                tr("detail_3d_warning"),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        if (inputStereo && resolvedOut == Output3DFormat.MONO2D) {
                            Text(
                                tr("detail_output_mono_hint"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }

                SectionTitle(tr("detail_audio"))
                val audioOptions =
                    buildList {
                        add("" to tr("audio_default"))
                        probe?.audioStreams?.forEach { add(it.index.toString() to it.label()) }
                    }
                DropdownSelect(
                    label = tr("detail_audio"),
                    selectedKey = job.audioTrackIndex?.toString() ?: "",
                    options = audioOptions,
                    onSelect = { key -> update { it.copy(audioTrackIndex = key.toIntOrNull()) } },
                )

                SectionTitle(tr("detail_subtitles"))
                val source = SubtitleSource.decode(job.subtitleSource)
                val sourceOptions = ArrayList<Pair<String, String>>()
                sourceOptions.add("none" to tr("subtitle_none"))
                probe?.subtitleStreams?.forEach { s ->
                    val label =
                        SubtitleLabels.embeddedLabel(s.language, s.title, s.index) +
                            if (s.isImage) " [${tr("sub_image_warning")}]" else ""
                    sourceOptions.add("embedded:${s.index}" to "Track ${s.index + 1}: $label")
                }
                if (job.kind == JobKind.REMOTE) {
                    sourceOptions.add("platform:" to tr("sub_platform"))
                }
                if (source is SubtitleSource.External) {
                    sourceOptions.add(job.subtitleSource to source.path.substringAfterLast('/'))
                }
                DropdownSelect(
                    label = tr("sub_source"),
                    selectedKey =
                        when (source) {
                            SubtitleSource.None -> "none"
                            is SubtitleSource.Embedded -> "embedded:${source.track}"
                            is SubtitleSource.Platform -> "platform:"
                            is SubtitleSource.External -> job.subtitleSource
                        },
                    options = sourceOptions,
                    onSelect = { key ->
                        when {
                            key == "none" -> update { it.copy(subtitleSource = "none") }
                            key == "platform:" -> {
                                platformSubLoading = true
                                container.scope.launch {
                                    val ok = container.fetchPlatformSubtitles(jobId)
                                    platformSubLoading = false
                                    container.showToast(if (ok) tr("copied") else tr("sub_platform_none"))
                                }
                            }
                            key.startsWith("embedded:") || key.startsWith("external:") -> update { it.copy(subtitleSource = key) }
                        }
                    },
                )
                if (platformSubLoading) Text(tr("sub_platform_loading"), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { onPickSubtitle(jobId) }) { Text(tr("sub_external_file")) }
                }
                val embeddedImage =
                    (source as? SubtitleSource.Embedded)?.let { emb ->
                        probe?.subtitleStreams?.getOrNull(emb.track)?.isImage == true
                    } ?: false
                if (embeddedImage) {
                    Text(tr("sub_image_warning"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (source != SubtitleSource.None) {
                    val presetDefault = preset.subtitle.defaultMode
                    DropdownSelect(
                        label = tr("sub_mode"),
                        selectedKey = job.subtitleMode,
                        options =
                            listOf(
                                "default" to tr("sub_mode_default", presetDefault),
                                "burn" to tr("sub_mode_burn"),
                                "mux" to tr("sub_mode_mux"),
                            ),
                        onSelect = { key -> update { it.copy(subtitleMode = key) } },
                    )
                    NumberStepper(
                        label = tr("sub_size"),
                        value = finalStyle.fontSize.toString(),
                        onMinus = { updateStyle { it.copy(fontSize = (finalStyle.fontSize - 2).coerceAtLeast(8)) } },
                        onPlus = { updateStyle { it.copy(fontSize = (finalStyle.fontSize + 2).coerceAtMost(200)) } },
                    )
                    NumberStepper(
                        label = tr("sub_margin"),
                        value = finalStyle.marginV.toString(),
                        onMinus = { updateStyle { it.copy(marginV = (finalStyle.marginV - 2).coerceAtLeast(0)) } },
                        onPlus = { updateStyle { it.copy(marginV = (finalStyle.marginV + 2).coerceAtMost(400)) } },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("sub_bold"), modifier = Modifier.weight(1f))
                        Switch(checked = finalStyle.bold, onCheckedChange = { checked -> updateStyle { it.copy(bold = checked) } })
                    }
                    ColorField(tr("sub_primary_color"), styleOverride.primaryColor ?: finalStyle.primaryColor) { v ->
                        updateStyle { it.copy(primaryColor = v) }
                    }
                    ColorField(tr("sub_outline_color"), styleOverride.outlineColor ?: finalStyle.outlineColor) { v ->
                        updateStyle { it.copy(outlineColor = v) }
                    }
                    NumberStepper(
                        label = tr("sub_outline"),
                        value = String.format(java.util.Locale.US, "%.1f", finalStyle.outlineWidth),
                        onMinus = { updateStyle { it.copy(outlineWidth = (finalStyle.outlineWidth - 0.5).coerceAtLeast(0.0)) } },
                        onPlus = { updateStyle { it.copy(outlineWidth = (finalStyle.outlineWidth + 0.5).coerceAtMost(10.0)) } },
                    )
                    val styleOpts =
                        listOf("" to tr("detail_manage_presets")) +
                            settings.customSubtitleStyles.map { it.name to it.name }
                    DropdownSelect(
                        label = tr("sub_style_preset"),
                        selectedKey = styleOverride.stylePresetName ?: "",
                        options = styleOpts,
                        onSelect = { name ->
                            updateStyle { it.copy(stylePresetName = name.ifEmpty { null }) }
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showNewStyle = true }) { Text(tr("sub_new_style")) }
                        OutlinedButton(onClick = { update { it.copy(subtitleStyleJson = null) } }) { Text(tr("sub_restore_default")) }
                    }
                    val resolvedOut = job.resolvedOutput3d(preset.meta.requiresSbs)
                    if (resolvedOut in listOf(Output3DFormat.SBS, Output3DFormat.SBS_HALF, Output3DFormat.OU, Output3DFormat.OU_HALF)) {
                        Text(
                            "${tr("sub_depth")}: ${String.format(java.util.Locale.US, "%.1f", depth)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Slider(
                            value = depth.toFloat(),
                            onValueChange = { v -> updateStyle { it.copy(depth = (v * 2).roundToInt() / 2.0) } },
                            valueRange = -8f..8f,
                            steps = 31,
                        )
                        Text(
                            tr("sub_depth_hint"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            val serverStatus by container.serverStatus.collectAsState()
            if (serverStatus.running) {
                SectionTitle(tr("detail_streaming"))
                var playingText by remember { mutableStateOf(tr("live_direct")) }
                LaunchedEffect(serverStatus.running) {
                    while (true) {
                        val s = container.sessionManager.snapshots().filter { it.itemId == jobId }
                        playingText =
                            if (s.isNotEmpty()) {
                                s.joinToString(" · ") {
                                    "${it.device.label}: " +
                                        when {
                                            it.failed -> tr("session_failed")
                                            it.suspended -> tr("session_frozen")
                                            it.done -> tr("session_done")
                                            else -> tr("session_transcoding")
                                        }
                                }
                            } else {
                                tr("live_direct")
                            }
                        kotlinx.coroutines.delay(1000)
                    }
                }
                Text(
                    playingText,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }

            Spacer(Modifier.height(8.dp))
            SectionTitle(tr("detail_title"))
            val working = job.status == JobStatus.RUNNING
            val inputAvailable =
                job.kind != JobKind.LOCAL ||
                    (!job.stagedPath.isNullOrEmpty() && File(job.stagedPath).exists())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !working,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        container.scope.launch {
                            container.queueController.startJob(jobId)
                            ConversionService.start(context)
                        }
                    },
                ) { Text(tr("action_convert")) }
                OutlinedButton(
                    enabled = !working && inputAvailable,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    onClick = {
                        container.scope.launch {
                            container.queueController.enqueueDemo(jobId, 10.0)
                            ConversionService.start(context)
                        }
                    },
                ) { Text(tr("action_test10")) }
            }
            OutlinedButton(
                enabled = !working && inputAvailable,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                onClick = { onOpenTest(jobId) },
            ) { Text(tr("action_test_page")) }
            if (!inputAvailable) {
                Text(
                    tr("detail_input_removed"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                OutlinedButton(
                    enabled = job.outputUri != null,
                    modifier = Modifier.weight(1f),
                    onClick = { showOpenOutput = true },
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("action_open_output"))
                }
                OutlinedButton(
                    enabled = job.outputUri != null,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        job.outputUri?.let { uri ->
                            val shareName = jobOutputName(job)
                            shareUri(context, uri, mimeForName(shareName), shareName)
                        }
                    },
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("share"))
                }
            }
            OutlinedButton(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                onClick = { showRemoveConfirm = true },
            ) {
                Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr("remove"))
            }
            if (job.kind == JobKind.REMOTE) {
                val siteName =
                    when (job.remoteSite?.lowercase()) {
                        "youtube" -> "YouTube"
                        "bilibili" -> "Bilibili"
                        else -> null
                    }
                val openLabel =
                    if (siteName != null) {
                        tr("detail_open_site", siteName)
                    } else {
                        tr("detail_open_source_page")
                    }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        enabled = !job.remotePageUrl.isNullOrBlank(),
                        modifier = Modifier.weight(1f),
                        onClick = { job.remotePageUrl?.let { openBrowser(context, it) } },
                    ) { Text(openLabel) }
                    OutlinedButton(
                        enabled = !job.remotePageUrl.isNullOrBlank(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            job.remotePageUrl?.let { url ->
                                val cm =
                                    context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("url", url))
                                container.showToast(tr("copied"))
                            }
                        },
                    ) { Text(tr("detail_copy_url")) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showRemoveConfirm) {
        ConfirmDialog(
            title = tr("remove"),
            text = tr("remove_confirm_body"),
            confirmLabel = tr("remove"),
            dismissLabel = tr("cancel"),
            onConfirm = {
                showRemoveConfirm = false
                container.scope.launch {
                    container.queueController.removeJob(jobId)
                    onBack()
                }
            },
            onDismiss = { showRemoveConfirm = false },
        )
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

    if (showNewStyle) {
        AlertDialog(
            onDismissRequest = { showNewStyle = false },
            title = { Text(tr("sub_new_style")) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newStyleName,
                        onValueChange = { newStyleName = it },
                        label = { Text(tr("sub_style_name")) },
                        singleLine = true,
                    )
                    ColorField(tr("sub_primary_color"), newStylePrimary) { newStylePrimary = it }
                    ColorField(tr("sub_outline_color"), newStyleOutline) { newStyleOutline = it }
                }
            },
            confirmButton = {
                Button(
                    enabled = newStyleName.isNotBlank(),
                    onClick = {
                        val newStyle = CustomSubtitleStyle(newStyleName.trim(), newStylePrimary.trim(), newStyleOutline.trim())
                        container.scope.launch {
                            container.settingsRepo.update { s ->
                                s.copy(customSubtitleStyles = s.customSubtitleStyles.filter { it.name != newStyle.name } + newStyle)
                            }
                            updateStyle {
                                it.copy(stylePresetName = newStyle.name, primaryColor = null, outlineColor = null)
                            }
                        }
                        showNewStyle = false
                    },
                ) { Text(tr("save")) }
            },
            dismissButton = { TextButton(onClick = { showNewStyle = false }) { Text(tr("cancel")) } },
        )
    }
}
