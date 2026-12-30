package com.example.keepnotes.utils

import android.graphics.Color

object NoteColors {
    val colors = listOf(
        "#FFFFFF", // White
        "#F28B82", // Red
        "#FBBC04", // Orange
        "#FFF475", // Yellow
        "#CCFF90", // Green
        "#A8D8EA", // Teal
        "#CBF0F8", // Sky Blue
        "#AECBFA", // Blue
        "#D7AEFB", // Purple
        "#FDCFE8", // Pink
        "#E6C9A8", // Brown
        "#E8EAED"  // Gray
    )

    private val darkMap = mapOf(
        "#FFFFFF" to "#202124",
        "#F28B82" to "#5C2B29",
        "#FBBC04" to "#614A19",
        "#FFF475" to "#635D19",
        "#CCFF90" to "#345920",
        "#A8D8EA" to "#16504B",
        "#CBF0F8" to "#1E3A5F",
        "#AECBFA" to "#2D555E",
        "#D7AEFB" to "#42275E",
        "#FDCFE8" to "#5B2245",
        "#E6C9A8" to "#442F19",
        "#E8EAED" to "#3C3F43"
    )

    fun isDark(hexColor: String): Boolean {
        return try {
            val c = Color.parseColor(hexColor)
            val r = Color.red(c)
            val g = Color.green(c)
            val b = Color.blue(c)
            (0.299 * r + 0.587 * g + 0.114 * b) < 128
        } catch (_: Exception) {
            false
        }
    }

    fun resolveDisplayColor(hexColor: String, isDarkMode: Boolean): Int {
        val normalized = hexColor.uppercase()
        val target = if (isDarkMode) darkMap[normalized] ?: "#202124" else hexColor
        return try {
            Color.parseColor(target)
        } catch (_: Exception) {
            if (isDarkMode) Color.parseColor("#202124") else Color.WHITE
        }
    }

    fun resolveTextColor(isDarkMode: Boolean): Int {
        return if (isDarkMode) Color.parseColor("#F1F3F4") else Color.parseColor("#212121")
    }
}
