package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.afree.AFreeCoordinator
import com.example.ui.AFreeDashboardScreen
import com.example.ui.theme.AFreeBotTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    AFreeCoordinator.init(applicationContext)
    setContent {
      AFreeBotTheme {
        val state by AFreeCoordinator.state.collectAsStateWithLifecycle()
        AFreeDashboardScreen(state = state)
      }
    }
  }

  override fun onResume() {
    super.onResume()
    AFreeCoordinator.refreshEnvironment(applicationContext)
  }
}
