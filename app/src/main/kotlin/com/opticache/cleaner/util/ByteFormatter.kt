// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.util

import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object ByteFormatter {
    private val UNITS_EN = arrayOf("B", "KB", "MB", "GB", "TB")
    private val UNITS_FA = arrayOf("بایت", "کیلوبایت", "مگابایت", "گیگابایت", "ترابایت")

    fun format(bytes: Long, isPersian: Boolean = false): String {
        if (bytes <= 0L) return if (isPersian) "۰ بایت" else "0 B"
        val unitGroup = (log10(bytes.toDouble()) / log10(1024.0)).toInt()
            .coerceIn(0, UNITS_EN.lastIndex)
        val value = bytes / 1024.0.pow(unitGroup.toDouble())
        val formatted = if (unitGroup == 0) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, if (value >= 100) "%.0f" else "%.1f", value)
        }
        val unit = if (isPersian) UNITS_FA[unitGroup] else UNITS_EN[unitGroup]
        return "$formatted $unit"
    }

    fun formatDuration(ms: Long, isPersian: Boolean = false): String {
        if (ms < 1000L) return if (isPersian) "$ms میلی‌ثانیه" else "${ms}ms"
        val seconds = ms / 1000.0
        return if (isPersian) {
            String.format(Locale.US, "%.1f ثانیه", seconds)
        } else {
            String.format(Locale.US, "%.1fs", seconds)
        }
    }
}
