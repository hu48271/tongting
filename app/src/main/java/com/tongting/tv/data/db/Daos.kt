package com.tongting.tv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {
    @Query("SELECT * FROM collections ORDER BY sortOrder ASC, title ASC")
    fun observeAll(): Flow<List<MediaCollectionEntity>>

    @Query("SELECT * FROM collections WHERE enabledInFreeMode = 1 ORDER BY sortOrder ASC, title ASC")
    fun observeEnabled(): Flow<List<MediaCollectionEntity>>

    @Query("SELECT * FROM collections ORDER BY sortOrder ASC, title ASC")
    suspend fun getAll(): List<MediaCollectionEntity>

    @Query("SELECT * FROM collections WHERE sourceType = :sourceType ORDER BY sortOrder ASC, title ASC")
    suspend fun getBySourceType(sourceType: String): List<MediaCollectionEntity>

    @Query("SELECT * FROM collections WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaCollectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaCollectionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaCollectionEntity)

    @Query("UPDATE collections SET enabledInFreeMode = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("DELETE FROM collections WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM collections WHERE sourceType = :sourceType AND id NOT IN (:keepIds)")
    suspend fun deleteBySourceNotIn(sourceType: String, keepIds: List<String>)

    @Query("DELETE FROM collections WHERE sourceType = :sourceType")
    suspend fun deleteBySource(sourceType: String)

    @Query("DELETE FROM collections WHERE id NOT IN (:keepIds)")
    suspend fun deleteNotIn(keepIds: List<String>)

    @Query("DELETE FROM collections")
    suspend fun deleteAll()
}

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM episodes WHERE collectionId = :collectionId ORDER BY episodeIndex ASC")
    fun observeByCollection(collectionId: String): Flow<List<MediaEpisodeEntity>>

    @Query("SELECT * FROM episodes ORDER BY collectionId ASC, episodeIndex ASC")
    fun observeAll(): Flow<List<MediaEpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE collectionId = :collectionId ORDER BY episodeIndex ASC")
    suspend fun getByCollection(collectionId: String): List<MediaEpisodeEntity>

    @Query("SELECT * FROM episodes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaEpisodeEntity?

    @Query("SELECT * FROM episodes WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<String>): List<MediaEpisodeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaEpisodeEntity>)

    @Query(
        """
        UPDATE episodes
        SET watchSecondsTotal = watchSecondsTotal + :addWatchSec,
            listenSecondsTotal = listenSecondsTotal + :addListenSec,
            watchCount = watchCount + :addWatchCount,
            listenCount = listenCount + :addListenCount,
            lastPositionMs = :positionMs,
            lastPlayedAt = :playedAt
        WHERE id = :episodeId
        """
    )
    suspend fun recordProgress(
        episodeId: String,
        addWatchSec: Int,
        addListenSec: Int,
        addWatchCount: Int,
        addListenCount: Int,
        positionMs: Long,
        playedAt: Long
    )

    @Query("DELETE FROM episodes WHERE collectionId = :collectionId AND id NOT IN (:keepIds)")
    suspend fun deleteStaleInCollection(collectionId: String, keepIds: List<String>)

    @Query("DELETE FROM episodes WHERE collectionId = :collectionId")
    suspend fun deleteByCollection(collectionId: String)

    @Query("DELETE FROM episodes WHERE sourceType = :sourceType AND collectionId NOT IN (:keepCollectionIds)")
    suspend fun deleteBySourceMissingCollections(sourceType: String, keepCollectionIds: List<String>)

    @Query("DELETE FROM episodes WHERE sourceType = :sourceType")
    suspend fun deleteBySource(sourceType: String)

    @Query("DELETE FROM episodes WHERE collectionId NOT IN (:keepCollectionIds)")
    suspend fun deleteByMissingCollections(keepCollectionIds: List<String>)

    @Query("DELETE FROM episodes")
    suspend fun deleteAll()

    @Query(
        """
        SELECT e.id AS episodeId,
               e.collectionId AS collectionId,
               c.title AS collectionTitle,
               e.title AS episodeTitle,
               e.episodeIndex AS episodeIndex,
               e.watchCount AS watchCount,
               e.listenCount AS listenCount,
               e.watchSecondsTotal AS watchSecondsTotal,
               e.listenSecondsTotal AS listenSecondsTotal
        FROM episodes e
        INNER JOIN collections c ON e.collectionId = c.id
        WHERE e.watchSecondsTotal > 0 OR e.listenSecondsTotal > 0 OR e.watchCount > 0 OR e.listenCount > 0
        ORDER BY (e.watchCount + e.listenCount) DESC, (e.watchSecondsTotal + e.listenSecondsTotal) DESC
        LIMIT :limit
        """
    )
    fun observeTopEpisodeStats(limit: Int = 50): Flow<List<EpisodeStatRow>>

    @Query(
        """
        SELECT e.id AS episodeId,
               e.collectionId AS collectionId,
               c.title AS collectionTitle,
               e.title AS episodeTitle,
               e.episodeIndex AS episodeIndex,
               e.watchCount AS watchCount,
               e.listenCount AS listenCount,
               e.watchSecondsTotal AS watchSecondsTotal,
               e.listenSecondsTotal AS listenSecondsTotal
        FROM episodes e
        INNER JOIN collections c ON e.collectionId = c.id
        WHERE e.watchSecondsTotal > 0 OR e.listenSecondsTotal > 0 OR e.watchCount > 0 OR e.listenCount > 0
        ORDER BY (e.watchCount + e.listenCount) DESC, (e.watchSecondsTotal + e.listenSecondsTotal) DESC
        LIMIT :limit
        """
    )
    suspend fun getTopEpisodeStats(limit: Int = 100): List<EpisodeStatRow>
}

@Dao
interface StudyPlanDao {
    @Query("SELECT * FROM study_plans ORDER BY isActive DESC, createdAt DESC")
    fun observeAll(): Flow<List<StudyPlanEntity>>

    @Query("SELECT * FROM study_plans WHERE isActive = 1 ORDER BY createdAt ASC")
    fun observeActive(): Flow<List<StudyPlanEntity>>

    @Query("SELECT * FROM study_plans ORDER BY isActive DESC, createdAt DESC")
    suspend fun getAll(): List<StudyPlanEntity>

    @Query("SELECT * FROM study_plans WHERE isActive = 1 ORDER BY createdAt ASC")
    suspend fun getActive(): List<StudyPlanEntity>

    @Query("SELECT * FROM study_plans WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): StudyPlanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(plan: StudyPlanEntity): Long

    @Update
    suspend fun update(plan: StudyPlanEntity)

    @Query("DELETE FROM study_plans WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE study_plans SET currentDay = :day, lastAdvancedDate = :dateKey WHERE id = :id")
    suspend fun updateProgress(id: Long, day: Int, dateKey: String)

    @Query("UPDATE study_plans SET isActive = :active WHERE id = :id")
    suspend fun setActive(id: Long, active: Boolean)
}

@Dao
interface PlaybackLogDao {
    @Query("SELECT * FROM playback_logs WHERE dateKey = :dateKey AND episodeId = :episodeId AND mode = :mode LIMIT 1")
    suspend fun find(dateKey: String, episodeId: String, mode: String): PlaybackLogEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: PlaybackLogEntity): Long

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN mode = 'WATCH' THEN durationSeconds ELSE 0 END), 0)
        FROM playback_logs
        WHERE dateKey = :dateKey
        """
    )
    fun observeWatchSecondsForDate(dateKey: String): Flow<Int>

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN mode = 'AUDIO_LISTEN' THEN durationSeconds ELSE 0 END), 0)
        FROM playback_logs
        WHERE dateKey = :dateKey
        """
    )
    fun observeListenSecondsForDate(dateKey: String): Flow<Int>

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN mode = 'WATCH' THEN durationSeconds ELSE 0 END), 0)
        FROM playback_logs
        WHERE dateKey = :dateKey
        """
    )
    suspend fun getWatchSecondsForDate(dateKey: String): Int

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN mode = 'AUDIO_LISTEN' THEN durationSeconds ELSE 0 END), 0)
        FROM playback_logs
        WHERE dateKey = :dateKey
        """
    )
    suspend fun getListenSecondsForDate(dateKey: String): Int

    @Query(
        """
        SELECT dateKey,
               COALESCE(SUM(CASE WHEN mode = 'WATCH' THEN durationSeconds ELSE 0 END), 0) AS watchSeconds,
               COALESCE(SUM(CASE WHEN mode = 'AUDIO_LISTEN' THEN durationSeconds ELSE 0 END), 0) AS listenSeconds,
               COALESCE(SUM(completedCount), 0) AS completedTotal
        FROM playback_logs
        WHERE dateKey >= :sinceDateKey
        GROUP BY dateKey
        ORDER BY dateKey ASC
        """
    )
    fun observeDailySummariesSince(sinceDateKey: String): Flow<List<DailySummaryRow>>

    @Query(
        """
        SELECT dateKey,
               COALESCE(SUM(CASE WHEN mode = 'WATCH' THEN durationSeconds ELSE 0 END), 0) AS watchSeconds,
               COALESCE(SUM(CASE WHEN mode = 'AUDIO_LISTEN' THEN durationSeconds ELSE 0 END), 0) AS listenSeconds,
               COALESCE(SUM(completedCount), 0) AS completedTotal
        FROM playback_logs
        WHERE dateKey >= :sinceDateKey
        GROUP BY dateKey
        ORDER BY dateKey ASC
        """
    )
    suspend fun getDailySummariesSince(sinceDateKey: String): List<DailySummaryRow>
}

@Dao
interface DailyBonusDao {
    @Query("SELECT * FROM daily_bonuses WHERE dateKey = :dateKey LIMIT 1")
    fun observeByDate(dateKey: String): Flow<DailyBonusEntity?>

    @Query("SELECT * FROM daily_bonuses WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getByDate(dateKey: String): DailyBonusEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bonus: DailyBonusEntity)
}
