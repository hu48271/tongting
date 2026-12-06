package com.tongting.tv

import com.tongting.tv.domain.apps.AppSchedulePolicy
import com.tongting.tv.domain.apps.AppTimeWindow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class AppSchedulePolicyTest {

    @Test
    fun locksAllAppsByDefaultWhenNoWindowsConfigured() {
        val status = AppSchedulePolicy.evaluate(emptyList(), isoDayOfWeek = 6, minuteOfDay = 15 * 60)
        assertFalse(status.isOpenNow)
        assertFalse(
            AppSchedulePolicy.canLaunchApp(
                packageName = "com.bilibili.tv",
                windows = emptyList(),
                alwaysBlockedPackages = emptySet(),
                temporarilyAllowedPackage = null
            )
        )
    }

    @Test
    fun matchesNormalWindowAndRespectsBoundariesAndWeekdays() {
        val weekendWindow = AppTimeWindow(
            id = "w1",
            label = "周末放松",
            daysOfWeek = setOf(6, 7),
            startMinute = 14 * 60,
            endMinute = 16 * 60,
            enabled = true
        )
        // Saturday 14:00 -> open
        assertTrue(AppSchedulePolicy.evaluate(listOf(weekendWindow), 6, 14 * 60).isOpenNow)
        // Saturday 15:59 -> open
        assertTrue(AppSchedulePolicy.evaluate(listOf(weekendWindow), 6, 15 * 60 + 59).isOpenNow)
        // Saturday 16:00 -> closed (end exclusive)
        assertFalse(AppSchedulePolicy.evaluate(listOf(weekendWindow), 6, 16 * 60).isOpenNow)
        // Friday 15:00 -> closed (wrong day)
        assertFalse(AppSchedulePolicy.evaluate(listOf(weekendWindow), 5, 15 * 60).isOpenNow)
    }

    @Test
    fun supportsOvernightWindowAcrossMidnight() {
        val lateWindow = AppTimeWindow(
            id = "w2",
            label = "晚间",
            daysOfWeek = setOf(5), // Friday night 23:00 -> Saturday 01:00
            startMinute = 23 * 60,
            endMinute = 1 * 60,
            enabled = true
        )
        assertTrue(AppSchedulePolicy.evaluate(listOf(lateWindow), 5, 23 * 60 + 30).isOpenNow)
        assertTrue(AppSchedulePolicy.evaluate(listOf(lateWindow), 6, 30).isOpenNow)
        assertFalse(AppSchedulePolicy.evaluate(listOf(lateWindow), 6, 60).isOpenNow)
    }

    @Test
    fun blacklistOverridesOpenWindowAndParentTempOverrideWins() {
        val openAllDay = listOf(
            AppTimeWindow(daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7), startMinute = 0, endMinute = 23 * 60 + 59)
        )
        val noon = LocalDateTime.of(2026, 12, 5, 12, 0)

        assertFalse(
            AppSchedulePolicy.canLaunchApp(
                packageName = "com.game.blocked",
                windows = openAllDay,
                alwaysBlockedPackages = setOf("com.game.blocked"),
                temporarilyAllowedPackage = null,
                now = noon
            )
        )
        // Parent PIN temporary override wins for that specific package
        assertTrue(
            AppSchedulePolicy.canLaunchApp(
                packageName = "com.game.blocked",
                windows = emptyList(),
                alwaysBlockedPackages = setOf("com.game.blocked"),
                temporarilyAllowedPackage = "com.game.blocked",
                now = noon
            )
        )
    }
}
