package com.tongting.tv

import com.tongting.tv.data.prefs.QuarkQuality
import com.tongting.tv.domain.quark.QuarkQualityOption
import com.tongting.tv.domain.quark.QuarkStreamSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuarkStreamSelectorTest {

    private val sampleHls = listOf(
        QuarkQualityOption(QuarkQuality.SUPER, "超清 1080P", "https://cdn.quark.cn/super.m3u8", true, 80),
        QuarkQualityOption(QuarkQuality.HIGH, "高清 720P", "https://cdn.quark.cn/high.m3u8", true, 60),
        QuarkQualityOption(QuarkQuality.NORMAL, "流畅 480P", "https://cdn.quark.cn/normal.m3u8", true, 40)
    )

    @Test
    fun prefersVipOriginalWhenAvailable() {
        val stream = QuarkStreamSelector.select(
            preferredQuality = QuarkQuality.ORIGINAL,
            isAudioOnly = false,
            isAudioOff = false,
            originalDownloadUrl = "https://dl.quark.cn/orig.mkv",
            transcodedOptions = sampleHls,
            headers = mapOf("Referer" to "https://pan.quark.cn/")
        )
        assertNotNull(stream)
        assertEquals(QuarkQuality.ORIGINAL, stream!!.activeQuality)
        assertEquals("https://dl.quark.cn/orig.mkv", stream.primaryUrl)
        assertFalse(stream.isHls)
        assertFalse(stream.fallbackUsed)
        assertEquals(4, stream.availableQualities.size)
    }

    @Test
    fun automaticallyFallsBackToHighestHlsWhenOriginalBlocked() {
        val stream = QuarkStreamSelector.select(
            preferredQuality = QuarkQuality.ORIGINAL,
            isAudioOnly = false,
            isAudioOff = false,
            originalDownloadUrl = null,
            transcodedOptions = sampleHls,
            headers = emptyMap()
        )
        assertNotNull(stream)
        assertEquals(QuarkQuality.SUPER, stream!!.activeQuality)
        assertTrue(stream.isHls)
        assertTrue(stream.fallbackUsed)
    }

    @Test
    fun savesBandwidthWithLowestBitrateStreamDuringAudioOffListening() {
        val stream = QuarkStreamSelector.select(
            preferredQuality = QuarkQuality.ORIGINAL,
            isAudioOnly = false,
            isAudioOff = true,
            originalDownloadUrl = "https://dl.quark.cn/huge4k.mkv",
            transcodedOptions = sampleHls,
            headers = emptyMap()
        )
        assertNotNull(stream)
        assertEquals(QuarkQuality.NORMAL, stream!!.activeQuality)
        assertEquals("https://cdn.quark.cn/normal.m3u8", stream.primaryUrl)
        assertTrue(stream.activeQualityLabel.contains("省流熏听"))
    }

    @Test
    fun pureAudioFilesAlwaysUseOriginalStream() {
        val stream = QuarkStreamSelector.select(
            preferredQuality = QuarkQuality.NORMAL,
            isAudioOnly = true,
            isAudioOff = true,
            originalDownloadUrl = "https://dl.quark.cn/song.mp3",
            transcodedOptions = emptyList(),
            headers = emptyMap()
        )
        assertNotNull(stream)
        assertEquals("https://dl.quark.cn/song.mp3", stream!!.primaryUrl)
        assertFalse(stream.isHls)
    }
}
