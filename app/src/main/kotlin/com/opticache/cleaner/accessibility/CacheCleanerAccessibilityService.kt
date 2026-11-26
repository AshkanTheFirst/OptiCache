// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.opticache.cleaner.model.CleanStep

/**
 * Event-driven AccessibilityService for automated Settings cache clearing.
 * Immediately exits in O(1) whenever [CleanerEngine.isCleaningActive] is false.
 */
class CacheCleanerAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingInspection: Runnable? = null
    private var lastActionTimestampMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Zero CPU/battery footprint when user is not actively cleaning
        if (!CleanerEngine.isCleaningActive()) return
        if (event == null) return

        val eventPkg = event.packageName?.toString()
        val rootPkg = rootInActiveWindow?.packageName?.toString()
        val effectivePkg = eventPkg ?: rootPkg ?: return

        if (effectivePkg !in SettingsNodeMatcher.SUPPORTED_SETTINGS_PACKAGES) return

        scheduleInspection()
    }

    override fun onInterrupt() {
        pendingInspection?.let { mainHandler.removeCallbacks(it) }
    }

    override fun onDestroy() {
        pendingInspection?.let { mainHandler.removeCallbacks(it) }
        super.onDestroy()
    }

    private fun scheduleInspection() {
        pendingInspection?.let { mainHandler.removeCallbacks(it) }
        val delayMs = CleanerEngine.getSpeedProfile().stepDelayMs
        val task = Runnable { inspectAndAct() }
        pendingInspection = task
        mainHandler.postDelayed(task, delayMs)
    }

    private fun inspectAndAct() {
        if (!CleanerEngine.isCleaningActive()) return

        val now = System.currentTimeMillis()
        if (now - lastActionTimestampMs < 140L) return

        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString()
        if (pkg != null && pkg !in SettingsNodeMatcher.SUPPORTED_SETTINGS_PACKAGES) return

        val snapshot = toSnapshot(root, depth = 0)

        // 1. Check if we are already on a screen with "Clear cache" (or disabled "Clear cache")
        when (val clearResult = SettingsNodeMatcher.findClearCacheAction(snapshot)) {
            is MatchResult.ClickTarget -> {
                if (CleanerEngine.currentStep() == CleanStep.VERIFYING_CLEAR) {
                    // Already clicked once; wait for settle or disabled transition
                    return
                }
                val targetNode = resolveNodeByPath(root, clearResult.nodePath)
                if (targetNode != null && performSafeClick(targetNode)) {
                    lastActionTimestampMs = now
                    CleanerEngine.onClearCacheClicked()
                    return
                }
            }
            MatchResult.AlreadyCleared -> {
                CleanerEngine.onVerifiedButtonDisabled()
                return
            }
            MatchResult.NotFound -> Unit
        }

        // 2. If we haven't clicked "Storage / Storage & cache" yet for this app, locate and click it
        if (!CleanerEngine.hasClickedStorageForCurrentApp()) {
            when (val storageResult = SettingsNodeMatcher.findStorageRowAction(snapshot)) {
                is MatchResult.ClickTarget -> {
                    val targetNode = resolveNodeByPath(root, storageResult.nodePath)
                    if (targetNode != null && performSafeClick(targetNode)) {
                        lastActionTimestampMs = now
                        CleanerEngine.onStorageRowClicked()
                        return
                    }
                }
                else -> {
                    // 3. Fallback: scroll down once in case "Storage" is below the fold on compact screens
                    if (!CleanerEngine.hasScrolledForCurrentApp()) {
                        val scrollable = findFirstScrollable(root)
                        if (scrollable != null) {
                            CleanerEngine.markScrolledForCurrentApp()
                            lastActionTimestampMs = now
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
}
