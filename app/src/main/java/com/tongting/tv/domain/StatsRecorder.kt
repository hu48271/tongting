package com.tongting.tv.domain

import com.tongting.tv.data.db.EpisodeDao
import com.tongting.tv.data.db.PlaybackLogDao
import com.tongting.tv.data.db.PlaybackLogEntity
import com.tongting.tv.data.db.StudyPlanDao

/**
 * Dual-track playback statistics recorder.
 * Separately records WATCH (screen on video) and AUDIO_LISTEN (screen-off listening or audio files),
 * commits periodic heartbeats, and updates episode completion counts (>= 80% progress).
 */
class StatsRecorder(
    private val playbackLogDao: PlaybackLogDao,
    private val episodeDao: EpisodeDao,
    private val studyPlanDao: StudyPlanDao
) {
    suspend fun recordHeartbeat(
        episodeId: String,
        collectionId: String,
        isAudioListenMode: Boolean,
        deltaSeconds: Int,
        positionMs: Long,
        markCompleted: Boolean
    ) {
        if (deltaSeconds <= 0 && !markCompleted) return

        val dateKey = DateUtils.todayKey()
        val mode = if (isAudioListenMode) {
            PlaybackLogEntity.MODE_AUDIO_LISTEN
        } else {
            PlaybackLogEntity.MODE_WATCH
        }

        val existing = playbackLogDao.find(dateKey, episodeId, mode)
        val addCompleted = if (markCompleted) 1 else 0
        val updated = if (existing == null) {
            PlaybackLogEntity(
                dateKey = dateKey,
                episodeId = episodeId,
                collectionId = collectionId,
                mode = mode,
                durationSeconds = deltaSeconds.coerceAtLeast(0),
                completedCount = addCompleted,
                updatedAt = System.currentTimeMillis()
            )
        } else {
            existing.copy(
                durationSeconds = existing.durationSeconds + deltaSeconds.coerceAtLeast(0),
                completedCount = existing.completedCount + addCompleted,
                updatedAt = System.currentTimeMillis()
            )
        }
        playbackLogDao.upsert(updated)

        episodeDao.recordProgress(
            episodeId = episodeId,
            addWatchSec = if (!isAudioListenMode) deltaSeconds.coerceAtLeast(0) else 0,
            addListenSec = if (isAudioListenMode) deltaSeconds.coerceAtLeast(0) else 0,
            addWatchCount = if (!isAudioListenMode) addCompleted else 0,
            addListenCount = if (isAudioListenMode) addCompleted else 0,
            positionMs = positionMs,
            playedAt = System.currentTimeMillis()
        )
    }

    /**
     * Checks active study plans once per day:
     * - If autoAdvanceByCalendar = true and lastAdvancedDate != today, advance by 1 day.
     * - Otherwise, parents can advance manually or after completing today's plan.
     */
    suspend fun maybeAutoAdvancePlans() {
        val today = DateUtils.todayKey()
        val activePlans = studyPlanDao.getActive()
        for (plan in activePlans) {
            if (plan.autoAdvanceByCalendar && plan.lastAdvancedDate.isNotBlank() && plan.lastAdvancedDate < today) {
                studyPlanDao.updateProgress(plan.id, plan.currentDay + 1, today)
            } else if (plan.lastAdvancedDate.isBlank()) {
                studyPlanDao.updateProgress(plan.id, plan.currentDay, today)
            }
        }
    }
}
