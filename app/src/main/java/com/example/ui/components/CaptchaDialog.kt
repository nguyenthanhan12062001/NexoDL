package com.example.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.download.CaptchaPrompt
import com.example.extractor.DouyinExtractor
import com.example.extractor.PlatformType
import com.example.extractor.TikTokExtractor
import com.example.ui.theme.NexoSpacing
import com.example.ui.theme.NexoTheme
import kotlinx.coroutines.delay
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Hidden by default; opens ONLY when VerificationRequired is triggered so the user can solve
 * a Captcha/challenge or render a JS-protected feed inside a real WebView and import cookies + videos.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CaptchaVerificationDialog(
  prompt: CaptchaPrompt?,
  onVerified: (url: String, extractedJson: String) -> Unit,
  onDismiss: () -> Unit,
) {
  if (prompt == null) return
  val colors = NexoTheme.colors
  val safeInitialUrl = remember(prompt.challengeUrl, prompt.platform) {
    normalizeHttpUrl(prompt.challengeUrl, prompt.platform)
  }
  var currentUrl by remember(safeInitialUrl) { mutableStateOf(safeInitialUrl) }
  var webError by remember(safeInitialUrl) { mutableStateOf<String?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var webViewNonce by remember(safeInitialUrl) { mutableIntStateOf(0) }
  var autoRecoverAttempts by remember(safeInitialUrl) { mutableIntStateOf(0) }
  var detectedVideos by remember(safeInitialUrl) { mutableIntStateOf(0) }
  var isAutoScrolling by remember(safeInitialUrl) { mutableStateOf(false) }
  var scrollReachedEnd by remember(safeInitialUrl) { mutableStateOf(false) }
  val destroyedWebViews = remember { java.util.Collections.newSetFromMap(java.util.WeakHashMap<WebView, Boolean>()) }

  fun destroyWebViewSafely(wv: WebView?, rendererAlive: Boolean) {
    if (wv == null || !destroyedWebViews.add(wv)) return
    runCatching {
      wv.stopLoading()
      wv.removeJavascriptInterface("__nexoBridge")
      wv.webChromeClient = null
      wv.webViewClient = WebViewClient()
      if (rendererAlive) {
        wv.loadUrl("about:blank")
        wv.clearHistory()
      }
      wv.onPause()
      (wv.parent as? ViewGroup)?.removeView(wv)
      wv.removeAllViews()
      wv.destroy()
    }
  }

  LaunchedEffect(webViewRef, safeInitialUrl, webError, isAutoScrolling, currentUrl) {
    if (webError != null || isAutoScrolling) return@LaunchedEffect
    while (true) {
      delay(if (currentUrl.contains("/search/") || currentUrl.contains("so.douyin.com")) 650L else 2000L)
      val wv = webViewRef ?: continue
      if (destroyedWebViews.contains(wv) || !wv.isAttachedToWindow) continue
      runCatching {
        wv.evaluateJavascript("window.__nexoCountDetected ? window.__nexoCountDetected() : 0") { raw ->
          val parsed = raw?.trim()?.toIntOrNull() ?: 0
          if (parsed > detectedVideos || !isAutoScrolling) {
            detectedVideos = parsed
          }
        }
      }
    }
  }

  LaunchedEffect(isAutoScrolling, webViewRef, webError) {
    if (!isAutoScrolling || webError != null) return@LaunchedEffect
    var stagnantAtBottom = 0
    var lastCount = detectedVideos
    while (isAutoScrolling) {
      val wv = webViewRef ?: break
      if (destroyedWebViews.contains(wv) || !wv.isAttachedToWindow) break
      runCatching {
        wv.evaluateJavascript("window.__nexoAutoScrollStep ? window.__nexoAutoScrollStep() : ''") { raw ->
          val decoded =
            if (!raw.isNullOrBlank() && raw != "null") {
              runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull().orEmpty()
            } else {
              ""
            }
          if (decoded.isBlank()) {
            if (!destroyedWebViews.contains(wv) && wv.isAttachedToWindow) {
              wv.evaluateJavascript(INSTALL_EXTRACTOR_JS, null)
              if (wv.canScrollVertically(1)) {
                wv.scrollBy(0, (wv.height * 0.85f).toInt().coerceAtLeast(450))
              }
            }
          } else {
            runCatching {
              val obj = JSONObject(decoded)
              val count = obj.optInt("count", detectedVideos)
              val moved = obj.optBoolean("moved", false)
              var atBottom = obj.optBoolean("atBottom", false)
              if (!moved && wv.canScrollVertically(1)) {
                wv.scrollBy(0, (wv.height * 0.85f).toInt().coerceAtLeast(450))
                atBottom = false
              }
              detectedVideos = count
              if (count > lastCount || moved) {
                if (count > lastCount) {
                  lastCount = count
                }
                stagnantAtBottom = 0
                scrollReachedEnd = false
              } else if (atBottom) {
                stagnantAtBottom++
                if (stagnantAtBottom >= 4) {
                  isAutoScrolling = false
                  scrollReachedEnd = true
                }
              } else {
                stagnantAtBottom = 0
              }
            }
          }
        }
      }
      delay(1300L)
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier =
        Modifier
          .fillMaxWidth()
          .fillMaxHeight(0.86f)
          .padding(horizontal = 10.dp, vertical = 14.dp)
          .testTag("captcha_webview_dialog"),
      shape = RoundedCornerShape(20.dp),
      color = colors.surface,
      border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.5f)),
    ) {
      Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = colors.warningAmber)
            Text(
              text = stringResource(R.string.captcha_title),
              style = MaterialTheme.typography.titleMedium,
              color = colors.textPrimary,
            )
          }
          Row {
            IconButton(
              onClick = {
                webError = null
                autoRecoverAttempts = 0
                isAutoScrolling = false
                val wv = webViewRef
                if (wv == null || destroyedWebViews.contains(wv)) {
                  webViewNonce++
                } else {
                  wv.loadUrl(currentUrl)
                }
              },
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.action_retry))
            }
            IconButton(onClick = onDismiss) {
              Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
            }
          }
        }
        Text(
          text = stringResource(R.string.captcha_desc),
          style = MaterialTheme.typography.bodyMedium,
          color = colors.textSecondary,
        )
        if (detectedVideos > 0) {
          Spacer(Modifier.height(NexoSpacing.xs))
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = colors.successEmerald.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, colors.successEmerald.copy(alpha = 0.5f)),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = colors.successEmerald,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = stringResource(R.string.captcha_detected_videos, detectedVideos),
                style = MaterialTheme.typography.labelSmall,
                color = colors.successEmerald,
              )
            }
          }
        }
        Spacer(Modifier.height(NexoSpacing.sm))
        Surface(
          modifier = Modifier.fillMaxWidth().weight(1f),
          shape = RoundedCornerShape(14.dp),
          border = BorderStroke(1.dp, colors.borderSubtle),
        ) {
          Box(modifier = Modifier.fillMaxSize()) {
            key(safeInitialUrl, webViewNonce) {
              AndroidView(
                factory = { ctx ->
                  WebView(ctx).apply {
                    webViewRef = this
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                      setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
                    }
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = true
                    val isLoggedInDouyin =
                      prompt.platform == PlatformType.DOUYIN &&
                        DouyinExtractor.hasLoggedInSessionCookie(
                          runCatching { CookieManager.getInstance().getCookie("https://www.douyin.com/").orEmpty() }
                            .getOrDefault("")
                        )
                    val forceMobileDouyinViewport = prompt.platform == PlatformType.DOUYIN && !isLoggedInDouyin
                    settings.useWideViewPort = !forceMobileDouyinViewport
                    settings.loadWithOverviewMode = !forceMobileDouyinViewport
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setGeolocationEnabled(false)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                      settings.offscreenPreRaster = false
                    }
                    settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.userAgentString = douyinUserAgentForUrl(safeInitialUrl, prompt.platform)
                    setInitialScale(0)
                    addJavascriptInterface(
                      object {
                        @JavascriptInterface
                        fun openDouyinProfile(secUid: String) {
                          val clean = secUid.trim()
                          if (!clean.startsWith("MS4wLjABAAAA") || clean.contains("/") || clean.contains(" ")) return
                          post {
                            if (destroyedWebViews.contains(this@apply)) return@post
                            val webCookies =
                              runCatching { CookieManager.getInstance().getCookie("https://www.douyin.com/").orEmpty() }
                                .getOrDefault("")
                            val targetUrl = DouyinExtractor.resolveProfileTargetUrl(clean, webCookies)
                            settings.userAgentString = douyinUserAgentForUrl(targetUrl, prompt.platform)
                            loadUrl(targetUrl)
                          }
                        }
                      },
                      "__nexoBridge",
                    )
                    webChromeClient = WebChromeClient()
                    webViewClient =
                      object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                          view: WebView?,
                          request: WebResourceRequest?,
                        ): Boolean {
                          val targetUri = request?.url ?: return false
                          val scheme = targetUri.scheme?.lowercase().orEmpty()
                          if (scheme == "http" || scheme == "https") {
                            val rawTarget = targetUri.toString()
                            val targetStr =
                              if (prompt.platform == PlatformType.DOUYIN) {
                                coerceGuestDouyinUrlIfNeeded(rawTarget)
                              } else {
                                rawTarget
                              }
                            val neededUa = douyinUserAgentForUrl(targetStr, prompt.platform)
                            if (view != null && (targetStr != rawTarget || view.settings.userAgentString != neededUa)) {
                              view.settings.userAgentString = neededUa
                              view.loadUrl(targetStr)
                              return true
                            }
                            return false
                          }
                          if (scheme == "intent") {
                            val raw = targetUri.toString()
                            val fallbackPrefix = "S.browser_fallback_url="
                            val idx = raw.indexOf(fallbackPrefix)
                            if (idx >= 0) {
                              val encoded = raw.substring(idx + fallbackPrefix.length).substringBefore(";")
                              val fallbackUrl = Uri.decode(encoded)
                              if (fallbackUrl.startsWith("https://") || fallbackUrl.startsWith("http://")) {
                                if (view != null) {
                                  val safeFallback =
                                    if (prompt.platform == PlatformType.DOUYIN) {
                                      coerceGuestDouyinUrlIfNeeded(fallbackUrl)
                                    } else {
                                      fallbackUrl
                                    }
                                  view.settings.userAgentString = douyinUserAgentForUrl(safeFallback, prompt.platform)
                                  view.loadUrl(safeFallback)
                                }
                              }
                            }
                          }
                          return true
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                          if (view != null && !destroyedWebViews.contains(view)) {
                            view.evaluateJavascript(INSTALL_EXTRACTOR_JS, null)
                          }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                          if (!url.isNullOrBlank() && (url.startsWith("http://") || url.startsWith("https://"))) {
                            currentUrl = url
                            runCatching { CookieManager.getInstance().flush() }
                          }
                          if (view != null && !destroyedWebViews.contains(view)) {
                            view.evaluateJavascript(INSTALL_EXTRACTOR_JS, null)
                            view.evaluateJavascript(FIT_VIEWPORT_JS, null)
                            view.postDelayed({
                              if (view.isAttachedToWindow && !destroyedWebViews.contains(view)) {
                                view.evaluateJavascript(FIT_VIEWPORT_JS, null)
                              }
                            }, 800L)
                          }
                        }

                        override fun onReceivedError(
                          view: WebView?,
                          request: WebResourceRequest?,
                          error: WebResourceError?,
                        ) {
                          if (request?.isForMainFrame == true) {
                            webError = error?.description?.toString()?.ifBlank { null } ?: "Unable to load verification page"
                          }
                        }

                        override fun onRenderProcessGone(
                          view: WebView?,
                          detail: RenderProcessGoneDetail?,
                        ): Boolean {
                          isAutoScrolling = false
                          val dead = view ?: webViewRef
                          if (webViewRef === dead) {
                            webViewRef = null
                          }
                          destroyWebViewSafely(dead, rendererAlive = false)
                          if (autoRecoverAttempts < 2) {
                            autoRecoverAttempts++
                            webError = null
                            webViewNonce++
                          } else {
                            webError = "WebView renderer stopped (low memory). Tap Retry to reload."
                          }
                          return true
                        }
                      }
                    loadUrl(safeInitialUrl)
                  }
                },
                onRelease = { wv ->
                  if (webViewRef === wv) {
                    webViewRef = null
                  }
                  destroyWebViewSafely(wv, rendererAlive = true)
                },
                modifier = Modifier.fillMaxSize(),
              )
            }

            webError?.let { msg ->
              Column(
                modifier =
                  Modifier
                    .fillMaxSize()
                    .background(colors.background)
                    .padding(NexoSpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.WifiOff,
                  contentDescription = null,
                  tint = colors.warningAmber,
                  modifier = Modifier.size(36.dp),
                )
                Spacer(Modifier.height(NexoSpacing.sm))
                Text(
                  text = msg,
                  style = MaterialTheme.typography.bodyMedium,
                  color = colors.textPrimary,
                  textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(NexoSpacing.md))
                OutlinedButton(
                  onClick = {
                    webError = null
                    autoRecoverAttempts = 0
                    isAutoScrolling = false
                    webViewNonce++
                  },
                ) {
                  Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(Modifier.width(6.dp))
                  Text(stringResource(R.string.action_retry))
                }
              }
            }
          }
        }
        Spacer(Modifier.height(NexoSpacing.sm))
        if (webError == null) {
          OutlinedButton(
            onClick = {
              scrollReachedEnd = false
              isAutoScrolling = !isAutoScrolling
            },
            shape = RoundedCornerShape(12.dp),
            border =
              BorderStroke(
                1.dp,
                if (isAutoScrolling) colors.primary else colors.borderSubtle,
              ),
            modifier = Modifier.fillMaxWidth().testTag("captcha_auto_scroll_btn"),
          ) {
            if (isAutoScrolling) {
              CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = colors.primaryGlow,
              )
              Spacer(Modifier.width(8.dp))
              Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(4.dp))
              Text(stringResource(R.string.captcha_auto_scrolling))
            } else {
              Icon(
                imageVector = Icons.Rounded.KeyboardDoubleArrowDown,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = colors.primaryGlow,
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text =
                  if (scrollReachedEnd) stringResource(R.string.captcha_scroll_end)
                  else stringResource(R.string.captcha_auto_scroll),
                color = colors.textPrimary,
              )
            }
          }
          Spacer(Modifier.height(NexoSpacing.xs))
        }
        Button(
          onClick = {
            isAutoScrolling = false
            val wv = webViewRef
            if (wv == null || destroyedWebViews.contains(wv)) {
              onVerified(currentUrl, "")
            } else {
              wv.evaluateJavascript("window.__nexoExtractPageData ? window.__nexoExtractPageData() : ''") { raw ->
                val decoded =
                  if (!raw.isNullOrBlank() && raw != "null") {
                    runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull().orEmpty()
                  } else {
                    ""
                  }
                onVerified(currentUrl, decoded)
              }
            }
          },
          modifier = Modifier.fillMaxWidth().testTag("captcha_verified_resume_btn"),
        ) {
          Text(
            if (detectedVideos > 0) stringResource(R.string.captcha_import_btn, detectedVideos)
            else stringResource(R.string.captcha_done_btn)
          )
        }
      }
    }
  }
}

