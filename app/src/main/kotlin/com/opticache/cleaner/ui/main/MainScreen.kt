// Copyright (c) 2026 AshkanTheFirst (https://github.com/AshkanTheFirst). All Rights Reserved.

package com.opticache.cleaner.ui.main

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.opticache.cleaner.R
import com.opticache.cleaner.model.AppCacheItem
import com.opticache.cleaner.model.AppCleanStatus
import com.opticache.cleaner.model.CacheThreshold
import com.opticache.cleaner.model.CleanProgress
import com.opticache.cleaner.model.CleanStep
import com.opticache.cleaner.model.PermissionStatus
import com.opticache.cleaner.model.SpeedProfile
import com.opticache.cleaner.util.ByteFormatter

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    viewModel: MainScreenViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cleanProgress by viewModel.cleanProgress.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionsAndScan()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val direction = if (uiState.isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MainScreenContent(
            uiState = uiState,
            cleanProgress = cleanProgress,
            onToggleLanguage = viewModel::toggleLanguage,
            onScan = viewModel::scanApps,
            onSearchChange = viewModel::updateSearchQuery,
            onToggleSelection = viewModel::toggleAppSelection,
            onSelectAll = viewModel::selectAll,
            onToggleWhitelist = viewModel::toggleWhitelist,
            onSpeedProfileSelected = viewModel::setSpeedProfile,
            onThresholdSelected = viewModel::setThreshold,
            onToggleSystemApps = viewModel::setIncludeSystemApps,
            onToggleOverlayHud = viewModel::setUseOverlayHud,
            onStartClean = viewModel::startCleaning,
            onStopClean = viewModel::stopCleaning,
            onDismissReport = viewModel::dismissCleanReport,
            onOpenUsageAccess = { openUsageAccessSettings(context) },
            onOpenAccessibility = { openAccessibilitySettings(context) },
            onOpenOverlaySettings = { openOverlaySettings(context) },
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainScreenContent(
    uiState: CleanerUiState,
    cleanProgress: CleanProgress,
    onToggleLanguage: () -> Unit,
    onScan: () -> Unit,
    onSearchChange: (String) -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onToggleWhitelist: (String) -> Unit,
    onSpeedProfileSelected: (SpeedProfile) -> Unit,
    onThresholdSelected: (CacheThreshold) -> Unit,
    onToggleSystemApps: (Boolean) -> Unit,
    onToggleOverlayHud: (Boolean) -> Unit,
    onStartClean: () -> Unit,
    onStopClean: () -> Unit,
    onDismissReport: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFa = uiState.isPersian
    var showSettingsPanel by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_broom),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = "OptiCache",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = if (isFa) "پاک‌سازی فوق‌سریع کش از تنظیمات" else "Hyper-Optimized Settings Cache Cleaner",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    TextButton(onClick = onToggleLanguage) {
                        Text(if (isFa) "EN" else "فا", fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onScan, enabled = !uiState.isScanning) {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = if (isFa) "اسکن مجدد" else "Rescan",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "hero") {
                HeroSummaryCard(
                    uiState = uiState,
                    onStartClean = onStartClean,
                    onOpenAccessibility = onOpenAccessibility,
                    onOpenUsageAccess = onOpenUsageAccess,
                    onToggleOptions = { showSettingsPanel = !showSettingsPanel },
                    showOptions = showSettingsPanel,
                )
            }

            if (!uiState.errorMessage.isNullOrBlank()) {
                item(key = "error_banner") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                        ),
                    ) {
                        Text(
                            text = uiState.errorMessage,
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            if (!uiState.permissions.hasUsageStats || !uiState.permissions.hasAccessibility || !uiState.permissions.hasOverlay) {
                item(key = "permissions") {
                    PermissionsCard(
                        permissions = uiState.permissions,
                        isFa = isFa,
                        onOpenUsageAccess = onOpenUsageAccess,
                        onOpenAccessibility = onOpenAccessibility,
                        onOpenOverlaySettings = onOpenOverlaySettings,
                    )
                }
            }

            item(key = "options") {
                AnimatedVisibility(visible = showSettingsPanel) {
                    OptimizationPanel(
                        uiState = uiState,
                        onSpeedProfileSelected = onSpeedProfileSelected,
                        onThresholdSelected = onThresholdSelected,
                        onToggleSystemApps = onToggleSystemApps,
                        onToggleOverlayHud = onToggleOverlayHud,
                    )
                }
            }

            item(key = "search_bar") {
                SearchAndSelectBar(
                    query = uiState.searchQuery,
                    isFa = isFa,
                    visibleCount = uiState.visibleApps.size,
                    selectedCount = uiState.selectedCount,
                    onQueryChange = onSearchChange,
                    onSelectAll = onSelectAll,
                )
            }

            if (uiState.isScanning) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (isFa) "در حال اسکن موازی حافظه پنهان..." else "Scanning app caches in parallel...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else if (uiState.visibleApps.isEmpty()) {
                item(key = "empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check_circle),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = if (isFa) "کش قابل پاک‌سازی یافت نشد!" else "All clean! No matching app cache found.",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = uiState.visibleApps,
                    key = { it.packageName },
                ) { item ->
                    AppCacheRow(
                        item = item,
                        isFa = isFa,
                        hasUsageStats = uiState.permissions.hasUsageStats,
                        onToggleSelect = { onToggleSelection(item.packageName) },
                        onToggleWhitelist = { onToggleWhitelist(item.packageName) },
                    )
                }
            }

            item(key = "bottom_spacer") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (isFa) {
                            "OptiCache v1.1.0 • ساخته‌شده توسط AshkanTheFirst"
                        } else {
                            "OptiCache v1.1.0 • Crafted by AshkanTheFirst"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }

    if (cleanProgress.isRunning) {
        CleaningProgressDialog(
            progress = cleanProgress,
            isFa = isFa,
            onStop = onStopClean,
        )
    } else if (cleanProgress.currentStep == CleanStep.COMPLETED || cleanProgress.currentStep == CleanStep.CANCELLED) {
        CleaningSummaryDialog(
            progress = cleanProgress,
            isFa = isFa,
            onDismiss = onDismissReport,
        )
    }
}

@Composable
private fun HeroSummaryCard(
    uiState: CleanerUiState,
    onStartClean: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenUsageAccess: () -> Unit,
    onToggleOptions: () -> Unit,
    showOptions: Boolean,
) {
    val isFa = uiState.isPersian
    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primaryContainer,
        ),
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradient)
                .padding(20.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isFa) "حافظه پنهان قابل آزادسازی" else "Reclaimable App Cache",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Surface(
                        color = Color.White.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = if (isFa) {
                                "اسکن ${uiState.totalInstalledScanned} برنامه در ${ByteFormatter.formatDuration(uiState.scanDurationMs, true)}"
                            } else {
                                "${uiState.totalInstalledScanned} apps in ${ByteFormatter.formatDuration(uiState.scanDurationMs, false)}"
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }

                Text(
                    text = if (uiState.permissions.hasUsageStats) {
                        ByteFormatter.format(uiState.totalCacheBytes, isFa)
                    } else {
                        if (isFa) "نیازمند دسترسی آمار" else "Usage Access Needed"
                    },
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (isFa) {
                            "انتخاب‌شده: ${uiState.selectedCount} برنامه (${ByteFormatter.format(uiState.selectedBytes, true)})"
                        } else {
                            "Selected: ${uiState.selectedCount} apps (${ByteFormatter.format(uiState.selectedBytes, false)})"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                    if (uiState.totalFreedAllTimeBytes > 0L) {
                        Text(
                            text = if (isFa) {
                                "آزادشده کل: ${ByteFormatter.format(uiState.totalFreedAllTimeBytes, true)}"
                            } else {
                                "All-time: ${ByteFormatter.format(uiState.totalFreedAllTimeBytes, false)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.8f),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val primaryAction: () -> Unit = when {
                        !uiState.permissions.hasUsageStats -> onOpenUsageAccess
                        !uiState.permissions.hasAccessibility -> onOpenAccessibility
                        else -> onStartClean
                    }
                    val primaryLabel = when {
                        !uiState.permissions.hasUsageStats ->
                            if (isFa) "فعال‌سازی دسترسی آمار" else "Grant Usage Access"
                        !uiState.permissions.hasAccessibility ->
                            if (isFa) "فعال‌سازی سرویس پاک‌سازی" else "Enable Accessibility"
                        else ->
                            if (isFa) "شروع پاک‌سازی هوشمند" else "Clean Selected Cache"
                    }
                    val primaryEnabled = !uiState.permissions.hasUsageStats ||
                        !uiState.permissions.hasAccessibility ||
                        uiState.selectedCount > 0

                    Button(
                        onClick = primaryAction,
                        enabled = primaryEnabled,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = MaterialTheme.colorScheme.primary,
                            disabledContainerColor = Color.White.copy(alpha = 0.4f),
                        ),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_broom),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = primaryLabel,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    OutlinedButton(
                        onClick = onToggleOptions,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.55f)),
                    ) {
                        Text(
                            text = if (showOptions) {
                                if (isFa) "بستن تنظیمات" else "Hide"
                            } else {
                                if (isFa) "بهینه‌سازی" else "Tune"
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionsCard(
    permissions: PermissionStatus,
    isFa: Boolean,
    onOpenUsageAccess: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(R.drawable.ic_shield),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isFa) "دسترسی‌های مورد نیاز (بدون روت)" else "Required Permissions (No Root)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            PermissionRow(
                title = if (isFa) "۱. دسترسی آمار مصرف (Usage Access)" else "1. Usage Stats Access",
                subtitle = if (isFa) "برای خواندن دقیق حجم کش هر برنامه قبل از باز کردن تنظیمات" else "Reads exact cache sizes so zero-cache apps are skipped",
                granted = permissions.hasUsageStats,
                isFa = isFa,
                onGrant = onOpenUsageAccess,
            )

            PermissionRow(
                title = if (isFa) "۲. سرویس دسترسی‌پذیری (Accessibility)" else "2. Accessibility Service",
                subtitle = if (isFa) "برای زدن خودکار «پاک کردن حافظه پنهان» داخل تنظیمات (فقط حین پاک‌سازی)" else "Taps 'Clear cache' inside Settings (never touches Clear data)",
                granted = permissions.hasAccessibility,
                isFa = isFa,
                onGrant = onOpenAccessibility,
            )

            PermissionRow(
                title = if (isFa) "۳. پنجره شناور پیشرفت (اختیاری)" else "3. Floating Progress Pill (Optional)",
                subtitle = if (isFa) "نمایش درصد پیشرفت و دکمه توقف فوری روی صفحه تنظیمات" else "Shows live progress and instant Stop button over Settings",
                granted = permissions.hasOverlay,
                isFa = isFa,
                onGrant = onOpenOverlaySettings,
            )
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    isFa: Boolean,
    onGrant: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (granted) {
            Icon(
                painter = painterResource(R.drawable.ic_check_circle),
                contentDescription = null,
                tint = Color(0xFF2E7D32),
                modifier = Modifier.size(24.dp),
            )
        } else {
            Button(
                onClick = onGrant,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(if (isFa) "فعال‌سازی" else "Enable", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun OptimizationPanel(
    uiState: CleanerUiState,
    onSpeedProfileSelected: (SpeedProfile) -> Unit,
    onThresholdSelected: (CacheThreshold) -> Unit,
    onToggleSystemApps: (Boolean) -> Unit,
    onToggleOverlayHud: (Boolean) -> Unit,
) {
    val isFa = uiState.isPersian
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (isFa) "پروفایل سرعت پاک‌سازی" else "Cleaning Speed Profile",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpeedProfile.entries.forEach { profile ->
                    FilterChip(
                        selected = uiState.speedProfile == profile,
                        onClick = { onSpeedProfileSelected(profile) },
                        label = { Text(if (isFa) profile.labelFa else profile.labelEn) },
                    )
                }
            }

            Text(
                text = if (isFa) "حداقل حجم کش برای نمایش و پاک‌سازی" else "Minimum Cache Threshold",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CacheThreshold.entries.forEach { threshold ->
                    FilterChip(
                        selected = uiState.threshold == threshold,
                        onClick = { onThresholdSelected(threshold) },
                        label = { Text(if (isFa) threshold.labelFa else threshold.labelEn) },
                    )
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isFa) "نمایش برنامه‌های سیستمی" else "Include system apps",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Switch(
                    checked = uiState.includeSystemApps,
                    onCheckedChange = onToggleSystemApps,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isFa) "پنجره شناور حین پاک‌سازی" else "Show floating progress pill",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Switch(
                    checked = uiState.useOverlayHud,
                    onCheckedChange = onToggleOverlayHud,
                )
            }
        }
    }
}

@Composable
private fun SearchAndSelectBar(
    query: String,
    isFa: Boolean,
    visibleCount: Int,
    selectedCount: Int,
    onQueryChange: (String) -> Unit,
    onSelectAll: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            },
            placeholder = {
                Text(if (isFa) "جستجوی برنامه..." else "Search apps...")
            },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isFa) "$visibleCount برنامه یافت شد" else "$visibleCount apps listed",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onSelectAll(true) }) {
                    Text(if (isFa) "انتخاب همه" else "Select all")
                }
                if (selectedCount > 0) {
                    TextButton(onClick = { onSelectAll(false) }) {
                        Text(if (isFa) "لغو همه" else "Clear")
                    }
                }
            }
        }
    }
}

