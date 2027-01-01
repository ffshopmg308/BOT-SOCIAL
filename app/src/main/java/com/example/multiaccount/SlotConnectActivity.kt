package com.example.multiaccount

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.example.automation.BrowserTaskEngine
import com.example.automation.InstagramWebEngine
import com.example.automation.TaskSite

/**
 * Per-slot login activity allowing the user to connect a dedicated PR.SOCIAL + Instagram account
 * for Navigateur N1..N4.
 *
 * Uses [SlotConnectHostActivity] in the main process with AndroidX WebKit `ProfileStore`
 * (`prturbo_slot_1..4`) when `MULTI_PROFILE` is supported so every slot is 100% isolated
 * from Solo ("Default") and the other slots. Legacy `:slot_n1..:slot_n4` subclasses remain
 * available as a fallback on older WebView builds.
 */
open class BaseSlotConnectActivity(private val defaultSlotIndex: Int = 1) : ComponentActivity() {

  private var slotIndex = 1
  private var prConnectedState by mutableStateOf(false)
  private var igConnectedState by mutableStateOf(false)
  private var prHintState by mutableStateOf("")
  private var igHintState by mutableStateOf("")
  private var prCookiePresentState by mutableStateOf(false)
  private var igCookiePresentState by mutableStateOf(false)
  private var duplicateWarningState by mutableStateOf<String?>(null)
  private var webViewGeneration by mutableIntStateOf(0)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    slotIndex = intent.getIntExtra(EXTRA_SLOT_INDEX, defaultSlotIndex).coerceIn(1, MultiAccountHubState.MAX_SLOTS)
    val initialTab = intent.getStringExtra(EXTRA_INITIAL_TAB) ?: TAB_PR

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )

    refreshSlotStateFromHubAndCookies()

    setContent {
      SlotConnectScreen(
        slotIndex = slotIndex,
        initialTab = initialTab,
        isolationLabel = SlotIsolationManager.isolationModeLabel(slotIndex),
        webViewGeneration = webViewGeneration,
        prConnected = prConnectedState,
        igConnected = igConnectedState,
        prCookiePresent = prCookiePresentState,
        igCookiePresent = igCookiePresentState,
        prHint = prHintState,
        igHint = igHintState,
        duplicateWarning = duplicateWarningState,
        onPrStateDetected = { connected, hint ->
          prConnectedState = connected
          if (hint.isNotBlank()) prHintState = hint
          prCookiePresentState = SlotIsolationManager.hasPrCookies(slotIndex)
          reportBackToMain()
        },
        onIgStateDetected = { connected, hint ->
          igConnectedState = connected
          if (hint.isNotBlank()) igHintState = hint
          igCookiePresentState = SlotIsolationManager.hasInstagramSessionCookie(slotIndex)
          reportBackToMain()
        },
        onClearSlotCookies = { activeViews ->
          SlotIsolationManager.wipeSlotStorageCompletely(applicationContext, slotIndex, activeViews)
          prConnectedState = false
          igConnectedState = false
          prCookiePresentState = false
          igCookiePresentState = false
          prHintState = ""
          igHintState = ""
          duplicateWarningState = null
          reportBackToMain()
          webViewGeneration++
        },
        onDone = {
          SlotIsolationManager.flushSlotCookies(slotIndex)
          reportBackToMain()
          finish()
        },
      )
    }
  }

  override fun onPause() {
    SlotIsolationManager.flushSlotCookies(slotIndex)
    reportBackToMain()
    super.onPause()
  }

  private fun refreshSlotStateFromHubAndCookies() {
    val existing = if (!SlotIsolationManager.shouldUseDedicatedProcess(slotIndex) && !SlotIsolationManager.isRunningInsideDedicatedSlotProcess(slotIndex)) {
      MultiSlotCoordinator.state.value.slots.firstOrNull { it.slotIndex == slotIndex }
    } else {
      null
    }
    igCookiePresentState = SlotIsolationManager.hasInstagramSessionCookie(slotIndex)
    prCookiePresentState = SlotIsolationManager.hasPrCookies(slotIndex)
    if (igCookiePresentState) {
      igConnectedState = true
      if (existing != null && existing.igAccountHint.isNotBlank()) {
        igHintState = existing.igAccountHint
      }
    }
    if (existing != null && existing.prConnected && prCookiePresentState) {
      prConnectedState = true
      prHintState = existing.prAccountHint
    }
    duplicateWarningState = existing?.duplicateWarning
  }

  private fun reportBackToMain() {
    val ready = prConnectedState && igConnectedState
    val identity = SlotIsolationManager.identityForSlot(slotIndex)
    val fp = SlotIsolationManager.computeSlotFingerprintHash(slotIndex)
    val b = Bundle().apply {
      putInt(SlotStateProvider.KEY_SLOT_INDEX, slotIndex)
      putBoolean("prConnected", prConnectedState)
      putBoolean("igConnected", igConnectedState)
      putBoolean("prCookiePresent", prCookiePresentState)
      putBoolean("igCookiePresent", igCookiePresentState)
      putString("prAccountHint", prHintState)
      putString("igAccountHint", igHintState)
      putString("browserIdentityLabel", identity.displayName)
      putString("browserBrandTag", identity.shortTag)
      putBoolean("isolationVerified", SlotIsolationManager.isRunningInsideDedicatedSlotProcess(slotIndex) || SlotIsolationManager.isMultiProfileStrictlyDistinct(slotIndex))
      putString("cookieFingerprintHash", fp)
      putString("status", if (ready) SlotRunStatus.READY.name else SlotRunStatus.NOT_CONFIGURED.name)
      putString("phaseLabel", "${identity.shortTag} isolé • #$fp")
      putString("telemetry", if (ready) "Prêt (${identity.displayName} isolé)" else "Connecte PR.SOCIAL et Instagram")
    }
    if (!SlotIsolationManager.isRunningInsideDedicatedSlotProcess(slotIndex) && SlotIsolationManager.isMultiProfileStrictlyDistinct(slotIndex)) {
      MultiSlotCoordinator.applyInProcessSlotUpdate(slotIndex, b)
      duplicateWarningState = MultiSlotCoordinator.state.value.slots
        .firstOrNull { it.slotIndex == slotIndex }
        ?.duplicateWarning
    } else {
      SlotStateProvider.reportState(applicationContext, b)
    }
  }

  companion object {
    const val EXTRA_SLOT_INDEX = "slot_index"
    const val EXTRA_INITIAL_TAB = "initial_tab"
    const val TAB_PR = "PR"
    const val TAB_IG = "IG"
  }
}

