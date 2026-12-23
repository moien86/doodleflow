package com.doodleflow.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.doodleflow.core.designsystem.component.AccessibilityDisclosure
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfCard
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.theme.DfIcons

@Composable
fun PermissionsScreen(
    accessibilityOn: Boolean,
    notificationsOn: Boolean,
    onBack: () -> Unit,
    onAccessibility: () -> Unit,
    onNotifications: () -> Unit,
) {
    DfScreen {
        DfTopBar("Permissions", onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Both are optional. Creating, saving and sharing drawings works without them.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PermissionCard(DfIcons.Hand, "Accessibility service", AccessibilityDisclosure.TEXT, accessibilityOn, onAccessibility)
            PermissionCard(
                DfIcons.Bell,
                "Notifications",
                "Tells you when a drawing on a canvas is finished. Nothing else is ever sent.",
                notificationsOn,
                onNotifications,
            )
        }
    }
}

@Composable
private fun PermissionCard(icon: ImageVector, title: String, text: String, isOn: Boolean, onOpen: () -> Unit) {
    DfCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.secondary)
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(
                    if (isOn) "On" else "Off",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isOn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            DfButton(if (isOn) "Manage" else "Turn on in Settings", onOpen, Modifier.fillMaxWidth(), DfButtonStyle.SECONDARY)
        }
    }
}
