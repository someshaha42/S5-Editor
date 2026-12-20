package com.example.features.panels.tools

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.GlossyRedPillButton
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Media Import Option Panel tool.
 */
@Composable
fun MediaPanelBody(
    onAddMediaUri: (Uri?, Boolean, String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalS5Palette.current
    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        uris.forEachIndexed { idx, uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val pathLower = uri.toString().lowercase()
            val isVideo = mime.startsWith("video/") ||
                pathLower.contains("/video/") ||
                pathLower.endsWith(".mp4") ||
                pathLower.endsWith(".mov") ||
                pathLower.endsWith(".mkv") ||
                pathLower.endsWith(".webm") ||
                pathLower.endsWith(".3gp")
            val name = if (isVideo) "Video_${idx + 1}.mp4" else "Photo_${idx + 1}.jpg"
            onAddMediaUri(uri, isVideo, name, false)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.PhotoLibrary,
            contentDescription = null,
            tint = palette.textPrimary,
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Import photos or videos from Gallery",
            color = palette.textSecondary,
            fontSize = 14.sp
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlossyRedPillButton(
                text = "Open Gallery",
                icon = Icons.Rounded.PhotoLibrary,
                height = 44.dp,
                onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                },
                modifier = Modifier.testTag("media_open_gallery_button")
            )
            OutlinedButton(
                onClick = { onAddMediaUri(null, false, "GoldenValley.jpg", true) }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = palette.textPrimary)
                Spacer(Modifier.width(4.dp))
                Text("Sample Clip", color = palette.textPrimary)
            }
        }
    }
}