class SlotConnectHostActivity : BaseSlotConnectActivity(1)
class SlotConnectActivityN1 : BaseSlotConnectActivity(1)
class SlotConnectActivityN2 : BaseSlotConnectActivity(2)
class SlotConnectActivityN3 : BaseSlotConnectActivity(3)
class SlotConnectActivityN4 : BaseSlotConnectActivity(4)

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SlotConnectScreen(
  slotIndex: Int,
  initialTab: String,
  isolationLabel: String,
  webViewGeneration: Int,
  prConnected: Boolean,
  igConnected: Boolean,
  prCookiePresent: Boolean,
  igCookiePresent: Boolean,
  prHint: String,
  igHint: String,
  duplicateWarning: String?,
  onPrStateDetected: (Boolean, String) -> Unit,
  onIgStateDetected: (Boolean, String) -> Unit,
  onClearSlotCookies: (List<WebView>) -> Unit,
  onDone: () -> Unit,
) {
  var activeTab by remember { mutableStateOf(initialTab) }
  var prWeb by remember(webViewGeneration) { mutableStateOf<WebView?>(null) }
  var igWeb by remember(webViewGeneration) { mutableStateOf<WebView?>(null) }

  BackHandler { onDone() }

  val bg = Color(0xFF0A0F14)
  val card = Color(0xFF121A22)
  val green = Color(0xFF10B981)
  val cyan = Color(0xFF06B6D4)
  val pink = Color(0xFFE11D48)
  val amber = Color(0xFFF59E0B)

  Scaffold(
    containerColor = bg,
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      Column(modifier = Modifier.fillMaxWidth().background(card).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IconButton(onClick = onDone, modifier = Modifier.testTag("slot_connect_back_button")) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour", tint = Color.White)
          }
          Column(modifier = Modifier.weight(1f)) {
            val brand = SlotIsolationManager.identityForSlot(slotIndex).shortTag
            Text("N$slotIndex ($brand) • Connexion", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Icon(Icons.Rounded.Lock, contentDescription = null, tint = green, modifier = Modifier.size(12.dp))
              Text(
                "$isolationLabel • PR: ${if (prCookiePresent) "Actif" else "Vierge"} • IG: ${if (igCookiePresent) "Actif" else "Vierge"}",
                color = green,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          IconButton(
            onClick = {
              val active = listOfNotNull(prWeb, igWeb)
              prWeb = null
              igWeb = null
              onClearSlotCookies(active)
            },
            modifier = Modifier.testTag("slot_connect_clear_button"),
          ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Effacer tout (compte vierge)", tint = Color(0xFFF87171))
          }
          Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(containerColor = green, contentColor = Color.White),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.height(48.dp).minimumInteractiveComponentSize().testTag("slot_connect_done_button"),
          ) {
            Icon(Icons.Rounded.Done, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text("Terminer", fontWeight = FontWeight.Bold, fontSize = 12.sp)
          }
        }

        if (!duplicateWarning.isNullOrBlank()) {
          Spacer(Modifier.height(6.dp))
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0xFF451A03),
            border = BorderStroke(1.dp, amber),
            modifier = Modifier.fillMaxWidth().testTag("slot_duplicate_warning"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Rounded.Warning, contentDescription = null, tint = amber, modifier = Modifier.size(16.dp))
              Text(duplicateWarning, color = Color(0xFFFDE68A), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
          }
        }

        Spacer(Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          SlotTabPill(
            title = if (prConnected) "PR.SOCIAL ✓" else "PR.SOCIAL",
            subtitle = prHint.ifBlank { if (prConnected) "Connecté" else "Compte vierge — connexion requise" },
            selected = activeTab == BaseSlotConnectActivity.TAB_PR,
            connected = prConnected,
            accent = cyan,
            onClick = { activeTab = BaseSlotConnectActivity.TAB_PR },
            tag = "slot_connect_tab_pr",
            modifier = Modifier.weight(1f),
          )
          SlotTabPill(
            title = if (igConnected) "Instagram ✓" else "Instagram",
            subtitle = igHint.ifBlank { if (igConnected) "Connecté" else "Compte vierge — connexion requise" },
            selected = activeTab == BaseSlotConnectActivity.TAB_IG,
            connected = igConnected,
            accent = pink,
            onClick = { activeTab = BaseSlotConnectActivity.TAB_IG },
            tag = "slot_connect_tab_ig",
            modifier = Modifier.weight(1f),
          )
        }
      }
    },
  ) { innerPadding ->
    Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      key(webViewGeneration) {
        val isPrActive = activeTab == BaseSlotConnectActivity.TAB_PR
        AndroidView(
          modifier = Modifier
            .fillMaxSize()
            .zIndex(if (isPrActive) 1f else 0f),
          factory = { ctx ->
            WebView(ctx).apply {
              layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
              visibility = if (isPrActive) View.VISIBLE else View.GONE
              SlotIsolationManager.bindWebViewToSlot(this, slotIndex)
              settings.javaScriptEnabled = true
              settings.domStorageEnabled = true
              settings.databaseEnabled = true
              settings.setSupportMultipleWindows(true)
              settings.javaScriptCanOpenWindowsAutomatically = true
              settings.userAgentString = SlotIsolationManager.buildDistinctUserAgent(slotIndex, settings.userAgentString.orEmpty())
              settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
              webChromeClient = createSlotPopupChromeClient(ctx, slotIndex, this)
              webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                  view?.evaluateJavascript(SlotIsolationManager.buildBrowserIdentityHardeningScript(slotIndex), null)
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                  SlotIsolationManager.flushSlotCookies(slotIndex)
                  view?.evaluateJavascript(SlotIsolationManager.buildBrowserIdentityHardeningScript(slotIndex), null)
                  val safeUrl = url.orEmpty()
                  if (safeUrl.contains("pr.social", ignoreCase = true)) {
                    view?.evaluateJavascript(SlotIsolationManager.buildStrictPrLoginCheckScript()) { res ->
                      val (logged, handle) = SlotIsolationManager.parseStrictPrLoginResult(res, safeUrl)
                      if (logged) {
                        onPrStateDetected(true, handle)
                      }
                    }
                  }
                }
              }
              loadUrl(TaskSite.PR_SOCIAL.tasksUrl, SlotIsolationManager.extraHeadersForSlot(slotIndex))
              prWeb = this
            }
          },
          update = { wv ->
            wv.visibility = if (isPrActive) View.VISIBLE else View.GONE
          },
        )

        val isIgActive = activeTab == BaseSlotConnectActivity.TAB_IG
        AndroidView(
          modifier = Modifier
            .fillMaxSize()
            .zIndex(if (isIgActive) 1f else 0f),
          factory = { ctx ->
            WebView(ctx).apply {
              layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
              visibility = if (isIgActive) View.VISIBLE else View.GONE
              SlotIsolationManager.bindWebViewToSlot(this, slotIndex)
              settings.javaScriptEnabled = true
              settings.domStorageEnabled = true
              settings.databaseEnabled = true
              settings.setSupportMultipleWindows(true)
              settings.javaScriptCanOpenWindowsAutomatically = true
              settings.userAgentString = SlotIsolationManager.buildDistinctUserAgent(slotIndex, settings.userAgentString.orEmpty())
              settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
              webChromeClient = createSlotPopupChromeClient(ctx, slotIndex, this)
              webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                  view?.evaluateJavascript(SlotIsolationManager.buildBrowserIdentityHardeningScript(slotIndex), null)
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                  SlotIsolationManager.flushSlotCookies(slotIndex)
                  view?.evaluateJavascript(SlotIsolationManager.buildBrowserIdentityHardeningScript(slotIndex), null)
                  val safeUrl = url.orEmpty()
                  val hasSession = SlotIsolationManager.hasInstagramSessionCookie(slotIndex)
                  val (basicLogged, _) = SlotIsolationManager.parseStrictIgLoginResult(null, safeUrl, hasSession)
                  if (basicLogged) {
                    view?.evaluateJavascript(SlotIsolationManager.buildStrictIgHandleCheckScript()) { res ->
                      val (logged, handle) = SlotIsolationManager.parseStrictIgLoginResult(res, safeUrl, hasSession)
                      if (logged) {
                        onIgStateDetected(true, handle)
                      }
                    }
                  }
                }
              }
              loadUrl(InstagramWebEngine.INSTAGRAM_HOME_URL, SlotIsolationManager.extraHeadersForSlot(slotIndex))
              igWeb = this
            }
          },
          update = { wv ->
            wv.visibility = if (isIgActive) View.VISIBLE else View.GONE
          },
        )
      }
    }
  }
}

