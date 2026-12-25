// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.data

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import com.opticache.cleaner.accessibility.CacheCleanerAccessibilityService
import com.opticache.cleaner.model.AppCacheItem
import com.opticache.cleaner.model.CacheThreshold
import com.opticache.cleaner.model.PermissionStatus
import com.opticache.cleaner.model.ScanSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.UUID

class CacheScannerRepository(
    private val context: Context,
    private val preferences: CleanerPreferences,
) {
    private val packageManager: PackageManager = context.packageManager
    private val storageStatsManager: StorageStatsManager =
        context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
    private val appOpsManager: AppOpsManager =
        context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager

    @OptIn(ExperimentalCoroutinesApi::class)
    private val boundedIoDispatcher = Dispatchers.IO.limitedParallelism(6)

    fun checkPermissions(): PermissionStatus {
        return PermissionStatus(
            hasUsageStats = hasUsageStatsPermission(),
            hasAccessibility = isAccessibilityServiceEnabled(),
            hasOverlay = Settings.canDrawOverlays(context),
        )
    }

    fun hasUsageStatsPermission(): Boolean {
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOpsManager.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            appOpsManager.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        if (CacheCleanerAccessibilityService.isConnected) return true

        val enabled = Settings.Secure.getInt(
            context.contentResolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            0,
        ) == 1
        if (!enabled) return false

        val expectedComponent = ComponentName(context, CacheCleanerAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false

        return enabledServices
            .split(':')
            .any { ComponentName.unflattenFromString(it) == expectedComponent }
    }

    /**
     * Scans installed apps in parallel using [StorageStatsManager] and filters/sorts by largest cache first.
     */
    suspend fun scanApps(
        includeSystemApps: Boolean,
        threshold: CacheThreshold,
        whitelistedPackages: Set<String>,
    ): ScanSummary = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        val hasUsage = hasUsageStatsPermission()
        val userHandle = Process.myUserHandle()
        val selfPkg = context.packageName

        val installedApps = packageManager.getInstalledApplications(0)
            .filter { app ->
                app.packageName != selfPkg &&
                    (includeSystemApps || !isSystemPackage(app))
            }

        val scannedItems = if (!hasUsage) {
            // Even without Usage Access, list apps in parallel so user sees what's installed fast.
            coroutineScope {
                installedApps.map { app ->
                    async(boundedIoDispatcher) {
                        val label = runCatching { app.loadLabel(packageManager).toString() }
                            .getOrDefault(app.packageName)
                        val whitelisted = app.packageName in whitelistedPackages
                        AppCacheItem(
                            packageName = app.packageName,
                            appName = label,
                            cacheBytes = 0L,
                            dataBytes = 0L,
                            appBytes = 0L,
                            isSystemApp = isSystemPackage(app),
                            isSelected = false,
                            isWhitelisted = whitelisted,
                        )
                    }
                }.awaitAll()
            }.sortedBy { it.appName.lowercase() }
        } else {
            coroutineScope {
                installedApps.map { app ->
                    async(boundedIoDispatcher) {
                        querySingleApp(app, userHandle, whitelistedPackages)
                    }
                }.awaitAll()
            }
                .filterNotNull()
                .filter { item -> item.cacheBytes >= threshold.minBytes }
                .sortedWith(
                    compareByDescending<AppCacheItem> { !it.isWhitelisted }
                        .thenByDescending { it.cacheBytes }
                )
        }

        val totalCache = scannedItems.sumOf { if (it.isWhitelisted) 0L else it.cacheBytes }
        val durationMs = (System.nanoTime() - startNs) / 1_000_000L

        ScanSummary(
            apps = scannedItems,
            totalCacheBytes = totalCache,
            scanDurationMs = durationMs,
            totalInstalledScanned = installedApps.size,
        )
    }

    suspend fun queryPackageCacheBytes(packageName: String): Long = withContext(Dispatchers.IO) {
        if (!hasUsageStatsPermission()) return@withContext 0L
        runCatching {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            val uuid: UUID = appInfo.storageUuid ?: StorageManager.UUID_DEFAULT
            storageStatsManager.queryStatsForPackage(uuid, packageName, Process.myUserHandle()).cacheBytes
        }.getOrDefault(0L)
    }

    private fun querySingleApp(
        app: ApplicationInfo,
        userHandle: android.os.UserHandle,
        whitelistedPackages: Set<String>,
    ): AppCacheItem? {
        return runCatching {
            val uuid: UUID = app.storageUuid ?: StorageManager.UUID_DEFAULT
            val stats = storageStatsManager.queryStatsForPackage(uuid, app.packageName, userHandle)
            val label = app.loadLabel(packageManager).toString().ifBlank { app.packageName }
            val whitelisted = app.packageName in whitelistedPackages
            AppCacheItem(
                packageName = app.packageName,
                appName = label,
                cacheBytes = stats.cacheBytes,
                dataBytes = stats.dataBytes,
                appBytes = stats.appBytes,
                isSystemApp = isSystemPackage(app),
                isSelected = !whitelisted && stats.cacheBytes > 0L,
                isWhitelisted = whitelisted,
            )
        }.getOrNull()
    }

    private fun isSystemPackage(app: ApplicationInfo): Boolean {
        val isUpdatedSystem = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        return isSystem && !isUpdatedSystem
    }
}
