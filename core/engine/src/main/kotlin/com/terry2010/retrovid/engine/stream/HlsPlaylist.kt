package com.terry2010.retrovid.engine.stream

import com.terry2010.retrovid.model.Constants
import java.io.File
import java.security.MessageDigest
import kotlin.math.ceil
import kotlin.math.min

object HlsPlaylist {
    data class Entry(
        val seq: Int,
        val extinf: String,
        val segLine: String,
    )

    private fun linesNoTrailing(text: String): List<String> {
        val arr = text.split('\n')
        return if (arr.isNotEmpty() && arr.last().isEmpty()) arr.dropLast(1) else arr
    }

    private fun parseEntries(text: String): List<Entry> {
        val out = ArrayList<Entry>()
        var pending: String? = null
        for (line in linesNoTrailing(text)) {
            val l = line.trim()
            if (l.startsWith("#EXTINF")) {
                pending = l
            } else if (l.startsWith("seg")) {
                val p = pending ?: continue
                val num = l.removePrefix("seg").removeSuffix(".ts").toIntOrNull() ?: 0
                out.add(Entry(num, p, l))
                pending = null
            } else if (!l.startsWith("#")) {
                pending = null
            }
        }
        return out
    }

    /** Merge index_part*.m3u8 archives with current index, ordered by seq. */
    fun mergedPlaylist(dir: File): String? {
        val index = File(dir, "index.m3u8")
        val parts =
            dir
                .listFiles()
                ?.mapNotNull { f ->
                    val n = f.name
                    if (n.startsWith("index_part") && n.endsWith(".m3u8")) {
                        n
                            .removePrefix("index_part")
                            .removeSuffix(".m3u8")
                            .toIntOrNull()
                            ?.let { it to f }
                    } else {
                        null
                    }
                }?.sortedBy { it.first } ?: emptyList()
        if (parts.isEmpty()) return if (index.exists()) index.readText() else null
        val cur = if (index.exists()) index.readText() else return null
        val all = ArrayList<Entry>()
        for ((_, p) in parts) {
            runCatching { all.addAll(parseEntries(p.readText())) }
        }
        all.addAll(parseEntries(cur))
        all.sortBy { it.seq }
        val dedup = ArrayList<Entry>()
        var lastSeq = -1
        for (e in all) {
            if (e.seq == lastSeq) continue
            dedup.add(e)
            lastSeq = e.seq
        }
        val firstSeq = dedup.firstOrNull()?.seq
        val entries = StringBuilder()
        for (e in dedup) {
            entries
                .append(e.extinf)
                .append('\n')
                .append(e.segLine)
                .append('\n')
        }
        val out = StringBuilder()
        var inHead = true
        var pendingExtinf = false
        for (line in linesNoTrailing(cur)) {
            if (inHead && line.startsWith("#EXTINF")) inHead = false
            if (inHead && !line.startsWith("seg") && !line.startsWith("#EXT-X-ENDLIST")) {
                if (firstSeq != null && line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                    out.append("#EXT-X-MEDIA-SEQUENCE:").append(firstSeq).append('\n')
                    continue
                }
                out.append(line).append('\n')
            } else {
                pendingExtinf = false
            }
        }
        out.append(entries)
        if (cur.contains("#EXT-X-ENDLIST")) out.append("#EXT-X-ENDLIST\n")
        return out.toString()
    }

