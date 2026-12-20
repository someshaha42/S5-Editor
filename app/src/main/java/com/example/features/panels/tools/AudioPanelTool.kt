package com.example.features.panels.tools

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalS5Palette
import com.example.ui.theme.S5Red

/**
 * Dedicated Audio Option Panel tool.
 */
@Composable
fun AudioPanelBody(
    onAddAudio: (String, String?) -> Unit,
    onExtractAudio: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenAudioFx: () -> Unit
) {
    val palette = LocalS5Palette.current
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "ImportedAudio.mp3"
            onAddAudio(name, uri.toString())
        }
    }
    var search by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            singleLine = true,
            placeholder = { Text("Search audio...") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = false,
                onClick = { filePicker.launch(arrayOf("audio/*")) },
                label = { Text("+ From File") },
                leadingIcon = { Icon(Icons.Rounded.MusicNote, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = onExtractAudio,
                label = { Text("Extract") },
                leadingIcon = { Icon(Icons.Rounded.Videocam, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = onOpenEq,
                label = { Text("EQ") },
                leadingIcon = { Icon(Icons.Rounded.Equalizer, null, Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = onOpenAudioFx,
                label = { Text("Fx") },
                leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(16.dp)) }
            )
        }
        val builtInSfx = listOf(
            "Whoosh Transition SFX",
            "Cinematic Riser Hit",
            "Soft Click UI",
            "Ambient Warm Pad"
        ).filter { it.contains(search, ignoreCase = true) }

        builtInSfx.forEach { title ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.cardSurface)
                    .clickable { onAddAudio("$title.wav", null) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Rounded.MusicNote, null, tint = S5Red)
                    Text(title, color = palette.textPrimary, fontWeight = FontWeight.Medium)
                }
                Text("Add", color = S5Red, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}
