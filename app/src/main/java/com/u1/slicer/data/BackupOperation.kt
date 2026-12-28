package com.u1.slicer.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream

internal class RestorePlan private constructor(
    val data: SettingsBackup.BackupData,
    private val links: Map<Pair<String, Int>, String>,
) {
    val summary = buildList {
        if (data.sliceConfig != null) add("Replace slicing defaults")
        if (data.slicingOverrides != null) add("Replace slicing overrides")
        data.printersConfig?.let { add("Replace all printers with " + it.printers.size + " and clear their credentials") }
        data.processProfilesConfig?.let { add("Replace all process profiles with " + it.profiles.size) }
        data.filamentProfiles?.takeIf { it.isNotEmpty() }?.let {
            add("Merge " + it.size + " filaments by name, keeping existing matches")
        }
    }.joinToString("\n")

    suspend fun mergeFilaments(
        existing: List<FilamentProfile>,
        insert: suspend (FilamentProfile) -> Long,
    ): PrintersConfig? {
        val ids = existing.associate { it.name to it.id }.toMutableMap()
        for (profile in data.filamentProfiles.orEmpty()) {
            if (profile.name !in ids) ids[profile.name] = insert(profile)
        }
        val config = data.printersConfig ?: return null
        return config.copy(printers = config.printers.map { printer ->
            printer.copy(extruderPresets = printer.extruderPresets.map { preset ->
                // IDs from another database can point at unrelated materials.
                preset.copy(filamentProfileId = links[printer.id to preset.index]?.let(ids::get))
            })
        })
    }

    companion object {
        fun parse(json: String): RestorePlan {
            val tokens = org.json.JSONTokener(json)
            val root = JSONObject(tokens)
            require(tokens.nextClean() == 0.toChar())
            SettingsBackup.stripConnectionSecrets(root)
            SettingsBackup.validateSettings(root)
            for (key in listOf("printers", "filamentProfiles", "processProfiles", "extruderPresets")) {
                if (root.has(key)) root.getJSONArray(key)
            }
            require(root.has("printers") == root.has("activePrinterId"))
            val data = SettingsBackup.import(root.toString())
            val filaments = data.filamentProfiles.orEmpty()
            require(filaments.all { it.name.isNotBlank() })
            require(filaments.distinctBy { it.name }.size == filaments.size)
            data.processProfilesConfig?.let {
                require(it.profiles.size == root.getJSONArray("processProfiles").length())
                require(it.profiles.distinctBy { p -> p.id }.size == it.profiles.size)
                require(it.activeId == null || it.active != null)
            }
            val links = mutableMapOf<Pair<String, Int>, String>()
            data.printersConfig?.let { cfg ->
                require(cfg.printers.distinctBy { it.id }.size == cfg.printers.size)
                root.optJSONArray("extruderPresets")?.let { slots ->
                    SettingsBackup.parseExtruderPresetsWithNames(slots).forEach { slot ->
                        slot.filamentProfileName?.let { links[cfg.activeId to slot.preset.index] = it }
                    }
                }
                cfg.printers.forEachIndexed { i, printer ->
                    val presets = printer.extruderPresets
                    require(presets.all { it.index in 0..3 } && presets.distinctBy { it.index }.size == presets.size)
                    val record = root.optJSONArray("printers")?.getJSONObject(i) ?: return@forEachIndexed
                    if (record.has("extruderPresets")) {
                        val slots = record.getJSONArray("extruderPresets")
                        for (j in 0 until slots.length()) {
                            val slot = slots.getJSONObject(j)
                            if (!slot.isNull("filamentProfileName")) {
                                links[printer.id to slot.getInt("index")] = slot.getString("filamentProfileName")
                            }
                        }
                    }
                }
            }
            return RestorePlan(data, links).also { require(it.summary.isNotEmpty()) }
        }
    }
}

internal data class BackupStatus(
    val message: String = "",
    val busy: Boolean = false,
    val preview: RestorePlan? = null,
)

internal class BackupOperation(private val scope: CoroutineScope) {
    private val current = MutableStateFlow(BackupStatus())
    val status = current.asStateFlow()

    fun reset() {
        if (!current.value.busy) current.value = BackupStatus()
    }

    fun preview(open: () -> InputStream?) = run("Reading backup...", "Cannot read or validate backup. No changes made.") {
        val json = checkNotNull(open()).bufferedReader().use { it.readText() }
        BackupStatus(preview = RestorePlan.parse(json))
    }

    fun export(open: () -> OutputStream?, generate: suspend () -> String) =
        run("Exporting...", "Export failed. Check file access and try again.") {
            val bytes = generate().toByteArray()
            checkNotNull(open()).use { it.write(bytes) }
            BackupStatus("Settings exported")
        }

    fun confirm(apply: suspend (RestorePlan) -> Unit) {
        val plan = current.value.preview ?: return
        run("Importing...", "Import interrupted. Some changes may have been saved. Review settings before retrying.") {
            apply(plan)
            BackupStatus("Settings imported")
        }
    }

    private fun run(progress: String, failure: String, action: suspend () -> BackupStatus) {
        if (current.value.busy) return
        current.value = BackupStatus(progress, busy = true)
        scope.launch {
            try {
                current.value = withContext(Dispatchers.IO) { action() }
            } catch (cancelled: CancellationException) {
                current.value = BackupStatus(failure)
                throw cancelled
            } catch (_: Exception) {
                current.value = BackupStatus(failure)
            }
        }
    }
}
