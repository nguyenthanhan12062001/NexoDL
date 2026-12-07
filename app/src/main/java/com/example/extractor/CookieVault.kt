package com.example.extractor

import android.content.Context
import android.webkit.CookieManager
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.data.local.nexoDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Stores per-platform cookies captured from the hidden-until-needed WebView verification modal.
 */
class CookieVault(private val context: Context) {

  private fun keyFor(platform: PlatformType) = stringPreferencesKey("cookie_${platform.id}")

  suspend fun saveCookie(platform: PlatformType, cookieHeader: String) {
    val clean = cookieHeader.trim()
    if (clean.isBlank()) return
    context.nexoDataStore.edit { prefs ->
      val existing = prefs[keyFor(platform)].orEmpty()
      val merged =
        if (existing.isBlank()) clean
        else DouyinABogus.mergeCookieStrings(existing, listOf(clean))
      prefs[keyFor(platform)] = merged
    }
  }

  suspend fun getCookie(platform: PlatformType): String {
    return context.nexoDataStore.data.map { prefs -> prefs[keyFor(platform)].orEmpty() }.first()
  }

  suspend fun captureFromWebView(platform: PlatformType, url: String): String {
    val raw = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")
    if (raw.isNotBlank()) {
      saveCookie(platform, raw)
    }
    return getCookie(platform).ifBlank { raw }
  }

  suspend fun clear(platform: PlatformType) {
    context.nexoDataStore.edit { prefs -> prefs.remove(keyFor(platform)) }
  }

  private fun secUidKeyFor(handle: String) =
    stringPreferencesKey("douyin_sec_uid_${handle.trim().removePrefix("@").lowercase()}")

  suspend fun saveDouyinSecUid(handleOrId: String, secUid: String) {
    val cleanHandle = handleOrId.trim().removePrefix("@").lowercase()
    val cleanSecUid = secUid.trim()
    if (cleanHandle.isBlank() || !cleanSecUid.startsWith("MS4wLjABAAAA")) return
    context.nexoDataStore.edit { prefs ->
      prefs[secUidKeyFor(cleanHandle)] = cleanSecUid
    }
  }

  suspend fun getCachedDouyinSecUid(handleOrId: String): String? {
    val cleanHandle = handleOrId.trim().removePrefix("@").lowercase()
    if (cleanHandle.isBlank()) return null
    return context.nexoDataStore.data
      .map { prefs -> prefs[secUidKeyFor(cleanHandle)] }
      .first()
      ?.takeIf { it.startsWith("MS4wLjABAAAA") }
  }
}
