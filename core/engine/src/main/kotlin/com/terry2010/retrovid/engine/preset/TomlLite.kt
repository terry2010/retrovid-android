package com.terry2010.retrovid.engine.preset

/** Minimal strict TOML subset sufficient for RetroVid presets (no reflection, no deps). */
internal object TomlLite {
    sealed interface Value {
        data class Str(
            val value: String,
        ) : Value

        data class IntVal(
            val value: Long,
        ) : Value

        data class FloatVal(
            val value: Double,
        ) : Value

        data class BoolVal(
            val value: Boolean,
        ) : Value

        data class Arr(
            val values: List<Value>,
        ) : Value
    }

    class TomlException(
        message: String,
    ) : Exception(message)

    fun parse(text: String): Map<String, Map<String, Value>> {
        val result = LinkedHashMap<String, LinkedHashMap<String, Value>>()
        var current = ""
        result[current] = LinkedHashMap()
        val src = text.removePrefix("\uFEFF")
        val lines = src.split('\n')
        var i = 0
        while (i < lines.size) {
            var line = lines[i].trimEnd('\r')
            i++
            // Handle multi-line arrays by accumulating until brackets close.
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            if (trimmed.startsWith("[")) {
                if (!trimmed.endsWith("]") || trimmed.startsWith("[[")) {
                    throw TomlException("bad table header at line $i")
                }
                val name = trimmed.substring(1, trimmed.length - 1).trim()
                if (name.isEmpty() || name.any { it == '[' || it == ']' || it == ' ' && false }) {
                    throw TomlException("bad table name at line $i")
                }
                if (!Regex("[A-Za-z0-9_.-]+").matches(name)) {
                    throw TomlException("bad table name '$name'")
                }
                current = name
                result.getOrPut(current) { LinkedHashMap() }
                continue
            }
            val eq = findAssignment(trimmed)
            if (eq < 0) throw TomlException("expected key = value at line $i")
            val key = trimmed.substring(0, eq).trim()
            if (!Regex("[A-Za-z0-9_-]+").matches(key)) throw TomlException("bad key '$key' at line $i")
            var valueText = stripComment(trimmed.substring(eq + 1).trim())
            while (valueText.startsWith("[") && !arrayClosed(valueText)) {
                if (i >= lines.size) throw TomlException("unterminated array for '$key'")
                valueText += " " + stripComment(lines[i].trimEnd('\r').trim())
                i++
            }
            result.getOrPut(current) { LinkedHashMap() }[key] = parseValue(valueText, i)
        }
        return result
    }

    private fun findAssignment(line: String): Int {
        var inStr = false
        var quote = ' '
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inStr) {
                if (c == '\\' && quote == '"') {
                    i += 2
                    continue
                }
                if (c == quote) inStr = false
            } else if (c == '"' || c == '\'') {
                inStr = true
                quote = c
            } else if (c == '=') {
                return i
            }
            i++
        }
        return -1
    }

    private fun stripComment(s: String): String {
        var inStr = false
        var quote = ' '
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (inStr) {
                if (c == '\\' && quote == '"') {
                    i += 2
                    continue
                }
                if (c == quote) inStr = false
            } else if (c == '"' || c == '\'') {
                inStr = true
                quote = c
            } else if (c == '#') {
                return s.substring(0, i).trim()
            }
            i++
        }
        return s.trim()
    }

    private fun arrayClosed(s: String): Boolean {
        var inStr = false
        var quote = ' '
        var depth = 0
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (inStr) {
                if (c == '\\' && quote == '"') {
                    i += 2
                    continue
                }
                if (c == quote) inStr = false
            } else if (c == '"' || c == '\'') {
                inStr = true
                quote = c
            } else if (c == '[') {
                depth++
            } else if (c == ']') {
                depth--
            }
            i++
        }
        return depth <= 0
    }

    private fun parseValue(
        raw: String,
        line: Int,
    ): Value {
        val s = raw.trim()
        if (s.isEmpty()) throw TomlException("empty value at line $line")
        if (s.startsWith("\"\"\"") && s.endsWith("\"\"\"") && s.length >= 6) {
            return Value.Str(s.substring(3, s.length - 3))
        }
        if (s.startsWith("\"") && s.endsWith("\"") && s.length >= 2) {
            return Value.Str(unescapeBasic(s.substring(1, s.length - 1), line))
        }
        if (s.startsWith("'") && s.endsWith("'") && s.length >= 2) {
            return Value.Str(s.substring(1, s.length - 1))
        }
        if (s == "true") return Value.BoolVal(true)
        if (s == "false") return Value.BoolVal(false)
        if (s.startsWith("[")) {
            if (!s.endsWith("]")) throw TomlException("unterminated array at line $line")
            val inner = s.substring(1, s.length - 1).trim()
            if (inner.isEmpty()) return Value.Arr(emptyList())
            val parts = splitTopLevel(inner)
            return Value.Arr(parts.map { parseValue(it, line) })
        }
        val cleaned = s.replace("_", "")
        val intVal = cleaned.toLongOrNull()
        if (intVal != null) return Value.IntVal(intVal)
        val floatVal = cleaned.toDoubleOrNull()
        if (floatVal != null && (cleaned.contains('.') || cleaned.contains('e', true))) {
            return Value.FloatVal(floatVal)
        }
        throw TomlException("invalid value '$s' at line $line")
    }

    private fun splitTopLevel(s: String): List<String> {
        val out = ArrayList<String>()
        var depth = 0
        var inStr = false
        var quote = ' '
        val cur = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (inStr) {
                cur.append(c)
                if (c == '\\' && quote == '"' && i + 1 < s.length) {
                    i++
                    cur.append(s[i])
                } else if (c == quote) {
                    inStr = false
                }
            } else if (c == '"' || c == '\'') {
                inStr = true
                quote = c
                cur.append(c)
            } else if (c == '[') {
                depth++
                cur.append(c)
            } else if (c == ']') {
                depth--
                cur.append(c)
            } else if (c == ',' && depth == 0) {
                out.add(cur.toString().trim())
                cur.clear()
            } else {
                cur.append(c)
            }
            i++
        }
        if (cur.isNotBlank()) out.add(cur.toString().trim())
        return out
    }

    private fun unescapeBasic(
        s: String,
        line: Int,
    ): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '\\') {
                sb.append(c)
                i++
                continue
            }
            if (i + 1 >= s.length) throw TomlException("dangling escape at line $line")
            when (val e = s[i + 1]) {
                'n' -> sb.append('\n')
                't' -> sb.append('\t')
                'r' -> sb.append('\r')
                '"' -> sb.append('"')
                '\\' -> sb.append('\\')
                'b' -> sb.append('\b')
                'f' -> sb.append('\u000C')
                'u' -> {
                    if (i + 6 > s.length) throw TomlException("bad \\u escape at line $line")
                    val code =
                        s.substring(i + 2, i + 6).toIntOrNull(16)
                            ?: throw TomlException("bad \\u escape at line $line")
                    sb.appendCodePoint(code)
                    i += 4
                }
                else -> throw TomlException("unsupported escape \\$e at line $line")
            }
            i += 2
        }
        return sb.toString()
    }
}
