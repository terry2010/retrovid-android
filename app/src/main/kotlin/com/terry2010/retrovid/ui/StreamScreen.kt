package com.terry2010.retrovid.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.terry2010.retrovid.AppContainer
import com.terry2010.retrovid.StreamServerService
import com.terry2010.retrovid.i18n.I18n
import com.terry2010.retrovid.platform.hotspot.HotspotGuidance
import com.terry2010.retrovid.platform.net.IfaceAddress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun streamAddressRoleLabel(
    a: IfaceAddress,
    tr: (String) -> String,
): String =
    when {
        a.isHotspotCandidate -> tr("stream_hotspot_ip")
        a.interfaceName.lowercase().startsWith("wlan") -> tr("stream_wifi_ip")
        else -> tr("stream_other_ip")
    }

/** Next selectable address after [current], wrapping around like the Stream page selector. */
fun nextStreamAddress(
    current: IfaceAddress,
    selectable: List<IfaceAddress>,
): IfaceAddress {
    if (selectable.isEmpty()) return current
    val index = selectable.indexOfFirst { it.ip == current.ip }
    if (index < 0) return selectable.first()
    return selectable[(index + 1) % selectable.size]
}

fun generateQrBitmap(
    text: String,
    sizePx: Int = 640,
): Bitmap? =
    try {
        // Do NOT set CHARACTER_SET=UTF-8: ZXing then emits an ECI segment
        // before the byte-mode payload, which the 2011 3DS camera QR reader
        // cannot decode. URLs are ASCII, so the default ISO-8859-1 byte mode
        // encodes the same characters without ECI.
        val hints =
            mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                // No quiet-zone border inside the bitmap: the UI displays the QR
                // edge-to-edge without extra white margins (user requirement).
                EncodeHintType.MARGIN to 0,
            )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val w = matrix.width
        val h = matrix.height
        val pixels = IntArray(w * h)
        for (y in 0 until h) {
            val offset = y * w
            for (x in 0 until w) {
                pixels[offset + x] = if (matrix.get(x, y)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
            }
        }
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(pixels, 0, w, 0, 0, w, h) }
    } catch (e: Exception) {
        null
    }

