package com.doodleflow.feature.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.doodleflow.core.designsystem.component.DfIconButton
import com.doodleflow.core.designsystem.component.DfLiveSketch
import com.doodleflow.core.designsystem.component.DfWaves
import com.doodleflow.core.designsystem.component.paperFor
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.designsystem.theme.dfColors
import com.doodleflow.core.domain.usecase.GenerationStage
import com.doodleflow.core.domain.usecase.GenerationState
import com.doodleflow.core.model.ProcessedDrawing
import kotlinx.coroutines.delay

/**
 * The drawing coming to life. Everything on the paper is what the engine is really doing: the photo while it is
 * read, the contours it found as construction lines, then the actual strokes in ink. The only thing that waits for
 * the eye is the end of the inking, which [onLeave] skips. Expects to be shown inside a dark theme.
 */
@Composable
fun ProgressScreen(
    /** [GenerationState.Working] or [GenerationState.Done]. */
    generation: GenerationState,
    stages: List<GenerationStage>,
    photoUri: String?,
    /** Cancels while working; opens the finished drawing once there is one. */
    onLeave: () -> Unit,
) {
    val working = generation as? GenerationState.Working
    val done = generation as? GenerationState.Done
    val stage = working?.stage ?: GenerationStage.FINALIZING
    var contours by remember { mutableStateOf<ProcessedDrawing?>(null) }
    var ink by remember { mutableStateOf<ProcessedDrawing?>(null) }
    var inked by remember { mutableStateOf<ProcessedDrawing?>(null) }
    val leave by rememberUpdatedState(onLeave)
    LaunchedEffect(generation) {
        if (stage == GenerationStage.DRAWING_LINES) contours = working?.sketch ?: contours
        if (stage > GenerationStage.DRAWING_LINES) ink = done?.drawing ?: working?.sketch ?: ink
    }
    // The drawing may be saved before or after the last stroke is on the paper.
    val isFinished = done != null && inked === done.drawing
    LaunchedEffect(isFinished) {
        if (!isFinished) return@LaunchedEffect
        delay(ADMIRE_MILLIS)
        leave()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .clickable(remember { MutableInteractionSource() }, indication = null, enabled = done != null) { leave() },
    ) {
        DfWaves(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp))
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DfIconButton(DfIcons.Close, if (done == null) "Cancel" else "Skip", onLeave, Modifier.align(Alignment.Start))
            Paper(
                photoUri = photoUri,
                stage = stage,
                contours = contours,
                ink = ink,
                isFinished = isFinished,
                onInked = { inked = it },
                modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp),
            )
            Stages(stages, stage, isAllDone = isFinished)
            AnimatedContent(
                targetState = if (isFinished) "Your drawing is ready" to "" else stage.title to stage.description,
                modifier = Modifier.padding(top = 18.dp, bottom = 56.dp).semantics { liveRegion = LiveRegionMode.Polite },
                label = "stage",
            ) { (title, description) ->
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(
                        description,
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun Paper(
    photoUri: String?,
    stage: GenerationStage,
    contours: ProcessedDrawing?,
    ink: ProcessedDrawing?,
    isFinished: Boolean,
    onInked: (ProcessedDrawing) -> Unit,
    modifier: Modifier,
) {
    val photoAlpha by animateFloatAsState(
        when {
            isFinished || ink != null && stage == GenerationStage.FINALIZING -> 0f
            ink != null -> 0.12f
            contours != null -> 0.3f
            else -> 1f
        },
        tween(600),
        label = "photo",
    )
    val isFinalizing = ink != null && stage == GenerationStage.FINALIZING
    val contourAlpha by animateFloatAsState(if (isFinalizing) 0f else 1f, tween(900), label = "contours")
    val scale by animateFloatAsState(if (isFinished) 1f else 0.965f, tween(450), label = "scale")
    val shape = RoundedCornerShape(24.dp)
    val brand = MaterialTheme.dfColors.brand
    val glow = MaterialTheme.colorScheme.primary
    // Shaped like the photo as soon as its size is known.
    var photoRatio by remember { mutableStateOf<Float?>(null) }
    val ratio = (ink ?: contours)?.aspectRatio ?: photoRatio ?: 1f
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .aspectRatio(ratio.coerceIn(0.5f, 2f))
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                // A frame in the brand colours once the drawing is finished.
                .background(if (isFinished) brand else SolidColor(Color.Transparent), RoundedCornerShape(27.dp))
                .padding(3.dp)
                .clip(shape)
                .background(paperFor(ink ?: contours)),
        ) {
            // The photo and the strokes are fitted into the same rectangle, so they lie exactly on top of each other.
            val sheet = Modifier.fillMaxSize().padding(16.dp)
            if (photoUri != null) {
                val isLooking = contours == null && ink == null
                AsyncImage(
                    photoUri,
                    contentDescription = null,
                    modifier = sheet.graphicsLayer { alpha = photoAlpha },
                    onSuccess = { photoRatio = it.painter.intrinsicSize.run { width / height } },
                )
                if (isLooking) ScanLight(glow)
            }
            if (contours != null) {
                DfLiveSketch(
                    contours,
                    CONTOUR_MILLIS,
                    sheet.graphicsLayer { alpha = contourAlpha },
                    tint = ConstructionLine,
                    penGlow = glow.takeIf { ink == null },
                )
            }
            DfLiveSketch(ink, INK_MILLIS, sheet, penGlow = glow, onComplete = onInked)
        }
    }
}

