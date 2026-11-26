package com.opticache.cleaner.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsNodeMatcherTest {

    @Test
    fun findStorageRowAction_aospEnglish_returnsClickableRowPath() {
        val root = UiNodeSnapshot(
            className = "androidx.recyclerview.widget.RecyclerView",
            children = listOf(
                UiNodeSnapshot(
                    className = "android.widget.LinearLayout",
                    isClickable = true,
                    children = listOf(
                        UiNodeSnapshot(text = "Notifications", isClickable = false),
                    ),
                ),
                UiNodeSnapshot(
                    className = "android.widget.LinearLayout",
                    isClickable = true,
                    children = listOf(
                        UiNodeSnapshot(viewId = "android:id/title", text = "Storage & cache", isClickable = false),
                        UiNodeSnapshot(viewId = "android:id/summary", text = "142 MB used in internal storage", isClickable = false),
                    ),
                ),
            ),
        )

        val result = SettingsNodeMatcher.findStorageRowAction(root)
        assertTrue(result is MatchResult.ClickTarget)
        assertEquals(listOf(1), (result as MatchResult.ClickTarget).nodePath)
    }

    @Test
    fun findStorageRowAction_persianWithZwnj_returnsClickableRowPath() {
        val root = UiNodeSnapshot(
            children = listOf(
                UiNodeSnapshot(
                    isClickable = true,
                    children = listOf(
                        UiNodeSnapshot(text = "محل ذخیره و حافظه\u200cپنهان", isClickable = false),
                    ),
                ),
            ),
        )

        val result = SettingsNodeMatcher.findStorageRowAction(root)
        assertTrue(result is MatchResult.ClickTarget)
        assertEquals(listOf(0), (result as MatchResult.ClickTarget).nodePath)
    }

    @Test
    fun findClearCacheAction_neverClicksClearDataOrClearStorage() {
        val root = UiNodeSnapshot(
            children = listOf(
                UiNodeSnapshot(
                    viewId = "com.android.settings:id/button1",
                    text = "Clear storage",
                    className = "android.widget.Button",
                    isClickable = true,
                    isEnabled = true,
                ),
                UiNodeSnapshot(
                    viewId = "com.android.settings:id/button2",
                    text = "Clear data",
                    className = "android.widget.Button",
                    isClickable = true,
                    isEnabled = true,
                ),
                UiNodeSnapshot(
                    text = "پاک کردن داده‌ها",
                    className = "android.widget.Button",
                    isClickable = true,
                    isEnabled = true,
                ),
            ),
        )

        val result = SettingsNodeMatcher.findClearCacheAction(root)
        assertEquals(MatchResult.NotFound, result)
    }

    @Test
    fun findClearCacheAction_clicksClearCacheButton_andSkipsClearStorage() {
        val root = UiNodeSnapshot(
            children = listOf(
                UiNodeSnapshot(
                    viewId = "com.android.settings:id/button1",
                    text = "Clear storage",
                    isClickable = true,
                    isEnabled = true,
                ),
                UiNodeSnapshot(
                    viewId = "com.android.settings:id/button2",
                    text = "Clear cache",
                    isClickable = true,
                    isEnabled = true,
                ),
            ),
        )

        val result = SettingsNodeMatcher.findClearCacheAction(root)
        assertTrue(result is MatchResult.ClickTarget)
        assertEquals(listOf(1), (result as MatchResult.ClickTarget).nodePath)
    }

    @Test
    fun findClearCacheAction_samsungWrappedContainer_clicksClickableAncestor() {
        val root = UiNodeSnapshot(
            children = listOf(
                UiNodeSnapshot(
                    className = "android.widget.LinearLayout",
                    isClickable = true,
                    isEnabled = true,
                    children = listOf(
                        UiNodeSnapshot(text = "پاک کردن حافظه پنهان", isClickable = false, isEnabled = true),
                    ),
                ),
            ),
        )

        val result = SettingsNodeMatcher.findClearCacheAction(root)
        assertTrue(result is MatchResult.ClickTarget)
        assertEquals(listOf(0), (result as MatchResult.ClickTarget).nodePath)
    }

    @Test
    fun findClearCacheAction_disabledClearCache_returnsAlreadyCleared() {
        val root = UiNodeSnapshot(
            children = listOf(
                UiNodeSnapshot(
                    viewId = "com.android.settings:id/button1",
                    text = "Clear storage",
                    isClickable = true,
                    isEnabled = true,
                ),
                UiNodeSnapshot(
                    viewId = "com.android.settings:id/button2",
                    text = "Clear cache",
                    isClickable = true,
                    isEnabled = false,
                ),
            ),
        )

        val result = SettingsNodeMatcher.findClearCacheAction(root)
        assertEquals(MatchResult.AlreadyCleared, result)
    }

    @Test
    fun safetyGuards_blockDangerousLabels() {
        assertTrue(SettingsNodeMatcher.isForbiddenText("Clear data"))
        assertTrue(SettingsNodeMatcher.isForbiddenText("پاک کردن داده‌ها"))
        assertTrue(SettingsNodeMatcher.isForbiddenText("Force stop"))
        assertTrue(SettingsNodeMatcher.isForbiddenText("حذف نصب"))
        assertFalse(SettingsNodeMatcher.isForbiddenText("Clear cache"))
        assertFalse(SettingsNodeMatcher.isForbiddenText("پاک کردن حافظه پنهان"))
    }
}
