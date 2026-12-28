package com.terry2010.retrovid.relay

import com.terry2010.retrovid.model.ProxySettings
import com.terry2010.retrovid.model.Settings
import com.terry2010.retrovid.model.Site
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.util.concurrent.TimeUnit

sealed interface ProxyMode {
    /** Follow the system proxy selector. */
    data object Auto : ProxyMode

    /** Explicit direct connection, ignoring any system proxy. */
    data object Direct : ProxyMode

    data class Explicit(
        val type: Proxy.Type,
        val host: String,
        val port: Int,
    ) : ProxyMode
}

object ProxyPolicy {
    fun parse(value: String): ProxyMode {
        val t = value.trim()
        if (t == ProxySettings.DIRECT) return ProxyMode.Direct
        if (t == ProxySettings.AUTO || !ProxySettings.isValid(t)) return ProxyMode.Auto
        val scheme = t.substringBefore("://").lowercase()
        val authority = t.substringAfter("://").substringBefore('/')
        val host = authority.substringBeforeLast(':')
        val port = authority.substringAfterLast(':').toIntOrNull() ?: return ProxyMode.Auto
        val type = if (scheme.startsWith("socks")) Proxy.Type.SOCKS else Proxy.Type.HTTP
        return ProxyMode.Explicit(type, host, port)
    }

    fun forSite(
        settings: Settings,
        site: Site,
    ): ProxyMode =
        when (site) {
            Site.YOUTUBE -> parse(settings.proxyYoutube)
            Site.BILIBILI -> parse(settings.proxyBilibili)
        }

    fun forValue(value: String): ProxyMode = parse(value)

    fun describe(mode: ProxyMode): String =
        when (mode) {
            ProxyMode.Auto -> "auto"
            ProxyMode.Direct -> "direct"
            is ProxyMode.Explicit -> {
                val scheme = if (mode.type == Proxy.Type.SOCKS) "socks5" else "http"
                "$scheme://${mode.host}:${mode.port}"
            }
        }

    /**
     * Build an OkHttp client honouring the tri-state exactly:
     *  - Auto: keep the system ProxySelector (explicitly avoid overriding).
     *  - Direct: proxy(NO_PROXY) — overrides any system proxy.
     *  - Explicit: proxy(HTTP/SOCKS @ host:port).
     */
    fun clientFor(
        mode: ProxyMode,
        base: OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .callTimeout(60, TimeUnit.SECONDS)
                .build(),
    ): OkHttpClient {
        val b = base.newBuilder()
        when (mode) {
            ProxyMode.Auto -> {
                // Keep system/default selector (Android system WiFi proxy).
                ProxySelector.getDefault()?.let { b.proxySelector(it) }
            }
            ProxyMode.Direct -> {
                b.proxy(Proxy.NO_PROXY)
            }
            is ProxyMode.Explicit -> {
                b.proxy(Proxy(mode.type, InetSocketAddress.createUnresolved(mode.host, mode.port)))
            }
        }
        return b.build()
    }
}

/** Shared OkHttp client factory cache keyed by effective mode descriptor. */
class ProxyClientFactory(
    private val base: OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .build(),
) {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, OkHttpClient>()

    fun client(mode: ProxyMode): OkHttpClient {
        val key = ProxyPolicy.describe(mode)
        return cache.getOrPut(key) { ProxyPolicy.clientFor(mode, base) }
    }
}
