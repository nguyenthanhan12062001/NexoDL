package com.example

import com.example.download.LiveActivityBannerState
import com.example.download.LiveActivityBus
import com.example.download.LiveActivityMode
import com.example.extractor.PlatformType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun buildConfigMatchesVersionManifest() {
    assertEquals("com.an.nexo.download", BuildConfig.APPLICATION_ID)
    assertEquals("1.0.17", BuildConfig.VERSION_NAME)
    assertEquals(19, BuildConfig.VERSION_CODE)
    assertEquals("stable", BuildConfig.APP_CHANNEL)
    assertEquals(1, BuildConfig.MIN_SUPPORTED_VERSION_CODE)
  }

  @Test
  fun platformRegistryDefinesCurrentAndExtensiblePlatforms() {
    assertEquals(PlatformType.TIKTOK, PlatformType.fromId("tiktok"))
    assertEquals(PlatformType.DOUYIN, PlatformType.fromId("douyin"))
    assertTrue(PlatformType.TIKTOK.isSupported)
    assertTrue(PlatformType.DOUYIN.isSupported)
    assertFalse(PlatformType.INSTAGRAM.isSupported)
    assertFalse(PlatformType.YOUTUBE.isSupported)
    assertFalse(PlatformType.FACEBOOK.isSupported)
  }

  @Test
  fun liveActivityBusDismissErrorSuppressesDuplicateUntilCleared() {
    val bus = LiveActivityBus()
    val err = LiveActivityBannerState(
      mode = LiveActivityMode.ERROR,
      title = "2 download(s) failed",
      subtitle = "HTTP 403",
      canRetry = true,
    )
    bus.updateBanner(err)
    assertEquals(LiveActivityMode.ERROR, bus.banner.value.mode)

    bus.dismissErrorBanner()
    assertEquals(LiveActivityMode.IDLE, bus.banner.value.mode)

    // Periodic DB refresh with the exact same error must remain hidden
    bus.updateBanner(err)
    assertEquals(LiveActivityMode.IDLE, bus.banner.value.mode)

    // A different error or retry clear re-enables error display
    bus.clearBanner()
    bus.updateBanner(err)
    assertEquals(LiveActivityMode.ERROR, bus.banner.value.mode)
  }
}
