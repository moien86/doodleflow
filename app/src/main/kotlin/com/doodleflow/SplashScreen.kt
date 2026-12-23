package com.doodleflow

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfLogo
import com.doodleflow.core.designsystem.component.DfWaves
import com.doodleflow.core.designsystem.component.DfWordmark
import kotlinx.coroutines.delay

/** Shown over the app while Home loads behind it. A tap skips it. */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val scale = remember { Animatable(0.85f) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        scale.animateTo(1f, tween(500))
        delay(1_100)
        done()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDone),
    ) {
        DfWaves(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.24f))
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.8f).padding(horizontal = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            DfLogo(Modifier.size(240.dp).scale(scale.value))
            DfWordmark(style = MaterialTheme.typography.displayMedium)
            Text("Turn anything into art.", style = MaterialTheme.typography.titleMedium)
            Text(
                "Choose a design, bring your image, and let DoodleFlow draw it for you.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
