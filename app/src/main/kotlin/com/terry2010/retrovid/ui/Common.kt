package com.terry2010.retrovid.ui

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.terry2010.retrovid.OutputShareProvider
import com.terry2010.retrovid.i18n.I18n
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.Button as M3Button
import androidx.compose.material3.OutlinedButton as M3OutlinedButton
import androidx.compose.material3.TextButton as M3TextButton

/**
 * Unslop controls: 6dp rounded corners (not pills), one solid blue primary
 * action, secondary actions as white hairline-outlined buttons.
 */
@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonShape,
    colors: ButtonColors =
        ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    M3Button(
        onClick = onClick,
        modifier = modifier.primaryButtonModifier(shape, enabled),
        enabled = enabled,
        shape = shape,
        colors = colors,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonShape,
    border: BorderStroke? = null,
    colors: ButtonColors =
        ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    M3OutlinedButton(
        onClick = onClick,
        modifier = modifier.glassButtonModifier(shape, enabled),
        enabled = enabled,
        shape = shape,
        border = null,
        colors = colors,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors =
        ButtonDefaults.textButtonColors(
            contentColor = MaterialTheme.colorScheme.accentInk,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        ),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    M3TextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        content = content,
    )
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024.0 && i < units.size - 1) {
        v /= 1024.0
        i++
    }
    return if (i == 0) "$bytes B" else String.format(Locale.US, "%.1f %s", v, units[i])
}

fun formatDuration(secs: Double): String {
    if (!secs.isFinite() || secs <= 0.0) return "--:--"
    val total = secs.toLong()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

fun formatClock(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%02d:%02d".format(total / 60, total % 60)
}

fun formatDate(ms: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerSheet(
    title: String,
    selectedKey: String,
    options: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        if (title.isNotEmpty()) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 24.dp),
        ) {
            for ((key, text) in options) {
                val selected = key == selectedKey
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                            ).clickable {
                                onDismiss()
                                onSelect(key)
                            }.heightIn(min = 48.dp)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.accentInk),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DropdownSelect(
    label: String,
    selectedKey: String,
    options: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = options.firstOrNull { it.first == selectedKey }?.second ?: selectedKey
    val fieldModifier =
        modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 38.dp else 42.dp)
            .glassField(MaterialTheme.shapes.small)
            .clickable(enabled = enabled, role = Role.Button) { expanded = true }
    if (compact) {
        Row(
            modifier = fieldModifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (label.isNotEmpty()) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    currentLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    } else {
        Row(
            modifier = fieldModifier.padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (label.isNotEmpty()) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                currentLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    if (expanded) {
        PickerSheet(
            title = label,
            selectedKey = selectedKey,
            options = options,
            onDismiss = { expanded = false },
            onSelect = onSelect,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OptionChip(
    text: String,
    title: String,
    selectedKey: String,
    options: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        shape = ButtonShape,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.glassField(ButtonShape),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true }
                    .heightIn(min = 24.dp)
                    .padding(horizontal = 4.dp, vertical = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text,
                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 14.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Icons.Default.ArrowDropDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
        }
    }
    if (expanded) {
        PickerSheet(
            title = title,
            selectedKey = selectedKey,
            options = options,
            onDismiss = { expanded = false },
            onSelect = onSelect,
        )
    }
}

/** Shared elevated/outlined surface card used across all RetroVid screens. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    strong: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.glass(MaterialTheme.shapes.large, strong = strong),
        content = { Column(modifier = Modifier.padding(contentPadding), content = content) },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    dismissLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = { Button(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissLabel) } },
    )
}

@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            action?.invoke()
        }
        Spacer(Modifier.height(6.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.hairline)
    }
}

/** Small semantic status glyph: colour lives in a dot, not a full-width band. */
@Composable
fun StatusDot(
    color: Color,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 8.dp,
) {
    Box(modifier = modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape).background(color))
}

/** Quiet inset separator between metadata rows. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier, color = MaterialTheme.colorScheme.hairline)
}

/** Non-interactive property chip used in detail headers. */
@Composable
fun PropertyChip(
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.hairline),
        modifier = modifier,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    backLabel: String = "Back",
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        windowInsets = WindowInsets(0, 0, 0, 0),
        colors =
            TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
                navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                actionIconContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        title = {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = backLabel)
                }
            }
        },
        actions = actions,
    )
}

