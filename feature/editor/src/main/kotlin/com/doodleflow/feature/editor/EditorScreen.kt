package com.doodleflow.feature.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfChip
import com.doodleflow.core.designsystem.component.DfDetailBars
import com.doodleflow.core.designsystem.component.DfDrawing
import com.doodleflow.core.designsystem.component.DfPaper
import com.doodleflow.core.designsystem.component.DfPremiumBadge
import com.doodleflow.core.designsystem.component.DfTokenAmount
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.component.label
import com.doodleflow.core.designsystem.component.paperFor
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.designsystem.theme.DoodleFlowTheme
import com.doodleflow.core.designsystem.theme.dfColors
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.domain.usecase.DrawingSource
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.DrawingQuality
import com.doodleflow.core.model.DrawingSpeed
import com.doodleflow.core.model.DrawingStyle

private enum class EditorTab(val label: String) { STYLE("Style"), QUALITY("Quality"), COMPLEXITY("Complexity"), SETTINGS("Settings") }

/** Expects to be shown inside a dark theme. */
@Composable
fun EditorScreen(
    state: EditorUiState,
    darkPanel: Boolean,
    onBack: () -> Unit,
    onStyle: (DrawingStyle) -> Unit,
    onComplexity: (DrawingComplexity) -> Unit,
    onQuality: (DrawingQuality) -> Unit,
    onInvert: (Boolean) -> Unit,
    onSpeed: (DrawingSpeed) -> Unit,
    onGenerate: () -> Unit,
    onPremium: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(EditorTab.STYLE) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        DfTopBar("Editor", onBack = onBack)
        Preview(state, Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        DoodleFlowTheme(darkPanel) {
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    // Only photos are traced; a template already is a drawing.
                    Tabs(EditorTab.entries.filter { it != EditorTab.QUALITY || state.source is DrawingSource.Image }, tab) { tab = it }
                    Box(Modifier.fillMaxWidth().height(168.dp).verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                        when (tab) {
                            EditorTab.STYLE -> StyleTab(state, onStyle)
                            EditorTab.QUALITY -> QualityTab(state, onQuality)
                            EditorTab.COMPLEXITY -> ComplexityTab(state, onComplexity)
                            EditorTab.SETTINGS -> SettingsTab(state, onInvert, onSpeed)
                        }
                    }
                    // Tokens cannot buy what is locked.
                    if (!state.isLocked) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.medium)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Estimated Cost", style = MaterialTheme.typography.titleSmall)
                            DfTokenAmount(state.cost)
                        }
                    }
                    DfButton(
                        if (state.isLocked) "Unlock with Premium" else "Generate Drawing",
                        if (state.isLocked) onPremium else onGenerate,
                        Modifier.fillMaxWidth().padding(top = 12.dp),
                        icon = DfIcons.Sparkles,
                        enabled = state.canGenerate,
                    )
                }
            }
        }
    }
}

@Composable
private fun Preview(state: EditorUiState, modifier: Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(24.dp)).background(paperFor(state.preview)),
        contentAlignment = Alignment.Center,
    ) {
        state.preview?.let { DfDrawing(it, Modifier.fillMaxSize().padding(20.dp), "Preview of the drawing") }
        if (state.error != null) {
            Text(
                state.error,
                Modifier.padding(32.dp),
                // The paper stays light in the dark theme.
                color = InkOnPaper,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        if (state.isRendering) LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth())
    }
}

private val InkOnPaper = Color(0xFF1B1730)

@Composable
private fun Tabs(tabs: List<EditorTab>, selected: EditorTab, onSelect: (EditorTab) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        for (tab in tabs) {
            val isSelected = tab == selected
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(MaterialTheme.shapes.small)
                    .selectable(isSelected, role = Role.Tab) { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    tab.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth(0.5f)
                        .height(2.dp)
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                            RoundedCornerShape(1.dp),
                        ),
                )
            }
        }
    }
}

@Composable
private fun StyleTab(state: EditorUiState, onStyle: (DrawingStyle) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (style in DrawingStyle.entries) {
            val selected = style == state.style
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .selectable(selected, role = Role.RadioButton) { onStyle(style) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val border = if (selected) {
                    BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                }
                DfPaper(
                    state.styleThumbnails[style],
                    Modifier.fillMaxWidth().aspectRatio(0.85f).border(border, RoundedCornerShape(12.dp)),
                )
                Text(
                    style.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun QualityTab(state: EditorUiState, onQuality: (DrawingQuality) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (quality in DrawingQuality.entries) {
            ChoiceRow(quality == state.quality, { onQuality(quality) }) {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(quality.label, style = MaterialTheme.typography.titleSmall)
                    Text(
                        when (quality) {
                            DrawingQuality.MAX -> "Clean lines, ready quickly"
                            DrawingQuality.ULTRA -> "More detail and a closer likeness"
                            DrawingQuality.ULTRA_MAX -> "Pure black and white, finest detail, takes the longest"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!state.premium.opens(quality)) DfPremiumBadge()
                DfDetailBars(quality.ordinal + 2)
            }
        }
    }
}

@Composable
private fun ComplexityTab(state: EditorUiState, onComplexity: (DrawingComplexity) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (complexity in state.complexities) {
            ChoiceRow(complexity == state.complexity, { onComplexity(complexity) }) {
                DfDetailBars(complexity.ordinal + 1)
                Text(complexity.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                DfTokenAmount(TokenPricing.costFor(complexity))
            }
        }
    }
}

@Composable
private fun ChoiceRow(selected: Boolean, onSelect: () -> Unit, content: @Composable RowScope.() -> Unit) {
    val shape = MaterialTheme.shapes.small
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(shape)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape,
            )
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun SettingsTab(state: EditorUiState, onInvert: (Boolean) -> Unit, onSpeed: (DrawingSpeed) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Drawing speed on canvas", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (speed in DrawingSpeed.entries) DfChip(speed.label, speed == state.speed, { onSpeed(speed) })
        }
        if (state.source is DrawingSource.Image) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(state.invert, role = Role.Switch, onValueChange = onInvert),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Photo has a dark background", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Shades the bright parts instead of the dark ones",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(state.invert, onCheckedChange = null)
            }
        }
    }
}
