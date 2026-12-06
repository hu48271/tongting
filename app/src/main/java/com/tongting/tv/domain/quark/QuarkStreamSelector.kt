package com.tongting.tv.domain.quark

import com.tongting.tv.data.prefs.QuarkQuality

/**
 * Pure stream selection & fallback policy for Quark Cloud Drive playback.
 * Supports VIP original direct stream with automatic HLS fallback, quality switching,
 * and bandwidth-saving selection during screen-off audio listening.
 */
object QuarkStreamSelector {

    fun select(
        preferredQuality: QuarkQuality,
        isAudioOnly: Boolean,
        isAudioOff: Boolean,
        originalDownloadUrl: String?,
        transcodedOptions: List<QuarkQualityOption>,
        headers: Map<String, String>
    ): ResolvedPlayStream? {
        val allOptions = mutableListOf<QuarkQualityOption>()
        if (!originalDownloadUrl.isNullOrBlank()) {
            allOptions += QuarkQualityOption(
                quality = QuarkQuality.ORIGINAL,
                label = QuarkQuality.ORIGINAL.label,
                url = originalDownloadUrl,
                isHls = originalDownloadUrl.contains(".m3u8", ignoreCase = true),
                resolutionRank = 100
            )
        }
        val sortedTranscoded = transcodedOptions
            .filter { it.url.isNotBlank() }
            .distinctBy { it.quality }
            .sortedByDescending { it.resolutionRank }
        allOptions += sortedTranscoded

        if (allOptions.isEmpty()) return null

        // 1. Pure audio files always play directly from original URL
        if (isAudioOnly) {
            val pick = allOptions.firstOrNull { it.quality == QuarkQuality.ORIGINAL } ?: allOptions.first()
            return ResolvedPlayStream(
                primaryUrl = pick.url,
                isHls = pick.isHls,
                activeQuality = pick.quality,
                activeQualityLabel = pick.label,
                headers = headers,
                availableQualities = allOptions,
                fallbackUsed = false
            )
        }

        // 2. Screen-off audio listening on video files: pick lowest bandwidth transcoded stream if available
        if (isAudioOff && sortedTranscoded.isNotEmpty()) {
            val lightPick = sortedTranscoded.minByOrNull { it.resolutionRank } ?: sortedTranscoded.last()
            return ResolvedPlayStream(
                primaryUrl = lightPick.url,
                isHls = lightPick.isHls,
                activeQuality = lightPick.quality,
                activeQualityLabel = "${lightPick.label}(省流熏听)",
                headers = headers,
                availableQualities = allOptions,
                fallbackUsed = false
            )
        }

        // 3. Honor user's preferred quality if available
        val exact = allOptions.firstOrNull { it.quality == preferredQuality }
        if (exact != null) {
            return ResolvedPlayStream(
                primaryUrl = exact.url,
                isHls = exact.isHls,
                activeQuality = exact.quality,
                activeQualityLabel = exact.label,
                headers = headers,
                availableQualities = allOptions,
                fallbackUsed = false
            )
        }

        // 4. Fallback: if ORIGINAL was requested but unavailable (e.g., risk limit), pick highest HLS
        val fallback = if (preferredQuality == QuarkQuality.ORIGINAL) {
            sortedTranscoded.firstOrNull() ?: allOptions.first()
        } else {
            // Closest transcoded quality or original
            sortedTranscoded.firstOrNull() ?: allOptions.first()
        }

        return ResolvedPlayStream(
            primaryUrl = fallback.url,
            isHls = fallback.isHls,
            activeQuality = fallback.quality,
            activeQualityLabel = fallback.label,
            headers = headers,
            availableQualities = allOptions,
            fallbackUsed = true
        )
    }
}
