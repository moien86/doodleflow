package com.doodleflow.feature.creations

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfCard
import com.doodleflow.core.designsystem.component.DfChip
import com.doodleflow.core.designsystem.component.DfIconButton
import com.doodleflow.core.designsystem.component.DfLoading
import com.doodleflow.core.designsystem.component.DfMessage
import com.doodleflow.core.designsystem.component.DfPaper
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfSearchField
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.model.DrawingProject
import com.doodleflow.core.model.ProcessedDrawing
import java.text.DateFormat
import java.util.Date

class CreationsActions(
    val onQuery: ((CreationsQuery) -> CreationsQuery) -> Unit,
    val onOpen: (projectId: String) -> Unit,
    val onCreate: () -> Unit,
    val onRename: (projectId: String, name: String) -> Unit,
    val onFavorite: (projectId: String, isFavorite: Boolean) -> Unit,
    val onDelete: (projectId: String) -> Unit,
    val loadDrawing: suspend (projectId: String) -> ProcessedDrawing?,
)

@Composable
fun CreationsScreen(state: CreationsUiState, actions: CreationsActions) {
    var searching by rememberSaveable { mutableStateOf(false) }
    DfScreen {
        DfTopBar("My Creations") {
            DfIconButton(
                if (searching) DfIcons.Close else DfIcons.Explore,
                if (searching) "Close search" else "Search",
                onClick = {
                    if (searching) actions.onQuery { it.copy(text = "") }
                    searching = !searching
                },
            )
            SortMenu(state.query.sort) { sort -> actions.onQuery { it.copy(sort = sort) } }
        }
        if (searching) {
            DfSearchField(
                state.query.text,
                "Search creations…",
                { text -> actions.onQuery { it.copy(text = text) } },
                Modifier.padding(horizontal = 20.dp),
            )
        }
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (filter in CreationFilter.entries) {
                val label = when (filter) {
                    CreationFilter.ALL -> "All"
                    CreationFilter.RECENT -> "Recent"
                    CreationFilter.FAVORITES -> "Favorites"
                }
                DfChip(label, state.query.filter == filter, { actions.onQuery { it.copy(filter = filter) } })
            }
        }
        val projects = state.projects
        when {
            projects == null -> DfLoading()
            state.hasNone -> DfMessage(
                DfIcons.Pen,
                "Nothing here yet",
                text = "Turn a photo or a template into a drawing and it will be kept here.",
                actionLabel = "Create from Image",
                onAction = actions.onCreate,
            )
            projects.isEmpty() -> DfMessage(
                DfIcons.Explore,
                "No matching creations",
                text = if (state.query.filter == CreationFilter.FAVORITES) "Mark a drawing with the heart to find it here." else null,
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(projects, key = { it.id }) { CreationCard(it, actions) }
            }
        }
    }
}

@SuppressLint("ProduceStateDoesNotAssignValue") // Lint does not recognise the assignment below.
@Composable
private fun CreationCard(project: DrawingProject, actions: CreationsActions) {
    val drawing by produceState<ProcessedDrawing?>(null, project.id) { value = actions.loadDrawing(project.id) }
    DfCard(onClick = { actions.onOpen(project.id) }) {
        Column(Modifier.padding(8.dp)) {
            Box {
                DfPaper(drawing, Modifier.fillMaxWidth().aspectRatio(1.05f))
                if (project.isFavorite) {
                    Icon(
                        DfIcons.Heart,
                        "Favorite",
                        Modifier.align(Alignment.TopEnd).padding(8.dp).size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(project.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        formatDate(project.createdAtMillis),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                CreationMenu(
                    project = project,
                    onRename = { actions.onRename(project.id, it) },
                    onFavorite = { actions.onFavorite(project.id, it) },
                    onDelete = { actions.onDelete(project.id) },
                )
            }
        }
    }
}

@Composable
private fun SortMenu(selected: CreationSort, onSelect: (CreationSort) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        DfIconButton(DfIcons.Sort, "Sort", { open = true })
        DropdownMenu(open, onDismissRequest = { open = false }) {
            for (sort in CreationSort.entries) {
                val label = when (sort) {
                    CreationSort.NEWEST -> "Newest first"
                    CreationSort.OLDEST -> "Oldest first"
                    CreationSort.NAME -> "Name"
                }
                DropdownMenuItem(
                    text = { Text(label) },
                    trailingIcon = if (sort == selected) ({ Icon(DfIcons.Check, "Selected") }) else null,
                    onClick = { open = false; onSelect(sort) },
                )
            }
        }
    }
}

internal fun formatDate(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