@Composable
fun InfoTag(text: String) {
    Surface(
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun KeyValueRow(
    key: String,
    value: String,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(
            key,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(90.dp).padding(top = 1.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.tabular,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun NumberStepper(
    label: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onMinus) {
                    Icon(Icons.Default.Remove, contentDescription = "$label -")
                }
                Text(
                    value,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.width(40.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                IconButton(onClick = onPlus) {
                    Icon(Icons.Default.Add, contentDescription = "$label +")
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

/** Recessed field colours for text inputs inside glass cards. */
@Composable
fun glassTextFieldColors(): TextFieldColors {
    val dark = isDarkScheme()
    val container = if (dark) Color(0xFF1B1D1F) else Color(0xFFE9ECEF)
    val edge = if (dark) Color(0xFF34383C) else Color(0xFFCAD1D9)
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = container,
        unfocusedContainerColor = container,
        disabledContainerColor = container,
        focusedBorderColor = MaterialTheme.colorScheme.accentInk,
        unfocusedBorderColor = edge,
        disabledBorderColor = edge.copy(alpha = 0.6f),
        errorBorderColor = MaterialTheme.colorScheme.error,
        cursorColor = MaterialTheme.colorScheme.accentInk,
    )
}

@Composable
fun ColorField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        colors = glassTextFieldColors(),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    )
}

fun resolveShareUri(
    context: Context,
    uriString: String,
): Uri? {
    if (uriString.startsWith("file://")) {
        return try {
            val f = File(Uri.parse(uriString).path ?: return null)
            if (!f.exists()) return null
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
        } catch (e: Exception) {
            null
        }
    }
    return Uri.parse(uriString)
}

fun mimeForName(name: String?): String {
    val ext = name?.substringAfterLast('.', "")?.lowercase() ?: ""
    return when (ext) {
        "mp4" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "txt", "log" -> "text/plain"
        "srt" -> "application/x-subrip"
        "toml" -> "text/plain"
        else -> "*/*"
    }
}

fun openUri(
    context: Context,
    uriString: String,
    mime: String? = null,
    displayName: String? = null,
): Boolean {
    val uri = resolveShareUri(context, uriString) ?: return false
    return try {
        val name = displayName?.takeIf { it.isNotBlank() } ?: queryDisplayName(context, uri) ?: uri.lastPathSegment
        val i =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime ?: mimeForName(name))
                clipData = ClipData.newUri(context.contentResolver, name ?: "video", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        // Never offer RetroVid itself as an external player (it would re-import
        // the output as a new queue item); let the system chooser list installed players.
        val self = arrayOf(ComponentName(context.packageName, "com.terry2010.retrovid.MainActivity"))
        i.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, self)
        val chooser =
            Intent.createChooser(i, null).apply {
                putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, self)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(chooser)
        true
    } catch (e: Exception) {
        false
    }
}

fun queryDisplayName(
    context: Context,
    uri: Uri,
): String? {
    if (uri.scheme != "content") return null
    return try {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx) else null
                } else {
                    null
                }
            }
    } catch (_: Exception) {
        null
    }
}

private fun usableShareName(name: String?): Boolean {
    val n = name?.trim().orEmpty()
    if (n.isEmpty()) return false
    if (n.all { it.isDigit() }) return false
    return true
}

fun jobOutputName(job: com.terry2010.retrovid.model.Job): String? {
    job.outputDisplayName?.takeIf { usableShareName(it) }?.let { return it }
    job.outputRelPath?.substringAfterLast('/')?.takeIf { usableShareName(it) }?.let { return it }
    return null
}

fun shareUri(
    context: Context,
    uriString: String,
    mime: String? = null,
    displayName: String? = null,
): Boolean {
    val target = resolveShareUri(context, uriString) ?: return false
    return try {
        val resolvedMime =
            mime?.takeIf { it.isNotBlank() && it != "*/*" }
                ?: context.contentResolver.getType(target)
                ?: mimeForName(displayName)
        val name =
            listOf(displayName, queryDisplayName(context, target), Uri.parse(uriString).lastPathSegment)
                .firstOrNull { usableShareName(it) && it!!.contains('.') }
                ?: listOf(displayName, queryDisplayName(context, target))
                    .firstOrNull { usableShareName(it) }
                ?: "RetroVid_${System.currentTimeMillis()}.${if (resolvedMime.contains("matroska")) "mkv" else "mp4"}"
        val outUri = OutputShareProvider.uri(context, target, name, resolvedMime)
        val i =
            Intent(Intent.ACTION_SEND).apply {
                type = resolvedMime
                putExtra(Intent.EXTRA_STREAM, outUri)
                putExtra(Intent.EXTRA_SUBJECT, name)
                putExtra(Intent.EXTRA_TITLE, name)
                clipData = ClipData.newUri(context.contentResolver, name, outUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        false
    }
}

fun outputFolderPath(
    context: Context,
    uriString: String,
    relPath: String?,
): String? {
    if (uriString.startsWith("content://media/")) {
        try {
            context.contentResolver
                .query(
                    Uri.parse(uriString),
                    arrayOf(MediaStore.Video.Media.RELATIVE_PATH),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        val p = c.getString(0)?.trim('/')
                        if (!p.isNullOrEmpty()) return p
                    }
                }
        } catch (_: Exception) {
        }
    }
    val rel = relPath?.trim('/') ?: return null
    if (!rel.contains('/')) return null
    return rel.substringBeforeLast('/').trim('/').ifEmpty { null }
}

fun openOutputFolder(
    context: Context,
    uriString: String,
    relPath: String?,
): Boolean {
    val folder = outputFolderPath(context, uriString, relPath) ?: return false
    return try {
        val docUri =
            DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents",
                "primary:$folder",
            )
        val i =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NEW_DOCUMENT or
                        Intent.FLAG_ACTIVITY_MULTIPLE_TASK,
                )
            }
        context.startActivity(i)
        true
    } catch (_: Exception) {
        false
    }
}

@Composable
fun OutputOpenDialog(
    lang: String,
    uriString: String,
    displayName: String?,
    relPath: String?,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val folder = outputFolderPath(context, uriString, relPath)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("action_open_output")) },
        text = { if (!displayName.isNullOrBlank()) Text(displayName) },
        confirmButton = {
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                if (!folder.isNullOrBlank()) {
                    TextButton(
                        onClick = {
                            if (openOutputFolder(context, uriString, relPath)) {
                                onDismiss()
                            } else {
                                onToast(tr("error_no_file_manager"))
                            }
                        },
                    ) { Text(tr("open_folder")) }
                }
                Button(
                    onClick = {
                        if (openUri(context, uriString, mimeForName(displayName), displayName)) {
                            onDismiss()
                        } else {
                            onToast(tr("error_no_video_player"))
                        }
                    },
                ) { Text(tr("play_video")) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("cancel")) } },
    )
}

fun shareText(
    context: Context,
    subject: String,
    text: String,
) {
    try {
        val i =
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        context.startActivity(Intent.createChooser(i, subject).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}

fun openBrowser(
    context: Context,
    url: String,
) {
    try {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
    }
}
