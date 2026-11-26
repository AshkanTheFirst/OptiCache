package com.opticache.cleaner.util

import org.junit.Assert.assertEquals
import org.junit.Test

class ByteFormatterTest {

    @Test
    fun format_zeroAndPositiveBytes_english() {
        assertEquals("0 B", ByteFormatter.format(0L, isPersian = false))
        assertEquals("512 B", ByteFormatter.format(512L, isPersian = false))
        assertEquals("1.0 KB", ByteFormatter.format(1024L, isPersian = false))
        assertEquals("1.5 MB", ByteFormatter.format(1572864L, isPersian = false))
        assertEquals("120 MB", ByteFormatter.format(120L * 1024L * 1024L, isPersian = false))
    }

    @Test
    fun format_persianUnits() {
        assertEquals("۰ بایت", ByteFormatter.format(0L, isPersian = true))
        assertEquals("2.0 مگابایت", ByteFormatter.format(2L * 1024L * 1024L, isPersian = true))
    }

    @Test
    fun formatDuration_formatsMillisecondsAndSeconds() {
        assertEquals("340ms", ByteFormatter.formatDuration(340L, isPersian = false))
        assertEquals("2.5s", ByteFormatter.formatDuration(2500L, isPersian = false))
        assertEquals("340 میلی‌ثانیه", ByteFormatter.formatDuration(340L, isPersian = true))
    }
}
