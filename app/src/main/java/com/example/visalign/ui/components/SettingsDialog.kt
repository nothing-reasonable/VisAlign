/**
 * SettingsDialog.kt — Full-screen settings dialog for the VisAlign app.
 *
 * Sections:
 *   • Appearance  — dark / light mode toggle
 *   • Point Cloud — sampling count slider (512–4096)
 *   • Visualization — point radius slider (1.0–8.0) with live preview dot
 *   • Model — radio selector for canonicalization model variant
 *   • Reset to Defaults button
 */
package com.example.visalign.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.visalign.settings.AppSettings
import com.example.visalign.settings.ModelOption
import com.example.visalign.ui.theme.*
import kotlin.math.roundToInt

// ─────────────────────────────────────────────────────────────────────────────
// Top-level dialog
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun SettingsDialog(
    settings: AppSettings,
    onUpdateSettings: (AppSettings.() -> AppSettings) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    // Use the current theme colors
    val bg = MaterialTheme.colorScheme.surface
    val onBg = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(bg)
                    .border(1.dp, accent.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // ── Header ───────────────────────────────────────────────
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Settings, null, tint = accent, modifier = Modifier.size(22.dp))
                        Text("Settings", color = onBg, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, "Close", tint = muted)
                    }
                }

                HorizontalDivider(color = accent.copy(alpha = 0.15f))

                // ── Appearance ────────────────────────────────────────────
                SettingsSectionHeader("Appearance", Icons.Default.Palette)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Dark Mode", color = onBg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (settings.isDarkMode) "Using dark theme" else "Using light theme",
                            color = muted, fontSize = 12.sp
                        )
                    }
                    Switch(
                        checked = settings.isDarkMode,
                        onCheckedChange = { dark ->
                            onUpdateSettings { copy(isDarkMode = dark) }
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = accent,
                            checkedTrackColor = accent.copy(alpha = 0.3f)
                        )
                    )
                }

                HorizontalDivider(color = accent.copy(alpha = 0.15f))

                // ── Point Cloud Sampling ─────────────────────────────────
                SettingsSectionHeader("Point Cloud", Icons.Default.ScatterPlot)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Sampling Count", color = onBg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${settings.samplingCount} pts",
                            color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        "Number of points sampled from the input mesh. Higher = more detail, slower.",
                        color = muted, fontSize = 11.sp
                    )
                    Slider(
                        value = settings.samplingCount.toFloat(),
                        onValueChange = { v ->
                            // Snap to nearest step
                            val snapped = (v / AppSettings.SAMPLING_STEP).roundToInt() * AppSettings.SAMPLING_STEP
                            onUpdateSettings { copy(samplingCount = snapped.coerceIn(AppSettings.MIN_SAMPLING, AppSettings.MAX_SAMPLING)) }
                        },
                        valueRange = AppSettings.MIN_SAMPLING.toFloat()..AppSettings.MAX_SAMPLING.toFloat(),
                        steps = ((AppSettings.MAX_SAMPLING - AppSettings.MIN_SAMPLING) / AppSettings.SAMPLING_STEP) - 1,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent
                        )
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${AppSettings.MIN_SAMPLING}", color = muted, fontSize = 10.sp)
                        Text("${AppSettings.MAX_SAMPLING}", color = muted, fontSize = 10.sp)
                    }
                }

                HorizontalDivider(color = accent.copy(alpha = 0.15f))

                // ── Visualization — Point Radius ─────────────────────────
                SettingsSectionHeader("Visualization", Icons.Default.Visibility)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Point Radius", color = onBg, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Live preview dot at current radius
                            Box(
                                modifier = Modifier
                                    .size(settings.pointRadius.dp * 2)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                            Text(
                                "%.1f".format(settings.pointRadius),
                                color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        "Size of each point in the 3D viewer. Larger = easier to see, but less detail.",
                        color = muted, fontSize = 11.sp
                    )
                    Slider(
                        value = settings.pointRadius,
                        onValueChange = { v ->
                            val snapped = (v / AppSettings.RADIUS_STEP).roundToInt() * AppSettings.RADIUS_STEP
                            onUpdateSettings { copy(pointRadius = snapped.coerceIn(AppSettings.MIN_RADIUS, AppSettings.MAX_RADIUS)) }
                        },
                        valueRange = AppSettings.MIN_RADIUS..AppSettings.MAX_RADIUS,
                        steps = ((AppSettings.MAX_RADIUS - AppSettings.MIN_RADIUS) / AppSettings.RADIUS_STEP).toInt() - 1,
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent
                        )
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${AppSettings.MIN_RADIUS}", color = muted, fontSize = 10.sp)
                        Text("${AppSettings.MAX_RADIUS}", color = muted, fontSize = 10.sp)
                    }
                }

                HorizontalDivider(color = accent.copy(alpha = 0.15f))

                // ── Model Selection ──────────────────────────────────────
                SettingsSectionHeader("Canonicalization Model", Icons.Default.Memory)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModelOption.entries.forEach { option ->
                        val isSelected = settings.selectedModel == option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) accent.copy(alpha = 0.12f) else Color.Transparent
                                )
                                .border(
                                    1.dp,
                                    if (isSelected) accent.copy(alpha = 0.5f) else muted.copy(alpha = 0.2f),
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onUpdateSettings { copy(selectedModel = option) } }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = { onUpdateSettings { copy(selectedModel = option) } },
                                colors = RadioButtonDefaults.colors(selectedColor = accent)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    option.displayName,
                                    color = if (isSelected) accent else onBg,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(option.description, color = muted, fontSize = 11.sp)
                            }
                        }
                    }
                }

                HorizontalDivider(color = accent.copy(alpha = 0.15f))

                // ── Reset Button ─────────────────────────────────────────
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = muted),
                    border = BorderStroke(1.dp, muted.copy(alpha = 0.3f))
                ) {
                    Icon(Icons.Default.RestartAlt, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reset to Defaults", fontSize = 13.sp)
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Reusable section header
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SettingsSectionHeader(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
        Text(
            title.uppercase(),
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
    }
}
