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

enum class AppMatchStatus {
    MATCH,
    MISMATCH,
    UNKNOWN,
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

    private val HEADER_TITLE_VIEW_IDS = setOf(
        "com.android.settings:id/entity_header_title",
        "com.android.settings:id/app_name",
        "com.samsung.android.settings:id/entity_header_title",
        "com.miui.securitycenter:id/app_name",
        "com.huawei.systemmanager:id/tv_app_name",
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

    private val CACHE_ROW_LABELS = setOf(
        "cache",
        "حافظه پنهان",
        "کش",
        "ذاكرة التخزين المؤقت",
        "önbellek",
        "кэш",
    )

    private val CALCULATING_KEYWORDS = listOf(
        "computing",
        "calculating",
        "در حال محاسبه",
        "جاري الحساب",
        "hesaplanıyor",
        "вычисление",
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

    private val ZERO_VALUE_REGEX = Regex("^(0|0\\.0+|0,0+|۰|۰\\.۰+)\\s*(b|kb|mb|gb|بایت|کیلوبایت|مگابایت|گیگابایت)?$")

    fun normalize(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .lowercase()
            .replace('\u200c', ' ') // ZWNJ (half-space in Persian) -> space
            .replace('\u200f', ' ')
            .replace('\u200e', ' ')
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
        if (matchesClearCacheLabel(norm)) return false
        return STORAGE_KEYWORDS.any { keyword ->
            val k = normalize(keyword)
            norm == k || norm.startsWith("$k ") || norm.contains(" $k")
        }
    }

    /**
     * Extracts the app name displayed in the Settings App Info / Storage header.
     */
    fun extractHeaderTitle(root: UiNodeSnapshot): String? {
        fun dfs(node: UiNodeSnapshot): String? {
            if (!node.isVisibleToUser) return null
            if (node.viewId != null && node.viewId in HEADER_TITLE_VIEW_IDS) {
                val txt = node.text?.trim()
                if (!txt.isNullOrBlank()) return txt
            }
            for (child in node.children) {
                val hit = dfs(child)
                if (hit != null) return hit
            }
            return null
        }
        return dfs(root)
    }

    /**
     * Checks whether the visible Settings screen actually belongs to [expectedAppName],
     * preventing stale pages from a previous app from triggering wrong clicks or false skips.
     */
    fun matchAppHeader(root: UiNodeSnapshot, expectedAppName: String): AppMatchStatus {
        val expectedNorm = normalize(expectedAppName)
        if (expectedNorm.isEmpty()) return AppMatchStatus.UNKNOWN

        val headerTitle = extractHeaderTitle(root)
        if (headerTitle != null) {
            val headerNorm = normalize(headerTitle)
            if (headerNorm == expectedNorm) return AppMatchStatus.MATCH
            if (headerNorm.length >= 2 && expectedNorm.length >= 2 &&
                (headerNorm.contains(expectedNorm) || expectedNorm.contains(headerNorm))
            ) {
                return AppMatchStatus.MATCH
            }
            return AppMatchStatus.MISMATCH
        }

        // Fallback for ROMs without standard entity_header_title viewId:
        // Look for an exact text node matching expectedAppName near the top of the screen.
        fun containsExact(node: UiNodeSnapshot): Boolean {
            if (!node.isVisibleToUser) return false
            if (normalize(node.text) == expectedNorm) return true
            return node.children.any { containsExact(it) }
        }
        return if (containsExact(root)) AppMatchStatus.MATCH else AppMatchStatus.UNKNOWN
    }

    /**
     * Returns true if Settings is currently computing app storage/cache sizes.
     */
    fun isStorageCalculating(root: UiNodeSnapshot): Boolean {
        fun dfs(node: UiNodeSnapshot): Boolean {
            if (!node.isVisibleToUser) return false
            val text = normalize(node.text)
            if (text.isNotEmpty() && CALCULATING_KEYWORDS.any { text.contains(it) }) {
                return true
            }
            return node.children.any { dfs(it) }
        }
        return dfs(root)
    }

    /**
     * Returns true if a Cache row value explicitly displays 0 (e.g., "0 B", "0.00 B", "0 KB").
     */
    fun isCacheDisplayedZero(root: UiNodeSnapshot): Boolean {
        val flat = mutableListOf<UiNodeSnapshot>()
        fun collect(node: UiNodeSnapshot) {
            if (!node.isVisibleToUser) return
            flat.add(node)
            for (c in node.children) collect(c)
        }
        collect(root)

        for (i in flat.indices) {
            val label = normalize(flat[i].text)
            if (label in CACHE_ROW_LABELS) {
                // Check next few visible text nodes for the summary value (e.g., "0 B", "0.00 B")
                for (j in (i + 1) until minOf(i + 4, flat.size)) {
                    val candidate = normalize(flat[j].text)
                    if (candidate.isEmpty()) continue
                    if (ZERO_VALUE_REGEX.matches(candidate)) return true
                    // Stop at the next row label if it contains a real non-zero size
                    if (candidate.any { it.isDigit() }) return false
                }
            }
        }
        return false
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
     * Prefers exact title matches over partial matches so it never clicks unrelated rows.
     */
    fun findStorageRowAction(root: UiNodeSnapshot): MatchResult {
        var exactHit: MatchResult.ClickTarget? = null
        var partialHit: MatchResult.ClickTarget? = null

        fun dfs(
            node: UiNodeSnapshot,
            path: List<Int>,
            ancestors: List<Pair<UiNodeSnapshot, List<Int>>>,
        ) {
            if (exactHit != null || !node.isVisibleToUser) return

            val textNorm = normalize(node.text)
            val descNorm = normalize(node.contentDescription)
            val combinedText = "$textNorm $descNorm".trim()

            // Skip summaries such as "382 MB/14.9 GB of internal storage used" for exact matching;
            // only target title labels (or exact matches).
            val isSummaryView = node.viewId == "android:id/summary"
            val isExactTitle = !isSummaryView && STORAGE_KEYWORDS.any { normalize(it) == textNorm || normalize(it) == descNorm }
            val isPartialMatch = !isSummaryView && matchesStorageLabel(combinedText)

            if (isExactTitle || isPartialMatch) {
                val targetPath: List<Int>? = if (node.isClickable && node.isEnabled) {
                    path
                } else {
                    ancestors.asReversed().take(5)
                        .firstOrNull { (anc, _) ->
                            anc.isVisibleToUser && anc.isEnabled && anc.isClickable &&
                                !isForbiddenText(anc.text) && !isForbiddenText(anc.contentDescription)
                        }?.second
                }
                if (targetPath != null) {
                    val candidate = MatchResult.ClickTarget(
                        targetPath,
                        if (isExactTitle) "storage-exact:$combinedText" else "storage-partial:$combinedText",
                    )
                    if (isExactTitle) {
                        exactHit = candidate
                        return
                    } else if (partialHit == null) {
                        partialHit = candidate
                    }
                }
            }

            val nextAncestors = ancestors + (node to path)
            for (i in node.children.indices) {
                dfs(node.children[i], path + i, nextAncestors)
                if (exactHit != null) return
            }
        }

        dfs(root, emptyList(), emptyList())
        return exactHit ?: partialHit ?: MatchResult.NotFound
    }
}
