// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.accessibility

/**
 * Pure-Kotlin snapshot of an [android.view.accessibility.AccessibilityNodeInfo] node,
 * enabling deterministic traversal and thorough JVM unit testing without Android framework mocks.
 */
data class UiNodeSnapshot(
    val viewId: String? = null,
    val text: String? = null,
    val contentDescription: String? = null,
    val className: String? = null,
    val isClickable: Boolean = false,
    val isEnabled: Boolean = true,
    val isVisibleToUser: Boolean = true,
    val children: List<UiNodeSnapshot> = emptyList(),
)

sealed interface MatchResult {
    data class ClickTarget(val nodePath: List<Int>, val reason: String) : MatchResult
    data object AlreadyCleared : MatchResult
    data object NotFound : MatchResult
}

object SettingsNodeMatcher {

    val SUPPORTED_SETTINGS_PACKAGES: Set<String> = setOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.miui.securitycenter",
        "com.oplus.settings",
        "com.coloros.settings",
        "com.huawei.systemmanager",
        "com.iqoo.secure",
        "com.vivo.settings",
    )

    private val CLEAR_CACHE_VIEW_IDS = setOf(
        "com.android.settings:id/clear_cache_button",
        "com.android.settings:id/button_clear_cache",
        "com.miui.securitycenter:id/clear_cache",
    )

    private val STORAGE_KEYWORDS = listOf(
        // English
        "storage & cache",
        "storage and cache",
        "storage",
        "internal storage",
        // Persian
        "محل ذخیره و حافظه پنهان",
        "حافظه و حافظه پنهان",
        "فضای ذخیره سازی و کش",
        "فضای ذخیره‌سازی و کش",
        "حافظه و کش",
        "محل ذخیره",
        "فضای ذخیره",
        "حافظه",
        // Arabic
        "مساحة التخزين وذاكرة التخزين المؤقت",
        "التخزين وذاكرة التخزين المؤقت",
        "مساحة التخزين",
        "التخزين",
        // Turkish
        "depolama ve önbellek",
        "depolama",
        // Russian
        "хранилище и кэш",
        "память",
    )

    private val CLEAR_CACHE_KEYWORDS = listOf(
        // English
        "clear cache",
        "delete cache",
        "empty cache",
        // Persian
        "پاک کردن حافظه پنهان",
        "پاکسازی حافظه پنهان",
        "حذف حافظه پنهان",
        "پاک کردن کش",
        "پاکسازی کش",
        "حذف کش",
        "خالی کردن کش",
        // Arabic
        "مسح ذاكرة التخزين المؤقت",
        "محو ذاكرة التخزين المؤقت",
        "تنظيف ذاكرة التخزين المؤقت",
        // Turkish
        "önbelleği temizle",
        // Russian
        "очистить кэш",
        // German / French / Spanish
        "cache leeren",
        "vider le cache",
        "borrar caché",
        "limpiar caché",
    )

    /**
     * Strict safety blacklist: any node whose combined label matches these phrases is NEVER clicked,
     * preventing accidental loss of user login/app data.
     */
    private val FORBIDDEN_KEYWORDS = listOf(
        // English
        "clear data",
        "clear storage",
        "clear all data",
        "delete data",
        "manage space",
        "manage storage",
        "uninstall",
        "force stop",
        "disable",
        // Persian
        "پاک کردن داده",
        "پاک کردن اطلاعات",
        "حذف داده",
        "پاکسازی داده",
        "پاک کردن فضای ذخیره",
        "مدیریت فضا",
        "حذف نصب",
        "لغو نصب",
        "توقف اجباری",
        // Arabic
        "مسح البيانات",
        "محو البيانات",
        "إزالة التثبيت",
        "فرض الإيقاف",
        // Turkish / Russian
        "verileri temizle",
        "очистить данные",
        "стереть данные",
    )

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .lowercase()
            .replace('\u200c', ' ') // ZWNJ (half-space in Persian) -> space
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun isForbiddenText(raw: String?): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty()) return false
        return FORBIDDEN_KEYWORDS.any { norm.contains(normalize(it)) }
    }

    fun matchesClearCacheLabel(raw: String?): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty() || isForbiddenText(norm)) return false
        return CLEAR_CACHE_KEYWORDS.any { norm.contains(normalize(it)) }
    }

    fun matchesStorageLabel(raw: String?): Boolean {
        val norm = normalize(raw)
        if (norm.isEmpty() || isForbiddenText(norm)) return false
        // Reject exact "clear cache" / "clear storage" false positives
        if (matchesClearCacheLabel(norm)) return false
        return STORAGE_KEYWORDS.any { keyword ->
            val k = normalize(keyword)
            norm == k || norm.startsWith(k) || norm.contains(k)
        }
    }

    /**
     * Searches the UI tree for a "Clear cache" button (or reports [MatchResult.AlreadyCleared]
     * if the Clear Cache button is visible and disabled).
     */
    fun findClearCacheAction(root: UiNodeSnapshot): MatchResult {
        var foundDisabled = false

        fun dfs(
            node: UiNodeSnapshot,
            path: List<Int>,
            ancestors: List<Pair<UiNodeSnapshot, List<Int>>>,
        ): MatchResult? {
            if (!node.isVisibleToUser) return null

            val combinedText = buildString {
                if (!node.text.isNullOrBlank()) append(node.text).append(' ')
                if (!node.contentDescription.isNullOrBlank()) append(node.contentDescription)
            }

            if (isForbiddenText(combinedText)) {
                return null
            }

            val idMatch = node.viewId != null && node.viewId in CLEAR_CACHE_VIEW_IDS
            val labelMatch = matchesClearCacheLabel(combinedText)

            if (idMatch || labelMatch) {
                if (!node.isEnabled) {
                    foundDisabled = true
                    return null
                }
                if (node.isClickable) {
                    return MatchResult.ClickTarget(path, "direct:${node.viewId ?: combinedText.trim()}")
                }
                // Walk up to 4 ancestors to find the clickable wrapper container (common in Samsung/MIUI)
                val clickableAncestor = ancestors.asReversed().take(4)
                    .firstOrNull { (anc, _) ->
                        anc.isVisibleToUser && anc.isEnabled && anc.isClickable &&
                            !isForbiddenText(anc.text) && !isForbiddenText(anc.contentDescription)
                    }
                if (clickableAncestor != null) {
                    return MatchResult.ClickTarget(
                        clickableAncestor.second,
                        "ancestor:${combinedText.trim()}",
                    )
                }
            }

            val nextAncestors = ancestors + (node to path)
            for (i in node.children.indices) {
                val res = dfs(node.children[i], path + i, nextAncestors)
                if (res != null) return res
            }
            return null
        }

        val hit = dfs(root, emptyList(), emptyList())
        if (hit != null) return hit
        return if (foundDisabled) MatchResult.AlreadyCleared else MatchResult.NotFound
    }

    /**
     * Searches the App Info screen for the "Storage" / "Storage & cache" row to open.
     */
    fun findStorageRowAction(root: UiNodeSnapshot): MatchResult {
        fun dfs(
            node: UiNodeSnapshot,
            path: List<Int>,
            ancestors: List<Pair<UiNodeSnapshot, List<Int>>>,
        ): MatchResult? {
            if (!node.isVisibleToUser) return null

            val combinedText = buildString {
                if (!node.text.isNullOrBlank()) append(node.text).append(' ')
                if (!node.contentDescription.isNullOrBlank()) append(node.contentDescription)
            }

            if (matchesStorageLabel(combinedText)) {
                if (node.isClickable && node.isEnabled) {
                    return MatchResult.ClickTarget(path, "storage-direct:${combinedText.trim()}")
                }
                val clickableAncestor = ancestors.asReversed().take(5)
                    .firstOrNull { (anc, _) ->
                        anc.isVisibleToUser && anc.isEnabled && anc.isClickable &&
                            !isForbiddenText(anc.text) && !isForbiddenText(anc.contentDescription)
                    }
                if (clickableAncestor != null) {
                    return MatchResult.ClickTarget(
                        clickableAncestor.second,
                        "storage-row:${combinedText.trim()}",
                    )
                }
            }

            val nextAncestors = ancestors + (node to path)
            for (i in node.children.indices) {
                val res = dfs(node.children[i], path + i, nextAncestors)
                if (res != null) return res
            }
            return null
        }

        return dfs(root, emptyList(), emptyList()) ?: MatchResult.NotFound
    }
}