private fun normalizeHttpUrl(raw: String, platform: PlatformType): String {
  val trimmed = raw.trim()
  val normalized =
    when {
      trimmed.startsWith("https://") -> trimmed
      trimmed.startsWith("http://") -> "https://" + trimmed.removePrefix("http://")
      trimmed.isBlank() -> "https://www.${platform.baseDomain}/"
      else -> "https://$trimmed"
    }
  return if (platform == PlatformType.DOUYIN) coerceGuestDouyinUrlIfNeeded(normalized) else normalized
}

private fun coerceGuestDouyinUrlIfNeeded(url: String): String {
  val webCookies =
    runCatching { CookieManager.getInstance().getCookie("https://www.douyin.com/").orEmpty() }
      .getOrDefault("")
  if (DouyinExtractor.hasLoggedInSessionCookie(webCookies)) {
    return url
  }
  val userMatch =
    Regex("^https?://(?:www\\.)?douyin\\.com/(?:share/)?user/(MS4wLjABAAAA[A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
      .find(url)
  if (userMatch != null) {
    return "https://m.douyin.com/share/user/${userMatch.groupValues[1]}"
  }
  val itemMatch =
    Regex("^https?://(?:www\\.)?douyin\\.com/(?:share/)?(video|note)/(\\d+)", RegexOption.IGNORE_CASE)
      .find(url)
  if (itemMatch != null) {
    return "https://m.douyin.com/share/${itemMatch.groupValues[1].lowercase()}/${itemMatch.groupValues[2]}"
  }
  val sharePathMatch =
    Regex("^https?://(?:www\\.)?douyin\\.com/(share/.*)$", RegexOption.IGNORE_CASE)
      .find(url)
  if (sharePathMatch != null) {
    return "https://m.douyin.com/${sharePathMatch.groupValues[1]}"
  }
  val desktopMatch =
    Regex("^https?://www\\.douyin\\.com(/.*)?$", RegexOption.IGNORE_CASE)
      .find(url)
  if (desktopMatch != null) {
    val pathAndQuery = desktopMatch.groupValues[1].ifBlank { "/" }
    val lowerPath = pathAndQuery.lowercase()
    val keepSearchOrVerify =
      lowerPath.startsWith("/search/") ||
        lowerPath.contains("verify") ||
        lowerPath.contains("captcha")
    if (!keepSearchOrVerify) {
      return "https://m.douyin.com$pathAndQuery"
    }
  }
  return url
}

private fun douyinUserAgentForUrl(url: String, platform: PlatformType): String {
  if (platform != PlatformType.DOUYIN) return TikTokExtractor.USER_AGENT
  val lower = url.lowercase()
  if (lower.contains("m.douyin.com") || lower.contains("iesdouyin.com") || lower.contains("so.douyin.com")) {
    return DouyinExtractor.MOBILE_USER_AGENT
  }
  val webCookies =
    runCatching { CookieManager.getInstance().getCookie("https://www.douyin.com/").orEmpty() }
      .getOrDefault("")
  return if (DouyinExtractor.hasLoggedInSessionCookie(webCookies)) {
    DouyinExtractor.USER_AGENT
  } else {
    DouyinExtractor.MOBILE_USER_AGENT
  }
}

private val INSTALL_EXTRACTOR_JS =
  """
  (function() {
    if (window.__nexoHooked) return;
    window.__nexoHooked = true;
    window.__nexoCapturedItems = window.__nexoCapturedItems || {};
    window.__nexoCapturedProfile = window.__nexoCapturedProfile || null;

    if ((navigator.userAgent || '').indexOf('iPhone') >= 0) {
      try {
        Object.defineProperty(navigator, 'platform', { get: function() { return 'iPhone'; }, configurable: true });
        Object.defineProperty(navigator, 'userAgentData', { get: function() { return undefined; }, configurable: true });
        if (navigator.maxTouchPoints === 0) {
          Object.defineProperty(navigator, 'maxTouchPoints', { get: function() { return 5; }, configurable: true });
        }
      } catch (e) {}
    }

    function extractDouyinSearchQuery() {
      var host = (window.location.hostname || '').toLowerCase();
      if (host.indexOf('douyin.com') < 0) return '';
      var path = window.location.pathname || '';
      var search = window.location.search || '';
      var m = path.match(/\/search\/([^\/?#]+)/) || search.match(/[?&](?:keyword|q)=([^&#]+)/);
      if (!m) return '';
      return decodeURIComponent(m[1]).replace(/^@/, '').trim().toLowerCase();
    }

    function isCaptureApiUrl(u) {
      if (!u) return false;
      return (
        u.indexOf('/api/post/item_list') >= 0 ||
        u.indexOf('/api/user/detail') >= 0 ||
        u.indexOf('/api/item/detail') >= 0 ||
        u.indexOf('/api/recommend/item_list') >= 0 ||
        u.indexOf('/aweme/v1/web/aweme/post') >= 0 ||
        u.indexOf('/aweme/v1/web/aweme/detail') >= 0 ||
        u.indexOf('/aweme/v1/web/aweme/related') >= 0 ||
        u.indexOf('/aweme/v1/web/user/profile') >= 0 ||
        u.indexOf('/aweme/v1/web/discover/search') >= 0 ||
        u.indexOf('/aweme/v1/web/search/') >= 0 ||
        u.indexOf('/aweme/v1/aweme/post') >= 0 ||
        u.indexOf('/web/api/v2/aweme/') >= 0 ||
        u.indexOf('/web/api/v2/user/') >= 0
      );
    }

    function maybeAutoOpenExactDouyinMatch(list) {
      try {
        if (window.__nexoAutoJumped || !Array.isArray(list)) return;
        var query = extractDouyinSearchQuery();
        if (!query) return;

        for (var i = 0; i < list.length; i++) {
          var entry = list[i];
          var u = (entry && (entry.user_info || entry.userInfo || entry)) || null;
          if (!u || !u.sec_uid) continue;
          var uid = String(u.unique_id || u.uniqueId || '').trim().toLowerCase();
          var sid = String(u.short_id || u.shortId || '').trim().toLowerCase();
          var nick = String(u.nickname || '').trim().toLowerCase();
          if (uid === query || sid === query || nick === query) {
            window.__nexoAutoJumped = true;
            var targetSecUid = u.sec_uid;
            setTimeout(function() {
              if (window.__nexoBridge && typeof window.__nexoBridge.openDouyinProfile === 'function') {
                window.__nexoBridge.openDouyinProfile(targetSecUid);
              } else {
                window.location.href = 'https://m.douyin.com/share/user/' + targetSecUid;
              }
            }, 150);
            return;
          }
        }
      } catch (e) {}
    }

    function captureProfileCandidate(obj) {
      if (!obj || typeof obj !== 'object') return;
      if (obj.userInfo && obj.userInfo.user) {
        window.__nexoCapturedProfile = obj.userInfo;
        return;
      }
      if (obj.user && (obj.user.sec_uid || obj.user.unique_id || obj.user.uniqueId || obj.user.nickname)) {
        window.__nexoCapturedProfile = obj;
        return;
      }
      if (obj.sec_uid && (obj.nickname || obj.unique_id || obj.short_id)) {
        window.__nexoCapturedProfile = { user: obj };
      }
    }

    function captureAwemeObject(it) {
      if (!it || typeof it !== 'object') return;
      var id = it.id || it.aweme_id || it.awemeId;
      if (id && (it.video || it.images || it.imagePost || it.desc !== undefined)) {
        window.__nexoCapturedItems[String(id)] = it;
      }
    }

    function ingestJson(data, url) {
      try {
        if (!data || typeof data !== 'object') return;
        captureProfileCandidate(data);
        if (Array.isArray(data.user_list)) {
          maybeAutoOpenExactDouyinMatch(data.user_list);
        }
        if (Array.isArray(data.data)) {
          for (var d = 0; d < data.data.length; d++) {
            var block = data.data[d];
            if (block && Array.isArray(block.user_list)) {
              maybeAutoOpenExactDouyinMatch(block.user_list);
            }
          }
        }
        var arr = data.itemList || data.items || data.aweme_list || data.awemeList || null;
        if (Array.isArray(arr)) {
          for (var i = 0; i < arr.length; i++) {
            captureAwemeObject(arr[i]);
          }
        }
        if (data.itemInfo && data.itemInfo.itemStruct) {
          captureAwemeObject(data.itemInfo.itemStruct);
        }
        if (data.aweme_detail) {
          captureAwemeObject(data.aweme_detail);
        }
        if (data.awemeDetail) {
          captureAwemeObject(data.awemeDetail);
        }
      } catch (e) {}
    }

    function throttleBackgroundVideos() {
      try {
        var vids = document.querySelectorAll('video');
        for (var i = 0; i < vids.length; i++) {
          var v = vids[i];
          if (v.closest && v.closest('#tiktok-verify-ele, .captcha_verify_container, [class*="captcha_verify"], #captcha_container')) {
            continue;
          }
          if (v.preload !== 'none') v.preload = 'none';
          if (v.autoplay) v.autoplay = false;
          if (!v.paused) v.pause();
        }
      } catch (e) {}
    }

    function walkRenderData(node, depth) {
      if (!node || typeof node !== 'object' || depth > 7) return;
      captureProfileCandidate(node);
      if (Array.isArray(node.user_list)) maybeAutoOpenExactDouyinMatch(node.user_list);
      if (node.id || node.aweme_id || node.awemeId) {
        captureAwemeObject(node);
        if (node.video || node.images || node.imagePost) return;
      }
      if (Array.isArray(node.awemeList)) ingestJson({ awemeList: node.awemeList }, '');
      if (Array.isArray(node.aweme_list)) ingestJson({ aweme_list: node.aweme_list }, '');
      if (Array.isArray(node.item_list)) ingestJson({ aweme_list: node.item_list }, '');
      if (node.awemeDetail) captureAwemeObject(node.awemeDetail);
      if (node.aweme_detail) captureAwemeObject(node.aweme_detail);
      if (node.post && Array.isArray(node.post.data)) ingestJson({ aweme_list: node.post.data }, '');
      var keys = Object.keys(node);
      var limit = Math.min(keys.length, 80);
      for (var i = 0; i < limit; i++) {
        var child = node[keys[i]];
        if (child && typeof child === 'object') {
          walkRenderData(child, depth + 1);
        }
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
              if (isCaptureApiUrl(urlStr)) {
                resp.clone().json().then(function(j) { ingestJson(j, urlStr); }).catch(function(){});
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
        this.__nexoUrl = url || '';
        return origOpen.apply(this, arguments);
      };
      XMLHttpRequest.prototype.send = function() {
        this.addEventListener('load', function() {
          try {
            var u = this.__nexoUrl || '';
            if (isCaptureApiUrl(u)) {
              var j = JSON.parse(this.responseText);
              ingestJson(j, u);
            }
          } catch (e) {}
        });
        return origSend.apply(this, arguments);
      };
    } catch (e) {}

    function seedFromScriptTags() {
      throttleBackgroundVideos();
      try {
        var uniEl = document.getElementById('__UNIVERSAL_DATA_FOR_REHYDRATION__');
        if (uniEl && uniEl.textContent && uniEl.textContent.length !== window.__nexoSeededUniLen) {
          window.__nexoSeededUniLen = uniEl.textContent.length;
          var uni = JSON.parse(uniEl.textContent);
          var scope = uni && uni.__DEFAULT_SCOPE__;
          if (scope && scope['webapp.user-detail']) {
            ingestJson(scope['webapp.user-detail'], '');
          }
          if (scope && scope['webapp.video-detail']) {
            ingestJson(scope['webapp.video-detail'], '');
          }
          if (uni && uni.ItemModule) {
            Object.keys(uni.ItemModule).forEach(function(k) {
              captureAwemeObject(uni.ItemModule[k]);
            });
          }
        }
      } catch (e) {}
      try {
        var sigiEl = document.getElementById('SIGI_STATE');
        if (sigiEl && sigiEl.textContent && sigiEl.textContent.length !== window.__nexoSeededSigiLen) {
          window.__nexoSeededSigiLen = sigiEl.textContent.length;
          var sigi = JSON.parse(sigiEl.textContent);
          if (sigi && sigi.ItemModule) {
            Object.keys(sigi.ItemModule).forEach(function(k) {
              captureAwemeObject(sigi.ItemModule[k]);
            });
          }
        }
      } catch (e) {}
      try {
        var renderEl = document.getElementById('RENDER_DATA');
        if (renderEl && renderEl.textContent && renderEl.textContent.length !== window.__nexoSeededRenderLen) {
          window.__nexoSeededRenderLen = renderEl.textContent.length;
          var rawText = renderEl.textContent.trim();
          var decoded = rawText.charAt(0) === '%' ? decodeURIComponent(rawText) : rawText;
          var renderJson = JSON.parse(decoded);
          walkRenderData(renderJson, 0);
        }
      } catch (e) {}
      try {
        if (window._ROUTER_DATA && !window.__nexoSeededRouterDone) {
          window.__nexoSeededRouterDone = true;
          walkRenderData(window._ROUTER_DATA, 0);
        }
      } catch (e) {}
      try {
        if (!window.__nexoAutoJumped) {
          var q = extractDouyinSearchQuery();
          if (q) {
            var uLinks = document.querySelectorAll('a[href*="/user/MS4wLjABAAAA"]');
            for (var li = 0; li < uLinks.length; li++) {
              var aEl = uLinks[li];
              var hrefStr = aEl.href || aEl.getAttribute('href') || '';
              var um = hrefStr.match(/\/user\/(MS4wLjABAAAA[A-Za-z0-9_-]+)/);
              if (!um) continue;
              var cardEl = aEl;
              for (var up = 0; up < 4 && cardEl.parentElement; up++) {
                cardEl = cardEl.parentElement;
                if (((cardEl.textContent || '').toLowerCase()).indexOf(q) >= 0) {
                  window.__nexoAutoJumped = true;
                  var matchedUid = um[1];
                  setTimeout(function() {
                    if (window.__nexoBridge && typeof window.__nexoBridge.openDouyinProfile === 'function') {
                      window.__nexoBridge.openDouyinProfile(matchedUid);
                    } else {
                      window.location.href = 'https://m.douyin.com/share/user/' + matchedUid;
                    }
                  }, 150);
                  break;
                }
              }
              if (window.__nexoAutoJumped) break;
            }
          }
        }
      } catch (e) {}
    }

    function collectDomVideos() {
      var list = [];
      var seen = {};
      try {
        var links = document.querySelectorAll('a[href*="/video/"], a[href*="/photo/"], a[href*="/note/"]');
        for (var i = 0; i < links.length; i++) {
          var a = links[i];
          var href = a.href || a.getAttribute('href') || '';
          var m = href.match(/\/@([^\/?#]+)\/(video|photo|note)\/(\d+)/) || href.match(/\/(video|photo|note)\/(\d+)/);
          if (!m) continue;
          var isThree = m.length === 4;
          var handle = isThree ? m[1] : '';
          var kind = isThree ? m[2] : m[1];
          var id = isThree ? m[3] : m[2];
          if (!id || seen[id]) continue;
          seen[id] = true;

          var img = a.querySelector('img') || (a.parentElement && a.parentElement.querySelector('img'));
          var thumb = img ? (img.currentSrc || img.src || '') : '';
          var altTitle = img ? (img.getAttribute('alt') || '') : '';
          var viewsEl = a.querySelector('[data-e2e="video-views"]') || (a.parentElement && a.parentElement.querySelector('[data-e2e="video-views"]'));
          var viewsText = viewsEl ? (viewsEl.textContent || '').trim() : '';
          if (!viewsText) {
            var strongs = a.querySelectorAll('strong');
            if (strongs && strongs.length > 0) {
              viewsText = (strongs[strongs.length - 1].textContent || '').trim();
            }
          }
          list.push({
            id: id,
            handle: handle,
            isPhoto: kind === 'photo' || kind === 'note',
            url: href,
            thumb: thumb,
            title: altTitle || a.getAttribute('title') || '',
            viewsText: viewsText
          });
        }
      } catch (e) {}
      return list;
    }

    function extractProfile() {
      seedFromScriptTags();
      var pathUserMatch = (window.location.pathname || '').match(/\/(?:share\/)?user\/([^\/?#]+)/);
      var routeSecUid = pathUserMatch ? pathUserMatch[1] : '';
      if (window.__nexoCapturedProfile && window.__nexoCapturedProfile.user) {
        var u = window.__nexoCapturedProfile.user;
        var st = window.__nexoCapturedProfile.stats || {};
        var capturedSecUid = u.sec_uid || u.secUid || '';
        if (!routeSecUid || !capturedSecUid || capturedSecUid === routeSecUid) {
          var avatarList = u.avatar_larger && u.avatar_larger.url_list ? u.avatar_larger.url_list : (u.avatarLarger && u.avatarLarger.url_list ? u.avatarLarger.url_list : null);
          var resolvedAvatar = u.avatarLarger || u.avatarMedium || (Array.isArray(avatarList) ? avatarList[0] : '') || '';
          return {
            uniqueId: u.uniqueId || u.unique_id || capturedSecUid || u.short_id || '',
            secUid: capturedSecUid || routeSecUid,
            nickname: u.nickname || '',
            avatarUrl: resolvedAvatar,
            followerCount: Number(st.followerCount || u.follower_count || u.mplatform_followers_count || 0),
            verified: Boolean(u.verified || u.custom_verify)
          };
        }
      }
      try {
        var sub = document.querySelector('[data-e2e="user-subtitle"]');
        var title = document.querySelector('[data-e2e="user-title"]') || document.querySelector('[data-e2e="user-info"] h1') || document.querySelector('h1');
        var fol = document.querySelector('[data-e2e="followers-count"]') || document.querySelector('[data-e2e="user-info-fans"]');
        var av = document.querySelector('[data-e2e="user-avatar"] img') || document.querySelector('img[class*="avatar"]');
        var pathAt = (window.location.pathname || '').match(/\/@([^\/?#]+)/);
        var uid = routeSecUid || (pathAt ? pathAt[1] : '') || (title && title.textContent ? title.textContent.trim() : '');
        if (uid || sub || av) {
          return {
            uniqueId: uid,
            secUid: routeSecUid,
            nickname: (title && title.textContent ? title.textContent.trim() : '') || (sub && sub.textContent ? sub.textContent.trim() : uid),
            avatarUrl: av ? (av.currentSrc || av.src || '') : '',
            followerText: fol && fol.textContent ? fol.textContent.trim() : '0',
            verified: false
          };
        }
      } catch (e) {}
      return null;
    }

    window.__nexoCountDetected = function() {
      seedFromScriptTags();
      var set = {};
      Object.keys(window.__nexoCapturedItems || {}).forEach(function(k) { set[k] = true; });
      var dom = collectDomVideos();
      for (var i = 0; i < dom.length; i++) set[dom[i].id] = true;
      return Object.keys(set).length;
    };

    function findMobileScrollContainers() {
      var list = [];
      var seen = [];
      function addIfScrollable(el) {
        if (!el || seen.indexOf(el) >= 0) return;
        try {
          var sh = el.scrollHeight || 0;
          var ch = el.clientHeight || 0;
          if (sh <= ch + 24) return;
          if (el !== document.documentElement && el !== document.body && el !== document.scrollingElement) {
            var st = window.getComputedStyle ? window.getComputedStyle(el) : null;
            if (!st) return;
            var oy = (st.overflowY || st.overflow || '').toLowerCase();
            if (oy !== 'auto' && oy !== 'scroll' && oy !== 'overlay') return;
            var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            if (rect && (rect.height < 100 || rect.width < 100)) return;
          }
          seen.push(el);
          list.push({ el: el, range: sh - ch, ch: ch });
        } catch (e) {}
      }
      addIfScrollable(document.scrollingElement);
      addIfScrollable(document.documentElement);
      addIfScrollable(document.body);
      try {
        var candidates = document.querySelectorAll('div, main, section, article, ul');
        var maxCheck = Math.min(candidates.length, 400);
        for (var i = 0; i < maxCheck; i++) {
          addIfScrollable(candidates[i]);
        }
      } catch (e) {}
      list.sort(function(a, b) { return b.range - a.range; });
      return list;
    }

    window.__nexoAutoScrollStep = function() {
      try {
        seedFromScriptTags();
        var containers = findMobileScrollContainers();
        var moved = false;
        var atBottom = false;
        var winStep = Math.max(550, Math.floor((window.innerHeight || 750) * 0.95));

        var prevWinY = window.scrollY || window.pageYOffset || 0;
        try {
          window.scrollBy(0, winStep);
        } catch (e) {}
        if ((window.scrollY || window.pageYOffset || 0) > prevWinY + 2) {
          moved = true;
        }

        var countToScroll = Math.min(containers.length, 3);
        for (var i = 0; i < countToScroll; i++) {
          var el = containers[i].el;
          var elStep = Math.max(500, Math.floor((el.clientHeight || window.innerHeight || 750) * 0.95));
          var before = el.scrollTop || 0;
          try {
            if (typeof el.scrollBy === 'function') {
              el.scrollBy(0, elStep);
            }
          } catch (e) {}
          if ((el.scrollTop || 0) <= before + 2) {
            el.scrollTop = before + elStep;
          }
          if ((el.scrollTop || 0) > before + 2) {
            moved = true;
          }
          try {
            el.dispatchEvent(new Event('scroll', { bubbles: true }));
          } catch (e) {}
        }

        try {
          window.dispatchEvent(new Event('scroll'));
          document.dispatchEvent(new Event('scroll'));
        } catch (e) {}

        var detected = window.__nexoCountDetected();
        if (containers.length > 0) {
          var primary = containers[0].el;
          var pTop = primary.scrollTop || 0;
          var pClient = primary.clientHeight || window.innerHeight || 0;
          var pTotal = primary.scrollHeight || 0;
          atBottom = !moved && (pTop + pClient >= pTotal - 40);
        } else {
          var docEl = document.scrollingElement || document.documentElement;
          var docH = docEl ? docEl.scrollHeight : 0;
          atBottom = detected > 0 && !moved && ((window.innerHeight + (window.scrollY || 0)) >= (docH - 40));
        }

        return JSON.stringify({
          count: detected,
          moved: moved,
          atBottom: atBottom
        });
      } catch (e) {
        return JSON.stringify({ count: 0, moved: false, atBottom: false });
      }
    };

    window.__nexoExtractPageData = function() {
      var profile = extractProfile();
      var domItems = collectDomVideos();
      var items = Object.keys(window.__nexoCapturedItems || {}).map(function(k) {
        return window.__nexoCapturedItems[k];
      });
      return JSON.stringify({
        profile: profile,
        items: items,
        domItems: domItems
      });
    };
  })();
  """.trimIndent()

private val FIT_VIEWPORT_JS =
  """
  (function() {
    try {
      if (!window.__nexoBaseWidth && window.innerWidth > 0 && window.innerWidth < 700) {
        window.__nexoBaseWidth = window.innerWidth;
      }
      var baseW = window.__nexoBaseWidth || 360;
      var hasCaptcha = !!document.querySelector('#tiktok-verify-ele, .captcha_verify_container, [class*="captcha_verify"], #captcha_container');
      var meta = document.querySelector('meta[name="viewport"]');
      if (!meta) {
        meta = document.createElement('meta');
        meta.name = 'viewport';
        (document.head || document.documentElement).appendChild(meta);
      }
      var host = (window.location.hostname || '').toLowerCase();
      var ua = navigator.userAgent || '';
      var isMobileSite = host.indexOf('m.douyin.com') >= 0 || host.indexOf('iesdouyin.com') >= 0 || host.indexOf('so.douyin.com') >= 0 || ua.indexOf('iPhone') >= 0;
      var targetContent = null;
      if (hasCaptcha || isMobileSite) {
        targetContent = 'width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes';
      } else {
        var docW = Math.max(820, Math.min(960, document.documentElement ? (document.documentElement.scrollWidth || 900) : 900));
        var scale = Math.max(0.32, Math.min(1.0, baseW / docW)).toFixed(3);
        targetContent = 'width=' + docW + ', initial-scale=' + scale + ', minimum-scale=0.30, maximum-scale=3.0, user-scalable=yes';
      }
      if (targetContent && meta.getAttribute('content') !== targetContent) {
        meta.setAttribute('content', targetContent);
      }
    } catch (e) {}
  })();
  """.trimIndent()
