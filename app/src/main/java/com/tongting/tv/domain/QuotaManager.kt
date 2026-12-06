package com.tongting.tv.domain

import com.tongting.tv.data.db.DailyBonusDao
import com.tongting.tv.data.db.DailyBonusEntity
import com.tongting.tv.data.db.PlaybackLogDao
import com.tongting.tv.data.prefs.ParentalPrefs
import com.tongting.tv.data.prefs.ParentalSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

data class QuotaSnapshot(
    val dateKey: String,
    val baseLimitMinutes: Int,
    val bonusMinutes: Int,
    val totalLimitSeconds: Int,
    val watchSecondsUsed: Int,
    val listenSecondsUsed: Int,
    val countedSecondsUsed: Int,
    val remainingSeconds: Int,
    val isTimeUp: Boolean,
    val isInSleepWindow: Boolean,
    val elderBonusMinutesUsed: Int,
    val elderRemainingMinutes: Int,
    val elderQuickExtendEnabled: Boolean,
    val countAudioInLimit: Boolean
) {
    val shouldLockVideo: Boolean get() = isTimeUp || isInSleepWindow
}

object QuotaCalculator {
    fun isHourInSleepWindow(currentHour: Int, startHour: Int, endHour: Int): Boolean {
        if (startHour < 0 || startHour > 23 || endHour < 0 || endHour > 23) return false
        if (startHour == endHour) return false
        return if (startHour < endHour) {
            currentHour in startHour until endHour
        } else {
            // Overnight window, e.g. 21:00 -> 07:00
            currentHour >= startHour || currentHour < endHour
        }
    }

    fun calculate(
        dateKey: String,
        settings: ParentalSettings,
        watchSecondsUsed: Int,
        listenSecondsUsed: Int,
        bonus: DailyBonusEntity?,
        currentHour: Int
    ): QuotaSnapshot {
        val bonusMin = bonus?.bonusMinutes ?: 0
        val totalLimitSec = (settings.dailyWatchLimitMinutes + bonusMin).coerceAtLeast(0) * 60
        val counted = if (settings.countAudioInLimit) {
            watchSecondsUsed + listenSecondsUsed
        } else {
            watchSecondsUsed
        }
        val remaining = (totalLimitSec - counted).coerceAtLeast(0)
        val inSleep = isHourInSleepWindow(currentHour, settings.sleepStartHour, settings.sleepEndHour)
        val elderUsed = bonus?.elderBonusMinutesUsed ?: 0
        val elderRem = (settings.elderDailyMaxMinutes - elderUsed).coerceAtLeast(0)

        return QuotaSnapshot(
            dateKey = dateKey,
            baseLimitMinutes = settings.dailyWatchLimitMinutes,
            bonusMinutes = bonusMin,
            totalLimitSeconds = totalLimitSec,
            watchSecondsUsed = watchSecondsUsed,
            listenSecondsUsed = listenSecondsUsed,
            countedSecondsUsed = counted,
            remainingSeconds = remaining,
            isTimeUp = remaining <= 0,
            isInSleepWindow = inSleep,
            elderBonusMinutesUsed = elderUsed,
            elderRemainingMinutes = elderRem,
            elderQuickExtendEnabled = settings.elderQuickExtendEnabled,
            countAudioInLimit = settings.countAudioInLimit
        )
    }
}

sealed interface ExtendResult {
    data class Success(val addedMinutes: Int, val newTotalBonusMinutes: Int) : ExtendResult
    data class Denied(val reason: String) : ExtendResult
}

class QuotaManager(
    private val prefs: ParentalPrefs,
    private val playbackLogDao: PlaybackLogDao,
    private val dailyBonusDao: DailyBonusDao
) {
    fun observeTodayQuota(): Flow<QuotaSnapshot> {
        val dateKey = DateUtils.todayKey()
        return combine(
            prefs.settingsFlow,
            playbackLogDao.observeWatchSecondsForDate(dateKey),
            playbackLogDao.observeListenSecondsForDate(dateKey),
            dailyBonusDao.observeByDate(dateKey)
        ) { settings, watchSec, listenSec, bonus ->
            QuotaCalculator.calculate(
                dateKey = dateKey,
                settings = settings,
                watchSecondsUsed = watchSec,
                listenSecondsUsed = listenSec,
                bonus = bonus,
                currentHour = DateUtils.currentHour()
            )
        }
    }

    suspend fun getTodayQuota(): QuotaSnapshot {
        val dateKey = DateUtils.todayKey()
        val settings = prefs.getSettings()
        val watchSec = playbackLogDao.getWatchSecondsForDate(dateKey)
        val listenSec = playbackLogDao.getListenSecondsForDate(dateKey)
        val bonus = dailyBonusDao.getByDate(dateKey)
        return QuotaCalculator.calculate(
            dateKey = dateKey,
            settings = settings,
            watchSecondsUsed = watchSec,
            listenSecondsUsed = listenSec,
            bonus = bonus,
            currentHour = DateUtils.currentHour()
        )
    }

    suspend fun addTemporaryMinutes(minutes: Int, isElderQuickMode: Boolean): ExtendResult {
        if (minutes <= 0) return ExtendResult.Denied("加时分钟数无效")
        val dateKey = DateUtils.todayKey()
        val settings = prefs.getSettings()
        val current = dailyBonusDao.getByDate(dateKey) ?: DailyBonusEntity(dateKey = dateKey)

        if (isElderQuickMode) {
            if (!settings.elderQuickExtendEnabled) {
                return ExtendResult.Denied("家长未开启老人快捷加时")
            }
            val remainingElder = settings.elderDailyMaxMinutes - current.elderBonusMinutesUsed
            if (remainingElder <= 0) {
                return ExtendResult.Denied("今日老人快捷加时已达上限（${settings.elderDailyMaxMinutes}分钟）")
            }
            val actualAdd = minutes.coerceAtMost(remainingElder)
            val updated = current.copy(
                bonusMinutes = current.bonusMinutes + actualAdd,
                elderBonusMinutesUsed = current.elderBonusMinutesUsed + actualAdd,
                elderBonusCount = current.elderBonusCount + 1,
                updatedAt = System.currentTimeMillis()
            )
            dailyBonusDao.upsert(updated)
            return ExtendResult.Success(actualAdd, updated.bonusMinutes)
        }

        val updated = current.copy(
            bonusMinutes = current.bonusMinutes + minutes,
            updatedAt = System.currentTimeMillis()
        )
        dailyBonusDao.upsert(updated)
        return ExtendResult.Success(minutes, updated.bonusMinutes)
    }
}
