package com.tongting.tv.domain

import com.tongting.tv.data.db.MediaEpisodeEntity
import com.tongting.tv.data.db.StudyPlanEntity

enum class ScheduledTag(val label: String) {
    NEW("今日新学"),
    CYCLE("循环精看"),
    REVIEW("自动复习")
}

data class ScheduledEpisodeItem(
    val planId: Long,
    val planName: String,
    val collectionTitle: String,
    val episode: MediaEpisodeEntity,
    val tag: ScheduledTag,
    val cycleLabel: String
)

data class PlanPreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val strategy: String,
    val batchSize: Int,
    val cycleDays: Int,
    val reviewIntervalsCsv: String
)

/**
 * Pure scheduling engine for kids enlightenment routes (e.g., 庆爸路线 / 批次循环 / 滚动复习).
 */
object PlanScheduler {

    val presets: List<PlanPreset> = listOf(
        PlanPreset(
            id = "qingba_7d",
            title = "庆爸经典 · 7天高频循环",
            subtitle = "每批 3 集连看 7 天，自动在第 7/14 天回炉复习旧批次",
            strategy = StudyPlanEntity.STRATEGY_BATCH_CYCLE,
            batchSize = 3,
            cycleDays = 7,
            reviewIntervalsCsv = "7,14"
        ),
        PlanPreset(
            id = "sliding_daily",
            title = "滚动推进 · 每天1集新+3集旧",
            subtitle = "每天推进 1 集新内容，同时自动复习前 3 集，平滑衔接",
            strategy = StudyPlanEntity.STRATEGY_SLIDING_WINDOW,
            batchSize = 1,
            cycleDays = 4,
            reviewIntervalsCsv = "3"
        ),
        PlanPreset(
            id = "audio_5d",
            title = "磨耳朵儿歌 · 5天循环",
            subtitle = "每批 5 首/集循环 5 天，适合早晚熏听磨耳朵",
            strategy = StudyPlanEntity.STRATEGY_BATCH_CYCLE,
            batchSize = 5,
            cycleDays = 5,
            reviewIntervalsCsv = "5,10"
        ),
        PlanPreset(
            id = "light_3d",
            title = "轻度启蒙 · 3天小循环",
            subtitle = "每批 2 集连看 3 天，节奏轻松适合低龄起步",
            strategy = StudyPlanEntity.STRATEGY_BATCH_CYCLE,
            batchSize = 2,
            cycleDays = 3,
            reviewIntervalsCsv = "6"
        )
    )

    fun parseIntervals(csv: String): List<Int> =
        csv.split(",", "，", " ")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .distinct()
            .sorted()

    fun scheduleForDay(
        plan: StudyPlanEntity,
        collectionTitle: String,
        allCollectionEpisodes: List<MediaEpisodeEntity>,
        dayNumber: Int = plan.currentDay
    ): List<ScheduledEpisodeItem> {
        if (allCollectionEpisodes.isEmpty()) return emptyList()
        val safeDay = dayNumber.coerceAtLeast(1)
        val sorted = allCollectionEpisodes.sortedBy { it.episodeIndex }

        val startIdx = plan.startEpisodeIndex.coerceAtLeast(1)
        val endIdx = if (plan.endEpisodeIndex > 0) plan.endEpisodeIndex else sorted.maxOf { it.episodeIndex }
        val scoped = sorted.filter { it.episodeIndex in startIdx..endIdx }
        if (scoped.isEmpty()) return emptyList()

        return when (plan.strategy) {
            StudyPlanEntity.STRATEGY_SLIDING_WINDOW -> scheduleSlidingWindow(plan, collectionTitle, scoped, safeDay)
            else -> scheduleBatchCycle(plan, collectionTitle, scoped, safeDay)
        }
    }

