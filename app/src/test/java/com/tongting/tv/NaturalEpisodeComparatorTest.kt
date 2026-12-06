package com.tongting.tv

import com.tongting.tv.domain.NaturalEpisodeComparator
import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalEpisodeComparatorTest {

    @Test
    fun sortsSeasonEpisodeNaturally() {
        val input = listOf(
            "Peppa.S01E10.Gardening.mp4",
            "Peppa.S01E02.Muddy.mp4",
            "Peppa.S01E01.Puddles.mp4",
            "Peppa.S02E01.Bubbles.mp4"
        )
        val sorted = input.sortedWith(NaturalEpisodeComparator)
        assertEquals(
            listOf(
                "Peppa.S01E01.Puddles.mp4",
                "Peppa.S01E02.Muddy.mp4",
                "Peppa.S01E10.Gardening.mp4",
                "Peppa.S02E01.Bubbles.mp4"
            ),
            sorted
        )
    }

    @Test
    fun sortsChineseEpisodeNumbersCorrectly() {
        val input = listOf("第10集 小鼠波波.mkv", "第2集 小鼠波波.mkv", "第1集 小鼠波波.mkv")
        val sorted = input.sortedWith(NaturalEpisodeComparator)
        assertEquals(
            listOf("第1集 小鼠波波.mkv", "第2集 小鼠波波.mkv", "第10集 小鼠波波.mkv"),
            sorted
        )
    }

    @Test
    fun sortsPlainNumericPrefixesWithoutLexicographicBug() {
        val input = listOf("10_Wheels.mp3", "2_Twinkle.mp3", "1_ABC.mp3")
        val sorted = input.sortedWith(NaturalEpisodeComparator)
        assertEquals(listOf("1_ABC.mp3", "2_Twinkle.mp3", "10_Wheels.mp3"), sorted)
    }
}
