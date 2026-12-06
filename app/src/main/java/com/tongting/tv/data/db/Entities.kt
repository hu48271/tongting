package com.tongting.tv.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "collections")
data class MediaCollectionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val folderPath: String,
    val coverPath: String? = null,
    val mediaKind: String = MEDIA_KIND_VIDEO,
    val episodeCount: Int = 0,
    val enabledInFreeMode: Boolean = true,
    val sortOrder: Int = 0,
    val lastScannedAt: Long = 0L,
    val sourceType: String = SOURCE_LOCAL,
    val cloudFolderFid: String? = null
) {
    companion object {
        const val MEDIA_KIND_VIDEO = "VIDEO"
        const val MEDIA_KIND_AUDIO = "AUDIO"
        const val MEDIA_KIND_MIXED = "MIXED"
        const val SOURCE_LOCAL = "LOCAL"
        const val SOURCE_QUARK = "QUARK"
    }
}

@Entity(
    tableName = "episodes",
    indices = [Index(value = ["collectionId", "episodeIndex"])]
)
data class MediaEpisodeEntity(
    @PrimaryKey val id: String,
    val collectionId: String,
    val title: String,
    val filePath: String,
    val episodeIndex: Int,
    val durationMs: Long = 0L,
    val isAudioOnly: Boolean = false,
    val thumbnailPath: String? = null,
    val watchCount: Int = 0,
    val listenCount: Int = 0,
    val watchSecondsTotal: Int = 0,
    val listenSecondsTotal: Int = 0,
    val lastPositionMs: Long = 0L,
    val lastPlayedAt: Long = 0L,
    val sourceType: String = MediaCollectionEntity.SOURCE_LOCAL,
    val cloudFid: String? = null,
    val fileSizeBytes: Long = 0L,
    val cloudThumbUrl: String? = null
) {
    val isQuarkCloud: Boolean get() = sourceType == MediaCollectionEntity.SOURCE_QUARK && !cloudFid.isNullOrBlank()
}

@Entity(tableName = "study_plans")
data class StudyPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val collectionId: String,
    val startEpisodeIndex: Int = 1,
    val endEpisodeIndex: Int = 0,
    val strategy: String = STRATEGY_BATCH_CYCLE,
    val batchSize: Int = 3,
    val cycleDays: Int = 7,
    val reviewIntervalsCsv: String = "7,14",
    val currentDay: Int = 1,
    val lastAdvancedDate: String = "",
    val autoAdvanceByCalendar: Boolean = false,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val STRATEGY_BATCH_CYCLE = "BATCH_CYCLE"
        const val STRATEGY_SLIDING_WINDOW = "SLIDING_WINDOW"
    }
}

@Entity(
    tableName = "playback_logs",
    indices = [
        Index(value = ["dateKey"]),
        Index(value = ["dateKey", "episodeId", "mode"], unique = true)
    ]
)
data class PlaybackLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dateKey: String,
    val episodeId: String,
    val collectionId: String,
    val mode: String,
    val durationSeconds: Int = 0,
    val completedCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val MODE_WATCH = "WATCH"
        const val MODE_AUDIO_LISTEN = "AUDIO_LISTEN"
    }
}

@Entity(tableName = "daily_bonuses")
data class DailyBonusEntity(
    @PrimaryKey val dateKey: String,
    val bonusMinutes: Int = 0,
    val elderBonusMinutesUsed: Int = 0,
    val elderBonusCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

data class DailySummaryRow(
    val dateKey: String,
    val watchSeconds: Int,
    val listenSeconds: Int,
    val completedTotal: Int
)

data class EpisodeStatRow(
    val episodeId: String,
    val collectionId: String,
    val collectionTitle: String,
    val episodeTitle: String,
    val episodeIndex: Int,
    val watchCount: Int,
    val listenCount: Int,
    val watchSecondsTotal: Int,
    val listenSecondsTotal: Int
)
