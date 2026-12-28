package com.terry2010.retrovid.engine.preset

import com.terry2010.retrovid.model.Preset

/** Port of desktop Preset::validate_path_fields (2026-12-20 audit). */
object PresetValidator {
    fun validatePathFields(preset: Preset): String? {
        val id = preset.meta.id
        if (id.isEmpty()) return "meta.id is empty"
        if (id.length > 64) return "meta.id too long"
        if (id.any { it == '/' || it == '\\' || it.isISOControl() }) return "meta.id contains forbidden characters"

        val ext = preset.container.extension
        if (ext.isEmpty() || ext.length > 8 || !ext.all { it.isLetterOrDigit() && it.code < 128 }) {
            return "container.extension must be 1..8 ASCII alphanumerics"
        }

        val sub = preset.output.subdir
        if (sub.length > 64) return "output.subdir too long"
        if (sub.any { it == '\\' || it == ':' || it.isISOControl() }) return "output.subdir contains forbidden characters"
        if (sub.startsWith("/")) return "output.subdir must be relative"
        for (part in sub.split('/')) {
            if (part.isNotEmpty() && part.all { it == '.' }) return "output.subdir contains dot component"
        }
        return null
    }
}
