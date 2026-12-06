package com.tongting.tv.domain.apps

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin Morandi matte brand color extractor for Android TV tiles (JVM unit-testable).
 * Given ARGB pixels of an app icon, preserves the brand's hue while normalizing saturation
 * and lightness into a calm, understated Morandi matte palette (S: 16%..28%, L: 36%..44% top,
 * 26%..34% bottom) so every 16:9 tile sits harmoniously above landscape wallpapers.
 */
object TileColorExtractor {

    /**
     * Curated deep smoked Morandi matte gradient pairs (calibrated for wide-gamut TV panels).
     */
    private val fallbackPalettes: List<Pair<Int, Int>> = listOf(
        0xFF5A4F47.toInt() to 0xFF403731.toInt(), // Deep Warm Taupe
        0xFF414E5C.toInt() to 0xFF2E3843.toInt(), // Deep Mist Slate
        0xFF3C504C.toInt() to 0xFF2A3936.toInt(), // Deep Pine-Sage
        0xFF59474E.toInt() to 0xFF3E3136.toInt(), // Deep Dusty Mauve
        0xFF434F54.toInt() to 0xFF2F383C.toInt(), // Deep Nordic Slate
        0xFF574B44.toInt() to 0xFF3E3530.toInt()  // Deep Smoked Clay
    )

    fun extractGradientPair(pixels: IntArray, width: Int, height: Int, seedKey: String = ""): Pair<Int, Int> {
        if (pixels.isEmpty() || width <= 0 || height <= 0) {
            return fallbackFor(seedKey)
        }

        // 1. Sample all opaque pixels, strongly preferring chromatic brand pixels over white/black borders
        val vibrant = mutableListOf<Int>()
        val allOpaque = mutableListOf<Int>()
        val step = max(1, pixels.size / 1024)
        var i = 0
        while (i < pixels.size) {
            val c = pixels[i]
            if (alpha(c) >= 180) {
                allOpaque += c
                val sat = hsvSaturation(c)
                val lum = luminance(c)
                if (sat >= 0.20f && lum in 0.12f..0.92f) {
                    vibrant += c
                }
            }
            i += step
        }

        val chosen = findDominantColor(vibrant)
            ?: findDominantColor(allOpaque)
            ?: return fallbackFor(seedKey)

        // If the icon is effectively monochrome (pure white/gray/black), pick a refined deterministic Morandi tone
        if (hsvSaturation(chosen) < 0.10f) {
            return fallbackFor(seedKey)
        }

        return buildGradientFromBase(chosen)
    }

    /**
     * Normalizes any ARGB brand color into a deep, understated smoked Morandi gradient pair (top, bottom),
     * calibrated so wide-gamut / Vivid-mode TV panels never blow colors out into bright candy pastels.
     */
    fun buildGradientFromBase(argb: Int): Pair<Int, Int> {
        val (h, s, l) = rgbToHsl(red(argb), green(argb), blue(argb))

        // Near-neutral grayscale -> deep Nordic charcoal slate
        if (s < 0.08f) {
            return 0xFF464E58.toInt() to 0xFF31373F.toInt()
        }

        // Deep smoked Morandi clamp for TV panels: whisper of hue (8%..15% sat), calm dark-matte lightness (25%..31% -> 18%..23%)
        val morandiSat = (0.08f + (s.coerceIn(0f, 1f) * 0.07f)).coerceIn(0.08f, 0.15f)
        val topLight = (0.25f + (l.coerceIn(0f, 1f) * 0.05f)).coerceIn(0.25f, 0.30f)
        val botLight = (topLight - 0.07f).coerceIn(0.18f, 0.23f)

        val top = hslToArgb(h, morandiSat, topLight)
        val bottom = hslToArgb(h, (morandiSat * 0.90f).coerceIn(0.07f, 0.14f), botLight)
        return top to bottom
    }

    fun fallbackFor(seedKey: String): Pair<Int, Int> {
        val idx = abs(seedKey.hashCode()) % fallbackPalettes.size
        return fallbackPalettes[idx]
    }

    internal fun rgbToHsl(rInt: Int, gInt: Int, bInt: Int): Triple<Float, Float, Float> {
        val r = rInt / 255f
        val g = gInt / 255f
        val b = bInt / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val l = (maxC + minC) / 2f
        val d = maxC - minC
        if (d < 0.0001f) {
            return Triple(0f, 0f, l)
        }
        val s = if (l > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
        val hRaw = when (maxC) {
            r -> ((g - b) / d) + (if (g < b) 6f else 0f)
            g -> ((b - r) / d) + 2f
            else -> ((r - g) / d) + 4f
        }
        return Triple((hRaw * 60f) % 360f, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
    }

    internal fun hslToArgb(hDeg: Float, s: Float, l: Float): Int {
        val h = ((hDeg % 360f) + 360f) % 360f / 360f
        if (s <= 0.0001f) {
            val v = (l * 255f).toInt().coerceIn(0, 255)
            return packArgb(255, v, v, v)
        }
        val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
        val p = 2f * l - q
        val r = (hueToRgb(p, q, h + 1f / 3f) * 255f).toInt().coerceIn(0, 255)
        val g = (hueToRgb(p, q, h) * 255f).toInt().coerceIn(0, 255)
        val b = (hueToRgb(p, q, h - 1f / 3f) * 255f).toInt().coerceIn(0, 255)
        return packArgb(255, r, g, b)
    }

    private fun hueToRgb(p: Float, q: Float, tIn: Float): Float {
        var t = tIn
        if (t < 0f) t += 1f
        if (t > 1f) t -= 1f
        return when {
            t < 1f / 6f -> p + (q - p) * 6f * t
            t < 1f / 2f -> q
            t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
            else -> p
        }
    }

    private fun findDominantColor(colors: List<Int>): Int? {
        if (colors.isEmpty()) return null
        val counts = HashMap<Int, Int>()
        val sumR = HashMap<Int, Long>()
        val sumG = HashMap<Int, Long>()
        val sumB = HashMap<Int, Long>()

        for (c in colors) {
            val r = red(c)
            val g = green(c)
            val b = blue(c)
            val key = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
            counts[key] = (counts[key] ?: 0) + 1
            sumR[key] = (sumR[key] ?: 0L) + r
            sumG[key] = (sumG[key] ?: 0L) + g
            sumB[key] = (sumB[key] ?: 0L) + b
        }

        val bestKey = counts.maxByOrNull { it.value }?.key ?: return null
        val cnt = counts[bestKey] ?: return null
        return packArgb(
            255,
            (sumR[bestKey]!! / cnt).toInt().coerceIn(0, 255),
            (sumG[bestKey]!! / cnt).toInt().coerceIn(0, 255),
            (sumB[bestKey]!! / cnt).toInt().coerceIn(0, 255)
        )
    }

    private fun alpha(c: Int): Int = (c ushr 24) and 0xFF
    private fun red(c: Int): Int = (c ushr 16) and 0xFF
    private fun green(c: Int): Int = (c ushr 8) and 0xFF
    private fun blue(c: Int): Int = c and 0xFF

    private fun packArgb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun luminance(c: Int): Float {
        return (0.299f * red(c) + 0.587f * green(c) + 0.114f * blue(c)) / 255f
    }

    private fun hsvSaturation(c: Int): Float {
        val r = red(c) / 255f
        val g = green(c) / 255f
        val b = blue(c) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        if (maxC <= 0.001f) return 0f
        return (maxC - minC) / maxC
    }
}
