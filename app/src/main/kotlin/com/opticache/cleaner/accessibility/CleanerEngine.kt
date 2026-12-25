// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.accessibility

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import android.util.Log
import com.opticache.cleaner.MainActivity
import com.opticache.cleaner.data.CleanerPreferences
import com.opticache.cleaner.model.AppCacheItem
import com.opticache.cleaner.model.AppCleanResult
import com.opticache.cleaner.model.AppCleanStatus
import com.opticache.cleaner.model.CleanProgress
import com.opticache.cleaner.model.CleanStep
import com.opticache.cleaner.model.SpeedProfile
import com.opticache.cleaner.overlay.OverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Deterministic state machine driving automated Settings cache cleaning.
 * Zero background overhead when [isCleaningActive] is false.
 */
object CleanerEngine {

    private const val TAG = "OptiCache"
    private const val MAX_SCROLL_ATTEMPTS = 3
    private const val STORAGE_RETRY_DELAY_MS = 1000L
    private const val MAX_STORAGE_RETRIES = 2
    private const val MISMATCH_RELAUNCH_MS = 1300L
    private const val DISABLED_STABILIZE_MS = 900L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _progress = MutableStateFlow(CleanProgress())
    val progress: StateFlow<CleanProgress> = _progress.asStateFlow()

    @Volatile
    private var activeQueue: List<AppCacheItem> = emptyList()

    @Volatile
    private var currentIndex: Int = -1

    @Volatile
    private var activeProfile: SpeedProfile = SpeedProfile.BALANCED

    @Volatile
    private var currentAppLaunchedAtMs: Long = 0L

    @Volatile
    private var storageClickedAtMs: Long = 0L

    @Volatile
    private var storageClickAttempts: Int = 0

    @Volatile
    private var scrollAttempts: Int = 0

    @Volatile
    private var relaunchedForMismatch: Boolean = false

    @Volatile
    private var clearCacheClickedAtMs: Long = 0L

    @Volatile
    private var firstSeenClearDisabledAtMs: Long = 0L

    @Volatile
    private var isAdvancing: Boolean = false

    private var runStartMs: Long = 0L
    private var appStartMs: Long = 0L
    private var watchdogJob: Job? = null
    private var pollJob: Job? = null
    private var verifyJob: Job? = null

    private var appContext: Context? = null
    private var overlayController: OverlayController? = null
    private var onBatchFinishedCallback: (() -> Unit)? = null

    fun isCleaningActive(): Boolean = _progress.value.isRunning

    fun currentStep(): CleanStep = _progress.value.currentStep

    fun currentAppName(): String = _progress.value.currentAppName

    fun currentPackageName(): String = _progress.value.currentPackage

    fun getSpeedProfile(): SpeedProfile = activeProfile

    fun isTransitioning(): Boolean = isAdvancing

    fun msSinceLaunch(): Long =
        if (currentAppLaunchedAtMs == 0L) 0L else System.currentTimeMillis() - currentAppLaunchedAtMs

    fun shouldClickStorage(): Boolean {
        if (storageClickAttempts == 0) return true
        if (storageClickAttempts >= MAX_STORAGE_RETRIES) return false
        return System.currentTimeMillis() - storageClickedAtMs >= STORAGE_RETRY_DELAY_MS
    }

    fun canScrollMore(): Boolean = scrollAttempts < MAX_SCROLL_ATTEMPTS

    fun markScrolled() {
        scrollAttempts++
    }

    fun shouldRelaunchForMismatch(): Boolean {
        if (relaunchedForMismatch) return false
        return msSinceLaunch() >= MISMATCH_RELAUNCH_MS
    }

    fun relaunchCurrentApp() {
        if (!isCleaningActive() || isAdvancing) return
        val idx = currentIndex
        if (idx !in activeQueue.indices) return
        val item = activeQueue[idx]
        relaunchedForMismatch = true
        currentAppLaunchedAtMs = System.currentTimeMillis()
        storageClickAttempts = 0
        storageClickedAtMs = 0L
        scrollAttempts = 0
        firstSeenClearDisabledAtMs = 0L
        Log.d(TAG, "Relaunching App Info for mismatch: ${item.appName} (${item.packageName})")
        launchAppInfoSettings(item.packageName)
    }

