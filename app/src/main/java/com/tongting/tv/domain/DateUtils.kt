package com.tongting.tv.domain

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

object DateUtils {
    private val formatter: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

    fun todayKey(): String = LocalDate.now().format(formatter)

    fun daysAgoKey(daysAgo: Long): String = LocalDate.now().minusDays(daysAgo).format(formatter)

    fun currentHour(): Int = LocalTime.now().hour

    fun formatDurationMinutes(seconds: Int): String {
        val totalMin = seconds / 60
        val remSec = seconds % 60
        return when {
            totalMin >= 60 -> {
                val h = totalMin / 60
                val m = totalMin % 60
                if (m == 0) "${h}小时" else "${h}小时${m}分"
            }
            totalMin > 0 -> "${totalMin}分钟"
            remSec > 0 -> "${remSec}秒"
            else -> "0分钟"
        }
    }

    fun formatClockMmSs(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val m = safe / 60
        val s = safe % 60
        return "%02d:%02d".format(m, s)
    }

    fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L).toInt()
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
}
