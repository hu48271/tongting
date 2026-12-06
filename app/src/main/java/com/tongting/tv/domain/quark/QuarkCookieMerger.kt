package com.tongting.tv.domain.quark

/**
 * Pure Kotlin Cookie parser & merger that keeps Quark session cookies (__pus, __puus, etc.)
 * fresh whenever API responses return updated Set-Cookie headers.
 */
object QuarkCookieMerger {

    fun sanitize(raw: String): String {
        return raw.replace("\r", "")
            .replace("\n", "")
            .trim()
            .removePrefix("Cookie:")
            .removePrefix("cookie:")
            .trim()
    }

    fun parseToMap(cookieHeader: String): LinkedHashMap<String, String> {
        val map = linkedMapOf<String, String>()
        val clean = sanitize(cookieHeader)
        if (clean.isBlank()) return map
        clean.split(";").forEach { part ->
            val trimmed = part.trim()
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val key = trimmed.substring(0, eqIdx).trim()
                val value = trimmed.substring(eqIdx + 1).trim()
                if (key.isNotEmpty()) {
                    map[key] = value
                }
            }
        }
        return map
    }

    fun mergeSetCookieHeaders(existingCookie: String, setCookieHeaders: List<String>): String {
        val merged = parseToMap(existingCookie)
        for (header in setCookieHeaders) {
            val firstSegment = header.substringBefore(';').trim()
            val eqIdx = firstSegment.indexOf('=')
            if (eqIdx > 0) {
                val key = firstSegment.substring(0, eqIdx).trim()
                val value = firstSegment.substring(eqIdx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty() && !value.equals("deleted", ignoreCase = true)) {
                    merged[key] = value
                }
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun hasEssentialSessionToken(cookieHeader: String): Boolean {
        val map = parseToMap(cookieHeader)
        return map.containsKey("__pus") || map.containsKey("__puus") || map.size >= 2
    }
}
