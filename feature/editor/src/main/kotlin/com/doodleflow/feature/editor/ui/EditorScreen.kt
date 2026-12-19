package com.doodleflow.feature.editor.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.doodleflow.core.common.navigation.DoodleFlowRoutes
import com.doodleflow.core.common.permission.PermissionEntryPoints
import com.doodleflow.core.designsystem.component.*
import com.doodleflow.core.designsystem.theme.DfSpacing
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingSpeed
import com.doodleflow.core.model.DrawingStyle
import com.doodleflow.feature.editor.viewmodel.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    templateId: String? = null,
    projectId: String? = null,
    viewModel: EditorViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectWhileStarted()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var imageLoading by remember { mutableStateOf(false) }
    var imageFailure by remember { mutableStateOf<String?>(null) }
    var projectName by remember { mutableStateOf("") }
    var confirmExecution by remember { mutableStateOf(false) }
    var explainAccessibility by remember { mutableStateOf(false) }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    fun openSettings(intent: Intent) {
        runCatching { settingsLauncher.launch(intent) }.onFailure { imageFailure = "System settings could not be opened." }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            imageLoading = true
            imageFailure = null
            try {
                val bounds = withContext(Dispatchers.IO) {
                    runCatching {
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                        options.outWidth to options.outHeight
                    }.getOrNull()
                }
                if (bounds == null || bounds.first <= 0 || bounds.second <= 0) {
                    imageFailure = "That image could not be read. Choose another image."
                } else {
                    viewModel.onEvent(EditorEvent.SelectImage(uri.toString(), bounds.first, bounds.second))
                }
            } finally { imageLoading = false }
        }
    }
    // Route arguments are forwarded as existing events; durable SavedStateHandle ownership remains with Dev 3.
    LaunchedEffect(viewModel, templateId, projectId) {
        if (viewModel.uiState.value.selection == EditorSelection.None && viewModel.uiState.value.projectId == null) {
            when {
                projectId != null -> viewModel.onEvent(EditorEvent.LoadProject(projectId))
                templateId != null -> viewModel.onEvent(EditorEvent.SelectTemplate(templateId))
            }
        }
    }
    DfOnResume { viewModel.onEvent(EditorEvent.RetryPrerequisites) }
    DfCollectEffects(viewModel.effects) { effect ->
        when (effect) {
            EditorEffect.OpenCalibration -> onNavigate(DoodleFlowRoutes.OVERLAY)
            EditorEffect.RequestOverlayPermission -> openSettings(PermissionEntryPoints.overlayPermissionIntent(context))
            EditorEffect.RequestAccessibility -> explainAccessibility = true
            is EditorEffect.ShowMessage -> snackbar.showSnackbar(effect.message)
            is EditorEffect.ProjectSaved -> snackbar.showSnackbar("Project saved")
        }
    }
    DfAppScaffold("Editor", onBack = onBack, snackbarHostState = snackbar) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(DfSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(DfSpacing.md),
        ) {
            state.message?.let { DfMessageBanner(it, actionLabel = "Dismiss", onAction = { viewModel.onEvent(EditorEvent.MessageShown) }) }
            imageFailure?.let { DfMessageBanner(it, tone = DfTone.Error, actionLabel = "Dismiss", onAction = { imageFailure = null }) }
            DfSectionHeader("Source")
            Text(when (val selection = state.selection) {
                EditorSelection.None -> "Choose an image or template."
                is EditorSelection.Template -> "Template: ${selection.templateId}"
                is EditorSelection.Image -> "Image: ${selection.widthPx} × ${selection.heightPx} pixels"
                is EditorSelection.ImageReference -> "Saved image; reselect it to process again."
            })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DfSpacing.sm)) {
                DfButton("Choose image", { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, loading = imageLoading)
                DfButton("Templates", { onNavigate(DoodleFlowRoutes.LIBRARY) }, variant = DfButtonVariant.Outlined)
            }
            DfSectionHeader("Drawing options")
            Text("Style")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DfSpacing.sm)) {
                DrawingStyle.entries.forEach { style ->
                    DfSelectableChip(DfLabels.enumName(style.name), state.style == style, { viewModel.onEvent(EditorEvent.StyleChanged(style)) }, enabled = state.selection !is EditorSelection.Template)
                }
            }
            if (state.selection is EditorSelection.Template) Text("Templates keep their authored style.", style = MaterialTheme.typography.bodySmall)
            Text("Detail level")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DfSpacing.sm)) {
                DrawingComplexity.entries.forEach { value ->
                    DfSelectableChip(DfLabels.enumName(value.name), state.complexity == value, { viewModel.onEvent(EditorEvent.ComplexityChanged(value)) })
                }
            }
            Text("Drawing speed")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(DfSpacing.sm)) {
                DrawingSpeed.entries.forEach { speed ->
                    DfSelectableChip(DfLabels.enumName(speed.name), state.speed == speed, { viewModel.onEvent(EditorEvent.SpeedChanged(speed)) })
                }
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Invert image", Modifier.weight(1f))
                Switch(state.invert, { viewModel.onEvent(EditorEvent.InvertChanged(it)) }, enabled = state.selection !is EditorSelection.Template)
            }
            DfSectionHeader("Preview")
            when (val phase = state.phase) {
                is ExecutionPhase.PreviewReady -> {
                    val strokes = remember(phase.drawing) {
                        phase.drawing.paths.map { path -> DfStroke(path.points.map { Offset(it.x, it.y) }, path.colorIndex, path.brushSizeIndex) }
                    }
                    DfStrokePreview(strokes, Modifier.fillMaxWidth().height(260.dp), aspectRatio = phase.drawing.aspectRatio, contentDescription = "Processed drawing preview")
                    Text("${phase.drawing.paths.size} strokes", style = MaterialTheme.typography.bodySmall)
                }
                ExecutionPhase.Processing -> DfInlineLoading()
                is ExecutionPhase.Failed -> DfMessageBanner(phase.reason, tone = DfTone.Error)
                else -> Text("Process your selection to see its drawing preview.")
            }
            state.validationIssue?.let { Text(DfLabels.enumName(it.name), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            DfButton("Create preview", { viewModel.onEvent(EditorEvent.Process) }, enabled = state.canProcess && !imageLoading, loading = state.phase is ExecutionPhase.Processing)
            if (state.canCancel) DfButton("Cancel processing", { viewModel.onEvent(EditorEvent.Cancel) }, variant = DfButtonVariant.Outlined)
            DfSectionHeader("Tokens")
            DfTokenBadge(state.estimatedCost, label = "Estimated cost")
            DfTokenBadge(state.availableTokens, label = "Available balance")
            Text("Previewing and saving do not spend tokens. Execution checks belong to the domain coordinator.", style = MaterialTheme.typography.bodySmall)
            DfTextField(projectName, { projectName = it }, "Project name", placeholder = state.projectName ?: "Untitled")
            DfButton("Save project", { viewModel.onEvent(EditorEvent.Save(projectName.ifBlank { state.projectName ?: "Untitled" })) }, enabled = state.canSave, loading = state.isSaving)
            DfMessageBanner("Execution is unavailable until durable run identity, progress ownership and live readiness are integrated.", tone = DfTone.Neutral)
            DfButton("Draw it", { confirmExecution = true }, enabled = state.canConfirm)
            DfButton("Calibration and permissions", { onNavigate(DoodleFlowRoutes.OVERLAY) }, variant = DfButtonVariant.Text)
        }
    }
    if (confirmExecution) DfConfirmDialog(
        title = "Spend ${state.estimatedCost} tokens?",
        text = "Estimated cost: ${state.estimatedCost ?: "unavailable"}. Available balance: ${state.availableTokens ?: "unavailable"}. The coordinator must recheck execution readiness before reserving tokens.",
        confirmLabel = "Confirm drawing", confirmEnabled = state.canConfirm,
        onConfirm = { confirmExecution = false; viewModel.onEvent(EditorEvent.ConfirmExecution) },
        onDismiss = { confirmExecution = false },
    )
    if (explainAccessibility) DfConfirmDialog(
        "Drawing gestures", "DoodleFlow performs touch gestures on the target canvas. It does not read the other app's content. You choose whether to enable the service in Android settings and can turn it off at any time. Overlay permission is separate.",
        "Open settings", { explainAccessibility = false; openSettings(PermissionEntryPoints.accessibilitySettingsIntent()) }, { explainAccessibility = false },
    )
}