@Composable
fun StreamScreen(
    container: AppContainer,
    lang: String,
    onOpenLogs: () -> Unit,
) {
    fun tr(
        key: String,
        vararg args: Any?,
    ): String = I18n.translate(lang, key, *args)
    val context = LocalContext.current
    val qrSizePx =
        with(LocalDensity.current) {
            LocalConfiguration.current.screenWidthDp.dp.roundToPx().coerceAtLeast(256)
        }
    val status by container.serverStatus.collectAsState()
    val settings by container.settingsRepo.state.collectAsState()
    val jobs by container.queueController.jobs.collectAsState()
    var showStopConfirm by remember { mutableStateOf(false) }
    var nowPlaying by remember { mutableStateOf(emptyList<com.terry2010.retrovid.server.SessionSnapshot>()) }

    fun addressRoleLabel(a: IfaceAddress): String = streamAddressRoleLabel(a) { key -> tr(key) }

    LaunchedEffect(Unit) {
        container.refreshAddresses()
        while (true) {
            // Hotspot/Wi-Fi can change while this screen is visible; keep
            // addresses, QR URL and Now Playing in sync every second.
            container.refreshAddresses()
            nowPlaying = container.sessionManager.snapshots()
            delay(1000)
        }
    }

    fun copyText(
        label: String,
        text: String,
    ) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, text))
            container.showToast(tr("copied"))
        } catch (_: Exception) {
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            SectionTitle(tr("stream_server"))
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(
                        color = if (status.running) MaterialTheme.colorScheme.okInk else MaterialTheme.colorScheme.outline,
                        size = 8.dp,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(
                        if (status.running) tr("stream_running") else tr("stream_stopped"),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (status.running) {
                        OutlinedButton(
                            onClick = { showStopConfirm = true },
                            shape = ButtonShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.hairline),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) { Text(tr("stream_stop_server")) }
                    } else {
                        Button(
                            onClick = { StreamServerService.start(context) },
                            shape = ButtonShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        ) { Text(tr("stream_start_server")) }
                    }
                }
                if (status.running) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .clip(ButtonShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(start = 12.dp, end = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            status.primaryUrl ?: "http://…:${status.port}/",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { status.primaryUrl?.let { copyText("url", it) } },
                            enabled = status.primaryUrl != null,
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                contentDescription = tr("stream_copy_address"),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                if (status.error != null) {
                    Text(
                        status.error ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            if (!status.running) {
                Text(
                    tr("stream_start_hint"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
                )
            }
        }

        if (status.running) {
            val selectableAddresses = status.hotspotAddresses + status.wifiAddresses + status.otherAddresses
            if (selectableAddresses.size > 1) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(
                        tr("stream_qr_address"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp, start = 2.dp),
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (a in selectableAddresses) {
                            val selected = status.primaryAddress?.ip == a.ip
                            Surface(
                                shape = ButtonShape,
                                color =
                                    if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                contentColor =
                                    if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                border =
                                    BorderStroke(
                                        1.dp,
                                        if (selected) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                        } else {
                                            MaterialTheme.colorScheme.hairline
                                        },
                                    ),
                                modifier = Modifier.fillMaxWidth().clickable { container.selectAddress(a.ip) },
                            ) {
                                Text(
                                    "${addressRoleLabel(a)} · ${a.ip} (${a.interfaceName})",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
            val primary = status.primaryAddress
            val primaryUrl = status.primaryUrl
            if (primary != null && primaryUrl != null) {
                AddressQrBlock(
                    url = primaryUrl,
                    roleLabel = "${addressRoleLabel(primary)} · ${primary.interfaceName}",
                    contentLabel = tr("stream_qr_content", primaryUrl),
                    qrSizePx = qrSizePx,
                )
            } else {
                Text(
                    tr("stream_no_address"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            SectionTitle(tr("stream_instructions_title"))
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        tr("stream_step1_title"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        tr("stream_step1_desc"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        shape = ButtonShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.hairline),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        onClick = {
                            if (!HotspotGuidance.openHotspotSettings(context)) {
                                container.showToast(tr("hotspot_settings_unavailable"))
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.WifiTethering, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr("hotspot_open_settings"))
                    }
                    if (status.hasVpn) {
                        Text(
                            tr("vpn_warning"),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        tr("stream_step2_title"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        tr("stream_step2_desc"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Column {
                    Text(
                        tr("stream_clients_title"),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        tr("stream_client_3ds"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Hairline(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        tr("stream_client_vita"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Hairline(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        tr("stream_client_psp"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SectionTitle(tr("stream_now_playing", nowPlaying.size))
            if (nowPlaying.isEmpty()) {
                Text(
                    tr("stream_nothing_playing"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                for (s in nowPlaying) {
                    val job = jobs.firstOrNull { it.id == s.itemId }
                    val stateText =
                        when {
                            s.failed -> tr("session_failed")
                            s.suspended -> tr("session_frozen")
                            s.done -> tr("session_done")
                            else -> tr("session_transcoding")
                        }
                    val tone =
                        when {
                            s.failed -> MaterialTheme.colorScheme.badInk
                            s.suspended -> MaterialTheme.colorScheme.neutralInk
                            s.done -> MaterialTheme.colorScheme.okInk
                            else -> MaterialTheme.colorScheme.runInk
                        }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusDot(tone)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                job?.displayName ?: "#${s.itemId}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${s.device.label} · $stateText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            tr("session_last_seg", s.lastRequestSeq),
                            style = MaterialTheme.typography.labelSmall.tabular,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Hairline()
                }
            }

            SectionTitle(tr("stream_diag"))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("stream_diag_toggle"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(
                    checked = settings.diagnosticsEnabled,
                    onCheckedChange = { v -> container.scope.launch { container.setDiagnosticsEnabled(v) } },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                OutlinedButton(
                    onClick = onOpenLogs,
                    shape = ButtonShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.hairline),
                ) { Text(tr("stream_view_log")) }
                OutlinedButton(
                    onClick = { shareText(context, "RetroVid log", container.appLog.tail(400)) },
                    shape = ButtonShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.hairline),
                ) { Text(tr("stream_share_log")) }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (showStopConfirm) {
        ConfirmDialog(
            title = tr("stream_stop_server"),
            text = tr("stream_stop_confirm"),
            confirmLabel = tr("stop"),
            dismissLabel = tr("cancel"),
            onConfirm = {
                showStopConfirm = false
                StreamServerService.stop(context)
            },
            onDismiss = { showStopConfirm = false },
        )
    }
}

@Composable
private fun AddressQrBlock(
    url: String,
    roleLabel: String,
    contentLabel: String,
    qrSizePx: Int,
) {
    val qr = remember(url, qrSizePx) { generateQrBitmap(url, qrSizePx) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        AppCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
            if (qr != null) {
                Image(
                    bitmap = qr.asImageBitmap(),
                    contentDescription = contentLabel,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
            }
            Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(roleLabel, style = MaterialTheme.typography.titleMedium)
                Text(
                    contentLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}
