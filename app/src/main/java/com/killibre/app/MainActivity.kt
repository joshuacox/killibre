package com.killibre.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.killibre.app.ui.KillibreAppUi
import com.killibre.app.ui.KillibreViewModel
import com.killibre.app.ui.theme.KillibreTheme

class MainActivity : ComponentActivity() {

    private val viewModel: KillibreViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KillibreTheme {
                KillibreAppUi(viewModel = viewModel)
            }
        }
    }
}
