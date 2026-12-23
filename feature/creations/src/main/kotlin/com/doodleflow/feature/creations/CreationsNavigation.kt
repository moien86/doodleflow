package com.doodleflow.feature.creations

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.doodleflow.core.common.navigation.DoodleFlowRoutes

fun NavGraphBuilder.creationsScreens(onNavigate: (String) -> Unit, onBack: () -> Unit) {
    composable(DoodleFlowRoutes.CREATIONS) {
        val viewModel: CreationsViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val actions = remember(viewModel, onNavigate) {
            CreationsActions(
                onQuery = viewModel::updateQuery,
                onOpen = { onNavigate(DoodleFlowRoutes.creation(it)) },
                onCreate = { onNavigate(DoodleFlowRoutes.IMPORT) },
                onRename = viewModel::rename,
                onFavorite = viewModel::setFavorite,
                onDelete = viewModel::delete,
                loadDrawing = viewModel::drawing,
            )
        }
        CreationsScreen(state, actions)
    }
    composable(DoodleFlowRoutes.CREATION_PATTERN) { entry ->
        val viewModel: CreationViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
            if (uri != null) viewModel.saveTo(uri)
        }
        LaunchedEffect(viewModel) {
            viewModel.events.collect { event ->
                when (event) {
                    CreationEvent.Deleted -> onBack()
                    is CreationEvent.Share -> context.sharePicture(event.uri)
                    is CreationEvent.Message -> Toast.makeText(context, event.text, Toast.LENGTH_SHORT).show()
                }
            }
        }
        val projectId = entry.arguments?.getString(DoodleFlowRoutes.ARG_PROJECT_ID).orEmpty()
        CreationScreen(
            state,
            CreationActions(
                onBack = onBack,
                onRename = viewModel::rename,
                onFavorite = viewModel::setFavorite,
                onDelete = viewModel::delete,
                onDrawOnCanvas = { onNavigate(DoodleFlowRoutes.canvas(projectId)) },
                onSave = {
                    val name = (state as? CreationUiState.Ready)?.project?.name.orEmpty()
                    try {
                        saver.launch(DrawingExporter.fileName(name))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "No app can save files on this phone", Toast.LENGTH_SHORT).show()
                    }
                },
                onShare = viewModel::share,
            ),
        )
    }
}

private fun Context.sharePicture(uri: Uri) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // Clip data is what lets the share sheet itself read the picture for its thumbnail.
    send.clipData = ClipData.newRawUri(null, uri)
    startActivity(Intent.createChooser(send, null))
}
