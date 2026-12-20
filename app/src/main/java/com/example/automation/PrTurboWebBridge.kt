package com.example.automation

import android.webkit.JavascriptInterface

/**
 * Minimal, hardened JavaScript bridge exposed as `window.PrTurboBridge` inside BOTH embedded WebViews
 * (Task WebView for PR Social / TurboAbonnés AND Instagram WebView for instagram.com).
 */
class PrTurboWebBridge(
  private val onDomEventCallback: (String) -> Unit,
  private val onInstagramUrlCallback: (String, String) -> Unit,
  private val onInstagramDomEventCallback: (String) -> Unit = {},
  private val onJsErrorCallback: (String, String) -> Unit,
) {

  @JavascriptInterface
  fun onDomEvent(json: String?) {
    if (json.isNullOrBlank() || json.length > 32_000) return
    runCatching {
      onDomEventCallback(json)
    }.onFailure { err ->
      CrashLogStore.recordThrowable("WEBVIEW_BRIDGE", err)
    }
  }

  @JavascriptInterface
  fun onInstagramUrl(url: String?, label: String?) {
    val safeUrl = url?.trim().orEmpty()
    if (safeUrl.isBlank() || safeUrl.length > 1_200) return
    if (!BrowserTaskEngine.isInstagramUrl(safeUrl)) return
    runCatching {
      onInstagramUrlCallback(safeUrl, (label ?: "").take(80))
    }.onFailure { err ->
      CrashLogStore.recordThrowable("WEBVIEW_BRIDGE", err)
    }
  }

  @JavascriptInterface
  fun onInstagramDomEvent(json: String?) {
    if (json.isNullOrBlank() || json.length > 16_000) return
    runCatching {
      onInstagramDomEventCallback(json)
    }.onFailure { err ->
      CrashLogStore.recordThrowable("IG_WEBVIEW_BRIDGE", err)
    }
  }

  @JavascriptInterface
  fun onJsError(message: String?, url: String?) {
    val safeMsg = (message ?: "Erreur JS inconnue").take(600)
    val safeUrl = (url ?: "").take(300)
    runCatching {
      onJsErrorCallback(safeMsg, safeUrl)
    }.onFailure { err ->
      CrashLogStore.recordThrowable("WEBVIEW_BRIDGE", err)
    }
  }
}
