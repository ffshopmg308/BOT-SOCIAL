package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.afree.AFreeCoordinator
import com.example.afree.configureAppCheck
import com.example.ui.AFreeDashboardScreen
import com.example.ui.theme.AFreeBotTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    enableEdgeToEdge()
    AFreeCoordinator.init(applicationContext)
    setContent {
      val state by AFreeCoordinator.state.collectAsStateWithLifecycle()
      AFreeBotTheme(customization = state.customization) {
        AFreeDashboardScreen(state = state)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    AFreeCoordinator.refreshEnvironment(applicationContext)
  }
}
