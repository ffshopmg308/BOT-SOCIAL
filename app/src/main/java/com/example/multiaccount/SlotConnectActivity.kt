package com.example.multiaccount

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.example.automation.BrowserTaskEngine
import com.example.automation.InstagramWebEngine
import com.example.automation.TaskSite

/**
 * Isolated per-slot login activity (`android:process=":slot_n1"..":slot_n4"`) allowing the user
 * to connect a dedicated PR.SOCIAL account + Instagram account for Navigateur N1..N4 with
 * completely separate cookies & WebView storage.
 */
open class BaseSlotConnectActivity(private val defaultSlotIndex: Int = 1) : ComponentActivity() {

  private var slotIndex = 1
  private var prConnectedState by mutableStateOf(false)
  private var igConnectedState by mutableStateOf(false)
  private var prHintState by mutableStateOf("")
  private var igHintState by mutableStateOf("")

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    slotIndex = intent.getIntExtra(EXTRA_SLOT_INDEX, defaultSlotIndex).coerceIn(1, MultiAccountHubState.MAX_SLOTS)
    val initialTab = intent.getStringExtra(EXTRA_INITIAL_TAB) ?: TAB_PR

    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
    )

    checkInstagramSessionCookie()

    setContent {
      SlotConnectScreen(
        slotIndex = slotIndex,
        initialTab = initialTab,
        prConnected = prConnectedState,
        igConnected = igConnectedState,
        prHint = prHintState,
        igHint = igHintState,
        onPrStateDetected = { connected, hint ->
          prConnectedState = connected
          if (hint.isNotBlank()) prHintState = hint
          reportBackToMain()
        },
        onIgStateDetected = { connected, hint ->
          igConnectedState = connected
          if (hint.isNotBlank()) igHintState = hint
          reportBackToMain()
        },
        onClearSlotCookies = {
          runCatching {
            val cm = CookieManager.getInstance()
            cm.removeAllCookies { cm.flush() }
          }
          prConnectedState = false
          igConnectedState = false
          prHintState = ""
          igHintState = ""
          reportBackToMain()
        },
        onDone = {
          runCatching { CookieManager.getInstance().flush() }
          reportBackToMain()
          finish()
        },
      )
    }
  }

  override fun onPause() {
    runCatching { CookieManager.getInstance().flush() }
    reportBackToMain()
    super.onPause()
  }

  private fun checkInstagramSessionCookie() {
    val cookies = runCatching { CookieManager.getInstance().getCookie("https://www.instagram.com").orEmpty() }.getOrDefault("")
    if (cookies.contains("sessionid=")) {
      igConnectedState = true
    }
  }

  private fun reportBackToMain() {
    val ready = prConnectedState && igConnectedState
    val b = Bundle().apply {
      putInt(SlotStateProvider.KEY_SLOT_INDEX, slotIndex)
      putBoolean("prConnected", prConnectedState)
      putBoolean("igConnected", igConnectedState)
      if (prHintState.isNotBlank()) putString("prAccountHint", prHintState)
      if (igHintState.isNotBlank()) putString("igAccountHint", igHintState)
      putString("status", if (ready) SlotRunStatus.READY.name else SlotRunStatus.NOT_CONFIGURED.name)
      putString("phaseLabel", "Session isolée")
      putString("telemetry", if (ready) "Prêt pour lancement background" else "Connecte PR.SOCIAL et Instagram")
    }
    SlotStateProvider.reportState(applicationContext, b)
  }

  companion object {
    const val EXTRA_SLOT_INDEX = "slot_index"
    const val EXTRA_INITIAL_TAB = "initial_tab"
    const val TAB_PR = "PR"
    const val TAB_IG = "IG"
  }
}

