package com.example

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityLaunchTest {

  @get:Rule
  val composeRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun mainActivityLaunchesOnboardingDiscoverySettingsAndAllTabsWithoutCrash() {
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("onboarding_overlay").assertExists()

    // Step through 3 onboarding slides into Feature Discovery spotlight
    composeRule.onNodeWithTag("onboarding_next_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("onboarding_next_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("onboarding_next_btn").performClick()
    composeRule.waitUntil(timeoutMillis = 3000L) {
      composeRule.onAllNodesWithTag("feature_discovery_overlay").fetchSemanticsNodes().isNotEmpty()
    }

    // Verify Feature Discovery renders & advances cleanly
    composeRule.onNodeWithTag("feature_discovery_overlay").assertExists()
    composeRule.onNodeWithTag("discovery_next_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("discovery_skip_btn").performClick()
    composeRule.waitUntil(timeoutMillis = 3000L) {
      composeRule.onAllNodesWithTag("feature_discovery_overlay").fetchSemanticsNodes().isEmpty()
    }

    // Navigate all 4 tabs
    composeRule.onNodeWithTag("nav_tab_scan").assertExists()
    composeRule.onNodeWithTag("nav_tab_downloads").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("nav_tab_library").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("nav_tab_channels").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("channels_about_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("about_nexodl_card").assertExists()

    composeRule.onNodeWithTag("about_sheet_close_btn").performClick()
    composeRule.waitUntil(timeoutMillis = 3000L) {
      composeRule.onAllNodesWithTag("about_nexodl_card").fetchSemanticsNodes().isEmpty()
    }

    // Open Advanced Settings sheet & test folder picker button and language selection (Vietnamese & Indonesian)
    composeRule.onNodeWithTag("channels_settings_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("advanced_settings_sheet").assertExists()
    composeRule.onNodeWithTag("settings_pick_folder_btn").performScrollTo().assertExists()
    composeRule.onNodeWithTag("lang_chip_vi").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("lang_chip_id").performScrollTo().performClick()
    composeRule.waitForIdle()
  }
}
