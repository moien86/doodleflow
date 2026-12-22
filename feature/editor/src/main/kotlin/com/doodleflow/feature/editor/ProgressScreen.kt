package com.doodleflow.feature.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfIconButton
import com.doodleflow.core.designsystem.component.DfWaves
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.designsystem.theme.dfColors
import com.doodleflow.core.domain.usecase.GenerationStage

/** Full-screen progress of the paid generation. Expects to be shown inside a dark theme. */
@Composable
fun ProgressScreen(stage: GenerationStage, onCancel: () -> Unit) {
    // Each stage fills its own third; the engine does not report finer progress.
    val progress by animateFloatAsState(
        targetValue = (stage.ordinal + 1f) / GenerationStage.entries.size,
        animationSpec = tween(700),
        label = "progress",
    )
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        DfWaves(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(180.dp))
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DfIconButton(DfIcons.Close, "Cancel", onCancel, Modifier.align(Alignment.Start))
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                Ring(progress)
                Text(
                    "Drawing in Progress…",
                    Modifier.padding(top = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    "Creating your masterpiece",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    Modifier.widthIn(max = 260.dp).padding(top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    for (step in GenerationStage.entries) StepRow(step, stage)
                }
            }
            Box(Modifier.height(120.dp))
        }
    }
}

@Composable
private fun Ring(progress: Float) {
    val brand = MaterialTheme.dfColors.brand
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(
        Modifier.size(180.dp).drawBehind {
            val stroke = Stroke(11.dp.toPx(), cap = StrokeCap.Round)
            drawArc(track, 0f, 360f, useCenter = false, style = stroke)
            drawArc(brand, -90f, 360f * progress, useCenter = false, style = stroke)
        },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Icon(DfIcons.Pen, null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.secondary)
        Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.headlineMedium)
    }
}

@Composable
private fun StepRow(step: GenerationStage, current: GenerationStage) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        val outline = MaterialTheme.colorScheme.outline
        Box(
            Modifier.size(22.dp).then(
                if (step < current) Modifier.background(MaterialTheme.dfColors.brand, CircleShape)
                else Modifier.border(2.dp, if (step == current) MaterialTheme.colorScheme.primary else outline, CircleShape),
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (step < current) Icon(DfIcons.Check, "Done", Modifier.size(14.dp), tint = Color.White)
            if (step == current) Box(Modifier.size(9.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        }
        Text(
            when (step) {
                GenerationStage.PROCESSING_IMAGE -> "Processing Image"
                GenerationStage.GENERATING_DRAWING -> "Generating Drawing"
                GenerationStage.FINALIZING -> "Finalizing Result"
            },
            style = MaterialTheme.typography.titleSmall,
            color = if (step <= current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
