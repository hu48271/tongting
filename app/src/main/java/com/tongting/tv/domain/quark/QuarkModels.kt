package com.tongting.tv.domain.quark

import com.tongting.tv.data.prefs.QuarkQuality

data class QuarkQrSession(
    val token: String,
    val requestId: String,
    val qrContentUrl: String,
    val createdAt: Long = System.currentTimeMillis()
)

sealed interface QuarkQrPollResult {
    data object Waiting : QuarkQrPollResult
    data object Expired : QuarkQrPollResult
    data class Confirmed(val serviceTicket: String) : QuarkQrPollResult
    data class Error(val message: String) : QuarkQrPollResult
}

data class QuarkAccountInfo(
    val nickname: String,
    val isVip: Boolean,
    val memberLabel: String,
    val totalCapacityBytes: Long = 0L,
    val usedCapacityBytes: Long = 0L
)

data class QuarkFileItem(
    val fid: String,
    val name: String,
    val isDir: Boolean,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val thumbnailUrl: String? = null,
    val isVideo: Boolean = false,
    val isAudio: Boolean = false
)

data class QuarkQualityOption(
    val quality: QuarkQuality,
    val label: String,
    val url: String,
    val isHls: Boolean,
    val resolutionRank: Int = 0
)

data class ResolvedPlayStream(
    val primaryUrl: String,
    val isHls: Boolean,
    val activeQuality: QuarkQuality,
    val activeQualityLabel: String,
    val headers: Map<String, String>,
    val availableQualities: List<QuarkQualityOption>,
    val fallbackUsed: Boolean = false
)

data class QuarkImportResult(
    val importedCollections: Int,
    val importedEpisodes: Int,
    val summary: String
)

class QuarkAuthExpiredException(message: String = "夸克网盘登录已失效，请家长重新扫码登录") : Exception(message)
