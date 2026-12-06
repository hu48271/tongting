package com.tongting.tv

import com.tongting.tv.data.db.DailyBonusEntity
import com.tongting.tv.data.prefs.ParentalSettings
import com.tongting.tv.domain.QuotaCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaCalculatorTest {

    @Test
    fun audioListeningDoesNotConsumeQuotaByDefault() {
        val settings = ParentalSettings(
            dailyWatchLimitMinutes = 30,
            countAudioInLimit = false
        )
        val snap = QuotaCalculator.calculate(
            dateKey = "2026-12-04",
            settings = settings,
            watchSecondsUsed = 1200, // 20 min
            listenSecondsUsed = 3600, // 60 min audio-off
            bonus = null,
            currentHour = 14
        )
        assertEquals(600, snap.remainingSeconds)
        assertFalse(snap.isTimeUp)
    }

    @Test
    fun audioListeningCountsWhenEnabledByParent() {
        val settings = ParentalSettings(
            dailyWatchLimitMinutes = 30,
            countAudioInLimit = true
        )
        val snap = QuotaCalculator.calculate(
            dateKey = "2026-12-04",
            settings = settings,
            watchSecondsUsed = 1200,
            listenSecondsUsed = 900,
            bonus = null,
            currentHour = 14
        )
        assertEquals(0, snap.remainingSeconds)
        assertTrue(snap.isTimeUp)
    }

    @Test
    fun temporaryBonusUnlocksExpiredQuota() {
        val settings = ParentalSettings(dailyWatchLimitMinutes = 30, countAudioInLimit = false)
        val bonus = DailyBonusEntity(dateKey = "2026-12-04", bonusMinutes = 15, elderBonusMinutesUsed = 15)
        val snap = QuotaCalculator.calculate(
            dateKey = "2026-12-04",
            settings = settings,
            watchSecondsUsed = 1800, // 30 min used
            listenSecondsUsed = 0,
            bonus = bonus,
            currentHour = 16
        )
        assertEquals(900, snap.remainingSeconds)
        assertFalse(snap.isTimeUp)
        assertEquals(15, snap.elderRemainingMinutes)
    }

    @Test
    fun overnightSleepWindowDetectedProperly() {
        assertTrue(QuotaCalculator.isHourInSleepWindow(currentHour = 22, startHour = 21, endHour = 7))
        assertTrue(QuotaCalculator.isHourInSleepWindow(currentHour = 6, startHour = 21, endHour = 7))
        assertFalse(QuotaCalculator.isHourInSleepWindow(currentHour = 8, startHour = 21, endHour = 7))
        assertFalse(QuotaCalculator.isHourInSleepWindow(currentHour = 20, startHour = 21, endHour = 7))
    }
}
