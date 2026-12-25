// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.data

import android.content.Context
import android.content.SharedPreferences
import com.opticache.cleaner.model.CacheThreshold
import com.opticache.cleaner.model.SpeedProfile

class CleanerPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getWhitelistedPackages(): Set<String> =
        prefs.getStringSet(KEY_WHITELIST, emptySet())?.toSet() ?: emptySet()

    fun setWhitelisted(packageName: String, whitelisted: Boolean) {
        val updated = getWhitelistedPackages().toMutableSet()
        if (whitelisted) updated.add(packageName) else updated.remove(packageName)
        prefs.edit().putStringSet(KEY_WHITELIST, updated).apply()
    }

    fun getSpeedProfile(): SpeedProfile {
        val name = prefs.getString(KEY_SPEED_PROFILE, SpeedProfile.BALANCED.name)
        return SpeedProfile.entries.firstOrNull { it.name == name } ?: SpeedProfile.BALANCED
    }

    fun setSpeedProfile(profile: SpeedProfile) {
        prefs.edit().putString(KEY_SPEED_PROFILE, profile.name).apply()
    }

    fun getThreshold(): CacheThreshold {
        val name = prefs.getString(KEY_THRESHOLD, CacheThreshold.REAL.name)
        return CacheThreshold.entries.firstOrNull { it.name == name } ?: CacheThreshold.REAL
    }

    fun setThreshold(threshold: CacheThreshold) {
        prefs.edit().putString(KEY_THRESHOLD, threshold.name).apply()
    }

    fun getIncludeSystemApps(): Boolean =
        prefs.getBoolean(KEY_INCLUDE_SYSTEM, false)

    fun setIncludeSystemApps(include: Boolean) {
        prefs.edit().putBoolean(KEY_INCLUDE_SYSTEM, include).apply()
    }

    fun getUseOverlayHud(): Boolean =
        prefs.getBoolean(KEY_USE_OVERLAY, true)

    fun setUseOverlayHud(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_USE_OVERLAY, enabled).apply()
    }

    fun getTotalFreedAllTimeBytes(): Long =
        prefs.getLong(KEY_TOTAL_FREED_ALL_TIME, 0L)

    fun addFreedBytes(bytes: Long) {
        if (bytes <= 0L) return
        val current = getTotalFreedAllTimeBytes()
        prefs.edit().putLong(KEY_TOTAL_FREED_ALL_TIME, current + bytes).apply()
    }

    companion object {
        private const val PREFS_NAME = "opticache_prefs"
        private const val KEY_WHITELIST = "whitelist_packages"
        private const val KEY_SPEED_PROFILE = "speed_profile"
        private const val KEY_THRESHOLD = "cache_threshold"
        private const val KEY_INCLUDE_SYSTEM = "include_system_apps"
        private const val KEY_USE_OVERLAY = "use_overlay_hud"
        private const val KEY_TOTAL_FREED_ALL_TIME = "total_freed_all_time"
    }
}
