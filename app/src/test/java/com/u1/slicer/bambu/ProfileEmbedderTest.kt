package com.u1.slicer.bambu

import org.junit.Assert.*
import org.junit.Test

/**
 * Unit tests for ProfileEmbedder's convertToModelSettings() — the function that converts
 * BambuSanitizer's Slic3r_PE_model.config (PrusaSlicer format) to OrcaSlicer's
 * model_settings.config format.
 *
 * These test the companion function directly (no Context needed).
 */
class ProfileEmbedderTest {

    @Test
    fun `single object single extruder`() {
        val input = """
            <config>
              <object id="1">
                <metadata type="object" key="extruder" value="1"/>
                <volume firstid="0" lastid="999">
                  <metadata type="volume" key="extruder" value="1"/>
                </volume>
              </object>
            </config>
        """.trimIndent()

        val result = ProfileEmbedder.convertToModelSettings(input.toByteArray(), null)

        assertTrue("Must contain object id=1", result.contains("""<object id="1">"""))
        assertTrue("Must contain volume [0-999]", result.contains("""firstid="0" lastid="999""""))
        assertTrue(
            "Must preserve object metadata type",
            result.contains("""<metadata type="object" key="extruder" value="1"/>""")
        )
        assertTrue(
            "Must preserve volume metadata type",
            result.contains("""<metadata type="volume" key="extruder" value="1"/>""")
        )
    }

    @Test
    fun `dragon scale multi-volume preserves per-volume extruders`() {
        // Exact format from BambuSanitizer.buildSlic3rModelConfig for Dragon Scale
        val input = """
            <?xml version="1.0" encoding="UTF-8"?>
            <config>
              <object id="1">
                <metadata type="object" key="extruder" value="2"/>
                <volume firstid="0" lastid="181579">
                  <metadata type="volume" key="extruder" value="1"/>
                </volume>
                <volume firstid="181580" lastid="207895">
                  <metadata type="volume" key="extruder" value="2"/>
                </volume>
                <volume firstid="207896" lastid="260855">
                  <metadata type="volume" key="extruder" value="2"/>
                </volume>
              </object>
            </config>
        """.trimIndent()

        val result = ProfileEmbedder.convertToModelSettings(input.toByteArray(), null)

        // Object-level extruder must be 2
        assertTrue("Object must have extruder=2",
            result.contains("""<metadata type="object" key="extruder" value="2"/>"""))

        // All 3 volumes must be preserved
        assertTrue("Volume 0-181579 must exist",
            result.contains("""firstid="0" lastid="181579""""))
        assertTrue("Volume 181580-207895 must exist",
            result.contains("""firstid="181580" lastid="207895""""))
        assertTrue("Volume 207896-260855 must exist",
            result.contains("""firstid="207896" lastid="260855""""))

        // Volume 1 must have extruder=1 (different from object-level)
        val vol1Match = Regex("""firstid="0" lastid="181579">\s*\n\s*<metadata type="volume" key="extruder" value="(\d+)"""")
            .find(result)
        assertNotNull("Volume 0-181579 must have extruder metadata", vol1Match)
        assertEquals("First volume must be extruder 1", "1", vol1Match!!.groupValues[1])
    }

    @Test
    fun `extruder remap applied to volumes`() {
        val input = """
            <config>
              <object id="1">
                <metadata type="object" key="extruder" value="2"/>
                <volume firstid="0" lastid="100">
                  <metadata type="volume" key="extruder" value="1"/>
                </volume>
                <volume firstid="101" lastid="200">
                  <metadata type="volume" key="extruder" value="2"/>
                </volume>
              </object>
            </config>
        """.trimIndent()

        // Remap: slot 1→3, slot 2→4
        val remap = mapOf(1 to 3, 2 to 4)
        val result = ProfileEmbedder.convertToModelSettings(input.toByteArray(), remap)

        // Object-level must be remapped 2→4
        assertTrue("Object extruder must be remapped to 4",
            result.contains("""<metadata type="object" key="extruder" value="4"/>"""))

        // Volume extruders must also be remapped
        val vol1Match = Regex("""firstid="0" lastid="100">\s*\n\s*<metadata type="volume" key="extruder" value="(\d+)"""")
            .find(result)
        assertEquals("Volume 1 must be remapped 1→3", "3", vol1Match!!.groupValues[1])

        val vol2Match = Regex("""firstid="101" lastid="200">\s*\n\s*<metadata type="volume" key="extruder" value="(\d+)"""")
            .find(result)
        assertEquals("Volume 2 must be remapped 2→4", "4", vol2Match!!.groupValues[1])
    }

    @Test
    fun `calib cube separate objects no volumes`() {
        // Calib cube: two separate objects, each with one extruder, no per-volume entries
        val input = """
            <config>
              <object id="100">
                <metadata type="object" key="extruder" value="1"/>
              </object>
              <object id="101">
                <metadata type="object" key="extruder" value="2"/>
              </object>
            </config>
        """.trimIndent()

        val result = ProfileEmbedder.convertToModelSettings(input.toByteArray(), null)

        assertTrue("Object 100 must exist", result.contains("""<object id="100">"""))
        assertTrue("Object 101 must exist", result.contains("""<object id="101">"""))
        // No volume elements expected
        assertFalse("No volume elements for separate-object models",
            result.contains("firstid="))
    }

    @Test
    fun `value-before-key attribute order handled`() {
        // Some XML generators may put value= before key=
        val input = """
            <config>
              <object id="1">
                <metadata type="object" value="2" key="extruder"/>
              </object>
            </config>
        """.trimIndent()

        val result = ProfileEmbedder.convertToModelSettings(input.toByteArray(), null)
        assertTrue("Must extract extruder=2 regardless of attribute order",
            result.contains("""value="2""""))
    }

    /**
     * S-Buttons mesh-diversity guard: with a collapsing extruderRemap (which
     * `buildCompactExtruderRemap` returns for users whose slot presets collapse
     * multiple file colours onto fewer slots), `convertToModelSettings`
     * collapses per-object extruder values, eliminating the per-object diversity
     * the mesh-recolour path needs.
     *
     * Phase 2 fix: `embedProfile` now passes `extruderRemap = null` so the
     * embedded model_settings.config keeps the source's distinct extruder
     * values. The slicer emits canonical T-indices; the user's slot mapping is
     * applied at print time by [PrintTimeRemap].
     *
     * This test pins both behaviours so a future regression that re-enables
     * the collapse remap is caught here.
     */
    @Test
    fun `extruderRemap collapses extruders when applied to per-object model`() {
        // S-Buttons-shaped config: 4 separate objects, each with a distinct
        // object-level extruder (1..4). No volume sub-elements (mirrors
        // the calib-cube case but with 4 objects).
        val input = """
            <config>
              <object id="2">
                <metadata type="object" key="extruder" value="1"/>
              </object>
              <object id="3">
                <metadata type="object" key="extruder" value="2"/>
              </object>
              <object id="4">
                <metadata type="object" key="extruder" value="3"/>
              </object>
              <object id="5">
                <metadata type="object" key="extruder" value="4"/>
              </object>
            </config>
        """.trimIndent()

        // Collapsing remap (4 source extruders → 2 distinct targets).
        // This is what `buildCompactExtruderRemap` returns when the user's
        // slot presets collapse multiple file colours onto 2 slots.
        val collapsing = mapOf(1 to 1, 2 to 2, 3 to 1, 4 to 2)
        val collapsed = ProfileEmbedder.convertToModelSettings(input.toByteArray(), collapsing)
        val collapsedExtruders = Regex("""key="extruder"\s+value="(\d+)"""")
            .findAll(collapsed)
            .map { it.groupValues[1].toInt() }
            .toSet()
        assertEquals(
            "Collapsing remap reduces 4 source extruders to 2 distinct values — " +
                "this loses mesh diversity for the 3D Prepare body recolour",
            setOf(1, 2),
            collapsedExtruders
        )

        // Phase 2 contract: embedProfile passes null, so all 4 source extruders
        // survive and the mesh keeps its per-object diversity.
        val preserved = ProfileEmbedder.convertToModelSettings(input.toByteArray(), null)
        val preservedExtruders = Regex("""key="extruder"\s+value="(\d+)"""")
            .findAll(preserved)
            .map { it.groupValues[1].toInt() }
            .toSet()
        assertEquals(
            "extruderRemap=null preserves all 4 distinct source extruders so the " +
                "Prepare preview mesh keeps its 4-distinct-colour layout",
            setOf(1, 2, 3, 4),
            preservedExtruders
        )
    }

    @Test
    fun `sanitizeWipeTowerPosition handles singleton lists and comma-decimal locales`() {
        val originalLocale = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.GERMANY)
            val embedder = ProfileEmbedder(android.content.ContextWrapper(null))
            val config = mutableMapOf<String, Any>(
                "prime_tower_width" to "35",
                "prime_tower_brim_width" to "3",
                // Kotlin listOf(single) returns Collections.singletonList — must not throw on clamp.
                "wipe_tower_x" to listOf("999"),
                "wipe_tower_y" to "999",
            )

            embedder.sanitizeWipeTowerPosition(config)

            assertEquals(listOf("243.500"), config["wipe_tower_x"])
            assertEquals("243.500", config["wipe_tower_y"])
        } finally {
            java.util.Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `embed strips unreferenced objects and avoids duplicate model_settings regardless of ZIP order`() {
        val dir = java.nio.file.Files.createTempDirectory("embed-order-").toFile()
        try {
            val input = java.io.File(dir, "multi.3mf")
            java.util.zip.ZipOutputStream(input.outputStream()).use { zip ->
                // Put model_settings.config BEFORE Slic3r_PE_model.config and BEFORE 3D/3dmodel.model.
                zip.putNextEntry(java.util.zip.ZipEntry("Metadata/model_settings.config"))
                zip.write(
                    """
                    <config>
                      <object id="1"><metadata key="extruder" value="1"/></object>
                      <object id="2"><metadata key="extruder" value="2"/></object>
                      <assemble><assemble_item object_id="1"/><assemble_item object_id="2"/></assemble>
                    </config>
                    """.trimIndent().toByteArray()
                )
                zip.closeEntry()
                zip.putNextEntry(java.util.zip.ZipEntry("Metadata/Slic3r_PE_model.config"))
                zip.write(
                    """
                    <config>
                      <object id="1"><metadata type="object" key="extruder" value="1"/></object>
                      <object id="2"><metadata type="object" key="extruder" value="2"/></object>
                    </config>
                    """.trimIndent().toByteArray()
                )
                zip.closeEntry()
                zip.putNextEntry(java.util.zip.ZipEntry("3D/3dmodel.model"))
                zip.write(
                    """
                    <model>
                      <resources>
                        <object id="1"><mesh/></object>
                        <object id="2"><mesh/></object>
                      </resources>
                      <build>
                        <item objectid="1" transform="1 0 0 0 1 0 0 0 1 135 135 0"/>
                        <item objectid="2" transform="1 0 0 0 1 0 0 0 1 500 135 0"/>
                      </build>
                    </model>
                    """.trimIndent().toByteArray()
                )
                zip.closeEntry()
            }

            val embedder = ProfileEmbedder(android.content.ContextWrapper(null))
            val info = ThreeMfInfo(
                objects = emptyList(),
                plates = listOf(
                    ThreeMfPlate(plateId = 1, name = "Plate 1", objectIds = listOf("1")),
                    ThreeMfPlate(plateId = 2, name = "Plate 2", objectIds = listOf("2")),
                ),
                isBambu = true,
                isMultiPlate = true,
                hasPlateJsons = true,
            )

            val embedded = embedder.embed(input, mapOf("layer_height" to "0.2"), dir, info, plateId = 1)
            java.util.zip.ZipFile(embedded).use { zip ->
                val settingsEntries = zip.entries().toList().filter { it.name == "Metadata/model_settings.config" }
                assertEquals("Must emit exactly one model_settings.config entry", 1, settingsEntries.size)
                val cfg = zip.getInputStream(settingsEntries.single()).bufferedReader().use { it.readText() }
                assertTrue("Plate 1 object must remain", cfg.contains("""<object id="1">"""))
                assertFalse("Unreferenced plate 2 object must be stripped even when config precedes model", cfg.contains("""<object id="2">"""))
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
