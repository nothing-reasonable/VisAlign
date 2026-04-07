package com.example.visalign

import android.os.Bundle
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.visalign.processing.PointCloudViewModel
import com.example.visalign.processing.ProcessingState
import com.example.visalign.settings.AppSettings
import com.example.visalign.ui.components.SettingsDialog
import com.example.visalign.ui.screens.ResultsScreenContent
import com.example.visalign.ui.screens.UploadScreenContent
import com.example.visalign.ui.theme.*

// ─────────────────────────────────────────────────────────────────────────────
// Domain enums
// ─────────────────────────────────────────────────────────────────────────────

enum class RepresentationType(val label: String, val description: String) {
    MESH("Mesh", "Triangulated surface mesh"),
    GAUSSIAN_SPLATTING("3DGS", "3D Gaussian Splatting")
}

enum class ProcessMode(val label: String, val description: String) {
    SINGULAR("Singular", "Process a single file"),
    BATCH("Batch", "Process multiple files at once")
}

// ─────────────────────────────────────────────────────────────────────────────
// Entry point
// ─────────────────────────────────────────────────────────────────────────────

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: PointCloudViewModel = viewModel()
            val settings by viewModel.settingsStore.settings.collectAsState()

            VisAlignTheme(isDarkMode = settings.isDarkMode) {
                MainScreenContent(viewModel = viewModel, settings = settings)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Root composable — owns shared UI state and handles navigation
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun MainScreenContent(
    viewModel: PointCloudViewModel = viewModel(),
    settings: AppSettings = AppSettings()
) {
    val processingState by viewModel.state.collectAsState()
    val canonicalizingIndices by viewModel.canonicalizingIndices.collectAsState()

    // Derive display flags from ViewModel state
    val isProcessing    = processingState is ProcessingState.Loading
    val isProcessed     = processingState is ProcessingState.Success
    val processedClouds = (processingState as? ProcessingState.Success)?.clouds ?: emptyList()
    val errorMessage    = (processingState as? ProcessingState.Error)?.message

    // Display-only state for filenames / URIs
    var selectedFileName    by remember { mutableStateOf<String?>(null) }
    var selectedUri         by remember { mutableStateOf<Uri?>(null) }
    var selectedFileNames   by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedUriPairs    by remember { mutableStateOf<List<Pair<Uri, String>>>(emptyList()) }
    var selectedRepType     by remember { mutableStateOf<RepresentationType?>(null) }
    var processMode         by remember { mutableStateOf<ProcessMode?>(null) }

    // Settings dialog visibility
    var showSettings by remember { mutableStateOf(false) }

    // Theme-aware surface colours
    val surfaceColor = MaterialTheme.colorScheme.background
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant

    Surface(modifier = Modifier.fillMaxSize(), color = surfaceColor) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(surfaceColor, surfaceVariant, surfaceColor)))
                .safeDrawingPadding()
        ) {
            AnimatedContent(
                targetState  = isProcessed,
                transitionSpec = {
                    fadeIn(tween(500)) togetherWith fadeOut(tween(500))
                },
                label = "ScreenTransition"
            ) { processed ->
                if (!processed) {
                    UploadScreenContent(
                        isProcessing        = isProcessing,
                        selectedFileName    = selectedFileName,
                        selectedFileNames   = selectedFileNames,
                        selectedRepType     = selectedRepType,
                        processMode         = processMode,
                        settings            = settings,
                        onFileSelect        = { uri, name ->
                            selectedUri      = uri
                            selectedFileName = name
                        },
                        onBatchFilesAdd     = { pairs ->
                            val existing = selectedUriPairs.map { it.second }.toSet()
                            val newPairs = pairs.filter { it.second !in existing }
                            selectedUriPairs  = selectedUriPairs + newPairs
                            selectedFileNames = selectedUriPairs.map { it.second }
                        },
                        onBatchFileRemove   = { name ->
                            selectedUriPairs  = selectedUriPairs.filter { it.second != name }
                            selectedFileNames = selectedUriPairs.map { it.second }
                        },
                        onRepTypeSelect     = { selectedRepType = it },
                        onProcessModeSelect = { processMode = it },
                        onProcess           = {
                            val urisToProcess = when (processMode) {
                                ProcessMode.BATCH -> selectedUriPairs
                                else -> selectedUri?.let { listOf(it to (selectedFileName ?: "file")) }
                                        ?: emptyList()
                            }
                            if (urisToProcess.isNotEmpty()) viewModel.process(urisToProcess)
                        },
                        onOpenSettings      = { showSettings = true }
                    )
                } else {
                    ResultsScreenContent(
                        fileName              = selectedFileName ?: "Unknown File",
                        fileNames             = if (processMode == ProcessMode.BATCH) selectedFileNames
                                               else listOf(selectedFileName ?: "Unknown File"),
                        isBatch               = processMode == ProcessMode.BATCH,
                        processedClouds       = processedClouds,
                        pointRadius           = settings.pointRadius,
                        canonicalizingIndices = canonicalizingIndices,
                        onCanonicalize        = { rotatedPoints, inputRotation, idx ->
                            viewModel.canonicalize(rotatedPoints, idx, inputRotation)
                        },
                        onCanonicalizeAll     = { viewModel.canonicalizeAll() },
                        onBack                = {
                            viewModel.reset()
                            selectedFileName  = null
                            selectedUri       = null
                            selectedFileNames = emptyList()
                            selectedUriPairs  = emptyList()
                            selectedRepType   = null
                            processMode       = null
                        }
                    )
                }
            }

            // Error overlay
            if (errorMessage != null) {
                LaunchedEffect(errorMessage) {
                    delay(3000)
                    viewModel.reset()
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp)
                        .background(Color(0xFFDC2626), RoundedCornerShape(8.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Error: $errorMessage",
                        color = Color.White,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    // Settings dialog overlay
    if (showSettings) {
        SettingsDialog(
            settings         = settings,
            onUpdateSettings = { transform: AppSettings.() -> AppSettings ->
                viewModel.settingsStore.update(transform)
            },
            onReset          = { viewModel.settingsStore.reset() },
            onDismiss        = { showSettings = false }
        )
    }
}