@Composable
private fun AppCacheRow(
    item: AppCacheItem,
    isFa: Boolean,
    hasUsageStats: Boolean,
    onToggleSelect: () -> Unit,
    onToggleWhitelist: () -> Unit,
) {
    val context = LocalContext.current
    val iconBitmap by produceState<ImageBitmap?>(initialValue = null, item.packageName) {
        value = AppIconCache.loadIcon(context.packageManager, item.packageName)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.isWhitelisted) 0.55f else 1f)
            .clickable(enabled = !item.isWhitelisted) { onToggleSelect() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = item.isSelected && !item.isWhitelisted,
                onCheckedChange = { if (!item.isWhitelisted) onToggleSelect() },
                enabled = !item.isWhitelisted,
            )

            Spacer(Modifier.width(4.dp))

            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap!!,
                    contentDescription = item.appName,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.appName.take(1).uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.appName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (item.isWhitelisted) {
                        if (isFa) "در لیست استثنا (حفظ کش)" else "Whitelisted (Excluded)"
                    } else {
                        item.packageName
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(8.dp))

            if (hasUsageStats) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (item.cacheBytes >= 50L * 1024L * 1024L) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    },
                ) {
                    Text(
                        text = ByteFormatter.format(item.cacheBytes, isFa),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            IconButton(onClick = onToggleWhitelist) {
                Icon(
                    painter = painterResource(R.drawable.ic_pin),
                    contentDescription = if (isFa) "استثنا کردن" else "Whitelist",
                    tint = if (item.isWhitelisted) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun CleaningProgressDialog(
    progress: CleanProgress,
    isFa: Boolean,
    onStop: () -> Unit,
) {
    val pct = if (progress.totalCount > 0) {
        progress.currentIndex.toFloat() / progress.totalCount.toFloat()
    } else {
        0f
    }
    AlertDialog(
        onDismissRequest = {},
        title = {
            Text(if (isFa) "در حال پاک‌سازی هوشمند..." else "Cleaning App Caches...")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(
                    progress = { pct.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = if (isFa) {
                        "برنامه ${progress.currentIndex} از ${progress.totalCount}: ${progress.currentAppName}"
                    } else {
                        "App ${progress.currentIndex} of ${progress.totalCount}: ${progress.currentAppName}"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = if (isFa) {
                        "حجم آزادشده: ${ByteFormatter.format(progress.reclaimedBytes, true)}"
                    } else {
                        "Freed so far: ${ByteFormatter.format(progress.reclaimedBytes, false)}"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onStop,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) {
                Text(if (isFa) "توقف فوری" else "Stop")
            }
        },
    )
}

@Composable
private fun CleaningSummaryDialog(
    progress: CleanProgress,
    isFa: Boolean,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (progress.currentStep == CleanStep.CANCELLED) {
                    if (isFa) "پاک‌سازی متوقف شد" else "Cleaning Stopped"
                } else {
                    if (isFa) "پاک‌سازی کامل شد!" else "Cache Cleanup Complete!"
                },
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isFa) {
                        "حجم واقعی آزادشده: ${ByteFormatter.format(progress.reclaimedBytes, true)}"
                    } else {
                        "Verified space freed: ${ByteFormatter.format(progress.reclaimedBytes, false)}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (isFa) {
                        "پاک‌شده: ${progress.cleanedCount} | ردشده: ${progress.skippedCount} | زمان: ${ByteFormatter.formatDuration(progress.elapsedMs, true)}"
                    } else {
                        "Cleaned: ${progress.cleanedCount} | Skipped: ${progress.skippedCount} | Time: ${ByteFormatter.formatDuration(progress.elapsedMs, false)}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(progress.results, key = { it.packageName }) { res ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = res.appName,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.width(8.dp))
                            val statusText = when (res.status) {
                                AppCleanStatus.CLEANED -> ByteFormatter.format(res.reclaimedBytes, isFa)
                                AppCleanStatus.ALREADY_EMPTY -> if (isFa) "خالی بود" else "0 B"
                                AppCleanStatus.SKIPPED -> if (isFa) "رد شد" else "Skipped"
                                AppCleanStatus.TIMEOUT -> if (isFa) "زمان تمام" else "Timeout"
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(if (isFa) "باشه و اسکن مجدد" else "Done")
            }
        },
    )
}

private fun openUsageAccessSettings(context: Context) {
    val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
        data = Uri.parse("package:${context.packageName}")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        context.startActivity(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun openAccessibilitySettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

private fun openOverlaySettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        Uri.parse("package:${context.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
