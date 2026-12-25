package com.auroxion.m3e.joiner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.auroxion.m3e.joiner.ui.JoinerApp
import com.auroxion.m3e.joiner.ui.JoinerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: JoinerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JoinerTheme {
                JoinerApp(viewModel)
            }
        }
    }
}
