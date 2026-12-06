package com.tongting.tv.domain.apps

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.util.UUID

/**
 * Represents an allowed time window during which third-party TV apps may be opened.
 * daysOfWeek uses ISO-8601 values: 1 = Monday .. 7 = Sunday.
 * startMinute / endMinute are minutes since midnight [0..1439].
 * Supports overnight windows when endMinute < startMinute (e.g. 22:00 -> 01:00).
 */
data class AppTimeWindow(
    val id: String = UUID.randomUUID().toString().take(8),
    val label: String = "应用开放时段",
    val daysOfWeek: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val startMinute: Int = 19 * 60,
    val endMinute: Int = 20 * 60,
    val enabled: Boolean = true
) {
    fun formatRange(): String = "${formatMinute(startMinute)}–${formatMinute(endMinute)}"

    fun formatDays(): String {
        val sorted = daysOfWeek.sorted()
        return when (sorted) {
            listOf(1, 2, 3, 4, 5, 6, 7) -> "每天"
            listOf(1, 2, 3, 4, 5) -> "工作日"
            listOf(6, 7) -> "周末"
            else -> sorted.joinToString("、") { dayLabel(it) }
        }
    }

    companion object {
        fun formatMinute(minute: Int): String {
            val safe = minute.coerceIn(0, 1439)
            return "%02d:%02d".format(safe / 60, safe % 60)
        }

        fun dayLabel(isoDay: Int): String = when (isoDay) {
            1 -> "周一"
            2 -> "周二"
            3 -> "周三"
            4 -> "周四"
            5 -> "周五"
            6 -> "周六"
            7 -> "周日"
            else -> ""
        }
    }
}

data class AppWindowStatus(
    val isOpenNow: Boolean,
    val activeWindow: AppTimeWindow? = null,
    val summaryText: String
)

object AppSchedulePolicy {
    private val gson = Gson()
    private val listType = object : TypeToken<List<AppTimeWindow>>() {}.type

    val quickPresets: List<AppTimeWindow> = listOf(
        AppTimeWindow(
            id = "preset_evening",
            label = "每晚放松",
            daysOfWeek = setOf(1, 2, 3, 4, 5, 6, 7),
            startMinute = 19 * 60,
            endMinute = 20 * 60,
            enabled = true
        ),
        AppTimeWindow(
            id = "preset_weekend",
            label = "周末娱乐",
            daysOfWeek = setOf(6, 7),
            startMinute = 14 * 60,
            endMinute = 16 * 60,
            enabled = true
        ),
        AppTimeWindow(
            id = "preset_afternoon",
            label = "放学后半小时",
            daysOfWeek = setOf(1, 2, 3, 4, 5),
            startMinute = 17 * 60,
            endMinute = 17 * 60 + 30,
            enabled = true
        )
    )

    fun serializeWindows(windows: List<AppTimeWindow>): String = gson.toJson(windows)

    fun parseWindows(json: String?): List<AppTimeWindow> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val parsed: List<AppTimeWindow>? = gson.fromJson(json, listType)
            parsed.orEmpty()
                .filter { it.daysOfWeek.isNotEmpty() }
                .map { w ->
                    if (w.label.isBlank() || w.label.contains('\uFFFD')) {
                        w.copy(label = "应用开放时段")
                    } else {
                        w
                    }
                }
        }.getOrDefault(emptyList())
    }

    fun evaluateNow(windows: List<AppTimeWindow>, now: LocalDateTime = LocalDateTime.now()): AppWindowStatus {
        return evaluate(windows, now.dayOfWeek.value, now.hour * 60 + now.minute)
    }

    fun evaluate(
        windows: List<AppTimeWindow>,
        isoDayOfWeek: Int,
        minuteOfDay: Int
    ): AppWindowStatus {
        val activeWindows = windows.filter { it.enabled && it.daysOfWeek.isNotEmpty() && it.startMinute != it.endMinute }
        if (activeWindows.isEmpty()) {
            return AppWindowStatus(
                isOpenNow = false,
                activeWindow = null,
                summaryText = "默认仅看启蒙视频（未设 App 开放时段）"
            )
        }

        val prevDay = if (isoDayOfWeek == 1) 7 else isoDayOfWeek - 1

        for (w in activeWindows) {
            val matched = if (w.startMinute < w.endMinute) {
                isoDayOfWeek in w.daysOfWeek && minuteOfDay in w.startMinute until w.endMinute
            } else {
                // Overnight window: [startMinute..1440) on start day, or [0..endMinute) on next day
                (isoDayOfWeek in w.daysOfWeek && minuteOfDay >= w.startMinute) ||
                    (prevDay in w.daysOfWeek && minuteOfDay < w.endMinute)
            }
            if (matched) {
                return AppWindowStatus(
                    isOpenNow = true,
                    activeWindow = w,
                    summaryText = "App 开放中 · 至 ${AppTimeWindow.formatMinute(w.endMinute)}"
                )
            }
        }

        val nextHint = findNextOpeningHint(activeWindows, isoDayOfWeek, minuteOfDay)
        return AppWindowStatus(
            isOpenNow = false,
            activeWindow = null,
            summaryText = nextHint
        )
    }

    fun canLaunchApp(
        packageName: String,
        windows: List<AppTimeWindow>,
        alwaysBlockedPackages: Set<String>,
        temporarilyAllowedPackage: String?,
        now: LocalDateTime = LocalDateTime.now()
    ): Boolean {
        if (temporarilyAllowedPackage != null && temporarilyAllowedPackage == packageName) {
            return true
        }
        if (packageName in alwaysBlockedPackages) {
            return false
        }
        return evaluateNow(windows, now).isOpenNow
    }

    private fun findNextOpeningHint(
        windows: List<AppTimeWindow>,
        todayIso: Int,
        minuteOfDay: Int
    ): String {
        var bestDeltaMinutes = Int.MAX_VALUE
        var bestDayOffset = 0
        var bestStartMinute = 0

        for (dayOffset in 0..7) {
            val candidateDay = ((todayIso - 1 + dayOffset) % 7) + 1
            for (w in windows) {
                if (candidateDay !in w.daysOfWeek) continue
                val delta = dayOffset * 1440 + (w.startMinute - minuteOfDay)
                if (delta > 0 && delta < bestDeltaMinutes) {
                    bestDeltaMinutes = delta
                    bestDayOffset = dayOffset
                    bestStartMinute = w.startMinute
                }
            }
        }

        if (bestDeltaMinutes == Int.MAX_VALUE) {
            return "当前未到 App 开放时间"
        }
        val dayText = when (bestDayOffset) {
            0 -> "今日"
            1 -> "明日"
            else -> AppTimeWindow.dayLabel(((todayIso - 1 + bestDayOffset) % 7) + 1)
        }
        return "下次开放：$dayText ${AppTimeWindow.formatMinute(bestStartMinute)}"
    }

    fun chineseDayOfWeek(dow: DayOfWeek): String = when (dow) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }
}
