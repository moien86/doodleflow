package com.doodleflow.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfCard
import com.doodleflow.core.designsystem.component.DfDetailBars
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfSectionHeader
import com.doodleflow.core.designsystem.component.DfTokenAmount
import com.doodleflow.core.designsystem.component.DfTokenBalance
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.component.label
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.domain.access.Premium
import com.doodleflow.core.domain.pricing.TokenPricing
import com.doodleflow.core.model.DrawingComplexity
import com.doodleflow.core.model.TokenTransaction
import com.doodleflow.core.model.TokenTransactionType
import java.text.DateFormat
import java.util.Date

@Composable
fun TokensScreen(
    balance: Int?,
    transactions: List<TokenTransaction>?,
    premium: Premium,
    onPremium: () -> Unit,
    onBack: () -> Unit,
) {
    DfScreen {
        DfTopBar("Tokens", onBack = onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                DfCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Your balance", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            DfTokenBalance(balance, large = true)
                        }
                        Text(
                            when {
                                premium.isActive -> "Unlimited. Draw as much as you like."
                                premium.isSold -> "With Premium you draw without tokens."
                                else -> "Token packs are not available in this version yet."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (premium.isSold && !premium.isActive) {
                            DfButton("Go Premium", onPremium, Modifier.fillMaxWidth(), icon = DfIcons.Sparkles)
                        }
                    }
                }
            }
            item {
                DfSectionHeader("What a drawing costs")
                DfCard {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        for (complexity in DrawingComplexity.entries) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 44.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DfDetailBars(complexity.ordinal + 1)
                                Text(complexity.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                DfTokenAmount(TokenPricing.costFor(complexity))
                            }
                        }
                    }
                }
                Text(
                    "Previews, saving, sharing and drawing a finished creation on a canvas are free. " +
                        "If a drawing fails or you cancel it, its tokens come back.",
                    Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!transactions.isNullOrEmpty()) {
                item { DfSectionHeader("History") }
                items(transactions, key = { it.id }) { TransactionRow(it) }
            }
        }
    }
}

@Composable
private fun TransactionRow(transaction: TokenTransaction) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                when (transaction.type) {
                    TokenTransactionType.GRANT -> "Welcome tokens"
                    TokenTransactionType.TOP_UP -> "Tokens added"
                    TokenTransactionType.RESERVE -> "Drawing"
                    TokenTransactionType.RELEASE -> "Returned: drawing not finished"
                },
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(transaction.timestampMillis)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            if (transaction.deltaAvailable > 0) "+${transaction.deltaAvailable}" else "−${-transaction.deltaAvailable}",
            style = MaterialTheme.typography.titleSmall,
            color = if (transaction.deltaAvailable > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
