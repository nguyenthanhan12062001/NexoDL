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
    context.nexoDataStore.edit { prefs ->
      prefs[keyFor(platform)] = cookieHeader.trim()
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
    return raw
  }

  suspend fun clear(platform: PlatformType) {
    context.nexoDataStore.edit { prefs -> prefs.remove(keyFor(platform)) }
  }
}
