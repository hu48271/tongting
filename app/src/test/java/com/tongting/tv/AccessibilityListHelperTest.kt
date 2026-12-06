package com.tongting.tv

import com.tongting.tv.guard.AccessibilityListHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityListHelperTest {

    private val tclVoice = "com.tcl.walleve/com.tcl.walleve.AccessibilityService"
    private val pkg = "com.tongting.tv"
    private val cls = "com.tongting.tv.guard.TongTingHomeGuardService"

    @Test
    fun appendsGuardWithoutDroppingTclWalleve() {
        val updated = AccessibilityListHelper.appendService(tclVoice, pkg, cls)
        assertEquals("$tclVoice:$pkg/$cls", updated)
        assertTrue(AccessibilityListHelper.containsService(updated, pkg, cls))

        // Appending again does not duplicate
        val second = AccessibilityListHelper.appendService(updated, pkg, cls)
        assertEquals("$tclVoice:$pkg/$cls", second)
    }

    @Test
    fun removesOnlyTongTingGuardAndKeepsTclWalleveIntact() {
        val combined = "$tclVoice:$pkg/.guard.TongTingHomeGuardService"
        val cleaned = AccessibilityListHelper.removeService(combined, pkg, cls)
        assertEquals(tclVoice, cleaned)
        assertFalse(AccessibilityListHelper.containsService(cleaned, pkg, cls))
    }
}