    fun startCleaning(
        context: Context,
        targets: List<AppCacheItem>,
        speedProfile: SpeedProfile,
        showOverlay: Boolean,
        onFinished: () -> Unit,
    ) {
        if (targets.isEmpty()) return
        val appCtx = context.applicationContext
        appContext = appCtx
        onBatchFinishedCallback = onFinished

        activeQueue = targets
        currentIndex = -1
        activeProfile = speedProfile
        runStartMs = System.currentTimeMillis()
        isAdvancing = false

        val totalTarget = targets.sumOf { it.cacheBytes }
        _progress.value = CleanProgress(
            isRunning = true,
            currentIndex = 0,
            totalCount = targets.size,
            currentStep = CleanStep.OPENING_APP_INFO,
            totalTargetBytes = totalTarget,
        )

        if (showOverlay && Settings.canDrawOverlays(appCtx)) {
            mainHandler.post {
                if (overlayController == null) {
                    overlayController = OverlayController(appCtx)
                }
                overlayController?.show(onStopClicked = { cancelCleaning() })
                overlayController?.update(_progress.value)
            }
        }

        startPollingLoop()
        advanceToNextApp()
    }

    fun onStorageRowClicked() {
        if (!isCleaningActive() || isAdvancing) return
        storageClickAttempts++
        storageClickedAtMs = System.currentTimeMillis()
        firstSeenClearDisabledAtMs = 0L
        _progress.update { it.copy(currentStep = CleanStep.SEARCHING_CLEAR_CACHE) }
        Log.d(TAG, "Clicked Storage (attempt #$storageClickAttempts) for ${currentAppName()}")

        // Extend watchdog after entering Storage so slow/large apps never time out mid-transition
        val targetIdx = currentIndex
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            delay(maxOf(activeProfile.perAppTimeoutMs, 5000L))
            if (isCleaningActive() && !isAdvancing && currentIndex == targetIdx) {
                val fallbackStatus = if (_progress.value.currentStep == CleanStep.VERIFYING_CLEAR) {
                    AppCleanStatus.CLEANED
                } else {
                    Log.w(TAG, "TIMEOUT after Storage click on ${currentAppName()}")
                    AppCleanStatus.TIMEOUT
                }
                finishCurrentApp(fallbackStatus)
            }
        }
    }

    fun onClearCacheClicked() {
        if (!isCleaningActive() || isAdvancing) return
        if (_progress.value.currentStep == CleanStep.VERIFYING_CLEAR) return

        val idx = currentIndex
        if (idx !in activeQueue.indices) return
        val item = activeQueue[idx]

        clearCacheClickedAtMs = System.currentTimeMillis()
        firstSeenClearDisabledAtMs = 0L
        _progress.update { it.copy(currentStep = CleanStep.VERIFYING_CLEAR) }
        Log.d(TAG, "Clicked CLEAR CACHE for ${item.appName} (initial=${item.cacheBytes} B)")

        // Wait actively for cache deletion to complete (up to extra time for large caches >= 30 MB)
        val maxWaitMs = if (item.cacheBytes >= 30L * 1024L * 1024L) {
            maxOf(activeProfile.postClickSettleMs, 4200L)
        } else {
            activeProfile.postClickSettleMs
        }

        verifyJob?.cancel()
        verifyJob = scope.launch(Dispatchers.IO) {
            var elapsed = 0L
            var lastSeenBytes = item.cacheBytes
            val stepMs = 250L
            while (elapsed < maxWaitMs && isCleaningActive() && !isAdvancing &&
                currentIndex == idx
            ) {
                delay(stepMs)
                elapsed += stepMs
                val nowBytes = queryRemainingCacheBytes(item.packageName)
                if (nowBytes < lastSeenBytes) {
                    lastSeenBytes = nowBytes
                    // If cache dropped to near-zero (<= 64 KB) or stopped shrinking after >= 700ms, finish!
                    if (nowBytes <= 65_536L && elapsed >= 450L) {
                        break
                    }
                } else if (nowBytes < item.cacheBytes && elapsed >= 900L) {
                    // Cache dropped and stabilized
                    break
                }
            }
            scope.launch(Dispatchers.Main.immediate) {
                if (isCleaningActive() && !isAdvancing && currentIndex == idx) {
                    finishCurrentApp(AppCleanStatus.CLEANED)
                }
            }
        }
    }

    /**
     * Called when the CLEAR CACHE button is visible and disabled.
     * - If we already clicked CLEAR CACHE for this app, deletion is confirmed!
     * - Otherwise, only treat as [AppCleanStatus.ALREADY_EMPTY] if displayed cache is explicitly 0
     *   OR the button has stayed disabled (and NOT calculating) for [DISABLED_STABILIZE_MS].
     */
    fun onClearCacheButtonDisabled(isCalculating: Boolean, isDisplayedZero: Boolean) {
        if (!isCleaningActive() || isAdvancing) return

        if (_progress.value.currentStep == CleanStep.VERIFYING_CLEAR) {
            // Confirm deletion settled briefly so StorageStatsManager refreshes
            val sinceClick = System.currentTimeMillis() - clearCacheClickedAtMs
            if (sinceClick >= 350L) {
                Log.d(TAG, "Verified CLEAR CACHE disabled after click (${sinceClick}ms) for ${currentAppName()}")
                finishCurrentApp(AppCleanStatus.CLEANED)
            }
            return
        }

        if (isCalculating) {
            firstSeenClearDisabledAtMs = 0L
            return
        }

        val now = System.currentTimeMillis()
        if (isDisplayedZero) {
            Log.d(TAG, "Cache displayed as 0 for ${currentAppName()} -> ALREADY_EMPTY")
            finishCurrentApp(AppCleanStatus.ALREADY_EMPTY)
            return
        }

        if (firstSeenClearDisabledAtMs == 0L) {
            firstSeenClearDisabledAtMs = now
            return
        }

        if (now - firstSeenClearDisabledAtMs >= DISABLED_STABILIZE_MS) {
            Log.d(TAG, "CLEAR CACHE stayed disabled for ${now - firstSeenClearDisabledAtMs}ms -> ALREADY_EMPTY (${currentAppName()})")
            finishCurrentApp(AppCleanStatus.ALREADY_EMPTY)
        }
    }

    fun onClearCacheButtonEnabled() {
        firstSeenClearDisabledAtMs = 0L
    }

    fun cancelCleaning() {
        if (!isCleaningActive()) return
        stopAllJobs()
        val elapsed = System.currentTimeMillis() - runStartMs
        _progress.update {
            it.copy(
                isRunning = false,
                currentStep = CleanStep.CANCELLED,
                elapsedMs = elapsed,
            )
        }
        cleanupUiAndReturnToApp()
    }

    fun resetProgress() {
        if (isCleaningActive()) return
        _progress.value = CleanProgress()
    }

    private fun startPollingLoop() {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isCleaningActive()) {
                delay(200L)
                if (isCleaningActive() && !isAdvancing) {
                    CacheCleanerAccessibilityService.requestInspection()
                }
            }
        }
    }

    private fun stopAllJobs() {
        watchdogJob?.cancel()
        verifyJob?.cancel()
        pollJob?.cancel()
        watchdogJob = null
        verifyJob = null
        pollJob = null
    }

    private fun advanceToNextApp() {
        watchdogJob?.cancel()
        verifyJob?.cancel()

        currentIndex++
        if (currentIndex >= activeQueue.size) {
            completeBatch()
            return
        }

        val item = activeQueue[currentIndex]
        storageClickAttempts = 0
        storageClickedAtMs = 0L
        scrollAttempts = 0
        relaunchedForMismatch = false
        clearCacheClickedAtMs = 0L
        firstSeenClearDisabledAtMs = 0L
        appStartMs = System.currentTimeMillis()
        currentAppLaunchedAtMs = appStartMs
        isAdvancing = false

        _progress.update {
            it.copy(
                currentIndex = currentIndex + 1,
                currentAppName = item.appName,
                currentPackage = item.packageName,
                currentStep = CleanStep.OPENING_APP_INFO,
                elapsedMs = System.currentTimeMillis() - runStartMs,
            )
        }
        overlayController?.update(_progress.value)

        Log.d(TAG, "[${currentIndex + 1}/${activeQueue.size}] Launching App Info: ${item.appName} (${item.packageName}) cache=${item.cacheBytes} B")
        if (!launchAppInfoSettings(item.packageName)) {
            finishCurrentApp(AppCleanStatus.SKIPPED)
            return
        }

        val timeoutMs = if (item.cacheBytes >= 30L * 1024L * 1024L) {
            maxOf(activeProfile.perAppTimeoutMs, 9000L)
        } else {
            activeProfile.perAppTimeoutMs
        }

        val targetIdx = currentIndex
        watchdogJob = scope.launch {
            delay(timeoutMs)
            if (isCleaningActive() && !isAdvancing && currentIndex == targetIdx) {
                val fallbackStatus = if (_progress.value.currentStep == CleanStep.VERIFYING_CLEAR) {
                    AppCleanStatus.CLEANED
                } else {
                    Log.w(TAG, "TIMEOUT on ${item.appName} step=${_progress.value.currentStep} storageAttempts=$storageClickAttempts scrolls=$scrollAttempts")
                    AppCleanStatus.TIMEOUT
                }
                finishCurrentApp(fallbackStatus)
            }
        }
    }

    private fun launchAppInfoSettings(packageName: String): Boolean {
        val ctx = appContext ?: return false
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            // FLAG_ACTIVITY_CLEAR_TASK forces Settings to drop the previous app's Storage/AppInfo
            // screen instead of reusing the stale task!
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }
        return runCatching { ctx.startActivity(intent) }.isSuccess
    }

    private fun finishCurrentApp(status: AppCleanStatus) {
        if (isAdvancing) return
        isAdvancing = true
        watchdogJob?.cancel()
        verifyJob?.cancel()

        val idx = currentIndex
        if (idx !in activeQueue.indices) {
            isAdvancing = false
            return
        }
        val item = activeQueue[idx]
        val durationMs = (System.currentTimeMillis() - appStartMs).coerceAtLeast(1L)

        scope.launch(Dispatchers.IO) {
            val remainingBytes = if (status == AppCleanStatus.CLEANED) {
                // Allow a short extra moment for PackageManager/StorageStatsManager to flush
                val first = queryRemainingCacheBytes(item.packageName)
                if (first >= item.cacheBytes && item.cacheBytes > 0L) {
                    delay(450L)
                    queryRemainingCacheBytes(item.packageName)
                } else {
                    first
                }
            } else {
                item.cacheBytes
            }
            val reclaimed = if (status == AppCleanStatus.CLEANED) {
                (item.cacheBytes - remainingBytes).coerceAtLeast(0L)
            } else {
                0L
            }

            Log.d(TAG, "DONE ${item.appName}: status=$status freed=$reclaimed B (before=${item.cacheBytes}, after=$remainingBytes) in ${durationMs}ms")

            val result = AppCleanResult(
                packageName = item.packageName,
                appName = item.appName,
                initialCacheBytes = item.cacheBytes,
                reclaimedBytes = reclaimed,
                status = status,
                durationMs = durationMs,
            )

            scope.launch(Dispatchers.Main.immediate) {
                if (!isCleaningActive()) {
                    isAdvancing = false
                    return@launch
                }
                _progress.update { state ->
                    state.copy(
                        reclaimedBytes = state.reclaimedBytes + reclaimed,
                        cleanedCount = state.cleanedCount + if (status == AppCleanStatus.CLEANED) 1 else 0,
                        skippedCount = state.skippedCount + if (status == AppCleanStatus.SKIPPED || status == AppCleanStatus.TIMEOUT) 1 else 0,
                        elapsedMs = System.currentTimeMillis() - runStartMs,
                        results = state.results + result,
                    )
                }
                overlayController?.update(_progress.value)
                // Brief breather after clearing very large caches so PackageManager/Settings IPC
                // finishes freeing blocks before opening the next app (prevents binder stalls).
                if (reclaimed >= 20L * 1024L * 1024L) {
                    delay(450L)
                }
                if (isCleaningActive()) {
                    advanceToNextApp()
                }
            }
        }
    }

    private fun completeBatch() {
        stopAllJobs()
        isAdvancing = false
        val elapsed = System.currentTimeMillis() - runStartMs
        val totalFreed = _progress.value.reclaimedBytes
        appContext?.let { CleanerPreferences(it).addFreedBytes(totalFreed) }

        Log.d(TAG, "BATCH COMPLETE: freed=$totalFreed B in ${elapsed}ms cleaned=${_progress.value.cleanedCount} skipped=${_progress.value.skippedCount}")

        _progress.update {
            it.copy(
                isRunning = false,
                currentStep = CleanStep.COMPLETED,
                elapsedMs = elapsed,
            )
        }
        cleanupUiAndReturnToApp()
    }

    private fun cleanupUiAndReturnToApp() {
        mainHandler.post {
            overlayController?.hide()
            overlayController = null
            appContext?.let { ctx ->
                val returnIntent = Intent(ctx, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    )
                }
                runCatching { ctx.startActivity(returnIntent) }
            }
            onBatchFinishedCallback?.invoke()
            onBatchFinishedCallback = null
        }
    }

    private fun queryRemainingCacheBytes(packageName: String): Long {
        val ctx = appContext ?: return 0L
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.packageManager.getApplicationInfo(
                    packageName,
                    PackageManager.ApplicationInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getApplicationInfo(packageName, 0)
            }
            val storageStats = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val uuid = appInfo.storageUuid ?: StorageManager.UUID_DEFAULT
            storageStats.queryStatsForPackage(uuid, packageName, Process.myUserHandle()).cacheBytes
        }.getOrDefault(0L)
    }
}