    /** Pad the full timeline with placeholder entries so the player sees the whole duration. */
    fun fullWindow(
        text: String,
        totalSecs: Double,
        minSeq: Int,
    ): String {
        if (!totalSecs.isFinite() || totalSecs <= 0.0) return text
        val segSecs = Constants.SEG_SECS_D
        val maxPad = 50000
        val nTotal = min(ceil(totalSecs / segSecs).toLong(), maxPad.toLong()).toInt()
        val entries = sortedMapOf<Int, Pair<String, String>>()
        val head = ArrayList<String>()
        var pendingExtinf: String? = null
        var inHead = true
        for (line in linesNoTrailing(text)) {
            if (inHead) {
                if (line.startsWith("#EXTINF")) {
                    pendingExtinf = line
                    inHead = false
                    continue
                }
                head.add(line)
                continue
            }
            if (pendingExtinf != null && line.startsWith("seg")) {
                val seq = line.removePrefix("seg").removeSuffix(".ts").toIntOrNull()
                if (seq != null) {
                    entries[seq] = pendingExtinf to line
                    pendingExtinf = null
                    continue
                }
            }
            if (line.startsWith("#EXTINF")) {
                pendingExtinf = line
            } else if (!line.startsWith("#")) {
                pendingExtinf = null
            }
        }
        val last = entries.keys.lastOrNull() ?: return text
        val contiguous = (minSeq..last).all { entries.containsKey(it) }
        if (contiguous && last + 1 >= nTotal) return text
        val out = StringBuilder()
        for (line in head) {
            if (line.startsWith("#EXT-X-ENDLIST")) continue
            if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                out.append("#EXT-X-MEDIA-SEQUENCE:").append(minSeq).append('\n')
                continue
            }
            out.append(line).append('\n')
        }
        val emitEnd = maxOf(last, nTotal - 1)
        for (seq in minSeq..emitEnd) {
            val e = entries[seq]
            if (e != null) {
                out
                    .append(e.first)
                    .append('\n')
                    .append(e.second)
                    .append('\n')
                continue
            }
            if (seq >= nTotal) continue
            val dur =
                if (seq == nTotal - 1) {
                    totalSecs - segSecs * (nTotal - 1)
                } else {
                    segSecs
                }
            out.append(String.format(java.util.Locale.US, "#EXTINF:%.6f,\n", dur))
            out.append(String.format(java.util.Locale.US, "seg%05d.ts\n", seq))
        }
        return out.toString()
    }

    /** Turn an event playlist into a VOD-style window (adds ENDLIST, forces VOD type). */
    fun vodify(text: String): String {
        val out = StringBuilder()
        var typeSeen = false
        var endSeen = false
        for (line in linesNoTrailing(text)) {
            if (line.startsWith("#EXT-X-PLAYLIST-TYPE:")) {
                out.append("#EXT-X-PLAYLIST-TYPE:VOD\n")
                typeSeen = true
                continue
            }
            if (line.startsWith("#EXT-X-ENDLIST")) endSeen = true
            out.append(line).append('\n')
        }
        if (!typeSeen) {
            val pos = out.indexOf("\n")
            if (pos >= 0) out.insert(pos + 1, "#EXT-X-PLAYLIST-TYPE:VOD\n")
        }
        if (!endSeen) out.append("#EXT-X-ENDLIST\n")
        return out.toString()
    }

    /** Rewrite playlist to start at startSeg (MEDIA-SEQUENCE=N, keep entries >= N). */
    fun rewritePlaylistText(
        text: String,
        startSeg: Int,
    ): String? {
        val out = StringBuilder()
        var inHead = true
        var pendingExtinf: String? = null
        for (line in linesNoTrailing(text)) {
            if (inHead) {
                if (line.startsWith("#EXT-X-MEDIA-SEQUENCE:")) {
                    out.append("#EXT-X-MEDIA-SEQUENCE:").append(startSeg).append('\n')
                    inHead = false
                } else if (!line.startsWith("#EXTINF") && !line.startsWith("seg")) {
                    out.append(line).append('\n')
                }
                continue
            }
            if (line.startsWith("#EXTINF")) {
                pendingExtinf = line
                continue
            }
            if (line.startsWith("seg")) {
                val num = line.removePrefix("seg").removeSuffix(".ts").toIntOrNull() ?: 0
                if (num >= startSeg) {
                    pendingExtinf?.let { out.append(it).append('\n') }
                    pendingExtinf = null
                    out.append(line).append('\n')
                } else {
                    pendingExtinf = null
                }
                continue
            }
            if (line.startsWith("#")) out.append(line).append('\n')
        }
        return out.toString()
    }

    /** Jump bar points: 8 evenly spaced targets over the timeline, ASCII labels. */
    fun jumpLinks(
        totalSecs: Double?,
        segCount: Int,
    ): List<Pair<String, Int>> {
        val span: Long =
            if (totalSecs != null && totalSecs > 8.0) {
                totalSecs.toLong().coerceAtLeast(0)
            } else {
                if (segCount < 2) return emptyList()
                ((segCount - 1) * Constants.SEG_SECS).toLong()
            }
        val out = ArrayList<Pair<String, Int>>()
        for (i in 0 until 8) {
            val secs = ((span * i) / 7).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val label = "%d:%02d".format(secs / 60, secs % 60)
            if (out.any { it.first == label }) continue
            out.add(label to secs)
        }
        return out
    }

    fun parseSegments(text: String): List<Entry> = parseEntries(text)

    /** Cache key covering all dimensions that affect output content. */
    fun cacheKey(
        version: String = Constants.STREAM_CACHE_VERSION,
        sourceIdentity: String,
        devKey: String,
        tcInputIdentity: String,
        layout: String,
        outMono: Boolean,
        profileSignature: String,
    ): String {
        val payload =
            listOf(
                "retrovid-stream",
                version,
                sourceIdentity,
                devKey,
                tcInputIdentity,
                layout,
                if (outMono) "mono" else "stereo",
                profileSignature,
            ).joinToString("|")
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(payload.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}