class SlotConnectActivityN1 : BaseSlotConnectActivity(1)
class SlotConnectActivityN2 : BaseSlotConnectActivity(2)
class SlotConnectActivityN3 : BaseSlotConnectActivity(3)
class SlotConnectActivityN4 : BaseSlotConnectActivity(4)

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SlotConnectScreen(
  slotIndex: Int,
  initialTab: String,
  prConnected: Boolean,
  igConnected: Boolean,
  prHint: String,
  igHint: String,
  onPrStateDetected: (Boolean, String) -> Unit,
  onIgStateDetected: (Boolean, String) -> Unit,
  onClearSlotCookies: () -> Unit,
  onDone: () -> Unit,
) {
  var activeTab by remember { mutableStateOf(initialTab) }
  var prWeb by remember { mutableStateOf<WebView?>(null) }
  var igWeb by remember { mutableStateOf<WebView?>(null) }

  BackHandler { onDone() }

  val bg = Color(0xFF0A0F14)
  val card = Color(0xFF121A22)
  val border = Color(0xFF1F2D3B)
  val green = Color(0xFF10B981)
  val cyan = Color(0xFF06B6D4)
  val pink = Color(0xFFE11D48)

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
            Text("Navigateur $slotIndex • Connexion", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Icon(Icons.Rounded.Lock, contentDescription = null, tint = green, modifier = Modifier.size(12.dp))
              Text("Session N$slotIndex strictement isolée", color = green, fontSize = 11.sp)
            }
          }
          IconButton(
            onClick = {
              onClearSlotCookies()
              prWeb?.loadUrl(TaskSite.PR_SOCIAL.tasksUrl)
              igWeb?.loadUrl(InstagramWebEngine.INSTAGRAM_HOME_URL)
            },
            modifier = Modifier.testTag("slot_connect_clear_button"),
          ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Effacer session", tint = Color(0xFF94A3B8))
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

        Spacer(Modifier.height(8.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          SlotTabPill(
            title = if (prConnected) "PR.SOCIAL ✓" else "PR.SOCIAL",
            subtitle = prHint.ifBlank { if (prConnected) "Connecté" else "Connexion requise" },
            selected = activeTab == BaseSlotConnectActivity.TAB_PR,
            connected = prConnected,
            accent = cyan,
            onClick = { activeTab = BaseSlotConnectActivity.TAB_PR },
            tag = "slot_connect_tab_pr",
            modifier = Modifier.weight(1f),
          )
          SlotTabPill(
            title = if (igConnected) "Instagram ✓" else "Instagram",
            subtitle = igHint.ifBlank { if (igConnected) "Connecté" else "Connexion requise" },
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
      AndroidView(
        modifier = Modifier
          .fillMaxSize()
          .zIndex(if (activeTab == BaseSlotConnectActivity.TAB_PR) 1f else 0f)
          .alpha(if (activeTab == BaseSlotConnectActivity.TAB_PR) 1f else 0f),
        factory = { ctx ->
          WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.userAgentString = BrowserTaskEngine.cleanChromeUserAgent(settings.userAgentString)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
              override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
              override fun onPageFinished(view: WebView?, url: String?) {
                val u = (url ?: "").lowercase()
                val isLogin = u.contains("/login") || u.contains("/signin") || u.contains("/register") || u.contains("/connexion")
                if (u.contains("pr.social") && !isLogin) {
                  view?.evaluateJavascript(
                    "(function(){var t=(document.body?document.body.innerText:'').slice(0,800).toLowerCase();var m=t.match(/@[a-z0-9._]{2,24}/);var logged=(t.indexOf('tâches')>=0||t.indexOf('tasks')>=0||t.indexOf('solde')>=0||t.indexOf('wallet')>=0||t.indexOf('$')>=0);return (logged?'1':'0')+'|'+(m?m[0]:'');})()",
                  ) { res ->
                    val cleaned = res?.trim('"').orEmpty()
                    val parts = cleaned.split("|")
                    if (parts.firstOrNull() == "1") {
                      onPrStateDetected(true, parts.getOrNull(1).orEmpty())
                    }
                  }
                }
              }
            }
            loadUrl(TaskSite.PR_SOCIAL.tasksUrl)
            prWeb = this
          }
        },
      )

      AndroidView(
        modifier = Modifier
          .fillMaxSize()
          .zIndex(if (activeTab == BaseSlotConnectActivity.TAB_IG) 1f else 0f)
          .alpha(if (activeTab == BaseSlotConnectActivity.TAB_IG) 1f else 0f),
        factory = { ctx ->
          WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.userAgentString = BrowserTaskEngine.cleanChromeUserAgent(settings.userAgentString)
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
              override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
              override fun onPageFinished(view: WebView?, url: String?) {
                val u = (url ?: "").lowercase()
                val cookies = runCatching { CookieManager.getInstance().getCookie("https://www.instagram.com").orEmpty() }.getOrDefault("")
                val hasSession = cookies.contains("sessionid=")
                val isAuth = u.contains("/accounts/login") || u.contains("/challenge/")
                if (hasSession && !isAuth) {
                  view?.evaluateJavascript(
                    "(function(){var a=document.querySelector('a[href^=\"/\"][role=\"link\"] span');return a?(a.innerText||''):'';})()",
                  ) { res ->
                    val hint = res?.trim('"').orEmpty().takeIf { it.length in 2..30 && !it.contains(" ") }.orEmpty()
                    onIgStateDetected(true, if (hint.isNotBlank()) "@${hint.removePrefix("@")}" else "")
                  }
                }
              }
            }
            loadUrl(InstagramWebEngine.INSTAGRAM_HOME_URL)
            igWeb = this
          }
        },
      )
    }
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
        Text(subtitle, color = if (connected) Color(0xFF34D399) else Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 1)
      }
    }
  }
}
