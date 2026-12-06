package com.tongting.tv.domain

/**
 * Natural episode ordering that handles common kids show naming patterns:
 * - "S01E02 - Muddy Puddles.mp4"
 * - "EP10_Maisy.mkv"
 * - "第2集 小猪佩奇.mp4" vs "第10集 小猪佩奇.mp4"
 * - "01_ABC_Song.mp3" vs "10_Wheels.mp3"
 */
object NaturalEpisodeComparator : Comparator<String> {
    private val seasonEpisodeRegex = Regex("""(?i)S(\d{1,3})\s*E(\d{1,4})""")
    private val epRegex = Regex("""(?i)(?:EP|E|第)\s*(\d{1,4})\s*(?:集|话|期|课)?""")
    private val tokenRegex = Regex("""(\d+|\D+)""")

    data class EpisodeSortKey(
        val season: Int?,
        val episode: Int?,
        val original: String
    )

    fun extractKey(name: String): EpisodeSortKey {
        val clean = name.substringBeforeLast('.')
        seasonEpisodeRegex.find(clean)?.let { m ->
            return EpisodeSortKey(
                season = m.groupValues[1].toIntOrNull(),
                episode = m.groupValues[2].toIntOrNull(),
                original = clean
            )
        }
        epRegex.find(clean)?.let { m ->
            return EpisodeSortKey(
                season = null,
                episode = m.groupValues[1].toIntOrNull(),
                original = clean
            )
        }
        return EpisodeSortKey(null, null, clean)
    }

    override fun compare(a: String, b: String): Int {
        val ka = extractKey(a)
        val kb = extractKey(b)

        if (ka.episode != null && kb.episode != null) {
            val sa = ka.season ?: 1
            val sb = kb.season ?: 1
            if (sa != sb) return sa.compareTo(sb)
            if (ka.episode != kb.episode) return ka.episode.compareTo(kb.episode)
        }

        val tokensA = tokenRegex.findAll(ka.original).map { it.value }.toList()
        val tokensB = tokenRegex.findAll(kb.original).map { it.value }.toList()
        val max = minOf(tokensA.size, tokensB.size)

        for (i in 0 until max) {
            val ta = tokensA[i]
            val tb = tokensB[i]
            val na = ta.toLongOrNull()
            val nb = tb.toLongOrNull()
            val cmp = if (na != null && nb != null) {
                na.compareTo(nb)
            } else {
                ta.compareTo(tb, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return tokensA.size.compareTo(tokensB.size)
    }
}
