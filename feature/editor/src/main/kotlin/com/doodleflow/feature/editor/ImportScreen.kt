package com.doodleflow.feature.editor

import android.content.ActivityNotFoundException
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.doodleflow.core.common.file.ExchangeFiles
import com.doodleflow.core.designsystem.component.DfButton
import com.doodleflow.core.designsystem.component.DfButtonStyle
import com.doodleflow.core.designsystem.component.DfIconButton
import com.doodleflow.core.designsystem.component.DfScreen
import com.doodleflow.core.designsystem.component.DfTopBar
import com.doodleflow.core.designsystem.theme.DfIcons

/** Picks the photo to draw. Uses the system photo picker and camera app, so no permission is needed. */
@Composable
fun ImportScreen(onBack: () -> Unit, onContinue: (imageUri: String) -> Unit) {
    var imageUri by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraUri by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) imageUri = uri.toString()
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        if (taken) imageUri = cameraUri
    }
    ImportContent(
        imageUri = imageUri,
        onBack = onBack,
        onPick = {
            gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        onTakePhoto = {
            val file = ExchangeFiles.create(context, "camera", "photo-${System.currentTimeMillis()}.jpg")
            val uri: Uri = ExchangeFiles.uriFor(context, file)
            // The previous shot, if any, was just replaced on disk.
            if (imageUri == cameraUri) imageUri = null
            cameraUri = uri.toString()
            try {
                camera.launch(uri)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, "No camera app found", Toast.LENGTH_SHORT).show()
            }
        },
        onClear = { imageUri = null },
        onContinue = onContinue,
    )
}

@Composable
fun ImportContent(
    imageUri: String?,
    onBack: () -> Unit,
    onPick: () -> Unit,
    onTakePhoto: () -> Unit,
    onClear: () -> Unit,
    onContinue: (String) -> Unit,
) {
    DfScreen {
        DfTopBar("Import Image", onBack = onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (imageUri == null) {
                PickerBox(onPick, onTakePhoto)
                Text(
                    "Supported formats: JPG, PNG, WEBP",
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "Tip: photos with a clear subject and a plain background give the cleanest drawings. " +
                        "Your picture never leaves this phone.",
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            } else {
                Box {
                    AsyncImage(
                        model = imageUri,
                        contentDescription = "Chosen photo",
                        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 460.dp).clip(RoundedCornerShape(20.dp)),
                        contentScale = ContentScale.Crop,
                    )
                    DfIconButton(
                        DfIcons.Close,
                        "Remove photo",
                        onClear,
                        Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape),
                        tint = Color.White,
                    )
                }
                DfButton("Choose another photo", onPick, Modifier.fillMaxWidth(), DfButtonStyle.TEXT)
            }
        }
        if (imageUri != null) {
            DfButton("Continue", { onContinue(imageUri) }, Modifier.fillMaxWidth().padding(20.dp))
        }
    }
}

@Composable
private fun PickerBox(onPick: () -> Unit, onTakePhoto: () -> Unit) {
    val outline = MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
    val fill = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val corner = CornerRadius(24.dp.toPx())
                drawRoundRect(fill, cornerRadius = corner)
                val dash = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))
                drawRoundRect(outline, cornerRadius = corner, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
            }
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(DfIcons.ImagePlus, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.secondary)
        Text("Select an Image", style = MaterialTheme.typography.titleLarge)
        Text(
            "Choose a photo from your gallery or take a new one",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.size(6.dp))
        DfButton("Choose from Gallery", onPick, Modifier.fillMaxWidth(), icon = DfIcons.Image)
        DfButton("Take a Photo", onTakePhoto, Modifier.fillMaxWidth(), DfButtonStyle.TEXT)
    }
}
