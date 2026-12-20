package com.example.features.editor.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.CanvasBackgroundMode
import com.example.core.model.CanvasBackgroundSettings
import com.example.core.model.ExportResolution
import com.example.ui.theme.InterFont
import com.example.ui.theme.JetBrainsMonoFont
import com.example.ui.theme.LocalS5Palette

/**
 * Dedicated Export / Save dialog overlay tool.
 */
@Composable
fun ExportPopupOverlay(
    selectedResolution: ExportResolution,
    canvasBackground: CanvasBackgroundSettings,
    onSelectResolution: (ExportResolution) -> Unit,
    isExporting: Boolean,
    progress: Float,
    message: String?,
    onRunExport: (String, Int, String, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalS5Palette.current
    var fpsIdx by remember { mutableIntStateOf(1) } // 50fps
    var quality by remember { mutableFloatStateOf(0.55f) }
    var exportMode by remember { mutableStateOf("Video") }

    val resolutions = ExportResolution.entries
    val fpsList = listOf(60, 50, 30)
    val bitrateMbps = (4f + quality * 24f) * selectedResolution.bitrateScale
    val estMb = bitrateMbps * 0.52f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.scrim)
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(palette.cardSurface)
                .border(1.dp, palette.borderSubtle, RoundedCornerShape(20.dp))
                .clickable(enabled = false) {}
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Save",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Resolution", color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    resolutions.forEach { res ->
                        val sel = res == selectedResolution
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) palette.textPrimary else palette.cardElevated)
                                .clickable { onSelectResolution(res) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = res.label,
                                color = if (sel) palette.onPrimaryAction else palette.textPrimary,
                                fontFamily = JetBrainsMonoFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Frame Rate", color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    fpsList.forEachIndexed { i, fps ->
                        val sel = fpsIdx == i
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) palette.textPrimary else palette.cardElevated)
                                .clickable { fpsIdx = i }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("$fps", color = if (sel) palette.onPrimaryAction else palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            Column {
                Slider(
                    value = quality,
                    onValueChange = { quality = it },
                    colors = SliderDefaults.colors(
                        thumbColor = palette.textPrimary,
                        activeTrackColor = palette.textPrimary,
                        inactiveTrackColor = palette.borderSubtle
                    )
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Low", color = palette.textMuted, fontSize = 12.sp)
                    Text("High", color = palette.textMuted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Bitrate: ${"%.2f".format(bitrateMbps)}Mbps",
                    color = palette.textPrimary,
                    fontFamily = JetBrainsMonoFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "about ${"%.1f".format(estMb)} MB",
                    color = palette.textMuted,
                    fontSize = 11.sp
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Video", "Audio MP3", "Frame PNG").forEach { mode ->
                    val sel = exportMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (sel) palette.textPrimary else palette.cardElevated)
                            .clickable { exportMode = mode }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            mode,
                            color = if (sel) palette.onPrimaryAction else palette.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (isExporting || message != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = palette.effectAccent,
                    trackColor = palette.cardElevated,
                    modifier = Modifier.fillMaxWidth()
                )
                message?.let {
                    Text(it, color = palette.effectAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            if (canvasBackground.mode == CanvasBackgroundMode.CHECKERBOARD && exportMode != "Audio MP3") {
                val bgNote = if (exportMode == "Frame PNG") {
                    "Checkerboard exports as Transparent (Alpha) in PNG"
                } else {
                    "Checkerboard exports as Black background in MP4"
                }
                Text(
                    text = bgNote,
                    color = palette.textSecondary,
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("export_bg_note")
                )
            }

            Button(
                onClick = { onRunExport(selectedResolution.label, fpsList[fpsIdx], exportMode, estMb) },
                enabled = !isExporting,
                colors = ButtonDefaults.buttonColors(containerColor = palette.textPrimary, contentColor = palette.onPrimaryAction),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text(if (isExporting) "Saving..." else "Save as $exportMode", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
