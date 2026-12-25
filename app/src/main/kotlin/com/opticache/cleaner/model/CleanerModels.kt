// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.model

import androidx.compose.runtime.Immutable

/**
 * Speed profile controlling Accessibility step debounce and per-app watchdog timeouts.
 */
enum class SpeedProfile(
    val stepDelayMs: Long,
    val postClickSettleMs: Long,
    val perAppTimeoutMs: Long,
    val labelEn: String,
    val labelFa: String,
) {
    TURBO(
        stepDelayMs = 60L,
        postClickSettleMs = 1500L,
        perAppTimeoutMs = 5000L,
        labelEn = "Turbo",
        labelFa = "توربو (سریع)",
    ),
    BALANCED(
        stepDelayMs = 90L,
        postClickSettleMs = 2200L,
        perAppTimeoutMs = 7000L,
        labelEn = "Balanced",
        labelFa = "متعادل",
    ),
    SAFE(
        stepDelayMs = 140L,
        postClickSettleMs = 3200L,
        perAppTimeoutMs = 10000L,
        labelEn = "Safe",
        labelFa = "ایمن (گوشی‌های کند)",
    ),
}

enum class CacheThreshold(
    val minBytes: Long,
    val labelEn: String,
    val labelFa: String,
) {
    ANY(1L, "All (> 0 B)", "همه (> ۰)"),
    REAL(32L * 1024L, "> 32 KB", "واقعی (> ۳۲ کیلوبایت)"),
    ONE_MB(1L * 1024L * 1024L, "> 1 MB", "بیش از ۱ مگابایت"),
    FIVE_MB(5L * 1024L * 1024L, "> 5 MB", "بیش از ۵ مگابایت"),
    TEN_MB(10L * 1024L * 1024L, "> 10 MB", "بیش از ۱۰ مگابایت"),
}

@Immutable
data class AppCacheItem(
    val packageName: String,
    val appName: String,
    val cacheBytes: Long,
    val dataBytes: Long,
    val appBytes: Long,
    val isSystemApp: Boolean,
    val isSelected: Boolean,
    val isWhitelisted: Boolean,
)

enum class CleanStep {
    IDLE,
    OPENING_APP_INFO,
    SEARCHING_STORAGE,
    SEARCHING_CLEAR_CACHE,
    VERIFYING_CLEAR,
    COMPLETED,
    CANCELLED,
}

enum class AppCleanStatus {
    CLEANED,
    ALREADY_EMPTY,
    SKIPPED,
    TIMEOUT,
}

@Immutable
data class AppCleanResult(
    val packageName: String,
    val appName: String,
    val initialCacheBytes: Long,
    val reclaimedBytes: Long,
    val status: AppCleanStatus,
    val durationMs: Long,
)

@Immutable
data class CleanProgress(
    val isRunning: Boolean = false,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val currentAppName: String = "",
    val currentPackage: String = "",
    val currentStep: CleanStep = CleanStep.IDLE,
    val totalTargetBytes: Long = 0L,
    val reclaimedBytes: Long = 0L,
    val cleanedCount: Int = 0,
    val skippedCount: Int = 0,
    val elapsedMs: Long = 0L,
    val results: List<AppCleanResult> = emptyList(),
)

@Immutable
data class PermissionStatus(
    val hasUsageStats: Boolean = false,
    val hasAccessibility: Boolean = false,
    val hasOverlay: Boolean = false,
) {
    val canScanExactCache: Boolean get() = hasUsageStats
    val canAutoClean: Boolean get() = hasAccessibility
}

@Immutable
data class ScanSummary(
    val apps: List<AppCacheItem> = emptyList(),
    val totalCacheBytes: Long = 0L,
    val scanDurationMs: Long = 0L,
    val totalInstalledScanned: Int = 0,
)
