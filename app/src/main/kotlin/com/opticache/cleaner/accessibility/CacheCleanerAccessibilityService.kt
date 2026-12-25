// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.opticache.cleaner.model.CleanStep

/**
 * Event-driven AccessibilityService for automated Settings cache clearing.
 * Immediately exits in O(1) whenever [CleanerEngine.isCleaningActive] is false.
 */
class CacheCleanerAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var inspectionScheduled: Boolean = false
    private var lastActionTimestampMs: Long = 0L

    private val inspectRunnable = Runnable {
        inspectionScheduled = false
        inspectAndAct()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isConnected = true
        Log.d(TAG, "AccessibilityService connected")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        isConnected = false
        instance = null
        mainHandler.removeCallbacks(inspectRunnable)
        inspectionScheduled = false
        Log.d(TAG, "AccessibilityService unbound")
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Zero CPU/battery footprint when user is not actively cleaning
        if (!CleanerEngine.isCleaningActive() || CleanerEngine.isTransitioning()) return
        if (event == null) return

        val eventPkg = event.packageName?.toString()
        val rootPkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
        val effectivePkg = eventPkg ?: rootPkg ?: return

        if (effectivePkg !in SettingsNodeMatcher.SUPPORTED_SETTINGS_PACKAGES) return

        scheduleInspection()
    }

    override fun onInterrupt() {
        mainHandler.removeCallbacks(inspectRunnable)
        inspectionScheduled = false
    }

    override fun onDestroy() {
        isConnected = false
        instance = null
        mainHandler.removeCallbacks(inspectRunnable)
        inspectionScheduled = false
        super.onDestroy()
    }

    /**
     * Capped throttle: never resets an already-scheduled inspection so rapid
     * CONTENT_CHANGED streams during size computation cannot starve inspection.
     */
    private fun scheduleInspection() {
        if (inspectionScheduled) return
        inspectionScheduled = true
        val delayMs = CleanerEngine.getSpeedProfile().stepDelayMs
        mainHandler.postDelayed(inspectRunnable, delayMs)
    }

    private fun inspectAndAct() {
        if (!CleanerEngine.isCleaningActive() || CleanerEngine.isTransitioning()) return

        val root = runCatching { rootInActiveWindow }.getOrNull() ?: return
        val pkg = root.packageName?.toString()
        if (pkg != null && pkg !in SettingsNodeMatcher.SUPPORTED_SETTINGS_PACKAGES) return

        val snapshot = runCatching { toSnapshot(root, depth = 0) }.getOrNull() ?: return
        val expectedAppName = CleanerEngine.currentAppName()
        val headerMatch = SettingsNodeMatcher.matchAppHeader(snapshot, expectedAppName)

        // Strict target verification: never click on a stale previous app's Settings page!
        if (headerMatch == AppMatchStatus.MISMATCH) {
            val actual = SettingsNodeMatcher.extractHeaderTitle(snapshot)
            Log.d(TAG, "Ignoring stale screen: expected='$expectedAppName' actual='$actual'")
            if (CleanerEngine.shouldRelaunchForMismatch()) {
                CleanerEngine.relaunchCurrentApp()
            }
            return
        }

        // For UNKNOWN header, wait briefly so transitions settle before acting
        if (headerMatch == AppMatchStatus.UNKNOWN && CleanerEngine.msSinceLaunch() < 450L) {
            return
        }

        val now = System.currentTimeMillis()
        val isCalculating = SettingsNodeMatcher.isStorageCalculating(snapshot)

        // 1. Check if we are on the Storage page with "Clear cache"
        when (val clearResult = SettingsNodeMatcher.findClearCacheAction(snapshot)) {
            is MatchResult.ClickTarget -> {
                CleanerEngine.onClearCacheButtonEnabled()
                if (CleanerEngine.currentStep() == CleanStep.VERIFYING_CLEAR) {
                    return
                }
                if (now - lastActionTimestampMs < 150L) return
                val targetNode = resolveNodeByPath(root, clearResult.nodePath)
                if (targetNode != null && performSafeClick(targetNode)) {
                    lastActionTimestampMs = now
                    Log.d(TAG, "Performed CLEAR CACHE click (${clearResult.reason}) on '$expectedAppName'")
                    CleanerEngine.onClearCacheClicked()
                    return
                }
            }
            MatchResult.AlreadyCleared -> {
                val isZero = SettingsNodeMatcher.isCacheDisplayedZero(snapshot)
                CleanerEngine.onClearCacheButtonDisabled(
                    isCalculating = isCalculating,
                    isDisplayedZero = isZero,
                )
                return
            }
            MatchResult.NotFound -> Unit
        }

        // If we are already verifying a click, don't navigate back or click Storage
        if (CleanerEngine.currentStep() == CleanStep.VERIFYING_CLEAR) return

        // 2. Otherwise locate and click the "Storage / Storage & cache" row on App Info
        if (CleanerEngine.shouldClickStorage()) {
            if (now - lastActionTimestampMs < 180L) return
            when (val storageResult = SettingsNodeMatcher.findStorageRowAction(snapshot)) {
                is MatchResult.ClickTarget -> {
                    val targetNode = resolveNodeByPath(root, storageResult.nodePath)
                    if (targetNode != null && performSafeClick(targetNode)) {
                        lastActionTimestampMs = now
                        Log.d(TAG, "Performed Storage click (${storageResult.reason}) on '$expectedAppName'")
                        CleanerEngine.onStorageRowClicked()
                        return
                    }
                }
                else -> {
                    // 3. Scroll down on compact screens if Storage row is below the fold
                    if (CleanerEngine.canScrollMore()) {
                        val scrollable = findFirstScrollable(root)
                        if (scrollable != null) {
                            CleanerEngine.markScrolled()
                            lastActionTimestampMs = now
                            Log.d(TAG, "Scrolling App Info to locate Storage for '$expectedAppName'")
                            scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                        }
                    }
                }
            }
        }
    }

    private fun performSafeClick(node: AccessibilityNodeInfo): Boolean {
        if (!node.isEnabled || !node.isVisibleToUser) return false
        val label = "${node.text ?: ""} ${node.contentDescription ?: ""}"
        if (SettingsNodeMatcher.isForbiddenText(label)) return false
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun findFirstScrollable(node: AccessibilityNodeInfo, depth: Int = 0): AccessibilityNodeInfo? {
        if (depth > 10) return null
        if (node.isScrollable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFirstScrollable(child, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun resolveNodeByPath(root: AccessibilityNodeInfo, path: List<Int>): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = root
        for (index in path) {
            current = current?.getChild(index) ?: return null
        }
        return current
    }

    private fun toSnapshot(node: AccessibilityNodeInfo, depth: Int): UiNodeSnapshot {
        if (depth > 14) {
            return UiNodeSnapshot(
                viewId = node.viewIdResourceName,
                text = node.text?.toString(),
                contentDescription = node.contentDescription?.toString(),
                className = node.className?.toString(),
                isClickable = node.isClickable,
                isEnabled = node.isEnabled,
                isVisibleToUser = node.isVisibleToUser,
            )
        }
        val childCount = node.childCount
        val children = if (childCount > 0) {
            buildList(childCount) {
                for (i in 0 until childCount) {
                    val child = node.getChild(i)
                    if (child != null) {
                        add(toSnapshot(child, depth + 1))
                    } else {
                        add(UiNodeSnapshot(isVisibleToUser = false))
                    }
                }
            }
        } else {
            emptyList()
        }
        return UiNodeSnapshot(
            viewId = node.viewIdResourceName,
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            className = node.className?.toString(),
            isClickable = node.isClickable,
            isEnabled = node.isEnabled,
            isVisibleToUser = node.isVisibleToUser,
            children = children,
        )
    }

    companion object {
        private const val TAG = "OptiCache"

        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        private var instance: CacheCleanerAccessibilityService? = null

        fun requestInspection() {
            val svc = instance ?: return
            svc.mainHandler.post {
                if (CleanerEngine.isCleaningActive() && !CleanerEngine.isTransitioning()) {
                    svc.inspectAndAct()
                }
            }
        }
    }
}
