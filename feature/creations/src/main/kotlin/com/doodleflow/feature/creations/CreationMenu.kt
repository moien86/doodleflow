package com.doodleflow.feature.creations

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.doodleflow.core.designsystem.component.DfConfirmDialog
import com.doodleflow.core.designsystem.component.DfIconButton
import com.doodleflow.core.designsystem.component.DfNameDialog
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.model.DrawingProject

/** The "more" button of a creation, with its menu and dialogs. */
@Composable
internal fun CreationMenu(
    project: DrawingProject,
    onRename: (String) -> Unit,
    onFavorite: (Boolean) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    Box(modifier) {
        DfIconButton(DfIcons.More, "More options for ${project.name}", { open = true })
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Rename") },
                leadingIcon = { Icon(DfIcons.Edit, null) },
                onClick = { open = false; renaming = true },
            )
            DropdownMenuItem(
                text = { Text(if (project.isFavorite) "Remove from favorites" else "Add to favorites") },
                leadingIcon = { Icon(DfIcons.Heart, null) },
                onClick = { open = false; onFavorite(!project.isFavorite) },
            )
            DropdownMenuItem(
                text = { Text("Delete") },
                leadingIcon = { Icon(DfIcons.Trash, null) },
                onClick = { open = false; deleting = true },
            )
        }
    }
    if (renaming) DfNameDialog("Rename drawing", project.name, onRename, { renaming = false })
    if (deleting) {
        DfConfirmDialog(
            title = "Delete “${project.name}”?",
            text = "The drawing is removed from this phone. This cannot be undone.",
            confirmLabel = "Delete",
            onConfirm = onDelete,
            onDismiss = { deleting = false },
        )
    }
}
