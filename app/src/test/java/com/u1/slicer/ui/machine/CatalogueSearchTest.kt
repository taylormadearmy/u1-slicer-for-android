package com.u1.slicer.ui.machine

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogueSearchTest {
    private val names = listOf("Ender 3 Pro", "Ender 3", "Ender 3 V2", "Pro 2")

    @Test fun allTermsMatchInAnyOrderWithOriginalOrdering() {
        assertEquals(listOf("Ender 3 Pro"), filterCatalogue(names, " pro  ENDer ") { it })
        assertEquals(names.take(3), filterCatalogue(names, "3") { it })
        assertEquals(names, filterCatalogue(names, " ") { it })
        assertEquals(emptyList<String>(), filterCatalogue(names, "missing") { it })
    }
}
