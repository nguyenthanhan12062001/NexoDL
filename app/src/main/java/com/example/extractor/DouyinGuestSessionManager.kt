package com.example.extractor

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONTokener

/**
 * Runs invisible, headless Android WebViews for:
 * 1. Initializing Douyin guest browser cookies (`ttwid`, `msToken`, `odin_tt`).
 * 2. Converting a Douyin ID / username (e.g. `CLo111o3`) to `sec_uid` (`MS4wLjABAAAA...`)
 *    via `https://www.douyin.com/search/...` and intercepting `aweme/v1/web/discover/search/`.
 */
class DouyinGuestSessionManager(
  private val context: Context,
  private val cookieVault: CookieVault,
  private val activeActivityProvider: (() -> Activity?)? = null,
) {
  private val mutex = Mutex()
  private var lastAttemptEpochMs: Long = 0L

  suspend fun ensureGuestCookies(forceRefresh: Boolean = false): String = mutex.withLock {
    val existing = cookieVault.getCookie(PlatformType.DOUYIN)
    if (!forceRefresh && DouyinExtractor.hasGuestIdentityCookies(existing)) {
      return@withLock existing
    }

    val now = System.currentTimeMillis()
    if (!forceRefresh && now - lastAttemptEpochMs < FAILURE_COOLDOWN_MS && existing.isNotBlank()) {
      return@withLock existing
    }
    lastAttemptEpochMs = now

    val harvested = runHeadlessWarmup(existing)
    if (harvested.isNotBlank() && harvested != existing) {
      cookieVault.saveCookie(PlatformType.DOUYIN, harvested)
    }
    harvested.ifBlank { existing }
  }

  @SuppressLint("SetJavaScriptEnabled")
  suspend fun resolveSecUidBySearch(rawHandle: String): String? = mutex.withLock {
    val cleanQuery = rawHandle.trim().removePrefix("@")
    if (cleanQuery.isBlank()) return@withLock null

    cookieVault.getCachedDouyinSecUid(cleanQuery)?.let { return@withLock it }

    val existingCookie = cookieVault.getCookie(PlatformType.DOUYIN)
    val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
    val searchUrl = "https://www.douyin.com/search/$encoded?source=normal_search&type=user"
    val searchHookJs = buildSearchCaptureJs(cleanQuery)

    return@withLock withContext(Dispatchers.Main) {
      var webView: WebView? = null
      var rendererDead = false
      var matchedSecUid: String? = null
      var mergedCookies = existingCookie

      try {
        withTimeoutOrNull(MAX_SEARCH_MS) {
          val cm = CookieManager.getInstance()
          cm.setAcceptCookie(true)
          val liveActivity =
            activeActivityProvider?.invoke()?.takeIf { !it.isFinishing && !it.isDestroyed }
          val wv =
            WebView(liveActivity ?: context.applicationContext).apply {
              webView = this
              cm.setAcceptThirdPartyCookies(this, true)
              settings.javaScriptEnabled = true
              settings.domStorageEnabled = true
              settings.mediaPlaybackRequiresUserGesture = true
              settings.blockNetworkImage = false
              settings.loadsImagesAutomatically = true
              settings.setGeolocationEnabled(false)
              settings.setSupportMultipleWindows(false)
              settings.javaScriptCanOpenWindowsAutomatically = false
              settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
              // Desktop UA is required for www.douyin.com/search/... & discover/search API
              settings.userAgentString = DouyinExtractor.USER_AGENT
              settings.useWideViewPort = true
              settings.loadWithOverviewMode = true
              alpha = 0f
              translationX = -20_000f
              isFocusable = false
              isFocusableInTouchMode = false
              isClickable = false
              importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
              val decor = liveActivity?.window?.decorView as? ViewGroup
              if (decor != null) {
                decor.addView(this, FrameLayout.LayoutParams(1080, 1920))
              } else {
                measure(
                  View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                  View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                )
                layout(0, 0, 1080, 1920)
              }
              webViewClient =
                object : WebViewClient() {
                  override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    if (view != null && !rendererDead) {
                      view.evaluateJavascript(searchHookJs, null)
                    }
                  }

                  override fun onPageFinished(view: WebView?, url: String?) {
                    if (view != null && !rendererDead) {
                      view.evaluateJavascript(searchHookJs, null)
                    }
                  }

                  override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                  ): Boolean {
                    rendererDead = true
                    return true
                  }
                }
            }

          wv.loadUrl(searchUrl)

          val start = System.currentTimeMillis()
          while (!rendererDead && System.currentTimeMillis() - start < MAX_SEARCH_MS) {
            delay(300L)
            val collected = collectDouyinCookiesFromManager(cm)
            if (collected.isNotEmpty()) {
              mergedCookies = DouyinABogus.mergeCookieStrings(mergedCookies, collected)
            }

            var evaluated: String? = null
            var evalDone = false
            wv.evaluateJavascript("window.__nexoPollSearchSecUid ? window.__nexoPollSearchSecUid() : ''") { raw ->
              val decoded =
                if (!raw.isNullOrBlank() && raw != "null") {
                  runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull().orEmpty()
                } else {
                  ""
                }
              evaluated = decoded.trim()
              evalDone = true
            }
            var spin = 0
            while (!evalDone && !rendererDead && spin < 10) {
              delay(40L)
              spin++
            }
            val candidate = evaluated.orEmpty()
            if (candidate.startsWith("MS4wLjABAAAA")) {
              matchedSecUid = candidate
              break
            }
          }

          val finalCollected = collectDouyinCookiesFromManager(cm)
          if (finalCollected.isNotEmpty()) {
            mergedCookies = DouyinABogus.mergeCookieStrings(mergedCookies, finalCollected)
          }
          runCatching { cm.flush() }
        }
      } catch (_: Throwable) {
        // Fall through cleanly to interactive WebView search if headless search is blocked
      } finally {
        withContext(NonCancellable) {
          val wv = webView
          webView = null
          if (wv != null) {
            runCatching {
              wv.stopLoading()
              wv.webViewClient = WebViewClient()
              if (!rendererDead) {
                wv.loadUrl("about:blank")
                wv.clearHistory()
              }
              wv.onPause()
              (wv.parent as? ViewGroup)?.removeView(wv)
              wv.removeAllViews()
              wv.destroy()
            }
          }
        }
      }

      if (mergedCookies.isNotBlank() && mergedCookies != existingCookie) {
        cookieVault.saveCookie(PlatformType.DOUYIN, mergedCookies)
      }
      matchedSecUid?.let { cookieVault.saveDouyinSecUid(cleanQuery, it) }
      matchedSecUid
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private suspend fun runHeadlessWarmup(existingCookie: String): String =
    withContext(Dispatchers.Main) {
      var webView: WebView? = null
      var pageFinished = false
      var rendererDead = false
      var mergedCookies = existingCookie

      try {
        withTimeoutOrNull(MAX_WARMUP_MS) {
          val cm = CookieManager.getInstance()
          cm.setAcceptCookie(true)
          val wv =
            WebView(context.applicationContext).apply {
              webView = this
              cm.setAcceptThirdPartyCookies(this, true)
              settings.javaScriptEnabled = true
              settings.domStorageEnabled = true
              settings.mediaPlaybackRequiresUserGesture = true
              settings.blockNetworkImage = true
              settings.loadsImagesAutomatically = false
              settings.setGeolocationEnabled(false)
              settings.setSupportMultipleWindows(false)
              settings.javaScriptCanOpenWindowsAutomatically = false
              settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
              settings.useWideViewPort = false
              settings.loadWithOverviewMode = false
              settings.userAgentString = DouyinExtractor.MOBILE_USER_AGENT
              webViewClient =
                object : WebViewClient() {
                  override fun onPageFinished(view: WebView?, url: String?) {
                    pageFinished = true
                  }

                  override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?,
                  ): Boolean {
                    rendererDead = true
                    return true
                  }
                }
            }

          wv.loadUrl(WARMUP_PRIMARY_URL)

          val start = System.currentTimeMillis()
          var switchedToMobile = false
          var finishedAt = 0L

          while (!rendererDead && System.currentTimeMillis() - start < MAX_WARMUP_MS) {
            delay(250L)
            if (pageFinished && finishedAt == 0L) {
              finishedAt = System.currentTimeMillis()
            }

            val collected = collectDouyinCookiesFromManager(cm)
            if (collected.isNotEmpty()) {
              mergedCookies = DouyinABogus.mergeCookieStrings(mergedCookies, collected)
            }

            val hasTtwid = DouyinABogus.extractCookieValue(mergedCookies, "ttwid").isNotBlank()
            val hasMsToken = DouyinABogus.extractCookieValue(mergedCookies, "msToken").isNotBlank()
            val hasOdin = DouyinABogus.extractCookieValue(mergedCookies, "odin_tt").isNotBlank()
            val elapsed = System.currentTimeMillis() - start

            if (hasTtwid && hasMsToken && (hasOdin || elapsed >= 2_500L)) {
              break
            }
            if (!switchedToMobile &&
              ((pageFinished && finishedAt > 0L && System.currentTimeMillis() - finishedAt >= 2_000L) || elapsed >= 2_800L) &&
              !hasTtwid
            ) {
              switchedToMobile = true
              pageFinished = false
              finishedAt = 0L
              wv.loadUrl(WARMUP_MOBILE_URL)
            }
          }

          val finalCollected = collectDouyinCookiesFromManager(cm)
          if (finalCollected.isNotEmpty()) {
            mergedCookies = DouyinABogus.mergeCookieStrings(mergedCookies, finalCollected)
          }
          runCatching { cm.flush() }
        }
      } catch (_: Throwable) {
        // Never crash app flows if headless WebView cannot initialize
      } finally {
        withContext(NonCancellable) {
          val wv = webView
          webView = null
          if (wv != null) {
            runCatching {
              wv.stopLoading()
              wv.webViewClient = WebViewClient()
              if (!rendererDead) {
                wv.loadUrl("about:blank")
                wv.clearHistory()
              }
              wv.onPause()
              wv.removeAllViews()
              wv.destroy()
            }
          }
        }
      }
      mergedCookies
    }

  private fun collectDouyinCookiesFromManager(cm: CookieManager): List<String> =
    COOKIE_ORIGINS.mapNotNull { origin ->
      runCatching { cm.getCookie(origin) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

  private fun buildSearchCaptureJs(queryHandle: String): String {
    val escaped = queryHandle.replace("\\", "\\\\").replace("'", "\\'").lowercase()
    return """
      (function() {
        var target = '$escaped';
        if (!window.__nexoSearchHooked) {
          window.__nexoSearchHooked = true;
          window.__nexoMatchedSecUid = '';

          function matchList(list) {
            if (!Array.isArray(list) || window.__nexoMatchedSecUid) return;
            for (var i = 0; i < list.length; i++) {
              var entry = list[i];
              var u = (entry && (entry.user_info || entry.userInfo || entry)) || null;
              if (!u || !u.sec_uid) continue;
              var uid = String(u.unique_id || u.uniqueId || '').trim().toLowerCase();
              var sid = String(u.short_id || u.shortId || '').trim().toLowerCase();
              var nick = String(u.nickname || '').trim().toLowerCase();
              if (uid === target || sid === target || nick === target) {
                window.__nexoMatchedSecUid = u.sec_uid;
                return;
              }
            }
          }

          function inspectPayload(data) {
            try {
              if (!data || typeof data !== 'object') return;
              if (Array.isArray(data.user_list)) matchList(data.user_list);
              if (Array.isArray(data.data)) {
                for (var d = 0; d < data.data.length; d++) {
                  var block = data.data[d];
                  if (block && Array.isArray(block.user_list)) matchList(block.user_list);
                }
              }
            } catch (e) {}
          }

          function walkObj(node, depth) {
            if (!node || typeof node !== 'object' || depth > 6 || window.__nexoMatchedSecUid) return;
            if (Array.isArray(node.user_list)) matchList(node.user_list);
            if (node.sec_uid && (node.unique_id || node.uniqueId || node.short_id || node.shortId)) {
              matchList([node]);
            }
            var keys = Object.keys(node);
            var limit = Math.min(keys.length, 60);
            for (var i = 0; i < limit; i++) {
              var child = node[keys[i]];
              if (child && typeof child === 'object') walkObj(child, depth + 1);
            }
          }

          try {
            var origFetch = window.fetch;
            if (typeof origFetch === 'function') {
              window.fetch = function() {
                var urlArg = arguments[0];
                var urlStr = typeof urlArg === 'string' ? urlArg : (urlArg && urlArg.url ? urlArg.url : '');
                return origFetch.apply(this, arguments).then(function(resp) {
                  try {
                    if (urlStr.indexOf('/discover/search') >= 0 || urlStr.indexOf('/web/search/') >= 0) {
                      resp.clone().json().then(inspectPayload).catch(function(){});
                    }
                  } catch (e) {}
                  return resp;
                });
              };
            }
          } catch (e) {}

          try {
            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url) {
              this.__nexoSearchUrl = url || '';
              return origOpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
              this.addEventListener('load', function() {
                try {
                  var u = this.__nexoSearchUrl || '';
                  if (u.indexOf('/discover/search') >= 0 || u.indexOf('/web/search/') >= 0) {
                    inspectPayload(JSON.parse(this.responseText));
                  }
                } catch (e) {}
              });
              return origSend.apply(this, arguments);
            };
          } catch (e) {}

          window.__nexoPollSearchSecUid = function() {
            if (window.__nexoMatchedSecUid) return window.__nexoMatchedSecUid;
            try {
              var renderEl = document.getElementById('RENDER_DATA');
              if (renderEl && renderEl.textContent && !window.__nexoSearchRenderChecked) {
                window.__nexoSearchRenderChecked = true;
                var rawText = renderEl.textContent.trim();
                var decoded = rawText.charAt(0) === '%' ? decodeURIComponent(rawText) : rawText;
                walkObj(JSON.parse(decoded), 0);
              }
            } catch (e) {}
            try {
              if (window._ROUTER_DATA && !window.__nexoSearchRouterChecked) {
                window.__nexoSearchRouterChecked = true;
                walkObj(window._ROUTER_DATA, 0);
              }
            } catch (e) {}
            if (window.__nexoMatchedSecUid) return window.__nexoMatchedSecUid;
            try {
              var links = document.querySelectorAll('a[href*="/user/MS4wLjABAAAA"]');
              for (var i = 0; i < links.length; i++) {
                var a = links[i];
                var href = a.href || a.getAttribute('href') || '';
                var m = href.match(/\/user\/(MS4wLjABAAAA[A-Za-z0-9_-]+)/);
                if (!m) continue;
                var card = a;
                for (var k = 0; k < 4 && card.parentElement; k++) {
                  card = card.parentElement;
                  var t = (card.textContent || '').toLowerCase();
                  if (t.indexOf(target) >= 0) {
                    window.__nexoMatchedSecUid = m[1];
                    return window.__nexoMatchedSecUid;
                  }
                }
              }
            } catch (e) {}
            return '';
          };
        }
      })();
    """.trimIndent()
  }

  companion object {
    private const val WARMUP_PRIMARY_URL = "https://www.douyin.com/"
    private const val WARMUP_MOBILE_URL = "https://m.douyin.com/"
    private const val MAX_WARMUP_MS = 5_000L
    private const val MAX_SEARCH_MS = 10_000L
    private const val FAILURE_COOLDOWN_MS = 60_000L

    private val COOKIE_ORIGINS =
      listOf(
        "https://www.douyin.com/",
        "https://douyin.com/",
        "https://m.douyin.com/",
        "https://www.iesdouyin.com/",
      )
  }
}
