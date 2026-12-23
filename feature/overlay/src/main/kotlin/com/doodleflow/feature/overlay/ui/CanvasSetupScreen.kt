package com.doodleflow.feature.overlay.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.common.permission.PermissionEntryPoints
import com.doodleflow.core.designsystem.component.AccessibilityDisclosure
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfCard
import com.doodleflow.core.designsystem.component.DfLoading
import com.doodleflow.core.designsystem.component.DfMessage
import com.doodleflow.core.designsystem.component.DfPaper
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.domain.access.GestureDispatcher
import com.doodleflow.core.domain.execution.SpeedProfiles
import com.doodleflow.core.domain.repository.DrawingRepository
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.model.ProcessedDrawing
import com.doodleflow.feature.overlay.session.OverlaySession
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class CanvasSetupUiState(
    val isLoading: Boolean = true,
    /** Null when the creation no longer exists. */
    val drawing: ProcessedDrawing? = null,
    val isServiceConnected: Boolean = false,
    val estimatedMinutes: Int = 0,
)

@HiltViewModel
class CanvasSetupViewModel @Inject constructor(
    savedState: SavedStateHandle,
    drawings: DrawingRepository,
    dispatcher: GestureDispatcher,
    settings: SettingsRepository,
    private val session: OverlaySession,
) : ViewModel() {
    private val projectId: String = checkNotNull(savedState[DoodleFlowRoutes.ARG_PROJECT_ID])

    val state: StateFlow<CanvasSetupUiState> = combine(
        flow { emit(drawings.loadDrawing(projectId)) },
        dispatcher.isConnected,
        settings.settings,
    ) { drawing, connected, preferences ->
        val millis = drawing?.let { SpeedProfiles.estimateMillis(it, preferences.drawingSpeed) } ?: 0
        CanvasSetupUiState(false, drawing, connected, (millis / 60_000f).roundToInt())
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CanvasSetupUiState())

    fun start() {
        state.value.drawing?.let(session::open)
    }
}

fun NavGraphBuilder.canvasScreen(onBack: () -> Unit) {
    composable(DoodleFlowRoutes.CANVAS_PATTERN) {
        val viewModel: CanvasSetupViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val context = LocalContext.current
        CanvasSetupScreen(
            state = state,
            onBack = onBack,
            onOpenSettings = { context.startActivity(PermissionEntryPoints.accessibilitySettingsIntent()) },
            onStart = {
                viewModel.start()
                // Step aside so the user can open the other app; the overlay stays on top.
                context.findActivity()?.moveTaskToBack(true)
            },
        )
    }
}

@Composable
fun CanvasSetupScreen(state: CanvasSetupUiState, onBack: () -> Unit, onOpenSettings: () -> Unit, onStart: () -> Unit) {
    DfScreen {
        DfTopBar("Draw on a Canvas", onBack = onBack)
        val drawing = state.drawing
        if (state.isLoading) {
            DfLoading()
        } else if (drawing == null) {
            DfMessage(DfIcons.Warning, "This drawing is no longer available", actionLabel = "Go back", onAction = onBack)
        } else {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                DfPaper(drawing, Modifier.fillMaxWidth().height(200.dp))
                Step(1, "Open the canvas", "DoodleFlow becomes a small bubble. Open the app and the blank canvas you want to draw on.")
                Step(2, "Place the drawing", "Pick a pen in the other app first. Then tap the bubble, choose Place drawing, and move, resize or rotate it on the canvas.")
                Step(3, "Watch it draw", "Pause or stop at any time. Touching the screen pauses it too." +
                    if (state.estimatedMinutes < 1) "" else " This one takes about ${state.estimatedMinutes} min.")
                if (!state.isServiceConnected) {
                    DfCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Allow DoodleFlow to draw", style = MaterialTheme.typography.titleMedium)
                            Text(
                                AccessibilityDisclosure.TEXT,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            DfButton("Agree and open Settings", onOpenSettings, Modifier.fillMaxWidth(), DfButtonStyle.SECONDARY)
                        }
                    }
                }
            }
            DfButton(
                "Start",
                onStart,
                Modifier.fillMaxWidth().padding(20.dp),
                icon = DfIcons.Play,
                enabled = state.isServiceConnected,
            )
        }
    }
}

@Composable
private fun Step(number: Int, title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.size(28.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("$number", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
