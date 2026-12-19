package com.doodleflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.doodleflow.core.designsystem.theme.DoodleFlowTheme
import com.doodleflow.navigation.DoodleFlowNavHost
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DoodleFlowTheme {
                DoodleFlowNavHost()
            }
        }
    }
}
