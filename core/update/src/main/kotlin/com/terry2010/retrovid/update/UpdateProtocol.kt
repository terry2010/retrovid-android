package com.terry2010.retrovid.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class UpdateInfo(
    val latest: String,
    val url: String? = null,
    val notes: String? = null,
    val assets: List<Pair<String, String>> = emptyList(),
    val notesI18n: List<Pair<String, String>> = emptyList(),
)

object UpdateProtocol {
    const val REPORT_KEY =
        "7d3a91f4c8e2b650a1d9f3c7e4b2861fa5c0d8e3b7a492f6c1e5d0b3a8f7c2e694"
    const val ENDPOINT = "https://api-site.zhuikan.com/retrovid/android/v1/check"
    const val PKG = "retrovid"
    const val RESPONSE_CAP = 16 * 1024
    const val OS = "android"
    const val ARCH = "arm64"
    const val TIMEOUT_SECS = 10L

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun compareSemver(a: String, b: String): Int? {
        data class Parsed(val nums: List<Int>, val pre: String)
        fun parse(v: String): Parsed? {
            val t = v.trim().removePrefix("v")
            if (t.isEmpty()) return null
            val dash = t.indexOf('-')
            val core = if (dash >= 0) t.substring(0, dash) else t
            val pre = if (dash >= 0) t.substring(dash + 1) else ""
            val parts = core.split('.')
            if (parts.isEmpty() || parts.size > 8) return null
            val nums = ArrayList<Int>(parts.size)
            for (part in parts) {
                if (part.isEmpty()) return null
                val n = part.toIntOrNull() ?: return null
                if (n < 0) return null
                nums.add(n)
            }
            return Parsed(nums, pre)
        }
        val pa = parse(a) ?: return null
        val pb = parse(b) ?: return null
        val width = maxOf(pa.nums.size, pb.nums.size)
        for (i in 0 until width) {
            val x = pa.nums.getOrElse(i) { 0 }
            val y = pb.nums.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        if (pa.pre == pb.pre) return 0
        if (pa.pre.isEmpty()) return 1
        if (pb.pre.isEmpty()) return -1
        return pa.pre.compareTo(pb.pre)
    }

    fun reportSig(iid: String, day: String, version: String, os: String, arch: String, pkg: String = PKG): String {
        val canon = "rv1|$iid|$day|$pkg|$version|$os|$arch"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(REPORT_KEY.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(canon.toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "rv1.$hex"
    }

    /** UTC day string YYYY-MM-DD (civil-from-days, no timezone database needed). */
    fun utcDay(tsSecs: Long): String {
        val days = Math.floorDiv(tsSecs, 86400L)
        val z = days + 719468L
        val era = (if (z >= 0) z else z - 146096L) / 146097L
        val doe = (z - era * 146097L).toULong()
        val yoe = (doe - doe / 1460u - doe / 36524u + doe / 146096u) / 365u
        val y = yoe.toLong() + era * 400L
        val doy = doe - (365u * yoe + yoe / 4u - yoe / 100u)
        val mp = (5u * doy + 2u) / 153u
        val d = doy - (153u * mp + 2u) / 5u + 1u
        val m = if (mp < 10u) mp + 3u else mp - 9u
        val year = if (m <= 2u) y + 1 else y
        return "%04d-%02d-%02d".format(year, m.toInt(), d.toInt())
    }

    fun urlEncoded(s: String): String {
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            if ((c in 'A'.code..'Z'.code) || (c in 'a'.code..'z'.code) || (c in '0'.code..'9'.code) ||
                c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
            ) {
                sb.append(c.toChar())
            } else {
                sb.append("%%%02X".format(c))
            }
        }
        return sb.toString()
    }

    fun releasePageMatchesVersion(url: String, latest: String): Boolean {
        // Android releases live in the sibling repo (retrovid-android), never
        // the desktop repo; dedicated Android endpoint must point here.
        val base = "https://github.com/terry2010/retrovid-android/releases/tag/"
        return url == "$base$latest" || url == "${base}v$latest"
    }

    fun sanitize(rawJson: String): UpdateInfo? {
        val root = try {
            json.parseToJsonElement(rawJson) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return null
        fun str(key: String): String? = (root[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        val latest = str("latest") ?: return null
        if (latest.isEmpty() || latest.length > 32 || !latest[0].isDigit()) return null
        if (!latest.all { it.isLetterOrDigit() && it.code < 128 || it == '.' || it == '-' }) return null
        val rawUrl = str("url")
        val url = rawUrl?.takeIf { releasePageMatchesVersion(it, latest) }
        val notes = str("notes")?.take(4000)
        val assets = ArrayList<Pair<String, String>>()
        val assetsObj = root["assets"] as? JsonObject
        if (assetsObj != null) {
            for ((name, value) in assetsObj.entries.take(16)) {
                val hash = (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: continue
                val nameOk = name.isNotEmpty() && name.length <= 128 &&
                    name.all { it.isLetterOrDigit() && it.code < 128 || it == '.' || it == '-' || it == '_' }
                val hashOk = hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' }
                if (nameOk && hashOk) assets.add(name to hash)
            }
        }
        val notesI18n = ArrayList<Pair<String, String>>()
        val notesObj = root["notes_i18n"] as? JsonObject
        if (notesObj != null) {
            for ((lang, value) in notesObj.entries.take(8)) {
                val body = (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: continue
                val langOk = lang.length == 2 && lang.all { it in 'a'..'z' }
                if (langOk && body.isNotEmpty()) notesI18n.add(lang to body.take(1600))
            }
        }
        return UpdateInfo(latest, url, notes, assets, notesI18n)
    }

    fun pickAnnouncement(info: UpdateInfo, lang: String): String? {
        fun pick(want: String): String? = info.notesI18n.firstOrNull { it.first == want }?.second
        val i18n = pick(lang) ?: pick("en") ?: info.notesI18n.firstOrNull()?.second
        if (!i18n.isNullOrEmpty()) return i18n
        val legacy = info.notes
        return if (!legacy.isNullOrEmpty()) legacy else null
    }

    fun buildCheckUrl(
        endpoint: String,
        version: String,
        lang: String,
        iid: String,
        day: String,
    ): String {
        val sig = reportSig(iid, day, version, OS, ARCH)
        return "$endpoint?pkg=$PKG&version=${urlEncoded(version)}&os=$OS&arch=$ARCH" +
            "&lang=${urlEncoded(lang)}&iid=${urlEncoded(iid)}&d=${urlEncoded(day)}&t=$sig"
    }

    fun checkOnce(
        version: String,
        lang: String,
        iid: String,
        day: String,
        endpoint: String = ENDPOINT,
        client: OkHttpClient = defaultClient(),
    ): UpdateInfo? {
        val url = buildCheckUrl(endpoint, version, lang, iid, day)
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "$PKG/$version")
            .get()
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (resp.code != 200) return null
                val body = resp.body ?: return null
                val declared = body.contentLength()
                if (declared > RESPONSE_CAP.toLong()) return null
                val bytes =
                    try {
                        body.byteStream().use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(4096)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                if (out.size() + n > RESPONSE_CAP) return null
                                out.write(buf, 0, n)
                            }
                            out.toByteArray()
                        }
                    } catch (_: Exception) {
                        return null
                    }
                sanitize(bytes.toString(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            null
        }
    }

    fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECS, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_SECS, TimeUnit.SECONDS)
        .build()

    fun currentUtcDay(): String =
        Instant.now().atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_LOCAL_DATE)

    internal fun jsonObject(text: String): JsonObject? =
        try {
            json.parseToJsonElement(text).jsonObject
        } catch (e: Exception) {
            null
        }
}
