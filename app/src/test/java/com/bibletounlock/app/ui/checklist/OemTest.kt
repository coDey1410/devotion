package com.bibletounlock.app.ui.checklist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OemTest {
    @Test fun classifiesManufacturers() {
        assertEquals(OemVendor.SAMSUNG, classifyOem("samsung"))
        listOf("Xiaomi", "Redmi", "POCO").forEach { assertEquals(OemVendor.XIAOMI, classifyOem(it)) }
        listOf("OnePlus", "OPPO", "realme").forEach { assertEquals(OemVendor.OPLUS, classifyOem(it)) }
        assertEquals(OemVendor.VIVO, classifyOem(" vivo "))
        listOf("Google", "", null).forEach { assertEquals(OemVendor.OTHER, classifyOem(it)) }
    }

    @Test fun autostartAppearsOnlyForMakersThatHaveIt() {
        val other = checklistSteps(OemVendor.OTHER, PermissionStatus(), autostartConfirmed = true)
        assertFalse(other.any { it.item == ChecklistItem.AUTOSTART })
        val xiaomi = checklistSteps(OemVendor.XIAOMI, PermissionStatus(), autostartConfirmed = true)
        assertTrue(xiaomi.single { it.item == ChecklistItem.AUTOSTART }.done)
    }

    @Test fun stepsReflectLiveStatus() {
        val steps = checklistSteps(OemVendor.OTHER, PermissionStatus(usageAccess = true, batteryUnrestricted = true), false)
        assertEquals(setOf(ChecklistItem.USAGE, ChecklistItem.BATTERY), steps.filter { it.done }.map { it.item }.toSet())
    }
}
