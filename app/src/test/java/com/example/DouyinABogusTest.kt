package com.example

import com.example.extractor.DouyinABogus
import com.example.extractor.DouyinExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DouyinABogusTest {

  @Test
  fun sm3DigestMatchesStandardAbcVector() {
    val digest = DouyinABogus.sm3Digest("abc".toByteArray(Charsets.UTF_8))
    val hex = digest.joinToString("") { "%02x".format(it) }
    assertEquals("66c7f0f462eeedd9d1f2d46bdc10e4e24167c4875cf2f7a2297da02b8f4ba8e0", hex)
  }

  @Test
  fun generateABogusProducesDeterministicUrlSafeSignatureAndSignedUrl() {
    val seed = intArrayOf(0x12, 0x34, 0x56, 0x78)
    val sig1 =
      DouyinABogus.generate(
        queryParams = "sec_user_id=MS4wLjABAAAA123&max_cursor=0&count=18",
        userAgent = DouyinExtractor.MOBILE_USER_AGENT,
        randomSeedBytes = seed,
        timestampMs = 1733500000000L,
      )
    val sig2 =
      DouyinABogus.generate(
        queryParams = "sec_user_id=MS4wLjABAAAA123&max_cursor=0&count=18",
        userAgent = DouyinExtractor.MOBILE_USER_AGENT,
        randomSeedBytes = seed,
        timestampMs = 1733500000000L,
      )
    assertEquals(sig1, sig2)
    assertTrue(sig1.length >= 60)
    assertFalse(sig1.contains(" "))

    val signedUrl =
      DouyinABogus.buildSignedQueryUrl(
        baseUrl = "https://www.douyin.com/aweme/v1/web/aweme/post/",
        params =
          linkedMapOf(
            "sec_user_id" to "MS4wLjABAAAA123",
            "max_cursor" to "0",
            "count" to "18",
            "msToken" to "test_ms_token",
          ),
        userAgent = DouyinExtractor.USER_AGENT,
      )
    assertTrue(signedUrl.contains("sec_user_id=MS4wLjABAAAA123"))
    assertTrue(signedUrl.contains("msToken=test_ms_token"))
    assertTrue(signedUrl.contains("&a_bogus="))
  }

  @Test
  fun mergeCookieStringsAndGuestCookieDetectionWorkAcrossSubdomains() {
    val initial = "ttwid=abc123; odin_tt=odin999"
    val updated =
      DouyinABogus.mergeCookieStrings(
        existing = initial,
        incomingCookies =
          listOf(
            "msToken=fresh_token_1; Path=/; Domain=.douyin.com; HttpOnly",
            "s_v_web_id=verify_xyz",
          ),
      )
    assertEquals("abc123", DouyinABogus.extractCookieValue(updated, "ttwid"))
    assertEquals("odin999", DouyinABogus.extractCookieValue(updated, "odin_tt"))
    assertEquals("fresh_token_1", DouyinABogus.extractCookieValue(updated, "msToken"))
    assertEquals("verify_xyz", DouyinABogus.extractCookieValue(updated, "s_v_web_id"))
    assertTrue(DouyinExtractor.hasGuestIdentityCookies(updated))
    assertFalse(DouyinExtractor.hasGuestIdentityCookies("s_v_web_id=verify_xyz"))
  }

  @Test
  fun loginStateDeterminesMobileOrDesktopProfileUrl() {
    val secUid = "MS4wLjABAAAAfSxBYimoCmZ8PjEV0yd0ETo9gZHW9DJCHO0arjojTuQ"
    val guestCookies = "ttwid=guest123; msToken=ms123; odin_tt=odin123"
    val loggedInCookies = "$guestCookies; sessionid=real_user_session_456"

    assertFalse(DouyinExtractor.hasLoggedInSessionCookie(guestCookies))
    assertEquals(
      "https://m.douyin.com/share/user/$secUid",
      DouyinExtractor.resolveProfileTargetUrl(secUid, guestCookies),
    )

    assertTrue(DouyinExtractor.hasLoggedInSessionCookie(loggedInCookies))
    assertEquals(
      "https://www.douyin.com/user/$secUid",
      DouyinExtractor.resolveProfileTargetUrl(secUid, loggedInCookies),
    )
  }

  @Test
  fun mobileUserAgentUsesIphoneSafariWithoutWebViewMarker() {
    val ua = DouyinExtractor.MOBILE_USER_AGENT
    assertTrue(ua.contains("iPhone"))
    assertTrue(ua.contains("Mobile/"))
    assertTrue(ua.contains("Safari/"))
    assertFalse(ua.contains("wv"))
    assertFalse(ua.contains("Windows"))
  }
}
