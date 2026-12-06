package com.tongting.tv

import com.tongting.tv.domain.quark.QuarkCookieMerger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuarkCookieMergerTest {

    @Test
    fun mergesAndRefreshesPuusFromSetCookieHeaders() {
        val initial = "__pus=old_pus; __puus=old_puus; other=abc"
        val setCookies = listOf(
            "__puus=new_fresh_puus; Path=/; HttpOnly; Secure",
            "__kp=token123; Domain=.quark.cn; Path=/",
            "expired_key=deleted; Max-Age=0"
        )
        val merged = QuarkCookieMerger.mergeSetCookieHeaders(initial, setCookies)
        val map = QuarkCookieMerger.parseToMap(merged)

        assertEquals("old_pus", map["__pus"])
        assertEquals("new_fresh_puus", map["__puus"])
        assertEquals("abc", map["other"])
        assertEquals("token123", map["__kp"])
        assertFalse(map.containsKey("expired_key"))
    }

    @Test
    fun sanitizesPastedCookiePrefixAndNewlines() {
        val raw = "Cookie: __pus=abc123;\r\n __puus=xyz789 \n"
        val clean = QuarkCookieMerger.sanitize(raw)
        assertTrue(QuarkCookieMerger.hasEssentialSessionToken(clean))
        val map = QuarkCookieMerger.parseToMap(clean)
        assertEquals("abc123", map["__pus"])
        assertEquals("xyz789", map["__puus"])
    }
}
