package com.doodleflow.feature.creations

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfIconButton
import com.doodleflow.core.designsystem.component.DfLoading
import com.doodleflow.core.designsystem.component.DfMessage
import com.doodleflow.core.designsystem.component.DfPaper
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.component.label
import com.doodleflow.core.designsystem.theme.DfIcons

class CreationActions(
    val onBack: () -> Unit,
    val onRename: (String) -> Unit,
    val onFavorite: (Boolean) -> Unit,
    val onDelete: () -> Unit,
    val onDrawOnCanvas: () -> Unit,
    val onSave: () -> Unit,
    val onShare: () -> Unit,
)

@Composable
fun CreationScreen(state: CreationUiState, actions: CreationActions) {
    DfScreen {
        val ready = state as? CreationUiState.Ready
        DfTopBar(ready?.project?.name ?: "Creation", onBack = actions.onBack) {
            if (ready != null) {
                val favorite = ready.project.isFavorite
                DfIconButton(
                    DfIcons.Heart,
                    if (favorite) "Remove from favorites" else "Add to favorites",
                    { actions.onFavorite(!favorite) },
                    tint = if (favorite) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                )
                CreationMenu(ready.project, actions.onRename, actions.onFavorite, actions.onDelete)
            }
        }
        when (state) {
            CreationUiState.Loading -> DfLoading()
            CreationUiState.Missing -> DfMessage(
                DfIcons.Warning,
                "This drawing is no longer available",
                actionLabel = "Go back",
                onAction = actions.onBack,
            )
            is CreationUiState.Ready -> Column(
                Modifier.weight(1f).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DfPaper(
                    state.drawing,
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                    contentDescription = state.project.name,
                )
                val project = state.project
                Text(
                    listOfNotNull(project.style.label, project.complexity.label, project.quality?.label).joinToString(" · ") + " · ${state.drawing.pathCount} strokes · " +
                        formatDate(project.createdAtMillis),
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                DfButton("Draw on a Canvas", actions.onDrawOnCanvas, Modifier.fillMaxWidth(), icon = DfIcons.Hand)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DfButton("Save", actions.onSave, Modifier.weight(1f), DfButtonStyle.SECONDARY, DfIcons.Download)
                    DfButton("Share", actions.onShare, Modifier.weight(1f), DfButtonStyle.SECONDARY, DfIcons.Share)
                }
            }
        }
    }
}
