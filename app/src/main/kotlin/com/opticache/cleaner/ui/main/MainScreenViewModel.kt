// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.ui.main

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.opticache.cleaner.accessibility.CleanerEngine
import com.opticache.cleaner.data.CacheScannerRepository
import com.opticache.cleaner.data.CleanerPreferences
import com.opticache.cleaner.model.AppCacheItem
import com.opticache.cleaner.model.CacheThreshold
import com.opticache.cleaner.model.CleanProgress
import com.opticache.cleaner.model.PermissionStatus
import com.opticache.cleaner.model.SpeedProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class CleanerUiState(
    val isScanning: Boolean = false,
    val apps: List<AppCacheItem> = emptyList(),
    val searchQuery: String = "",
    val totalCacheBytes: Long = 0L,
    val scanDurationMs: Long = 0L,
    val totalInstalledScanned: Int = 0,
    val permissions: PermissionStatus = PermissionStatus(),
    val speedProfile: SpeedProfile = SpeedProfile.BALANCED,
    val threshold: CacheThreshold = CacheThreshold.ANY,
    val includeSystemApps: Boolean = false,
    val useOverlayHud: Boolean = true,
    val totalFreedAllTimeBytes: Long = 0L,
    val isPersian: Boolean = Locale.getDefault().language == "fa",
    val errorMessage: String? = null,
) {
    val visibleApps: List<AppCacheItem>
        get() = if (searchQuery.isBlank()) {
            apps
        } else {
            val q = searchQuery.trim().lowercase()
            apps.filter {
                it.appName.lowercase().contains(q) || it.packageName.lowercase().contains(q)
            }
        }

    val selectedCount: Int
        get() = apps.count { it.isSelected && !it.isWhitelisted }

    val selectedBytes: Long
        get() = apps.sumOf { if (it.isSelected && !it.isWhitelisted) it.cacheBytes else 0L }
}

class MainScreenViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = CleanerPreferences(application)
    private val repository = CacheScannerRepository(application, preferences)

    private val _uiState = MutableStateFlow(
        CleanerUiState(
            speedProfile = preferences.getSpeedProfile(),
            threshold = preferences.getThreshold(),
            includeSystemApps = preferences.getIncludeSystemApps(),
            useOverlayHud = preferences.getUseOverlayHud(),
            totalFreedAllTimeBytes = preferences.getTotalFreedAllTimeBytes(),
        )
    )
    val uiState: StateFlow<CleanerUiState> = _uiState.asStateFlow()

    val cleanProgress: StateFlow<CleanProgress> = CleanerEngine.progress

    init {
        refreshPermissionsAndScan()
    }

    fun refreshPermissions() {
        val perms = repository.checkPermissions()
        _uiState.update {
            it.copy(
                permissions = perms,
                totalFreedAllTimeBytes = preferences.getTotalFreedAllTimeBytes(),
            )
        }
    }

    fun refreshPermissionsAndScan() {
        refreshPermissions()
        scanApps()
    }

    fun scanApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, errorMessage = null) }
            runCatching {
                val state = _uiState.value
                repository.scanApps(
                    includeSystemApps = state.includeSystemApps,
                    threshold = state.threshold,
                    whitelistedPackages = preferences.getWhitelistedPackages(),
                )
            }.onSuccess { summary ->
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        apps = summary.apps,
                        totalCacheBytes = summary.totalCacheBytes,
                        scanDurationMs = summary.scanDurationMs,
                        totalInstalledScanned = summary.totalInstalledScanned,
                        permissions = repository.checkPermissions(),
                        totalFreedAllTimeBytes = preferences.getTotalFreedAllTimeBytes(),
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isScanning = false, errorMessage = err.message ?: "Scan failed")
                }
            }
        }
    }

    fun toggleLanguage() {
        _uiState.update { it.copy(isPersian = !it.isPersian) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleAppSelection(packageName: String) {
        _uiState.update { state ->
            val updated = state.apps.map { item ->
                if (item.packageName == packageName && !item.isWhitelisted) {
                    item.copy(isSelected = !item.isSelected)
                } else {
                    item
                }
            }
            state.copy(apps = updated)
        }
    }

    fun selectAll(select: Boolean) {
        _uiState.update { state ->
            val visiblePkg = state.visibleApps.map { it.packageName }.toSet()
            val updated = state.apps.map { item ->
                if (item.packageName in visiblePkg && !item.isWhitelisted) {
                    item.copy(isSelected = select)
                } else {
                    item
                }
            }
            state.copy(apps = updated)
        }
    }

    fun toggleWhitelist(packageName: String) {
        val currentWhitelisted = preferences.getWhitelistedPackages()
        val nowWhitelisted = packageName !in currentWhitelisted
        preferences.setWhitelisted(packageName, nowWhitelisted)

        _uiState.update { state ->
            val updated = state.apps.map { item ->
                if (item.packageName == packageName) {
                    item.copy(
                        isWhitelisted = nowWhitelisted,
                        isSelected = if (nowWhitelisted) false else item.cacheBytes > 0L,
                    )
                } else {
                    item
                }
            }
            state.copy(
                apps = updated,
                totalCacheBytes = updated.sumOf { if (it.isWhitelisted) 0L else it.cacheBytes },
            )
        }
    }

    fun setSpeedProfile(profile: SpeedProfile) {
        preferences.setSpeedProfile(profile)
        _uiState.update { it.copy(speedProfile = profile) }
    }

    fun setThreshold(threshold: CacheThreshold) {
        preferences.setThreshold(threshold)
        _uiState.update { it.copy(threshold = threshold) }
        scanApps()
    }

    fun setIncludeSystemApps(include: Boolean) {
        preferences.setIncludeSystemApps(include)
        _uiState.update { it.copy(includeSystemApps = include) }
        scanApps()
    }

    fun setUseOverlayHud(enabled: Boolean) {
        preferences.setUseOverlayHud(enabled)
        _uiState.update { it.copy(useOverlayHud = enabled) }
    }

    fun startCleaning() {
        val state = _uiState.value
        if (!com.opticache.cleaner.accessibility.CacheCleanerAccessibilityService.isConnected) {
            refreshPermissions()
            _uiState.update {
                it.copy(
                    errorMessage = if (it.isPersian) {
                        "سرویس دسترسی‌پذیری متصل نیست؛ لطفاً آن را یک بار خاموش و روشن کنید."
                    } else {
                        "Accessibility service is not connected yet. Toggle it off and on in Settings."
                    },
                )
            }
            return
        }
        val targets = state.apps
            .filter { it.isSelected && !it.isWhitelisted }
            .let { list ->
                if (state.permissions.hasUsageStats) {
                    list.filter { it.cacheBytes > 0L }
                } else {
                    list
                }
            }
        if (targets.isEmpty()) return

        CleanerEngine.startCleaning(
            context = getApplication(),
            targets = targets,
            speedProfile = state.speedProfile,
            showOverlay = state.useOverlayHud && state.permissions.hasOverlay,
            onFinished = {
                refreshPermissionsAndScan()
            },
        )
    }

    fun stopCleaning() {
        CleanerEngine.cancelCleaning()
    }

    fun dismissCleanReport() {
        CleanerEngine.resetProgress()
        refreshPermissionsAndScan()
    }
}
