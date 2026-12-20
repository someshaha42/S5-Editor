package com.example.features.panels.tools

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Voiceover Recording (Rec) Option Panel tool.
 */
@Composable
fun RecPanelBody(
    onRecordedAudio: (String) -> Unit
) {
    val context = LocalContext.current
    val palette = LocalS5Palette.current
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var isRecording by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) isRecording = true
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(if (isRecording) palette.effectAccent else palette.cardElevated)
                .border(2.dp, if (isRecording) palette.effectAccent else palette.textPrimary, CircleShape)
                .clickable {
                    if (!hasMicPermission) {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else if (isRecording) {
                        isRecording = false
                        onRecordedAudio("Voiceover_${System.currentTimeMillis() % 10000}.m4a")
                    } else {
                        isRecording = true
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "Record voiceover",
                tint = if (isRecording) palette.onPrimaryAction else palette.textPrimary,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = when {
                isRecording -> "Recording... tap to stop & add layer"
                !hasMicPermission -> "Tap mic to grant audio permission"
                else -> "Tap mic to record voiceover"
            },
            color = palette.textSecondary,
            fontSize = 13.sp
        )
    }
}
