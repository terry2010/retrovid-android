package com.terry2010.retrovid.update

object Announcement {
    /**
     * Markdown → plain text normalisation, ported from desktop
     * scripts/extract_announcement.py::md_to_plain. Inline code is protected first;
     * links become "text (url)"; emphasis markers are stripped (underscore rules
     * require non-word boundaries so snake_case identifiers survive).
     */
    fun mdToPlain(input: String): String {
        var text = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL).replace(input, "")
        val codes = ArrayList<String>()
        fun protect(match: MatchResult): String {
            codes.add(match.groupValues[1])
            return "\u0000C${codes.size - 1}\u0000"
        }
        text = Regex("``([^`]+?)``").replace(text) { protect(it) }
        text = Regex("`([^`\\n]+?)`").replace(text) { protect(it) }
        text = Regex("!\\[([^\\]]*)\\]\\([^)\\s]+\\)").replace(text) { it.groupValues[1] }
        text = Regex("\\[([^\\]]+)\\]\\(([^)\\s]+)\\)").replace(text) { m ->
            val t = m.groupValues[1]
            val u = m.groupValues[2]
            if (t == u) t else "$t ($u)"
        }
        text = Regex("\\*\\*\\*([^*]+?)\\*\\*\\*").replace(text) { it.groupValues[1] }
        text = Regex("\\*\\*([^*]+?)\\*\\*").replace(text) { it.groupValues[1] }
        text = Regex("(?<![\\w])__([^_]+?)__(?![\\w])").replace(text) { it.groupValues[1] }
        text = Regex("(?<![\\w*])\\*([^*\\n]+?)\\*(?![\\w*])").replace(text) { it.groupValues[1] }
        text = Regex("(?<![\\w])_([^_\\n]+?)_(?![\\w])").replace(text) { it.groupValues[1] }
        text = Regex("~~([^~]+?)~~").replace(text) { it.groupValues[1] }
        val lines = text.split('\n').map { ln ->
            var l = Regex("^\\s{0,3}#{1,6}\\s+").replace(ln, "")
            l = Regex("^\\s{0,3}>\\s?").replace(l, "")
            l
        }
        text = lines.joinToString("\n")
        text = Regex("\u0000C(\\d+)\u0000").replace(text) { m ->
            codes[m.groupValues[1].toInt()]
        }
        return text
    }

    /** Extract announcement blocks from release notes markdown (three languages). */
    fun extractAnnouncements(markdown: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (lang in listOf("en", "zh", "ja")) {
            val re = Regex(
                "<!--\\s*announcement:$lang:start\\s*-->(.*?)<!--\\s*announcement:$lang:end\\s*-->",
                RegexOption.DOT_MATCHES_ALL,
            )
            val m = re.find(markdown) ?: continue
            val body = mdToPlain(m.groupValues[1].trim())
            if (body.isNotEmpty()) out[lang] = body
        }
        return out
    }

    /** Parse the legacy packed notes format ("[[en]]...\n[[zh]]...\n[[ja]]..."). */
    fun parsePackedNotes(notes: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val parts = Regex("^\\[\\[([a-z]{2})]]\\s*$", RegexOption.MULTILINE).findAll(notes).toList()
        if (parts.isEmpty()) return out
        for ((i, m) in parts.withIndex()) {
            val lang = m.groupValues[1]
            val start = m.range.last + 1
            val end = if (i + 1 < parts.size) parts[i + 1].range.first else notes.length
            out[lang] = notes.substring(start, end).trim()
        }
        return out
    }
}
