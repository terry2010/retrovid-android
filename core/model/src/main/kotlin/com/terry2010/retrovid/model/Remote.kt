package com.terry2010.retrovid.model

import kotlinx.serialization.Serializable

@Serializable
enum class Site(
    val key: String,
) {
    YOUTUBE("youtube"),
    BILIBILI("bilibili"),
    ;

    companion object {
        fun fromKey(key: String?): Site? = entries.firstOrNull { it.key == key?.lowercase() }
    }
}

@Serializable
data class RemoteEntry(
    val site: Site,
    val vid: String,
    val url: String,
    val title: String,
    val durationSecs: Long = 0,
    val uploader: String = "",
)

@Serializable
data class RemoteVideo(
    val entry: RemoteEntry,
    val videoUrl: String,
    val audioUrl: String? = null,
    val headers: List<List<String>> = emptyList(),
    val fps: Double = 0.0,
    val width: Long = 0,
    val height: Long = 0,
) {
    fun headerPairs(): List<Pair<String, String>> = headers.mapNotNull { if (it.size >= 2) it[0] to it[1] else null }

    companion object {
        fun pairsToLists(pairs: List<Pair<String, String>>): List<List<String>> = pairs.map { listOf(it.first, it.second) }
    }
}

enum class RemoteErrorKind(
    val code: String,
) {
    VIDEO_UNAVAILABLE("video_unavailable"),
    REGION_OR_AGE("region_or_age"),
    VERIFICATION_REQUIRED("verification_required"),
    NETWORK("network"),
}

class RemoteException(
    val kind: RemoteErrorKind,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** Host whitelist for page URLs (never trust suffix matching). */
object RemoteUrls {
    private val youtubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be", "www.youtu.be")
    private val bilibiliHosts = setOf("bilibili.com", "www.bilibili.com", "m.bilibili.com", "b23.tv")

    fun looksLikeUrl(text: String): Boolean {
        val t = text.trim()
        return t.startsWith("http://") || t.startsWith("https://")
    }

    private val urlRegex = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
    private val bareHostRegex =
        Regex(
            """(?<![A-Za-z0-9.-])((?:www\.|m\.)?(?:youtube\.com|youtu\.be|bilibili\.com|b23\.tv)/[^\s<>"'`]+)""",
            RegexOption.IGNORE_CASE,
        )

    /**
     * Extract the first supported-looking URL from arbitrary shared text such as
     * "【title】 https://b23.tv/HU9UMMy" or a YouTube share blurb. Trailing
     * punctuation from prose (Chinese/ASCII brackets, commas, periods) is trimmed.
     */
    fun extractFirstUrl(text: String): String? {
        if (text.isBlank()) return null
        val m = urlRegex.find(text)
        if (m != null) return trimUrlTail(m.value).takeIf { it.isNotEmpty() }
        val bare = bareHostRegex.find(text) ?: return null
        return ("https://" + trimUrlTail(bare.groupValues[1])).takeIf { it.length > "https://".length }
    }

    private fun trimUrlTail(url: String): String {
        val cjkBreaks = "，。；：！？、）】》」』"
        val cut = url.indexOfFirst { it in cjkBreaks }
        val base = if (cut >= 0) url.substring(0, cut) else url
        return base.trimEnd(')', ']', '}', '>', '"', '\'', ',', '.', ';', ':', '!', '?')
    }

    fun siteOf(rawUrl: String): Site? {
        val host = hostOf(rawUrl) ?: return null
        return when (host) {
            in youtubeHosts -> Site.YOUTUBE
            in bilibiliHosts -> Site.BILIBILI
            else -> null
        }
    }

    fun isAllowed(rawUrl: String): Boolean = siteOf(rawUrl) != null

    /** Extract a YouTube/Bilibili video URL from arbitrary clipboard/share text. */
    fun extractSupportedVideoUrl(text: String): String? {
        val url = extractFirstUrl(text) ?: return null
        val site = siteOf(url) ?: return null
        return if (extractVid(url, site) != null) url else null
    }

    fun hostOf(rawUrl: String): String? {
        val t = rawUrl.trim()
        val schemeEnd = t.indexOf("://")
        if (schemeEnd < 0) return null
        val scheme = t.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return null
        var rest = t.substring(schemeEnd + 3)
        val slash = rest.indexOf('/')
        if (slash >= 0) rest = rest.substring(0, slash)
        val q = rest.indexOf('?')
        if (q >= 0) rest = rest.substring(0, q)
        val hash = rest.indexOf('#')
        if (hash >= 0) rest = rest.substring(0, hash)
        val at = rest.lastIndexOf('@')
        if (at >= 0) rest = rest.substring(at + 1)
        // Strip port; reject malformed bracketed IPv6 (not whitelisted anyway).
        val host =
            if (rest.startsWith("[")) {
                val close = rest.indexOf(']')
                if (close < 0) return null
                rest.substring(0, close + 1)
            } else {
                rest.substringBefore(':')
            }
        return host.lowercase().ifEmpty { null }
    }

    fun extractVid(
        url: String,
        site: Site,
    ): String? {
        val clean = url.trim()
        return when (site) {
            Site.YOUTUBE -> {
                val patterns =
                    listOf(
                        Regex("""[?&]v=([A-Za-z0-9_-]{6,})"""),
                        Regex("""youtu\.be/([A-Za-z0-9_-]{6,})"""),
                        Regex("""/(?:shorts|embed|live)/([A-Za-z0-9_-]{6,})"""),
                    )
                patterns.firstNotNullOfOrNull { it.find(clean)?.groupValues?.get(1) }
            }
            Site.BILIBILI -> {
                val bv = Regex("""/(BV[0-9A-Za-z]{6,})""").find(clean)?.groupValues?.get(1)
                val av =
                    Regex("""/av(\d+)""")
                        .find(clean)
                        ?.groupValues
                        ?.get(1)
                        ?.let { "av$it" }
                bv ?: av ?: clean.substringAfter("b23.tv/", "").takeIf { it.isNotEmpty() }
            }
        }
    }
}

/** Proxy tri-state per site: auto (system), direct (NO_PROXY), or explicit URL. */
object ProxySettings {
    const val AUTO = "auto"
    const val DIRECT = "direct"

    fun isValid(value: String): Boolean {
        val t = value.trim()
        if (t == AUTO || t == DIRECT) return true
        if (!(t.startsWith("http://") || t.startsWith("https://") || t.startsWith("socks"))) return false
        val authority = t.substringAfter("://").substringBefore('/')
        if (authority.isEmpty()) return false
        if (!authority.contains(':')) return false
        val port = authority.substringAfterLast(':').toIntOrNull()
        return port != null && port in 1..65535 && authority.substringBefore(':').isNotEmpty()
    }

    fun isExplicitUrl(value: String): Boolean = value != AUTO && value != DIRECT
}
