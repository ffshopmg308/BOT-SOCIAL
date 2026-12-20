package com.example.automation

import android.webkit.JavascriptInterface

/**
 * Minimal, hardened JavaScript bridge exposed as `window.PrTurboBridge` inside the embedded WebView.
 * Never exposes filesystem, reflection, or arbitrary intent execution to untrusted web pages.
 */
class PrTurboWebBridge(
  private val onDomEventCallback: (String) -> Unit,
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
