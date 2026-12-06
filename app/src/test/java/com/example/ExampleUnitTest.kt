package com.example

import com.example.extractor.PlatformType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

  @Test
  fun buildConfigMatchesVersionManifest() {
    assertEquals("com.an.nexo.download", BuildConfig.APPLICATION_ID)
    assertEquals("1.0.12", BuildConfig.VERSION_NAME)
    assertEquals(14, BuildConfig.VERSION_CODE)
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
}
