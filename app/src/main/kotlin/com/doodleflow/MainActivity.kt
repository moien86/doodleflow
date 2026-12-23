package com.doodleflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.doodleflow.core.designsystem.component.LocalUnlimitedTokens
import com.doodleflow.core.designsystem.theme.DoodleFlowTheme
import com.doodleflow.core.domain.pricing.TokenPolicy
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.domain.repository.UsageRepository
import com.doodleflow.core.model.ThemeMode
import com.doodleflow.core.model.UsageEvent
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var tokens: TokenPolicy
    @Inject lateinit var usage: UsageRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) lifecycleScope.launch { usage.record(UsageEvent.AppOpened) }
        setContent {
            val preferences by settings.settings.collectAsStateWithLifecycle()
            val dark = when (preferences.themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            CompositionLocalProvider(LocalUnlimitedTokens provides tokens.isUnlimited) {
                DoodleFlowTheme(dark) { DoodleFlowApp(dark) }
            }
        }
    }
}
