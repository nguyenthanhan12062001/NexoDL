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

    // Verify Scan tab & top-right Downloads button -> Downloads screen -> Back
    composeRule.onNodeWithTag("nav_tab_scan").assertExists()
    composeRule.onNodeWithTag("scan_open_downloads_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("downloads_screen").assertExists()
    composeRule.onNodeWithTag("downloads_back_btn").performClick()
    composeRule.waitUntil(timeoutMillis = 3000L) {
      composeRule.onAllNodesWithTag("downloads_screen").fetchSemanticsNodes().isEmpty()
    }

    // Navigate Library tab
    composeRule.onNodeWithTag("nav_tab_library").performClick()
    composeRule.waitForIdle()

    // Navigate Settings tab, open Saved Channels sub-screen, then back
    composeRule.onNodeWithTag("nav_tab_settings").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("settings_saved_channels_card").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("saved_channels_screen").assertExists()
    composeRule.onNodeWithTag("saved_channels_back_btn").performClick()
    composeRule.waitUntil(timeoutMillis = 3000L) {
      composeRule.onAllNodesWithTag("saved_channels_screen").fetchSemanticsNodes().isEmpty()
    }

    // Open About & Updates sheet from Settings top bar and close it
    composeRule.onNodeWithTag("settings_about_btn").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("about_nexodl_card").assertExists()
    composeRule.onNodeWithTag("about_sheet_close_btn").performClick()
    composeRule.waitUntil(timeoutMillis = 3000L) {
      composeRule.onAllNodesWithTag("about_nexodl_card").fetchSemanticsNodes().isEmpty()
    }

    // Expand Storage section accordion and test folder button
    composeRule.onNodeWithTag("section_storage_card").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("settings_pick_folder_btn").performScrollTo().assertExists()

    // Expand Appearance section accordion and test language selection (Vietnamese & Indonesian)
    composeRule.onNodeWithTag("section_appearance_card").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("lang_chip_vi").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("lang_chip_id").performScrollTo().performClick()
    composeRule.waitForIdle()
  }
}
