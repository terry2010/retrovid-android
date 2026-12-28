package com.terry2010.retrovid.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.terry2010.retrovid.AppContainer
import com.terry2010.retrovid.BuildConfig
import com.terry2010.retrovid.UpdateService
import com.terry2010.retrovid.UpdateUiState
import com.terry2010.retrovid.i18n.I18n
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    lang: String,
    onOpenLogs: () -> Unit,
    onManagePresets: () -> Unit,
    onPickPresetFile: () -> Unit,
    onPickFileForDebug: (() -> Unit)? = null,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val settings by container.settingsRepo.state.collectAsState()
    val updateState by container.updateController.state.collectAsState()
    val ffmpegVersion by container.ffmpegVersion.collectAsState()
    var showProxy by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var cacheSize by remember { mutableStateOf(0L) }
    var ytTerms by remember(settings.quickTermsYoutube) { mutableStateOf(settings.quickTermsYoutube.joinToString("\n")) }
    var blTerms by remember(settings.quickTermsBilibili) { mutableStateOf(settings.quickTermsBilibili.joinToString("\n")) }
    var portText by remember(settings.lanPort) { mutableStateOf(settings.lanPort.toString()) }
    var portError by remember { mutableStateOf<String?>(null) }
    var notificationDenied by remember { mutableStateOf(false) }
    var lastCrashCount by remember { mutableStateOf(0) }

    fun applyPort() {
        val p = portText.toIntOrNull()
        if (p == null ||
            !com.terry2010.retrovid.model.Settings
                .validPort(p)
        ) {
            portError = tr("settings_port_invalid")
        } else {
            portError = null
            focusManager.clearFocus()
            container.scope.launch { container.settingsRepo.update { it.copy(lanPort = p) } }
            container.showToast(tr("ok"))
        }
    }

    LaunchedEffect(Unit) {
        cacheSize = container.streamCacheSize()
        lastCrashCount = container.listCrashFiles().size
        if (Build.VERSION.SDK_INT >= 33) {
            notificationDenied =
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        }
    }
    val notifLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationDenied = !granted
            container.scope.launch { container.settingsRepo.update { it.copy(notifPrompted = true) } }
        }
    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        if (notificationDenied) {
            AppCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentPadding = PaddingValues(12.dp)) {
                Text(tr("settings_notifications_denied"), style = MaterialTheme.typography.bodySmall)
                TextButton(
                    onClick = {
                        val perms = if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray()
                        perms.forEach { notifLauncher.launch(it) }
                    },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                ) { Text(tr("settings_retry_notifications")) }
            }
        }
        if (Build.VERSION.SDK_INT <= 28 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) {
            AppCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentPadding = PaddingValues(12.dp)) {
                Text(tr("settings_output_desc"), style = MaterialTheme.typography.bodySmall)
                TextButton(
                    onClick = { storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Text(tr("settings_output"))
                }
            }
        }
        if (lastCrashCount > 0) {
            AppCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), contentPadding = PaddingValues(12.dp)) {
                Text(tr("settings_crash_found"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(
                    onClick = onOpenLogs,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                ) { Text(tr("settings_diagnostics")) }
            }
        }

        SectionTitle(tr("settings_general"))
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            DropdownSelect(
                label = tr("settings_language"),
                selectedKey = settings.language,
                options =
                    listOf(
                        "auto" to tr("lang_auto"),
                        "en" to tr("lang_en"),
                        "zh" to tr("lang_zh"),
                        "ja" to tr("lang_ja"),
                    ),
                onSelect = { v -> container.scope.launch { container.settingsRepo.update { it.copy(language = v) } } },
            )
            Spacer(Modifier.height(10.dp))
            DropdownSelect(
                label = tr("settings_theme"),
                selectedKey = settings.theme,
                options =
                    listOf(
                        "system" to tr("theme_system"),
                        "dark" to tr("theme_dark"),
                        "light" to tr("theme_light"),
                    ),
                onSelect = { v -> container.scope.launch { container.settingsRepo.update { it.copy(theme = v) } } },
            )
        }

        SectionTitle(tr("settings_conversion"))
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            DropdownSelect(
                label = tr("settings_default_preset"),
                selectedKey = settings.defaultPreset,
                options = container.presets.list().map { it.id to (it.meta.name.ifEmpty { it.id }) },
                onSelect = { v -> container.scope.launch { container.settingsRepo.update { it.copy(defaultPreset = v) } } },
            )
            Spacer(Modifier.height(12.dp))
            Text(tr("settings_output"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                tr("settings_output_desc"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onManagePresets,
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) { Text(tr("settings_presets")) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showClearCacheConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(tr("settings_clear_stream_cache", formatBytes(cacheSize)))
            }
        }

        SectionTitle(tr("settings_lan"))
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = portText,
                    onValueChange = { v -> portText = v.filter { it.isDigit() }.take(5) },
                    label = { Text(tr("settings_port")) },
                    singleLine = true,
                    isError = portError != null,
                    shape = MaterialTheme.shapes.small,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { applyPort() }),
                    modifier = Modifier.weight(1f),
                )
                Button(onClick = { applyPort() }, shape = CircleShape) { Text(tr("save")) }
            }
            if (portError != null) {
                Text(
                    portError ?: "",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            Text(
                tr("settings_port_restart_hint"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }

        SectionTitle(tr("settings_online"))
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Text(tr("settings_proxy_youtube") + ": " + settings.proxyYoutube, style = MaterialTheme.typography.bodySmall)
            Text(tr("settings_proxy_bilibili") + ": " + settings.proxyBilibili, style = MaterialTheme.typography.bodySmall)
            Text(
                tr("settings_proxy_hint"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            OutlinedButton(
                onClick = { showProxy = true },
                modifier = Modifier.padding(top = 8.dp),
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) { Text(tr("proxy")) }

            OutlinedTextField(
                value = ytTerms,
                onValueChange = { ytTerms = it },
                label = { Text(tr("settings_quick_terms_youtube")) },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                minLines = 2,
            )
            Button(
                onClick = {
                    container.scope.launch {
                        container.settingsRepo.update {
                            it.copy(quickTermsYoutube = ytTerms.split('\n').map { l -> l.trim() }.filter { l -> l.isNotEmpty() })
                        }
                    }
                },
                shape = CircleShape,
                modifier = Modifier.align(Alignment.End).padding(top = 6.dp),
            ) { Text(tr("save")) }
            OutlinedTextField(
                value = blTerms,
                onValueChange = { blTerms = it },
                label = { Text(tr("settings_quick_terms_bilibili")) },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                minLines = 2,
            )
            Button(
                onClick = {
                    container.scope.launch {
                        container.settingsRepo.update {
                            it.copy(quickTermsBilibili = blTerms.split('\n').map { l -> l.trim() }.filter { l -> l.isNotEmpty() })
                        }
                    }
                },
                shape = CircleShape,
                modifier = Modifier.align(Alignment.End).padding(top = 6.dp),
            ) { Text(tr("save")) }
        }

        SectionTitle(tr("settings_updates"))
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Text(
                tr("settings_version", BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString()),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                tr("settings_last_check", settings.updateLastAttemptDay.ifEmpty { tr("settings_never") }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (settings.updateSkipVersion.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        tr("settings_skip_version", settings.updateSkipVersion),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        container.scope.launch { container.settingsRepo.update { it.copy(updateSkipVersion = "") } }
                    }) { Text(tr("sub_restore_default")) }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                OutlinedButton(
                    enabled = updateState !is UpdateUiState.Checking && updateState !is UpdateUiState.Downloading,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    onClick = {
                        container.scope.launch {
                            updateState.let { }
                            try {
                                container.updateController.checkNow()
                            } finally {
                            }
                            val st = container.updateController.state.value
                            if (st is UpdateUiState.UpToDate) container.showToast(tr("settings_up_to_date"))
                        }
                    },
                ) { Text(tr("settings_check_update")) }
                when (updateState) {
                    is UpdateUiState.Checking -> Text(tr("settings_checking"), style = MaterialTheme.typography.bodySmall)
                    is UpdateUiState.UpToDate -> Text(tr("settings_up_to_date"), style = MaterialTheme.typography.bodySmall)
                    else -> Unit
                }
            }
        }

        SectionTitle(tr("settings_about"))
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Text(
                tr("settings_resolver", "${container.resolver.version().name} ${container.resolver.version().version}"),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                tr("settings_ffmpeg", ffmpegVersion.take(160)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                tr("settings_license"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
            Text(tr("settings_license_text"), style = MaterialTheme.typography.bodySmall)
            TextButton(
                onClick = { openBrowser(context, "https://github.com/terry2010/retrovid-android") },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            ) { Text("github.com/terry2010/retrovid-android") }
            Text(
                tr("settings_privacy"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(tr("settings_privacy_text"), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = {
                    container.scope.launch {
                        container.settingsRepo.resetInstallId()
                        container.showToast(tr("settings_iid_reset"))
                    }
                },
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.padding(top = 8.dp),
            ) { Text(tr("settings_reset_iid")) }
        }

        SectionTitle(tr("settings_diagnostics"))
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenLogs,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) { Text(tr("stream_view_log")) }
                OutlinedButton(
                    onClick = { shareText(context, "RetroVid log", container.appLog.tail(400)) },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) { Text(tr("stream_share_log")) }
            }
        }

        SectionTitle(tr("settings_battery"))
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
            Text(
                tr("settings_battery_text"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(
                onClick = {
                    try {
                        val i =
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(i)
                    } catch (_: Exception) {
                    }
                },
                shape = CircleShape,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.padding(top = 10.dp),
            ) { Text(tr("settings_open_battery_settings")) }
        }

        SectionTitle(tr("settings_exit"))
        OutlinedButton(
            onClick = {
                container.shutdownAll(userExit = true)
                try {
                    (context as? android.app.Activity)?.finishAffinity()
                } catch (_: Exception) {
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            shape = CircleShape,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(tr("settings_exit")) }
        Spacer(Modifier.height(28.dp))
    }

    if (showProxy) ProxyDialog(container, lang, onDismiss = { showProxy = false })
    if (showClearCacheConfirm) {
        ConfirmDialog(
            title = tr("settings_clear_stream_cache", formatBytes(cacheSize)),
            text = tr("stream_stop_confirm"),
            confirmLabel = tr("ok"),
            dismissLabel = tr("cancel"),
            onConfirm = {
                showClearCacheConfirm = false
                container.scope.launch {
                    container.clearStreamCache()
                    cacheSize = container.streamCacheSize()
                    container.showToast(tr("ok"))
                }
            },
            onDismiss = { showClearCacheConfirm = false },
        )
    }
}

@Composable
fun PresetManagerScreen(
    container: AppContainer,
    lang: String,
    onBack: () -> Unit,
    onPickPresetFile: () -> Unit,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    var version by remember { mutableStateOf(0) }
    val list = remember(version) { container.presets.list() }
    var detailId by remember { mutableStateOf<String?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(
            title = tr("settings_presets"),
            backLabel = tr("back"),
            onBack = onBack,
            actions = {
                TextButton(onClick = onPickPresetFile) { Text(tr("settings_preset_import")) }
            },
        )
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            for (p in list) {
                AppCard(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), contentPadding = PaddingValues(14.dp)) {
                    run {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.meta.name.ifEmpty { p.meta.id }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(
                                if (p.isUser) tr("settings_preset_user") else tr("settings_preset_builtin"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            "${p.meta.id} · ${p.container.extension} → ${p.output.subdir}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        if (p.meta.description.isNotBlank()) {
                            Text(
                                p.meta.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                            TextButton(onClick = { detailId = p.id }) { Text(tr("settings_preset_details")) }
                            TextButton(onClick = {
                                val raw = container.presets.rawText(p.id)
                                if (raw != null) {
                                    try {
                                        val exportDir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
                                        val file = java.io.File(exportDir, "${p.id}.toml")
                                        file.writeText(raw)
                                        val uri =
                                            androidx.core.content.FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                file,
                                            )
                                        val i =
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        context.startActivity(Intent.createChooser(i, p.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    } catch (_: Exception) {
                                    }
                                }
                            }) { Text(tr("settings_preset_export")) }
                            if (p.isUser) {
                                TextButton(onClick = { deleteId = p.id }) { Text(tr("settings_preset_delete")) }
                            }
                        }
                    }
                }
            }
        }
    }
    val del = deleteId
    if (del != null) {
        ConfirmDialog(
            title = tr("settings_preset_delete"),
            text = tr("settings_preset_delete_confirm"),
            confirmLabel = tr("remove"),
            dismissLabel = tr("cancel"),
            onConfirm = {
                deleteId = null
                container.presets.deleteUser(del)
                version++
            },
            onDismiss = { deleteId = null },
        )
    }
    val detail = detailId?.let { id -> container.presets.get(id) }
    if (detail != null) {
        AlertDialog(
            onDismissRequest = { detailId = null },
            title = { Text(detail.meta.name.ifEmpty { detail.meta.id }) },
            text = {
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        container.presets.rawText(detail.id) ?: "",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            },
            confirmButton = { Button(onClick = { detailId = null }) { Text(tr("close")) } },
        )
    }
}

@Composable
fun LogsScreen(
    container: AppContainer,
    lang: String,
    onBack: () -> Unit,
) {
    val tr = { key: String -> I18n.translate(lang, key) }
    val context = LocalContext.current
    val lines by container.appLog.lines.collectAsState()
    var crashes by remember { mutableStateOf(container.listCrashFiles()) }
    Column(modifier = Modifier.fillMaxSize()) {
        AppTopBar(
            title = tr("settings_logs_title"),
            backLabel = tr("back"),
            onBack = onBack,
            actions = {
                IconButton(onClick = { shareText(context, "RetroVid log", container.appLog.tail(1000)) }) {
                    Icon(Icons.Default.Share, contentDescription = tr("stream_share_log"))
                }
            },
        )
        Column(modifier = Modifier.weight(1f).padding(12.dp)) {
            if (crashes.isNotEmpty()) {
                Text(tr("settings_crash_logs"), style = MaterialTheme.typography.titleSmall)
                for (f in crashes) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(f.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            val text = runCatching { f.readText() }.getOrNull() ?: ""
                            shareText(context, f.name, text)
                        }) {
                            Icon(Icons.Default.Share, contentDescription = tr("share"))
                        }
                    }
                }
            } else {
                Text(tr("settings_no_crash"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(8.dp))
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(
                    lines.takeLast(800).joinToString("\n"),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

@Composable
fun UpdateDialog(
    container: AppContainer,
    lang: String,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val state by container.updateController.state.collectAsState()
    when (val st = state) {
        is UpdateUiState.Available -> {
            AlertDialog(
                onDismissRequest = { container.updateController.dismiss() },
                title = { Text(tr("update_new_version", st.info.latest, BuildConfig.VERSION_NAME)) },
                text = {
                    Column(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        if (!st.announcement.isNullOrBlank()) {
                            Text(st.announcement, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        if (BuildConfig.SELF_UPDATE) {
                            UpdateService.start(context)
                        } else {
                            container.showToast(tr("update_play_channel"))
                            container.updateController.openReleaseInBrowser(st.info)
                            container.updateController.dismiss()
                        }
                    }) { Text(if (BuildConfig.SELF_UPDATE) tr("upgrade_now") else tr("update_open_browser")) }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = { container.updateController.skipCurrent() }) { Text(tr("skip_version")) }
                        TextButton(onClick = { container.updateController.dismiss() }) { Text(tr("later")) }
                    }
                },
            )
        }
        is UpdateUiState.Downloading -> {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("RetroVid ${container.updateController.activeUpdateInfo?.latest ?: ""}") },
                text = {
                    Column {
                        val pct = if (st.progress >= 0) (st.progress * 100).toInt() else 0
                        Text(tr("update_downloading", pct))
                        LinearProgressIndicator(
                            progress = { if (st.progress >= 0) st.progress else 0f },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { container.updateController.cancelDownload() }) { Text(tr("cancel")) }
                },
            )
        }
        is UpdateUiState.Installing -> {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("RetroVid ${st.info.latest}") },
                text = { Text(tr("update_verifying")) },
                confirmButton = { TextButton(onClick = { container.updateController.cancelDownload() }) { Text(tr("cancel")) } },
            )
        }
        is UpdateUiState.NeedsPermission -> {
            AlertDialog(
                onDismissRequest = { container.updateController.dismiss() },
                title = { Text(tr("update_install_permission_btn")) },
                text = { Text(tr("update_install_permission")) },
                confirmButton = {
                    Button(onClick = { container.updateController.openInstallPermissionSettings() }) {
                        Text(tr("update_install_permission_btn"))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { container.updateController.retryInstall() }) { Text(tr("retry")) }
                },
            )
        }
        is UpdateUiState.Failed -> {
            AlertDialog(
                onDismissRequest = { container.updateController.dismiss() },
                title = { Text(tr("update_failed", "")) },
                text = {
                    Column {
                        if (st.message == "app_store_channel") {
                            Text(tr("update_play_channel"))
                        } else if (st.message.contains("sha256", ignoreCase = true)) {
                            Text(tr("update_sha_mismatch"))
                        } else {
                            Text(st.message)
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = { container.updateController.openReleaseInBrowser(st.info) }) {
                        Text(tr("update_open_browser"))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { container.updateController.retryInstall() }) { Text(tr("retry")) }
                },
            )
        }
        else -> Unit
    }
}
