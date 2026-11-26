package com.opticache.cleaner.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.opticache.cleaner.model.CleanProgress
import com.opticache.cleaner.ui.theme.OptiCacheTheme
import org.junit.Rule
import org.junit.Test

class MainScreenTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun heroTitle_isDisplayed() {
        composeTestRule.setContent {
            OptiCacheTheme {
                MainScreenContent(
                    uiState = CleanerUiState(isPersian = false),
                    cleanProgress = CleanProgress(),
                    onToggleLanguage = {},
                    onScan = {},
                    onSearchChange = {},
                    onToggleSelection = {},
                    onSelectAll = {},
                    onToggleWhitelist = {},
                    onSpeedProfileSelected = {},
                    onThresholdSelected = {},
                    onToggleSystemApps = {},
                    onToggleOverlayHud = {},
                    onStartClean = {},
                    onStopClean = {},
                    onDismissReport = {},
                    onOpenUsageAccess = {},
                    onOpenAccessibility = {},
                    onOpenOverlaySettings = {},
                )
            }
        }
        composeTestRule.onNodeWithText("OptiCache").assertExists()
    }
}
