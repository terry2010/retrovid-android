package com.terry2010.retrovid

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.terry2010.retrovid.model.RemoteUrls
import com.terry2010.retrovid.ui.MainUi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container: AppContainer get() = (application as RetroVidApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MainUi(container) }
        if (savedInstanceState == null) {
            handleIntentAsync(intent)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentAsync(intent)
    }

    override fun onDestroy() {
        if (isFinishing) {
            // Exiting the app must stop LAN streaming; it is never left behind
            // for the next app launch.
            StreamServerService.stop(this)
        }
        super.onDestroy()
    }

    private fun handleIntentAsync(intent: Intent?) {
        if (intent == null) return
        lifecycleScope.launch {
            container.ready.first { it }
            handleIntent(intent)
        }
    }

    private suspend fun handleIntent(intent: Intent) {
        try {
            when (intent.action) {
                Intent.ACTION_SEND -> {
                    val type = intent.type ?: ""
                    if (type.startsWith("text/")) {
                        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
                        val url = RemoteUrls.extractFirstUrl(text) ?: return
                        if (RemoteUrls.isAllowed(url)) container.addUrlToQueue(url)
                    } else {
                        val uri = streamUri(intent)
                        if (uri != null) container.importUris(listOf(uri))
                    }
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    val type = intent.type ?: ""
                    if (type.startsWith("video/") || type == "*/*" || type == "application/octet-stream") {
                        val uris = streamUris(intent)
                        if (uris.isNotEmpty()) container.importUris(uris)
                    }
                }
                Intent.ACTION_VIEW -> {
                    val data = intent.data ?: return
                    val type = intent.type ?: contentResolver.getType(data) ?: ""
                    if (type.startsWith("video/")) {
                        container.importUris(listOf(data))
                    } else {
                        val text = data.toString()
                        val url = RemoteUrls.extractFirstUrl(text) ?: return
                        if (RemoteUrls.isAllowed(url)) container.addUrlToQueue(url)
                    }
                }
                else -> Unit
            }
        } catch (_: Exception) {
        }
    }

    private fun streamUri(intent: Intent): Uri? =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    private fun streamUris(intent: Intent): List<Uri> =
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) ?: emptyList()
        }
}
