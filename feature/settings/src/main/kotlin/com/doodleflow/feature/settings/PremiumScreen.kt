package com.doodleflow.feature.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfCard
import com.doodleflow.core.designsystem.component.DfPremiumBadge
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.domain.access.PlanOffer
import com.doodleflow.core.domain.access.PremiumPlan
import java.text.DateFormat
import java.util.Date

@Composable
fun PremiumScreen(state: PremiumUiState, onSelect: (PremiumPlan) -> Unit, onBuy: () -> Unit, onRetry: () -> Unit, onBack: () -> Unit) {
    DfScreen {
        DfTopBar("Premium", onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Draw without limits.", style = MaterialTheme.typography.headlineLarge)
            DfCard {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Benefit("Unlimited drawings", "No tokens needed, for photos and templates")
                    Benefit("Ultra and Ultra Max quality", "Closer likeness and the finest detail")
                    Benefit("All Premium templates", "Every design with the Premium label")
                }
            }
            if (state.premium.isActive) {
                DfCard {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DfPremiumBadge()
                        Text("Premium is active. Thank you!", style = MaterialTheme.typography.titleMedium)
                        Text(
                            state.premium.endsAtMillis?.let { "Until ${DateFormat.getDateInstance(DateFormat.LONG).format(Date(it))}. It does not renew by itself." }
                                ?: "Without an end in this version.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                Plans(state, onSelect)
            }
        }
        if (!state.premium.isActive) Action(state, onBuy, onRetry)
    }
}

@Composable
private fun Benefit(title: String, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(DfIcons.Sparkles, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Plans(state: PremiumUiState, onSelect: (PremiumPlan) -> Unit) {
    if (!state.premium.isSold) {
        Text("Premium is not sold in this version.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    if (state.offers == null) {
        CircularProgressIndicator(Modifier.padding(24.dp))
        return
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (offer in state.offers) PlanRow(offer, offer.plan == state.selected) { onSelect(offer.plan) }
    }
}

@Composable
private fun PlanRow(offer: PlanOffer, selected: Boolean, onSelect: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            when (offer.plan) {
                PremiumPlan.MONTHLY -> "30 days"
                PremiumPlan.YEARLY -> "365 days"
            },
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(offer.price, style = MaterialTheme.typography.titleSmall, color = if (selected) scheme.primary else scheme.onSurface)
    }
}

@Composable
private fun Action(state: PremiumUiState, onBuy: () -> Unit, onRetry: () -> Unit) {
    if (!state.premium.isSold) return
    Column(Modifier.navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.error != null) {
            Text(state.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        if (state.offers?.isEmpty() == true) {
            DfButton("Try again", onRetry, Modifier.fillMaxWidth(), style = DfButtonStyle.SECONDARY)
        } else {
            DfButton(
                if (state.isBuying) "Waiting for Myket…" else "Get Premium",
                onBuy,
                Modifier.fillMaxWidth(),
                icon = DfIcons.Sparkles,
                enabled = state.offers != null && !state.isBuying,
            )
        }
        Text(
            "You pay once in Myket. Premium ends by itself and is never renewed without you.",
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
