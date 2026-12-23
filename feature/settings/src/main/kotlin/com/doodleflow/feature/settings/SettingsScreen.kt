package com.doodleflow.feature.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfCard
import com.doodleflow.core.designsystem.component.DfConfirmDialog
import com.doodleflow.core.designsystem.component.DfNameDialog
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfSectionHeader
import com.doodleflow.core.designsystem.component.DfTokenBalance
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.theme.DfIcons
import com.doodleflow.core.model.ThemeMode

private enum class SettingsDialog { NAME, STORAGE, ABOUT }

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onTheme: (ThemeMode) -> Unit,
    onName: (String) -> Unit,
    onShareUsage: (Boolean) -> Unit,
    onDeleteAll: () -> Unit,
    onNotifications: () -> Unit,
    onPermissions: () -> Unit,
    onPremium: () -> Unit,
    onTokens: () -> Unit,
) {
    var dialog by rememberSaveable { mutableStateOf<SettingsDialog?>(null) }
    DfScreen {
        DfTopBar("Settings")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DfSectionHeader("Appearance")
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeCard("Light", DfIcons.Sun, state.settings.themeMode == ThemeMode.LIGHT, Modifier.weight(1f)) { onTheme(ThemeMode.LIGHT) }
                ThemeCard("Dark", DfIcons.Moon, state.settings.themeMode == ThemeMode.DARK, Modifier.weight(1f)) { onTheme(ThemeMode.DARK) }
                ThemeCard("System", DfIcons.Phone, state.settings.themeMode == ThemeMode.SYSTEM, Modifier.weight(1f)) { onTheme(ThemeMode.SYSTEM) }
            }
            DfCard(Modifier.padding(top = 12.dp)) {
                Column {
                    SettingRow(DfIcons.User, "Account", state.settings.displayName.ifEmpty { "Add your name" }) { dialog = SettingsDialog.NAME }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingRow(DfIcons.Bell, "Notifications", onClick = onNotifications)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingRow(DfIcons.Storage, "Storage", state.storage?.let { formatBytes(it.bytes) }) { dialog = SettingsDialog.STORAGE }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingRow(DfIcons.Shield, "Permissions", onClick = onPermissions)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (state.canShareUsage) {
                        ShareUsageRow(state.settings.shareUsage == true, onShareUsage)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    SettingRow(DfIcons.Info, "About DoodleFlow") { dialog = SettingsDialog.ABOUT }
                }
            }
            DfCard(Modifier.padding(top = 8.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Token Balance", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        DfTokenBalance(state.balance, large = true)
                    }
                    if (state.premium.isSold) {
                        DfButton(
                            if (state.premium.isActive) "Your Premium" else "Go Premium",
                            onPremium,
                            Modifier.fillMaxWidth(),
                            icon = DfIcons.Sparkles,
                        )
                        DfButton("View Tokens", onTokens, Modifier.fillMaxWidth(), style = DfButtonStyle.SECONDARY)
                    } else {
                        DfButton("View Tokens", onTokens, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
    val dismiss = { dialog = null }
    when (dialog) {
        SettingsDialog.NAME -> DfNameDialog("Your name", state.settings.displayName, onName, dismiss, allowBlank = true)
        SettingsDialog.STORAGE -> StorageDialog(state.storage, onDeleteAll, dismiss)
        SettingsDialog.ABOUT -> AboutDialog(dismiss)
        null -> Unit
    }
}

@Composable
private fun ThemeCard(label: String, icon: ImageVector, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) scheme.primary else scheme.outlineVariant, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = if (selected) scheme.primary else scheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (selected) scheme.primary else scheme.onSurface)
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (value != null) {
            Text(
                value,
                Modifier.widthIn(max = 150.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(DfIcons.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ShareUsageRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(DfIcons.Sparkles, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text("Share usage statistics", style = MaterialTheme.typography.titleSmall)
            Text(
                "Never your photos, drawings or name. Turning this off also deletes what was sent.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun StorageDialog(storage: StorageUsage?, onDeleteAll: () -> Unit, onDismiss: () -> Unit) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    if (confirming) {
        DfConfirmDialog(
            title = "Delete all drawings?",
            text = "Every drawing in My Creations is removed from this phone. This cannot be undone.",
            confirmLabel = "Delete all",
            onConfirm = onDeleteAll,
            onDismiss = onDismiss,
        )
        return
    }
    val count = storage?.drawings ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Storage") },
        text = {
            Text(
                if (count == 0) "You have no saved drawings."
                else "$count saved ${if (count == 1) "drawing uses" else "drawings use"} ${formatBytes(storage?.bytes ?: 0)} on this phone.",
            )
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
        dismissButton = if (count == 0) null else ({
            TextButton({ confirming = true }) { Text("Delete all", color = MaterialTheme.colorScheme.error) }
        }),
    )
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("DoodleFlow $version") },
        text = {
            Text(
                "Turn anything into art.\n\nPhotos are traced on this phone and are never uploaded.\n\n" +
                    "Icons by Lucide (ISC licence). Typeface Inter (SIL Open Font License).\n\n" +
                    "Many couple templates are adapted from OpenMoji, the open-source emoji and icon project (openmoji.org), " +
                    "CC BY-SA 4.0. Lettering is traced from Vazirmatn and Dancing Script (SIL Open Font License).",
            )
        },
        confirmButton = { TextButton(onDismiss) { Text("Close") } },
    )
}

internal fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}
