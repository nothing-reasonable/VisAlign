package com.example.visalign.ui.screens

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.visalign.ProcessMode
import com.example.visalign.RepresentationType
import com.example.visalign.settings.AppSettings
import com.example.visalign.ui.theme.*

private fun compactFileName(name: String, maxLen: Int = 30): String {
    if (name.length <= maxLen) return name
    val dot = name.lastIndexOf('.')
    val ext = if (dot > 0 && dot < name.length - 1) name.substring(dot) else ""
    val headLen = (maxLen - ext.length - 1).coerceAtLeast(8)
    val head = name.take(headLen)
    return "$head…$ext"
}

// ─────────────────────────────────────────────────────────────────────────────
// Upload screen
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun UploadScreenContent(
    isProcessing: Boolean,
    selectedFileName: String?,
    selectedFileNames: List<String>,
    selectedRepType: RepresentationType?,
    processMode: ProcessMode?,
    settings: AppSettings = AppSettings(),
    onFileSelect: (Uri, String) -> Unit,
    onBatchFilesAdd: (List<Pair<Uri, String>>) -> Unit,
    onBatchFileRemove: (String) -> Unit,
    onRepTypeSelect: (RepresentationType) -> Unit,
    onProcessModeSelect: (ProcessMode) -> Unit,
    onProcess: () -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    val context = LocalContext.current

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val name = context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment ?: "Unknown File"
        onFileSelect(uri, name)
    }

    val multiFilePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        val pairs = uris.mapNotNull { uri ->
            val name = context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
                ?: uri.lastPathSegment ?: return@mapNotNull null
            Pair(uri, name)
        }
        if (pairs.isNotEmpty()) onBatchFilesAdd(pairs)
    }

    val hasFiles = when (processMode) {
        ProcessMode.BATCH -> selectedFileNames.isNotEmpty()
        else              -> selectedFileName != null
    }

    Column(
        modifier            = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        HeaderSectionContent(onOpenSettings = onOpenSettings)

        Column(
            modifier              = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement   = Arrangement.spacedBy(16.dp),
            horizontalAlignment   = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            ProcessModeToggleContent(selected = processMode, onSelect = onProcessModeSelect)

            if (processMode == ProcessMode.BATCH) {
                BatchUploadAreaContent(
                    selectedFileNames = selectedFileNames,
                    onAddFiles        = { multiFilePickerLauncher.launch("*/*") },
                    onRemoveFile      = onBatchFileRemove
                )
            } else {
                UploadAreaContent(
                    selectedFileName = selectedFileName,
                    onClick          = { filePickerLauncher.launch("*/*") }
                )
            }

            if (hasFiles) {
                RepresentationDropdownContent(selected = selectedRepType, onSelect = onRepTypeSelect)
            }

            if (hasFiles && selectedRepType != null) {
                ProcessingSectionContent(
                    fileName           = selectedFileName ?: "${selectedFileNames.size} files",
                    representationType = selectedRepType,
                    isBatch            = processMode == ProcessMode.BATCH,
                    fileCount          = selectedFileNames.size,
                    isProcessing       = isProcessing,
                    samplingCount      = settings.samplingCount,
                    modelName          = settings.selectedModel.displayName,
                    onClick            = onProcess
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        Text(
            text      = "Upload a point cloud file to begin processing",
            color     = Zinc600,
            fontSize  = 12.sp,
            modifier  = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Header
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun HeaderSectionContent(onOpenSettings: () -> Unit = {}) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier              = Modifier.fillMaxWidth().padding(top = 16.dp)
    ) {
        Box(
            modifier         = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp))
                .background(Brush.linearGradient(listOf(Cyan500, Blue600))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.GridView, null, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text("Axeon3D", color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
            Text("Bring Every 3D Model to its True North", color = Zinc500, fontSize = 10.sp)
        }
        // Settings gear icon
        IconButton(
            onClick  = onOpenSettings,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
        ) {
            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Upload area – singular
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun UploadAreaContent(selectedFileName: String?, onClick: () -> Unit) {
    val hasSel = selectedFileName != null
    Box(
        modifier = Modifier
            .fillMaxWidth().height(240.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (hasSel) Cyan500.copy(alpha = 0.05f) else MaterialTheme.colorScheme.surfaceVariant)
            .border(2.dp, if (hasSel) Cyan500 else MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                modifier = Modifier.size(64.dp).clip(CircleShape)
                    .background(if (hasSel) Cyan500.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, if (hasSel) Cyan500.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (hasSel) Icons.Default.FilePresent else Icons.Default.CloudUpload, null,
                    tint = if (hasSel) Cyan400 else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    selectedFileName?.let { compactFileName(it) } ?: "Upload Point Cloud",
                    color = if (hasSel) Cyan300 else MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.fillMaxWidth(0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Text(if (hasSel) "File selected" else "Click to browse", color = Zinc500, fontSize = 14.sp)
                if (!hasSel) {
                    Text("Supports .PLY, .PCD, .XYZ, .TXT, .OBJ, .PT", color = Zinc600, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Upload area – batch
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun BatchUploadAreaContent(
    selectedFileNames: List<String>,
    onAddFiles: () -> Unit,
    onRemoveFile: (String) -> Unit
) {
    val hasFiles = selectedFileNames.isNotEmpty()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (hasFiles) Cyan500.copy(alpha = 0.05f) else MaterialTheme.colorScheme.surfaceVariant)
            .border(2.dp, if (hasFiles) Cyan500 else MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Folder, null, tint = if (hasFiles) Cyan400 else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Text("Batch Files", color = if (hasFiles) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                if (hasFiles) {
                    Box(modifier = Modifier.clip(CircleShape).background(Cyan500.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("${selectedFileNames.size}", color = Cyan300, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Cyan500.copy(alpha = 0.15f))
                    .border(1.dp, Cyan500.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .clickable { onAddFiles() }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Add, null, tint = Cyan400, modifier = Modifier.size(14.dp))
                    Text("Add Files", color = Cyan400, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (!hasFiles) {
            Box(modifier = Modifier.fillMaxWidth().height(80.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.CloudUpload, null, tint = Zinc600, modifier = Modifier.size(28.dp))
                    Text("No files added yet", color = Zinc600, fontSize = 13.sp)
                    Text("Tap 'Add Files' to select multiple files", color = Zinc700, fontSize = 11.sp)
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                selectedFileNames.forEachIndexed { index, name ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment     = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            Box(modifier = Modifier.size(20.dp).clip(CircleShape).background(Cyan500.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                                Text("${index + 1}", color = Cyan400, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                            Text(name, color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Default.Close, "Remove", tint = Zinc600,
                            modifier = Modifier.size(16.dp).clickable { onRemoveFile(name) })
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Process mode toggle
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ProcessModeToggleContent(selected: ProcessMode?, onSelect: (ProcessMode) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("PROCESS MODE", color = Zinc500, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ProcessMode.entries.forEach { mode ->
                val isSel = selected == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isSel) Brush.linearGradient(listOf(Cyan500, Blue600))
                            else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .clickable { onSelect(mode) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            if (mode == ProcessMode.SINGULAR) Icons.AutoMirrored.Filled.InsertDriveFile else Icons.Default.FileCopy,
                            null, tint = if (isSel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp)
                        )
                        Text(mode.label, color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }
        if (selected != null) Text(selected.description, color = Zinc600, fontSize = 11.sp)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Representation type dropdown
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepresentationDropdownContent(selected: RepresentationType?, onSelect: (RepresentationType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value         = selected?.label ?: "",
            onValueChange = {},
            readOnly      = true,
            placeholder   = { Text("Select representation type", color = Zinc500, fontSize = 14.sp) },
            label         = { Text("3D Representation", fontSize = 12.sp) },
            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors        = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Cyan500, unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedLabelColor = Cyan400, unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedTrailingIconColor = Cyan400, unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.fillMaxWidth().menuAnchor()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
            RepresentationType.entries.forEach { type ->
                DropdownMenuItem(
                    text        = {
                        Column {
                            Text(type.label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
                            Text(type.description, color = Zinc400, fontSize = 12.sp)
                        }
                    },
                    onClick     = { onSelect(type); expanded = false },
                    leadingIcon = {
                        Icon(if (type == RepresentationType.MESH) Icons.Default.Layers else Icons.Default.BlurOn,
                            null, tint = if (selected == type) Cyan400 else Zinc400)
                    },
                    modifier = Modifier.background(if (selected == type) Cyan500.copy(alpha = 0.1f) else Color.Transparent)
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Processing configuration section
// ─────────────────────────────────────────────────────────────────────────────

@Composable
@Suppress("UNUSED_PARAMETER")
fun ProcessingSectionContent(
    fileName: String,
    representationType: RepresentationType,
    isBatch: Boolean,
    fileCount: Int,
    isProcessing: Boolean,
    samplingCount: Int = 2048,
    modelName: String = "EQR",
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, Cyan500.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Settings, null, tint = Cyan400, modifier = Modifier.size(16.dp))
            Text("Processing Configuration", color = Cyan400, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("File", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            Text(
                compactFileName(fileName, 20),
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.End
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Type", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(if (representationType == RepresentationType.MESH) Icons.Default.Layers else Icons.Default.BlurOn,
                    null, tint = Cyan400, modifier = Modifier.size(14.dp))
                Text(representationType.label, color = Cyan300, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        /*
        Text("PROCESSING PIPELINE", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)

        val steps = when (representationType) {
            RepresentationType.MESH -> listOf(
                "1" to "Parse .OBJ / .PLY — extract vertices & face indices",
                "2" to "Sample ${if (isBatch) "N×" else ""}$samplingCount pts from faces (area-weighted)",
                "3" to "Centre — subtract mean(xyz) per cloud",
                "4" to "Normalise — divide by max distance from centroid",
                "5" to "Canonicalize via $modelName (SO(3)-equivariant)",
                "6" to "Return canonical pose + R ∈ SO(3)"
            )
            RepresentationType.GAUSSIAN_SPLATTING -> listOf(
                "1" to "Parse .PLY / .PT — extract Gaussian centres (xyz)",
                "2" to "Subsample ${if (isBatch) "N×" else ""}$samplingCount Gaussian centres",
                "3" to "Centre — subtract mean(xyz) per cloud",
                "4" to "Normalise — divide by max distance from centroid",
                "5" to "Canonicalize splat centres via $modelName",
                "6" to "Apply R to full Gaussian params (pos, cov, sh)"
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            steps.forEach { (step, desc) ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    val done = step.toIntOrNull()?.let { it <= 6 } == true
                    Box(modifier = Modifier.size(18.dp).clip(CircleShape)
                        .background(if (done) Cyan500.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center) {
                        Text(step, color = if (done) Cyan400 else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                    }
                    Text(desc, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                }
            }
            if (isBatch) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 4.dp))
                Text("// Batch: $fileCount file${if (fileCount == 1) "" else "s"} will be processed in sequence",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        */

        ProcessButtonContent(isProcessing = isProcessing, isBatch = isBatch, onClick = onClick)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Process button with glow animation
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun ProcessButtonContent(isProcessing: Boolean, isBatch: Boolean = false, onClick: () -> Unit) {
    val infiniteTransition = rememberInfiniteTransition(label = "GlowTransition")
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue  = 0.4f,
        targetValue   = 0.7f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
        label         = "GlowAlpha"
    )

    Box(
        modifier         = Modifier.fillMaxWidth().height(56.dp).clickable(enabled = !isProcessing) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.fillMaxSize().blur(12.dp)
                .background(Brush.linearGradient(listOf(Cyan500, Blue600, Cyan500)), RoundedCornerShape(12.dp))
                .padding(horizontal = 4.dp)
                .alpha(glowAlpha)
        )
        Box(
            modifier         = Modifier.fillMaxSize()
                .background(Brush.linearGradient(listOf(Color(0xFF0891B2), Color(0xFF2563EB), Color(0xFF0891B2))), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isProcessing) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                    Text("Processing...", color = Color.White, fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(Icons.Default.Memory, null, tint = Color.White)
                    Text(if (isBatch) "Process Batch" else "Process Point Cloud",
                        color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
