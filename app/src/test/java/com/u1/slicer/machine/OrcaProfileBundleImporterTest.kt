package com.u1.slicer.machine

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import com.u1.slicer.data.ProcessProfileParser
import com.u1.slicer.ui.parseFilamentJson
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrcaProfileBundleImporterTest {
    private fun batchImporter(maxTotalBytes: Int = 8 * 1024 * 1024) = OrcaProfileBundleImporter(
        loadMissing = { _, _, _ -> null },
        validateMachine = { error("Preset import must not validate a machine") },
        parseFilaments = { parseFilamentJson(it) },
        parseProcesses = ProcessProfileParser::parse,
        maxTotalBytes = maxTotalBytes,
    )

    private fun source(name: String, text: String) = OrcaImportSource(name) { text.byteInputStream() }

    @Test
    fun `multi-word custom filament parent resolves in either document order`() = runTest {
        val base = source("base.json", """{"type":"filament","name":"QA Parent","instantiation":"false","filament_type":["PETG"],"hot_plate_temp":["80"]}""")
        val child = source("child.json", """{"type":"filament","name":"QA Child","inherits":"QA Parent","nozzle_temperature":["245"]}""")
        for (documents in listOf(listOf(child, base), listOf(base, child))) {
            val profile = batchImporter().importAll(documents, OrcaProfileType.FILAMENT).filaments.single()
            assertEquals("QA Child", profile.name)
            assertEquals("PETG", profile.material)
            assertEquals(245, profile.nozzleTemp)
            assertEquals(80, profile.bedTemp)
        }
    }

    @Test
    fun `multiple documents resolve a parent selected after its child`() = runTest {
        val result = batchImporter().importAll(listOf(
            source("child.json", """{"type":"filament","name":"Child","inherits":"Base","nozzle_temperature":["245"]}"""),
            source("base.json", """{"type":"filament","name":"Base","instantiation":"false","filament_type":["PETG"],"hot_plate_temp":["80"]}"""),
        ), OrcaProfileType.FILAMENT)
        assertEquals(1, result.filaments.size)
        assertEquals(245, result.filaments.single().nozzleTemp)
        assertEquals(80, result.filaments.single().bedTemp)
    }

    @Test
    fun `plain zip imports nested process presets and resolves inheritance`() = runTest {
        val result = batchImporter().import(ByteArrayInputStream(zipOf(
            "process/base.json" to """{"type":"process","name":"Base","instantiation":"false","wall_loops":"4"}""",
            "process/child.json" to """{"type":"process","name":"Fine","inherits":"Base","layer_height":"0.12"}""",
        )), "presets.zip", OrcaProfileType.PROCESS)
        assertEquals("Fine", result.processes.single().name)
        assertEquals("4", result.processes.single().keys["wall_loops"])
        assertEquals("0.12", result.processes.single().keys["layer_height"])
    }

    @Test
    fun `plain zip accepts simple filament json without a type`() = runTest {
        val result = batchImporter().import(ByteArrayInputStream(zipOf(
            "one.json" to """{"name":"One","material":"PLA","nozzle_temp":215}""",
            "two.json" to """{"name":"Two","material":"ABS","nozzle_temp":255}""",
        )), "filaments.zip", OrcaProfileType.FILAMENT)
        assertEquals(listOf("One", "Two"), result.filaments.map { it.name })
    }

    @Test
    fun `zip and loose documents share parent presets`() = runTest {
        val zip = zipOf("child.json" to """{"type":"process","name":"Child","inherits":"Base","wall_loops":"3"}""")
        val result = batchImporter().importAll(listOf(
            OrcaImportSource("child.orca_process") { ByteArrayInputStream(zip) },
            source("base.json", """{"type":"process","name":"Base","instantiation":"false","layer_height":"0.16"}"""),
        ), OrcaProfileType.PROCESS)
        assertEquals("0.16", result.processes.single().keys["layer_height"])
    }

    @Test
    fun `failed batch identifies malformed file and closes all opened streams`() = runTest {
        var closed = 0
        val sources = listOf("""{"type":"process","name":"Good","wall_loops":"3"}""", "bad json").mapIndexed { i, text ->
            OrcaImportSource("$i.json") {
                object : ByteArrayInputStream(text.toByteArray()) {
                    override fun close() { closed++; super.close() }
                }
            }
        }
        val error = runCatching { batchImporter().importAll(sources, OrcaProfileType.PROCESS) }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().startsWith("1.json:"))
        assertEquals(2, closed)
    }

    @Test
    fun `batch rejects duplicate preset names`() = runTest {
        val text = """{"type":"process","name":"Same","wall_loops":"3"}"""
        val error = runCatching {
            batchImporter().importAll(listOf(source("one.json", text), source("two.json", text)), OrcaProfileType.PROCESS)
        }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("duplicate"))
    }

    @Test
    fun `batch enforces combined size limit`() = runTest {
        val one = """{"type":"process","name":"One","wall_loops":"3"}"""
        val two = one.replace("One", "Two")
        val error = runCatching {
            batchImporter(maxTotalBytes = one.length + 10).importAll(
                listOf(source("one.json", one), source("two.json", two)), OrcaProfileType.PROCESS,
            )
        }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("too large"))
    }

    @Test
    fun `plain zip rejects traversal paths and missing parents`() = runTest {
        for ((path, json, message) in listOf(
            Triple("../bad.json", "{}", "unsafe path"),
            Triple("child.json", """{"type":"process","name":"Child","inherits":"Missing","wall_loops":"3"}""", "Missing parent preset"),
        )) {
            val error = runCatching {
                batchImporter().import(ByteArrayInputStream(zipOf(path to json)), "presets.zip", OrcaProfileType.PROCESS)
            }.exceptionOrNull()
            assertTrue(error?.message.orEmpty().contains(message))
        }
    }

    @Test
    fun `supplied CoPE bundle reports missing parent while resolved export imports child overrides`() = runTest {
        val importer = importer(
            loadMissing = { _, _, _ -> null },
            validateMachine = { error("Filament import must not validate a machine") },
        )
        val bundle = requireNotNull(javaClass.classLoader?.getResourceAsStream("imports/panchroma/Panchroma CoPE.orca_filament"))
        val error = bundle.use { runCatching { importer.import(it, "Panchroma CoPE.orca_filament", OrcaProfileType.FILAMENT) }.exceptionOrNull() }
        assertTrue(error?.message.orEmpty().contains("Panchroma CoPE @Snapmaker U1"))
        assertTrue(error?.message.orEmpty().contains("Filament Library"))
        val flat = importer.import(ByteArrayInputStream(fixture("imports/panchroma/resolved-cope.json").toByteArray()),
            "Resolved CoPE.json", OrcaProfileType.FILAMENT).filaments.single()
        assertEquals("Panchroma CoPE U1", flat.name)
        assertEquals(230, flat.nozzleTemp)
        assertEquals(60, flat.bedTemp)
        assertEquals(65, flat.bedTempInitialLayer)
        assertEquals(0.98f, flat.flowRatio)
        assertEquals(20f, flat.maxVolumetricSpeed)
    }

    @Test
    fun `project import cannot be used as a printer or process preset`() = runTest {
        for (type in listOf(OrcaProfileType.MACHINE, OrcaProfileType.PROCESS)) {
            val error = runCatching { importer(
                loadMissing = { _, _, _ -> null }, validateMachine = { error("Not a machine") },
            ).import(ByteArrayInputStream(zipOf("Metadata/project_settings.config" to "{}")), "project.3mf", type) }.exceptionOrNull()
            assertTrue(error?.message.orEmpty().contains("Select a ${type.name.lowercase()} preset"))
        }
    }

    @Test
    fun `supplied CoPE project imports resolved filaments instead of stale preset metadata`() = runTest {
        val importer = importer(
            loadMissing = { _, _, _ -> error("A resolved project must not fetch parents") },
            validateMachine = { error("Filament import must not validate a machine") },
        )
        val project = requireNotNull(javaClass.classLoader?.getResourceAsStream("imports/panchroma/project-with-orca-previews.3mf"))
        val result = project.use { importer.import(it, "bone-cat_manual-supports.3mf", OrcaProfileType.FILAMENT) }

        assertTrue(result.machines.isEmpty())
        assertTrue(result.processes.isEmpty())
        assertEquals(4, result.filaments.size)
        val cope = result.filaments[1]
        assertEquals("Panchroma CoPE @Snapmaker U1", cope.name)
        assertEquals(230, cope.nozzleTemp)
        assertEquals(60, cope.bedTemp)
        assertEquals(0.98f, cope.flowRatio)
        assertEquals(20f, cope.maxVolumetricSpeed)
        assertEquals(1.29f, cope.density)
        assertEquals(0.93f, result.filaments[2].flowRatio)
        assertEquals("Generic BVOH @System (project filament 4)", result.filaments[3].name)
    }

    @Test
    fun `recorded printer bundle fetches missing pinned base and passes validation gate`() = runTest {
        val ender = fixture("machine/catalogue/Creality/machine/Creality Ender-3 V3 SE 0.4 nozzle.json")
        val creality = fixture("machine/catalogue/Creality/machine/fdm_creality_common.json")
        val common = fixture("machine/catalogue/Creality/machine/fdm_machine_common.json")
        val resolvedEnder = requireNotNull(OrcaProfileResolver.resolve(ender) { name ->
            mapOf("fdm_creality_common" to creality, "fdm_machine_common" to common)[name]
        })
        val root = JSONObject().apply {
            put("type", "machine")
            put("name", "My Ender-3 V3 SE")
            put("printer_settings_id", "Creality")
            put("inherits", "Creality Ender-3 V3 SE 0.4 nozzle")
        }.toString()
        val manifest = JSONObject().apply {
            put("bundle_type", "printer config bundle")
            put("printer_preset_name", "My Ender-3 V3 SE")
            put("printer_config", JSONArray(listOf("printer/My Ender.json")))
            put("filament_config", JSONArray())
            put("process_config", JSONArray())
        }.toString()
        val missingLoads = mutableListOf<Triple<String, OrcaProfileType, String>>()
        var validated: MachineProfile? = null
        val importer = importer(
            loadMissing = { vendor, type, name ->
                missingLoads += Triple(vendor, type, name)
                resolvedEnder.takeIf { name == "Creality Ender-3 V3 SE 0.4 nozzle" }
            },
            validateMachine = { profile ->
                validated = profile
                MachineProfileValidationResult.success()
            },
        )

        val result = importer.import(
            ByteArrayInputStream(zipOf(
                "bundle_structure.json" to manifest,
                "printer/My Ender.json" to root,
            )),
            "My Ender.orca_printer",
        )

        assertEquals(listOf(Triple("Creality", OrcaProfileType.MACHINE, "Creality Ender-3 V3 SE 0.4 nozzle")), missingLoads)
        assertEquals(1, result.machines.size)
        assertEquals("creality-ender-3-v3-se-0.4", result.machines.single().id)
        assertEquals(result.machines.single(), validated)
    }

    @Test
    fun `machine validation failure rejects bundle with the exact native error`() = runTest {
        val importer = importer(
            loadMissing = { _, _, _ -> null },
            validateMachine = { MachineProfileValidationResult.failure("unknown placeholder foo") },
        )
        val flat = flatMachine("Imported printer")

        val error = runCatching {
            importer.import(
                ByteArrayInputStream(zipOf(
                    "bundle_structure.json" to printerManifest("printer/imported.json"),
                    "printer/imported.json" to flat,
                )),
                "imported.orca_printer",
            )
        }.exceptionOrNull()

        assertEquals("unknown placeholder foo", error?.message)
    }

    @Test
    fun `filament bundle resolves its recorded local inheritance chain`() = runTest {
        val base = JSONObject().apply {
            put("type", "filament")
            put("name", "Recorded PLA base")
            put("instantiation", "false")
            put("filament_type", JSONArray(listOf("PLA")))
            put("nozzle_temperature", JSONArray(listOf("215")))
            put("hot_plate_temp", JSONArray(listOf("55")))
        }.toString()
        val child = JSONObject().apply {
            put("type", "filament")
            put("name", "Recorded PLA @Creality")
            put("inherits", "Recorded PLA base")
            put("nozzle_temperature", JSONArray(listOf("220")))
        }.toString()
        val manifest = JSONObject().apply {
            put("bundle_type", "filament config bundle")
            put("filament_name", "Recorded PLA")
            put("printer_vendor", JSONArray().put(JSONObject().apply {
                put("vendor", "Creality")
                put("filament_path", JSONArray(listOf(
                    "Creality/base.json",
                    "Creality/child.json",
                )))
            }))
        }.toString()
        val importer = importer(
            loadMissing = { _, _, _ -> error("local inheritance must not fetch") },
            validateMachine = { error("filament import must not run machine validation") },
        )

        val result = importer.import(
            ByteArrayInputStream(zipOf(
                "bundle_structure.json" to manifest,
                "Creality/base.json" to base,
                "Creality/child.json" to child,
            )),
            "Recorded PLA.orca_filament",
        )

        assertEquals(1, result.filaments.size)
        val resolved = result.filaments.single()
        assertEquals(220, resolved.nozzleTemp)
        assertEquals(55, resolved.bedTemp)
        assertTrue(result.machines.isEmpty())
    }

    @Test
    fun `filament inheritance stays within its declared vendor`() = runTest {
        fun base(vendor: String, temperature: String) = JSONObject().apply {
            put("type", "filament")
            put("name", "Shared PLA base")
            put("instantiation", "false")
            put("filament_type", JSONArray(listOf("PLA")))
            put("nozzle_temperature", JSONArray(listOf(temperature)))
            put("hot_plate_temp", JSONArray(listOf("55")))
            put("vendor", vendor)
        }.toString()
        fun child(vendor: String) = JSONObject().apply {
            put("type", "filament")
            put("name", "$vendor PLA")
            put("inherits", "Shared PLA base")
        }.toString()
        val manifest = JSONObject().apply {
            put("bundle_type", "filament config bundle")
            put("filament_name", "Shared PLA")
            put("printer_vendor", JSONArray().apply {
                put(JSONObject().apply {
                    put("vendor", "Creality")
                    put("filament_path", JSONArray(listOf("Creality/base.json", "Creality/child.json")))
                })
                put(JSONObject().apply {
                    put("vendor", "Bambu Lab")
                    put("filament_path", JSONArray(listOf("Bambu/base.json", "Bambu/child.json")))
                })
            })
        }.toString()
        val importer = importer(
            loadMissing = { _, _, _ -> error("local inheritance must not fetch") },
            validateMachine = { error("filament import must not run machine validation") },
        )

        val result = importer.import(
            ByteArrayInputStream(zipOf(
                "bundle_structure.json" to manifest,
                "Creality/base.json" to base("Creality", "210"),
                "Creality/child.json" to child("Creality"),
                "Bambu/base.json" to base("Bambu Lab", "230"),
                "Bambu/child.json" to child("Bambu Lab"),
            )),
            "Shared PLA.orca_filament",
        )

        val temperatures = result.filaments.associate { it.name to it.nozzleTemp }
        assertEquals(mapOf("Creality PLA" to 210, "Bambu Lab PLA" to 230), temperatures)
    }

    @Test
    fun `foreign local base does not replace missing current-vendor base`() = runTest {
        val foreignBase = JSONObject().apply {
            put("type", "filament")
            put("name", "Shared PLA base")
            put("instantiation", "false")
            put("filament_type", JSONArray(listOf("PLA")))
            put("nozzle_temperature", JSONArray(listOf("230")))
        }.toString()
        val child = JSONObject().apply {
            put("type", "filament")
            put("name", "Creality PLA")
            put("inherits", "Shared PLA base")
        }.toString()
        val currentVendorBase = JSONObject(foreignBase).apply {
            put("vendor", "Creality")
            put("nozzle_temperature", JSONArray(listOf("210")))
        }.toString()
        val manifest = JSONObject().apply {
            put("bundle_type", "filament config bundle")
            put("filament_name", "Shared PLA")
            put("printer_vendor", JSONArray().apply {
                put(JSONObject().apply {
                    put("vendor", "Bambu Lab")
                    put("filament_path", JSONArray(listOf("Bambu/base.json")))
                })
                put(JSONObject().apply {
                    put("vendor", "Creality")
                    put("filament_path", JSONArray(listOf("Creality/child.json")))
                })
            })
        }.toString()
        val loads = mutableListOf<Triple<String, OrcaProfileType, String>>()
        val importer = importer(
            loadMissing = { vendor, type, name ->
                loads += Triple(vendor, type, name)
                currentVendorBase.takeIf { vendor == "Creality" && name == "Shared PLA base" }
            },
            validateMachine = { error("filament import must not run machine validation") },
        )

        val result = importer.import(
            ByteArrayInputStream(zipOf(
                "bundle_structure.json" to manifest,
                "Bambu/base.json" to foreignBase,
                "Creality/child.json" to child,
            )),
            "Shared PLA.orca_filament",
        )

        assertEquals(210, result.filaments.single().nozzleTemp)
        assertEquals(
            listOf(Triple("Creality", OrcaProfileType.FILAMENT, "Shared PLA base")),
            loads,
        )
    }

    @Test
    fun `metadata-only process profile rejects whole bundle before returning imports`() = runTest {
        val importer = importer(
            loadMissing = { _, _, _ -> null },
            validateMachine = { MachineProfileValidationResult.success() },
        )
        val metadataOnlyProcess = JSONObject().apply {
            put("type", "process")
            put("name", "Metadata only")
            put("inherits", "")
        }.toString()
        val manifest = JSONObject().apply {
            put("bundle_type", "printer config bundle")
            put("printer_config", JSONArray(listOf("printer/imported.json")))
            put("filament_config", JSONArray())
            put("process_config", JSONArray(listOf("process/metadata.json")))
        }.toString()

        val error = runCatching {
            importer.import(
                ByteArrayInputStream(zipOf(
                    "bundle_structure.json" to manifest,
                    "printer/imported.json" to flatMachine("Imported printer"),
                    "process/metadata.json" to metadataOnlyProcess,
                )),
                "imported.orca_printer",
            )
        }.exceptionOrNull()

        assertTrue(error?.message.orEmpty().contains("process profile", ignoreCase = true))
    }

    @Test
    fun `wrong bundle type and oversized entries are rejected`() = runTest {
        val importer = importer(
            loadMissing = { _, _, _ -> null },
            validateMachine = { MachineProfileValidationResult.success() },
        )

        val wrongType = runCatching {
            importer.import(ByteArrayInputStream(zipOf(
                "bundle_structure.json" to JSONObject().apply {
                    put("bundle_type", "printer config bundle")
                    put("printer_config", JSONArray())
                    put("filament_config", JSONArray(listOf("filament/a.json")))
                    put("process_config", JSONArray())
                }.toString(),
                "filament/a.json" to JSONObject().put("type", "filament").put("name", "a").toString(),
            )), "a.orca_printer")
        }.exceptionOrNull()
        val oversized = runCatching {
            importer(
                loadMissing = { _, _, _ -> null },
                validateMachine = { MachineProfileValidationResult.success() },
                maxEntryBytes = 32,
            ).import(
                ByteArrayInputStream(zipOf("filament/a.json" to "x".repeat(33))),
                "a.orca_filament",
            )
        }.exceptionOrNull()

        assertTrue(wrongType?.message.orEmpty().contains("machine profile"))
        assertTrue(oversized?.message.orEmpty().contains("too large"))
    }

    private fun flatMachine(name: String) = JSONObject().apply {
        put("type", "machine")
        put("name", name)
        put("vendor", "Custom")
        put("printer_model", "Custom Cartesian")
        put("printer_variant", "0.4")
        put("printer_structure", "i3")
        put("gcode_flavor", "klipper")
        put("machine_start_gcode", "G28")
        put("machine_end_gcode", "M104 S0")
        put("printable_area", JSONArray(listOf("0x0", "200x0", "200x200", "0x200")))
        put("printable_height", "200")
        put("nozzle_diameter", JSONArray(listOf("0.4")))
    }.toString()

    private fun printerManifest(path: String) = JSONObject().apply {
        put("bundle_type", "printer config bundle")
        put("printer_config", JSONArray(listOf(path)))
        put("filament_config", JSONArray())
        put("process_config", JSONArray())
    }.toString()

    private fun importer(
        loadMissing: (String, OrcaProfileType, String) -> String?,
        validateMachine: suspend (MachineProfile) -> MachineProfileValidationResult,
        maxEntryBytes: Int = 1024 * 1024,
    ) = OrcaProfileBundleImporter(
        loadMissing = loadMissing,
        validateMachine = validateMachine,
        parseFilaments = { json -> parseFilamentJson(json) },
        parseProcesses = ProcessProfileParser::parse,
        maxEntryBytes = maxEntryBytes,
    )

    private fun fixture(path: String): String =
        requireNotNull(javaClass.classLoader?.getResource(path)).readText()

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray =
        ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                entries.forEach { (path, text) ->
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(text.toByteArray())
                    zip.closeEntry()
                }
            }
        }.toByteArray()
}
