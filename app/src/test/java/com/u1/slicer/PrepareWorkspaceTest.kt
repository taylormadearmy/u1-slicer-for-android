package com.u1.slicer

import com.u1.slicer.data.*
import com.u1.slicer.ui.printer.hasBetaSupport
import com.u1.slicer.ui.ObjectSelection
import com.u1.slicer.ui.displayRotation
import com.u1.slicer.ui.parseRotation
import com.u1.slicer.ui.stepRotation
import org.junit.Assert.*
import org.junit.Test

class PrepareWorkspaceTest {
    @Test fun nicknameEndingInFullModelDoesNotRepeatIt() {
        val printer = Printer("1", "Lab Snapmaker U1")
        assertEquals("Lab Snapmaker U1",
            prepareMachine(printer, "Snapmaker U1", 0.4f, false, true).name)
    }

    @Test fun betaBadgeFollowsMachineIdentityInsteadOfNickname() {
        assertFalse(Printer("a", "Garage").hasBetaSupport())
        assertTrue(Printer("b", "Snapmaker", machineProfileId = "other").hasBetaSupport())
        val json = requireNotNull(javaClass.getResource("/machine/generic_klipper_300.json")).readText()
        fun generic(vendor: String) = Printer("c", "Lab", machineProfile =
            com.u1.slicer.slice.GenericMachineProfile.fromJson(
                org.json.JSONObject(json).put("vendor", vendor).toString()))
        assertFalse(generic("Snapmaker").hasBetaSupport())
        assertTrue(generic("Elegoo").hasBetaSupport())
    }

    @Test fun compactU1NameKeepsTheSelectedNozzleInTheDetail() {
        val printer = Printer("1", "u1")
        val machine = prepareMachine(printer, "Snapmaker U1 (0.4 nozzle) - multiplate", 0.4f, false, true)
        assertEquals("u1 · Snapmaker U1", machine.name)
        assertEquals("Connected · 0.4 mm", machine.detail)
        assertEquals("Snapmaker U1 · 0.4 mm", savedPrinterDetail(printer))
    }

    @Test fun inactivePrinterShowsSavedHardwareWithoutAssumingAConnection() {
        val printer = Printer("1", "Studio", PrinterKind.BAMBU_LAN,
            bambu = BambuConfig("192.0.2.1", "12345678", "serial", BambuModel.A1_MINI, 0.6f))
        assertEquals("Bambu A1 MINI · 0.6 mm", savedPrinterDetail(printer))
        assertEquals("missing", savedPrinterDetail(Printer("2", "Lab", machineProfileId = "missing")))
    }

    @Test fun offlineDefaultCanSliceWithoutAConnection() {
        val machine = prepareMachine(null, "Snapmaker U1", 0.4f, false, true)
        assertEquals("Snapmaker U1", machine.name)
        assertEquals("Offline · 0.4 mm", machine.detail)
        assertTrue(machine.available)
    }

    @Test fun mixedNozzlesAndNicknameRemainVisible() {
        val printer = Printer("1", "Garage", u1Nozzles = U1NozzleConfiguration(listOf(0.4f, 0.6f, 0.4f, 0.6f)))
        val machine = prepareMachine(printer, "U1", 0.4f, false, true)
        assertEquals("Garage · U1", machine.name)
        assertEquals("Connected · 0.4 / 0.6 mm", machine.detail)
    }

    @Test fun invalidBindingNeverShowsPlaceholderMachineOrNozzle() {
        val printer = Printer("1", "Workshop", machineProfileId = "missing")
        for (machine in listOf(
            prepareMachine(printer, "U1", 0.4f, false, true),
            prepareMachine(Printer("2", "Workshop"), "U1", 0.4f, true, true)
        )) {
            assertFalse(machine.available)
            assertEquals("Workshop", machine.name)
            assertTrue(machine.detail.contains("Settings"))
            assertFalse(machine.detail.contains("0.4"))
        }
    }

    @Test fun bambuUsesDedicatedModelAndNozzle() {
        val printer = Printer("1", "Studio", PrinterKind.BAMBU_LAN,
            bambu = BambuConfig("192.0.2.1", "12345678", "serial", BambuModel.A1_MINI, 0.6f))
        val machine = prepareMachine(printer, "U1", 0.4f, false, false)
        assertEquals("Studio · Bambu A1 MINI", machine.name)
        assertEquals("Offline · 0.6 mm", machine.detail)
    }

    @Test fun breadcrumbsRespectSelectionAndBlankNames() {
        assertEquals("Whole plate", prepareScope(0, ObjectSelection(), null, null))
        assertEquals("Plate 2 › Body › Ear", prepareScope(2, ObjectSelection(1, 2), "Body", "Ear"))
        assertEquals("Plate 2 › Object 2 › Part 3", prepareScope(2, ObjectSelection(1, 2), " ", null))
        assertEquals("Plate 2 › Body", prepareScope(2, ObjectSelection(1), "Body", "Ear"))
    }

    @Test fun samePlateKeepsEditsAndDifferentPlateNeedsConfirmation() {
        assertNull(preparePlateChange(2, 2))
        assertEquals(PrepareDiscard.Switch(3), preparePlateChange(2, 3))
    }

    @Test fun shortWindowsAndLargeTextCanScroll() {
        assertEquals(PrepareLayout.STACK, prepareLayout(360f, 540f, 1f))
        assertEquals(PrepareLayout.SCROLL, prepareLayout(360f, 540f, 2f))
        assertEquals(PrepareLayout.SCROLL, prepareLayout(800f, 150f, 1f))
        assertEquals(PrepareLayout.SIDE, prepareLayout(840f, 540f, 1f))
    }

    @Test fun individualEditingLeavesSiblingScalesAlone() {
        assertEquals(listOf(0, 1, 2), prepareScaleTargets(1, 3, false, true))
        assertEquals(listOf(1), prepareScaleTargets(1, 3, true, true))
        assertEquals(listOf(1), prepareScaleTargets(1, 3, false, false))
    }

    @Test fun nativeEulerAnglesFitRotationEditorWithoutChangingTypedRange() {
        assertEquals(270f, displayRotation(-90f), 0f)
        assertEquals(337.5f, displayRotation(-22.5f), 0f)
        assertEquals(0f, displayRotation(-360f), 0f)
        assertEquals(360f, displayRotation(360f), 0f)
        assertEquals(5f, displayRotation(365f), 0f)
        assertEquals(0f, stepRotation(displayRotation(-90f), 90), 0f)
    }

    @Test fun rotationPreservesFractionalDegreesAndRejectsInvalidDrafts() {
        assertEquals(22.5f, parseRotation("22,5"))
        assertEquals(360f, parseRotation("360"))
        listOf("", "NaN", "-1", "360.1", "Infinity").forEach { assertNull(parseRotation(it)) }
        assertEquals(292.5f, stepRotation(22.5f, -90))
        assertEquals(22.5f, stepRotation(292.5f, 90))
    }
}
