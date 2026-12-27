package com.u1.slicer.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPaintPaletteWiringTest {
    private val src: String = listOf(
        "app/src/main/java/com/u1/slicer/ui/AiPaintResultScreen.kt",
        "src/main/java/com/u1/slicer/ui/AiPaintResultScreen.kt",
        "../app/src/main/java/com/u1/slicer/ui/AiPaintResultScreen.kt",
    ).map { java.io.File(it) }.firstOrNull { it.exists() }
        ?.readText() ?: error("AiPaintResultScreen.kt not found from ${java.io.File(".").absolutePath}")

    @Test fun slotPaletteNotHardCappedAtTargetSlots() {
        assertFalse(
            "slotPalette still iterates only physical TARGET_SLOTS",
            src.contains("(0 until com.u1.slicer.aipaint.SegmentationCascade.TARGET_SLOTS).map { slot ->")
        )
    }
    @Test fun paletteUsesMixColours() {
        assert(src.contains("naiveBlendHex") || src.contains("activeOrder"))
    }

    @Test fun backAndRerunUseTheSameUnsavedEditGuard() {
        assertTrue(src.contains("BackHandler { request(PaintAction.LEAVE) }"))
        assertTrue(src.contains("IconButton(onClick = { request(PaintAction.LEAVE) })"))
        assertTrue(src.contains("request(PaintAction.RERUN)"))
        assertTrue(src.contains("hasUnsavedChanges == true) pending = action"))
        assertTrue(src.contains("onDismissRequest = { pending = null }"))
        assertFalse(src.contains("onClick = onRedo"))
        assertFalse(src.contains("onClick = onBack"))
    }

    @Test fun selectingPaintDoesNotOpenThePrinterEditor() {
        assertTrue(src.contains("onTapSlot = { paintActiveRegion = it }"))
        assertTrue(src.contains("onTapSwatch = { paintActiveRegion = it }"))
        assertTrue(src.contains("editSlotColour = paintActiveRegion"))
        assertTrue(src.contains("Edit printer slot"))
        assertTrue(src.contains("future projects"))
    }
}