    private fun scheduleBatchCycle(
        plan: StudyPlanEntity,
        collectionTitle: String,
        scoped: List<MediaEpisodeEntity>,
        day: Int
    ): List<ScheduledEpisodeItem> {
        val batchSize = plan.batchSize.coerceAtLeast(1)
        val cycleDays = plan.cycleDays.coerceAtLeast(1)
        val totalBatches = ((scoped.size + batchSize - 1) / batchSize).coerceAtLeast(1)

        val zeroBasedDay = day - 1
        val rawBatchIdx = zeroBasedDay / cycleDays
        val currentBatchIdx = rawBatchIdx % totalBatches
        val dayWithinCycle = (zeroBasedDay % cycleDays) + 1

        val result = mutableListOf<ScheduledEpisodeItem>()
        val seenIds = mutableSetOf<String>()

        fun episodesOfBatch(batchIndex: Int): List<MediaEpisodeEntity> {
            val from = batchIndex * batchSize
            if (from !in scoped.indices) return emptyList()
            val to = (from + batchSize).coerceAtMost(scoped.size)
            return scoped.subList(from, to)
        }

        val primaryTag = if (dayWithinCycle == 1) ScheduledTag.NEW else ScheduledTag.CYCLE
        val cycleText = "第${dayWithinCycle}/${cycleDays}天"

        for (ep in episodesOfBatch(currentBatchIdx)) {
            if (seenIds.add(ep.id)) {
                result += ScheduledEpisodeItem(
                    planId = plan.id,
                    planName = plan.name,
                    collectionTitle = collectionTitle,
                    episode = ep,
                    tag = primaryTag,
                    cycleLabel = cycleText
                )
            }
        }

        // Interval review: pull representative episodes from completed earlier batches
        val intervals = parseIntervals(plan.reviewIntervalsCsv)
        if (rawBatchIdx > 0 && intervals.isNotEmpty()) {
            val reviewedBatches = mutableSetOf<Int>()
            for (intervalDays in intervals) {
                val pastDay = day - intervalDays
                if (pastDay >= 1) {
                    val pastRawBatch = (pastDay - 1) / cycleDays
                    val pastBatchIdx = pastRawBatch % totalBatches
                    if (pastBatchIdx != currentBatchIdx && reviewedBatches.add(pastBatchIdx)) {
                        val pastEpisodes = episodesOfBatch(pastBatchIdx)
                        if (pastEpisodes.isNotEmpty()) {
                            // Rotate which episode from that past batch is reviewed across the cycle
                            val pick = pastEpisodes[(dayWithinCycle - 1) % pastEpisodes.size]
                            if (seenIds.add(pick.id)) {
                                result += ScheduledEpisodeItem(
                                    planId = plan.id,
                                    planName = plan.name,
                                    collectionTitle = collectionTitle,
                                    episode = pick,
                                    tag = ScheduledTag.REVIEW,
                                    cycleLabel = "${intervalDays}天回炉复习"
                                )
                            }
                        }
                    }
                }
            }
        }

        return result
    }

    private fun scheduleSlidingWindow(
        plan: StudyPlanEntity,
        collectionTitle: String,
        scoped: List<MediaEpisodeEntity>,
        day: Int
    ): List<ScheduledEpisodeItem> {
        val step = plan.batchSize.coerceAtLeast(1)
        val windowDays = plan.cycleDays.coerceAtLeast(2)
        val reviewCount = parseIntervals(plan.reviewIntervalsCsv).firstOrNull()
            ?: ((windowDays - 1) * step)

        val total = scoped.size
        val result = mutableListOf<ScheduledEpisodeItem>()
        val seenIds = mutableSetOf<String>()

        val newStart = ((day - 1) * step) % total
        for (i in 0 until step.coerceAtMost(total)) {
            val ep = scoped[(newStart + i) % total]
            if (seenIds.add(ep.id)) {
                result += ScheduledEpisodeItem(
                    planId = plan.id,
                    planName = plan.name,
                    collectionTitle = collectionTitle,
                    episode = ep,
                    tag = ScheduledTag.NEW,
                    cycleLabel = "第${day}天新学"
                )
            }
        }

        val maxAvailablePrev = ((day - 1) * step).coerceAtMost(total - result.size)
        val actualReview = reviewCount.coerceAtMost(maxAvailablePrev)
        for (offset in 1..actualReview) {
            val idx = ((newStart - offset) % total + total) % total
            val ep = scoped[idx]
            if (seenIds.add(ep.id)) {
                result += ScheduledEpisodeItem(
                    planId = plan.id,
                    planName = plan.name,
                    collectionTitle = collectionTitle,
                    episode = ep,
                    tag = ScheduledTag.REVIEW,
                    cycleLabel = "滚动复习"
                )
            }
        }
        return result
    }

    fun previewUpcomingDays(
        plan: StudyPlanEntity,
        collectionTitle: String,
        allCollectionEpisodes: List<MediaEpisodeEntity>,
        days: Int = 7
    ): List<Pair<Int, List<ScheduledEpisodeItem>>> {
        val count = days.coerceIn(1, 30)
        return (0 until count).map { offset ->
            val targetDay = plan.currentDay + offset
            targetDay to scheduleForDay(plan, collectionTitle, allCollectionEpisodes, targetDay)
        }
    }
}
