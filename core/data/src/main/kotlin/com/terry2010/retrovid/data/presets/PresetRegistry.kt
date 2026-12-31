package com.terry2010.retrovid.data.presets

import com.terry2010.retrovid.engine.preset.PresetToml
import com.terry2010.retrovid.model.Constants
import com.terry2010.retrovid.model.Preset
import com.terry2010.retrovid.model.PresetLoadResult
import java.io.File

/**
 * Built-in presets come from assets (desktop TOML verbatim); user presets live
 * in filesDir/presets/<id>.toml and override same-id built-ins.
 */
class PresetRegistry(
    private val userDir: File,
) {
    private val builtIns = LinkedHashMap<String, Preset>()
    private val builtInRaw = LinkedHashMap<String, String>()
    private val userPresets = LinkedHashMap<String, Preset>()
    val warnings = ArrayList<String>()

    fun loadBuiltIns(texts: List<Pair<String, String>>) {
        builtIns.clear()
        builtInRaw.clear()
        warnings.clear()
        for ((name, text) in texts) {
            when (val r = PresetToml.parse(text)) {
                is PresetLoadResult.Ok -> {
                    builtIns[r.preset.id] = r.preset
                    builtInRaw[r.preset.id] = text
                }
                is PresetLoadResult.Err -> warnings.add("$name: ${r.reason}")
            }
        }
    }

    fun loadUser() {
        userPresets.clear()
        userDir.mkdirs()
        val files =
            userDir
                .listFiles { f -> f.isFile && f.name.endsWith(".toml") }
                ?.sortedBy { it.name } ?: emptyList()
        for (f in files.take(512)) {
            if (f.length() > Constants.MAX_PRESET_FILE_BYTES) {
                warnings.add("${f.name}: preset too large")
                continue
            }
            val text =
                try {
                    f.readText(Charsets.UTF_8).removePrefix("\uFEFF")
                } catch (e: Exception) {
                    warnings.add("${f.name}: ${e.message}")
                    continue
                }
            when (val r = PresetToml.parse(text)) {
                is PresetLoadResult.Ok -> userPresets[r.preset.id] = r.preset.copy(isUser = true, sourcePath = f.absolutePath)
                is PresetLoadResult.Err -> warnings.add("${f.name}: ${r.reason}")
            }
        }
    }

    fun list(): List<Preset> {
        val out = LinkedHashMap<String, Preset>()
        for ((id, p) in builtIns) out[id] = p
        for ((id, p) in userPresets) out[id] = p
        return out.values.toList()
    }

    fun get(id: String): Preset? = userPresets[id] ?: builtIns[id]

    fun isUserPreset(id: String): Boolean = userPresets.containsKey(id)

    /** Import TOML text: validates path fields, writes <id>.toml, returns parsed preset. */
    fun importToml(
        text: String,
        replaceExisting: Boolean = true,
    ): PresetLoadResult {
        val clean = text.removePrefix("\uFEFF")
        if (clean.toByteArray(Charsets.UTF_8).size > Constants.MAX_PRESET_FILE_BYTES) {
            return PresetLoadResult.Err("preset too large")
        }
        return when (val r = PresetToml.parse(clean)) {
            is PresetLoadResult.Err -> r
            is PresetLoadResult.Ok -> {
                val id = r.preset.meta.id
                if (!replaceExisting && (userPresets.containsKey(id) || builtIns.containsKey(id))) {
                    return PresetLoadResult.Err("preset already exists: $id")
                }
                userDir.mkdirs()
                val target = File(userDir, "$id.toml")
                val tmp = File(userDir, "$id.toml.tmp")
                try {
                    tmp.writeText(clean, Charsets.UTF_8)
                    if (target.exists()) target.delete()
                    if (!tmp.renameTo(target)) {
                        target.writeText(clean, Charsets.UTF_8)
                        tmp.delete()
                    }
                } catch (e: Exception) {
                    tmp.delete()
                    return PresetLoadResult.Err("cannot write preset: ${e.message}")
                }
                val stored = r.preset.copy(isUser = true, sourcePath = target.absolutePath)
                userPresets[id] = stored
                PresetLoadResult.Ok(stored)
            }
        }
    }

    fun deleteUser(id: String): Boolean {
        val p = userPresets.remove(id) ?: return false
        val f = File(userDir, "$id.toml")
        if (f.exists()) f.delete()
        p.sourcePath?.let { File(it).takeIf { it.parentFile == userDir }?.delete() }
        return true
    }

    fun rawText(id: String): String? {
        val user = userPresets[id]
        if (user != null) {
            val f = File(userDir, "$id.toml")
            if (f.exists() && f.length() <= Constants.MAX_PRESET_FILE_BYTES) return f.readText(Charsets.UTF_8)
        }
        return builtInRaw[id]
    }
}
