package com.tongting.tv.guard

/**
 * Pure Kotlin helper for safely manipulating Android's colon-separated
 * `enabled_accessibility_services` secure setting without ever dropping
 * OEM services such as TCL's `com.tcl.walleve` voice assistant.
 */
object AccessibilityListHelper {

    fun parse(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(':').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }

    fun containsService(raw: String?, packageName: String, className: String): Boolean {
        val full = "$packageName/$className"
        val short = if (className.startsWith(packageName)) {
            "$packageName/${className.removePrefix(packageName)}"
        } else {
            full
        }
        return parse(raw).any { it == full || it == short }
    }

    fun appendService(raw: String?, packageName: String, className: String): String {
        val target = "$packageName/$className"
        val items = parse(raw).toMutableList()
        val short = if (className.startsWith(packageName)) {
            "$packageName/${className.removePrefix(packageName)}"
        } else {
            target
        }
        items.removeAll { it == target || it == short }
        items.add(target)
        return items.joinToString(":")
    }

    fun removeService(raw: String?, packageName: String, className: String): String {
        val target = "$packageName/$className"
        val short = if (className.startsWith(packageName)) {
            "$packageName/${className.removePrefix(packageName)}"
        } else {
            target
        }
        return parse(raw)
            .filterNot { it == target || it == short }
            .joinToString(":")
    }
}