/** A band of light over the photo for as long as the engine is reading it. */
@Composable
private fun ScanLight(color: Color) {
    val sweep by rememberInfiniteTransition(label = "scan").animateFloat(
        0f,
        1f,
        infiniteRepeatable(tween(1_400, easing = LinearEasing), RepeatMode.Reverse),
        label = "sweep",
    )
    Spacer(
        Modifier.fillMaxSize().drawWithContent {
            val band = size.height * 0.16f
            val y = sweep * size.height
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.5f to color.copy(alpha = 0.35f),
                    1f to Color.Transparent,
                    startY = y - band,
                    endY = y + band,
                ),
                Offset(0f, y - band),
                Size(size.width, band * 2),
            )
            drawLine(Color.White.copy(alpha = 0.9f), Offset(0f, y), Offset(size.width, y), 2.dp.toPx())
        },
    )
}

/** One segment for each stage of this generation. */
@Composable
private fun Stages(stages: List<GenerationStage>, current: GenerationStage, isAllDone: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (stage in stages) {
            val fill by animateFloatAsState(
                if (stage < current || isAllDone) 1f else if (stage == current) 0.5f else 0f,
                tween(400),
                label = "segment",
            )
            val brand = MaterialTheme.dfColors.brand
            Box(
                Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .drawBehind { drawRect(brand, size = Size(size.width * fill, size.height)) },
            )
        }
    }
}

private val GenerationStage.title: String
    get() = when (this) {
        GenerationStage.READING_PHOTO -> "Studying your photo"
        GenerationStage.FINDING_CONTOURS -> "Finding the contours"
        GenerationStage.DRAWING_LINES -> "Drawing the lines"
        GenerationStage.SHADING -> "Adding the shading"
        GenerationStage.FINALIZING -> "Inking your drawing"
    }

private val GenerationStage.description: String
    get() = when (this) {
        GenerationStage.READING_PHOTO -> "Looking at light and shapes"
        GenerationStage.FINDING_CONTOURS -> "Tracing faces, edges and details"
        GenerationStage.DRAWING_LINES -> "Every line becomes a pen stroke"
        GenerationStage.SHADING -> "Building up the dark parts"
        GenerationStage.FINALIZING -> "Tap to skip"
    }

private val ConstructionLine = Color(0x997C6BF0)
private const val CONTOUR_MILLIS = 900
private const val INK_MILLIS = 2_200
private const val ADMIRE_MILLIS = 900L
