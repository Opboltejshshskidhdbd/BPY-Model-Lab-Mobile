package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.BpyViewModel
import com.example.ui.screens.BpyModelLabScreen
import com.example.ui.theme.BPyModelLabTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Configure App Check for Firebase AI Logic
        configureAppCheck(this, intent)

        setContent {
            BPyModelLabTheme {
                val viewModel: BpyViewModel = viewModel()
                BpyModelLabScreen(viewModel = viewModel)
            }
        }
    }
}
