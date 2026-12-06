package com.tongting.tv

import com.tongting.tv.data.db.MediaEpisodeEntity
import com.tongting.tv.data.db.StudyPlanEntity
import com.tongting.tv.domain.PlanScheduler
import com.tongting.tv.domain.ScheduledTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanSchedulerTest {

    private fun sampleEpisodes(count: Int): List<MediaEpisodeEntity> =
        (1..count).map { i ->
            MediaEpisodeEntity(
                id = "ep_$i",
                collectionId = "col_1",
                title = "Episode $i",
                filePath = "/usb/maisy/E$i.mp4",
                episodeIndex = i
            )
        }

    @Test
    fun qingbaBatchCycleRepeatsFor7DaysAndTriggersReview() {
        val episodes = sampleEpisodes(12)
        val plan = StudyPlanEntity(
            id = 1L,
            name = "小鼠波波·庆爸7天循环",
            collectionId = "col_1",
            startEpisodeIndex = 1,
            endEpisodeIndex = 12,
            strategy = StudyPlanEntity.STRATEGY_BATCH_CYCLE,
            batchSize = 3,
            cycleDays = 7,
            reviewIntervalsCsv = "7,14"
        )

        // Day 1: batch 0 (E1, E2, E3), tagged NEW
        val day1 = PlanScheduler.scheduleForDay(plan, "小鼠波波", episodes, dayNumber = 1)
        assertEquals(listOf(1, 2, 3), day1.map { it.episode.episodeIndex })
        assertTrue(day1.all { it.tag == ScheduledTag.NEW })

        // Day 5: still batch 0 (E1, E2, E3), tagged CYCLE
        val day5 = PlanScheduler.scheduleForDay(plan, "小鼠波波", episodes, dayNumber = 5)
        assertEquals(listOf(1, 2, 3), day5.map { it.episode.episodeIndex })
        assertTrue(day5.all { it.tag == ScheduledTag.CYCLE })

        // Day 8: advances to batch 1 (E4, E5, E6) + 7-day review pull from batch 0 (E1)
        val day8 = PlanScheduler.scheduleForDay(plan, "小鼠波波", episodes, dayNumber = 8)
        assertEquals(listOf(4, 5, 6, 1), day8.map { it.episode.episodeIndex })
        assertEquals(ScheduledTag.NEW, day8[0].tag)
        assertEquals(ScheduledTag.REVIEW, day8[3].tag)

        // Day 15: advances to batch 2 (E7, E8, E9) + reviews from batch 1 (7d ago) and batch 0 (14d ago)
        val day15 = PlanScheduler.scheduleForDay(plan, "小鼠波波", episodes, dayNumber = 15)
        assertEquals(listOf(7, 8, 9, 4, 1), day15.map { it.episode.episodeIndex })
        assertEquals(2, day15.count { it.tag == ScheduledTag.REVIEW })
    }

    @Test
    fun slidingWindowAdvancesOneNewAndReviewsPreviousThree() {
        val episodes = sampleEpisodes(10)
        val plan = StudyPlanEntity(
            id = 2L,
            name = "每日滚动",
            collectionId = "col_1",
            startEpisodeIndex = 1,
            endEpisodeIndex = 10,
            strategy = StudyPlanEntity.STRATEGY_SLIDING_WINDOW,
            batchSize = 1,
            cycleDays = 4,
            reviewIntervalsCsv = "3"
        )

        // Day 1: only E1 new, no prior episodes to review yet
        val day1 = PlanScheduler.scheduleForDay(plan, "佩奇", episodes, dayNumber = 1)
        assertEquals(listOf(1), day1.map { it.episode.episodeIndex })

        // Day 5: E5 new + E4, E3, E2 review
        val day5 = PlanScheduler.scheduleForDay(plan, "佩奇", episodes, dayNumber = 5)
        assertEquals(listOf(5, 4, 3, 2), day5.map { it.episode.episodeIndex })
        assertEquals(ScheduledTag.NEW, day5.first().tag)
        assertEquals(3, day5.count { it.tag == ScheduledTag.REVIEW })
    }
}
