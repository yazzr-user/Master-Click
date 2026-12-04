package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.example.sonic.ui.SonicAppRoot
import com.example.sonic.ui.SonicViewModel

class MainActivity : ComponentActivity() {

  private val sonicViewModel: SonicViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      SonicAppRoot(viewModel = sonicViewModel)
    }
  }

  override fun onResume() {
    super.onResume()
    sonicViewModel.refreshHardwareAndApps()
  }
}