private fun createSlotPopupChromeClient(
  ctx: android.content.Context,
  slotIndex: Int,
  hostWebView: WebView,
): WebChromeClient = object : WebChromeClient() {
  override fun onCreateWindow(
    view: WebView?,
    isDialog: Boolean,
    isUserGesture: Boolean,
    resultMsg: Message?,
  ): Boolean {
    val temp = WebView(ctx)
    SlotIsolationManager.bindWebViewToSlot(temp, slotIndex)
    var destroyed = false
    val destroyTemp = {
      if (!destroyed) {
        destroyed = true
        runCatching { temp.destroy() }
      }
    }
    hostWebView.postDelayed(destroyTemp, 4_000L)
    temp.webViewClient = object : WebViewClient() {
      override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
        val u = req?.url?.toString()
        if (!u.isNullOrBlank()) hostWebView.loadUrl(u)
        destroyTemp()
        return true
      }

      override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
        if (!url.isNullOrBlank() && url != "about:blank") {
          hostWebView.loadUrl(url)
          destroyTemp()
        }
      }

      override fun onRenderProcessGone(v: WebView?, detail: RenderProcessGoneDetail?): Boolean {
        destroyTemp()
        return true
      }
    }
    (resultMsg?.obj as? WebView.WebViewTransport)?.webView = temp
    resultMsg?.sendToTarget()
    return true
  }
}

@Composable
private fun SlotTabPill(
  title: String,
  subtitle: String,
  selected: Boolean,
  connected: Boolean,
  accent: Color,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (selected) accent.copy(alpha = 0.16f) else Color(0xFF0E151C),
    border = BorderStroke(1.dp, if (connected) Color(0xFF10B981) else if (selected) accent else Color(0xFF23303E)),
    modifier = modifier
      .minimumInteractiveComponentSize()
      .clip(RoundedCornerShape(12.dp))
      .clickable { onClick() }
      .testTag(tag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      if (connected) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
        Text(subtitle, color = if (connected) Color(0xFF34D399) else Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }
}
