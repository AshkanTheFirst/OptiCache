// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.accessibility

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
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
    private var storageClickedForCurrentApp: Boolean = false

    @Volatile
    private var scrolledForCurrentApp: Boolean = false

    @Volatile
    private var clearCacheClickedAtMs: Long = 0L

    private var runStartMs: Long = 0L
    private var appStartMs: Long = 0L
    private var watchdogJob: Job? = null
    private var settleJob: Job? = null

    private var appContext: Context? = null
    private var overlayController: OverlayController? = null
    private var onBatchFinishedCallback: (() -> Unit)? = null

    fun isCleaningActive(): Boolean = _progress.value.isRunning

    fun currentStep(): CleanStep = _progress.value.currentStep

    fun hasClickedStorageForCurrentApp(): Boolean = storageClickedForCurrentApp

    fun hasScrolledForCurrentApp(): Boolean = scrolledForCurrentApp

    fun markScrolledForCurrentApp() {
        scrolledForCurrentApp = true
    }

    fun getSpeedProfile(): SpeedProfile = activeProfile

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

        advanceToNextApp()
    }

    fun onStorageRowClicked() {
        if (!isCleaningActive()) return
        storageClickedForCurrentApp = true
        _progress.update { it.copy(currentStep = CleanStep.SEARCHING_CLEAR_CACHE) }
    }

    fun onClearCacheClicked() {
        if (!isCleaningActive()) return
        clearCacheClickedAtMs = System.currentTimeMillis()
        _progress.update { it.copy(currentStep = CleanStep.VERIFYING_CLEAR) }

        settleJob?.cancel()
        settleJob = scope.launch {
            delay(activeProfile.postClickSettleMs)
            if (isCleaningActive() && _progress.value.currentStep == CleanStep.VERIFYING_CLEAR) {
                finishCurrentApp(AppCleanStatus.CLEANED)
            }
        }
    }

    fun onVerifiedButtonDisabled() {
        if (!isCleaningActive()) return
        val status = if (_progress.value.currentStep == CleanStep.VERIFYING_CLEAR) {
            AppCleanStatus.CLEANED
        } else {
            AppCleanStatus.ALREADY_EMPTY
        }
        finishCurrentApp(status)
    }

    fun cancelCleaning() {
        if (!isCleaningActive()) return
        watchdogJob?.cancel()
        settleJob?.cancel()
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

    private fun advanceToNextApp() {
        watchdogJob?.cancel()
        settleJob?.cancel()

        currentIndex++
        if (currentIndex >= activeQueue.size) {
            completeBatch()
            return
        }

        val item = activeQueue[currentIndex]
        storageClickedForCurrentApp = false
        scrolledForCurrentApp = false
        clearCacheClickedAtMs = 0L
        appStartMs = System.currentTimeMillis()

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

        val ctx = appContext ?: return
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", item.packageName, null)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            )
        }
        runCatching { ctx.startActivity(intent) }
            .onFailure {
                finishCurrentApp(AppCleanStatus.SKIPPED)
                return
            }

        watchdogJob = scope.launch {
            delay(activeProfile.perAppTimeoutMs)
            if (isCleaningActive() && currentIndex < activeQueue.size &&
                activeQueue[currentIndex].packageName == item.packageName
            ) {
                val fallbackStatus = if (_progress.value.currentStep == CleanStep.VERIFYING_CLEAR) {
                    AppCleanStatus.CLEANED
                } else {
                    AppCleanStatus.TIMEOUT
                }
                finishCurrentApp(fallbackStatus)
            }
        }
    }

    private fun finishCurrentApp(status: AppCleanStatus) {
        watchdogJob?.cancel()
        settleJob?.cancel()

        val idx = currentIndex
        if (idx !in activeQueue.indices) return
        val item = activeQueue[idx]
        val durationMs = (System.currentTimeMillis() - appStartMs).coerceAtLeast(1L)

        scope.launch(Dispatchers.IO) {
            val remainingBytes = if (status == AppCleanStatus.CLEANED) {
                queryRemainingCacheBytes(item.packageName)
            } else {
                item.cacheBytes
            }
            val reclaimed = when (status) {
                AppCleanStatus.CLEANED -> (item.cacheBytes - remainingBytes).coerceAtLeast(
                    if (item.cacheBytes > 0L && remainingBytes == item.cacheBytes) 0L else 0L
                )
                else -> 0L
            }

            val result = AppCleanResult(
                packageName = item.packageName,
                appName = item.appName,
                initialCacheBytes = item.cacheBytes,
                reclaimedBytes = reclaimed,
                status = status,
                durationMs = durationMs,
            )

            scope.launch(Dispatchers.Main.immediate) {
                if (!isCleaningActive()) return@launch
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
                advanceToNextApp()
            }
        }
    }

    private fun completeBatch() {
        watchdogJob?.cancel()
        settleJob?.cancel()
        val elapsed = System.currentTimeMillis() - runStartMs
        val totalFreed = _progress.value.reclaimedBytes
        appContext?.let { CleanerPreferences(it).addFreedBytes(totalFreed) }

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
            val appInfo = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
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
