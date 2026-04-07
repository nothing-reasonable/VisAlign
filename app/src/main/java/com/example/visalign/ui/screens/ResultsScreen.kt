package com.example.visalign.ui.screens

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.visalign.processing.Point3D
import com.example.visalign.processing.ProcessedPointCloud
import com.example.visalign.ui.components.PointCloudPlaceholderContent
import com.example.visalign.ui.components.PointColorMode
import com.example.visalign.ui.components.PointCloudRenderer
import com.example.visalign.ui.theme.*
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// ─────────────────────────────────────────────────────────────────────────────
// Rotation helpers
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Computes ZYX Euler angles (degrees) from a row-major 3×3 rotation matrix.
 *
 * Flat indices: R[row][col] = r[row*3 + col]
 *   pitch (θ, Y-axis) = atan2(-R[2][0], √(R[2][1]² + R[2][2]²))
 *   yaw   (ψ, Z-axis) = atan2(R[1][0],  R[0][0])
 *   roll  (φ, X-axis) = atan2(R[2][1],  R[2][2])
 */
private fun eulerAngles(r: FloatArray?): Triple<String, String, String> {
    if (r == null || r.size < 9) return Triple("—", "—", "—")
    val pitch = Math.toDegrees(atan2(-r[6].toDouble(), sqrt(r[7].toDouble() * r[7] + r[8].toDouble() * r[8])))
    val yaw   = Math.toDegrees(atan2(r[3].toDouble(), r[0].toDouble()))
    val roll  = Math.toDegrees(atan2(r[7].toDouble(), r[8].toDouble()))
    return Triple("%.1f°".format(pitch), "%.1f°".format(yaw), "%.1f°".format(roll))
}

private fun compactFileName(name: String, maxLen: Int = 28): String {
    if (name.length <= maxLen) return name
    val dot = name.lastIndexOf('.')
    val ext = if (dot > 0 && dot < name.length - 1) name.substring(dot) else ""
    val headLen = (maxLen - ext.length - 1).coerceAtLeast(8)
    val head = name.take(headLen)
    return "$head…$ext"
}

private fun formatMetricDeg(value: Float?): String {
    return value?.let { "%.2f°".format(it) } ?: "—"
}

private const val DEFAULT_INITIAL_VIEW_ZOOM = 1.8f
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Top-level results screen.
 *
 * @param fileName       The original singular file name (used in header).
 * @param fileNames      All file names (1 or more).
 * @param isBatch        Whether batch mode was active.
 * @param processedClouds     Actual processed point clouds from the ViewModel
 *                            (empty list = still using placeholder).
 * @param canonicalizingIndices Set of cloud indices currently being canonicalized.
 * @param onCanonicalize      Called with rotation-applied points, the applied view
 *                            rotation matrix, and the cloud index when the user
 *                            taps "Canonicalize".
 * @param onCanonicalizeAll   Called when the user taps "Canonicalize All" in batch mode.
 * @param onBack              Navigate back to the upload screen.
 */
@Composable
fun ResultsScreenContent(
    fileName: String,
    fileNames: List<String>,
    isBatch: Boolean,
    processedClouds: List<ProcessedPointCloud> = emptyList(),
    pointRadius: Float = 3f,
    canonicalizingIndices: Set<Int> = emptySet(),
    onCanonicalize: (rotatedPoints: List<Point3D>, inputRotation: FloatArray, cloudIndex: Int) -> Unit = { _, _, _ -> },
    onCanonicalizeAll: () -> Unit = {},
    onBack: () -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // ── Header ────────────────────────────────────────────────────────────
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(16.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            IconButton(
                onClick  = onBack,
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Cyan400)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = if (isBatch) "${fileNames.size} files processed" else compactFileName(fileName, 36),
                    color      = Cyan300,
                    fontSize   = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
                Text("Processing complete", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            // Processed-point badge
            if (processedClouds.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Cyan500.copy(alpha = 0.15f))
                        .border(1.dp, Cyan500.copy(alpha = 0.4f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    val totalPts = processedClouds.sumOf { it.pointCount }
                    Text("${totalPts} pts", color = Cyan300, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        // ── Body ──────────────────────────────────────────────────────────────
        if (isBatch) {
            BatchResultsContent(
                fileNames             = fileNames,
                processedClouds       = processedClouds,
                pointRadius           = pointRadius,
                canonicalizingIndices = canonicalizingIndices,
                onCanonicalize        = onCanonicalize,
                onCanonicalizeAll     = onCanonicalizeAll,
                modifier              = Modifier.weight(1f)
            )
        } else {
            val cloud = processedClouds.firstOrNull()
            SingularResultContent(
                fileName         = fileName,
                cloud            = cloud,
                pointRadius      = pointRadius,
                isCanonicalizing = 0 in canonicalizingIndices,
                onCanonicalize   = { pts, viewR -> onCanonicalize(pts, viewR, 0) },
                modifier         = Modifier.weight(0.65f)
            )
            MetadataPanelContentArea(
                cloud    = cloud,
                modifier = Modifier.weight(0.35f).fillMaxWidth()
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Singular view — Before / After
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SingularResultContent(
    fileName: String,
    cloud: ProcessedPointCloud?,
    pointRadius: Float = 3f,
    isCanonicalizing: Boolean = false,
    onCanonicalize: (List<Point3D>, FloatArray) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    // Hoisted rotation state for the input cloud — read when user taps Canonicalize
    var inputRotX by remember { mutableFloatStateOf(-20f) }
    var inputRotY by remember { mutableFloatStateOf(30f) }

    Column(modifier = modifier) {
        // "Before" pane — real renderer (pre-canonicalization, touch-rotatable)
        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
            if (cloud != null) {
                PointCloudRenderer(
                    points           = cloud.points,
                    title            = "Before — ${compactFileName(cloud.sourceFileName, 28)}",
                    colorMode        = PointColorMode.VIRIDIS,
                    pointRadius      = pointRadius,
                    initialZoom      = DEFAULT_INITIAL_VIEW_ZOOM,
                    onRotationChange = { rx, ry -> inputRotX = rx; inputRotY = ry },
                    modifier         = Modifier.fillMaxSize()
                )
            } else {
                PointCloudPlaceholderContent("Before — ${compactFileName(fileName, 28)}")
            }
        }

        // "Canonicalize" button row
        CanonicalizeButtonRow(
            enabled          = cloud != null && !isCanonicalizing,
            isCanonicalizing = isCanonicalizing,
            onClick          = {
                if (cloud != null) {
                    val (rotatedPoints, viewR) = applyViewRotation(cloud.points, inputRotX, inputRotY)
                    onCanonicalize(rotatedPoints, viewR)
                }
            }
        )

        // "After" pane — canonicalized output (or placeholder / spinner)
        Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
            if (isCanonicalizing) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Cyan400, modifier = Modifier.size(36.dp))
                }
            } else if (cloud?.canonicalizedPoints != null) {
                PointCloudRenderer(
                    points      = cloud.canonicalizedPoints,
                    title       = "After — canonicalized",
                    colorMode   = PointColorMode.PLASMA,
                    pointRadius = pointRadius,
                    initialZoom = DEFAULT_INITIAL_VIEW_ZOOM,
                    modifier    = Modifier.fillMaxSize()
                )
            } else {
                PointCloudPlaceholderContent("After — awaiting canonicalization", isProcessed = true)
            }
        }
    }
}

/**
 * Divider + animated "Canonicalize" button between the Before and After panes.
 */
@Composable
private fun CanonicalizeButtonRow(
    enabled: Boolean,
    isCanonicalizing: Boolean,
    onClick: () -> Unit
) {
    val glowAlpha by rememberInfiniteTransition(label = "glow").animateFloat(
        initialValue   = 0.35f,
        targetValue    = 0.7f,
        animationSpec  = infiniteRepeatable(tween(1400), androidx.compose.animation.core.RepeatMode.Reverse),
        label          = "glowAlpha"
    )

    Row(
        modifier              = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(modifier = Modifier.weight(1f).height(1.dp)
            .background(Brush.horizontalGradient(listOf(Color.Transparent, Cyan500.copy(alpha = 0.3f)))))

        Button(
            onClick  = onClick,
            enabled  = enabled,
            modifier = Modifier.padding(horizontal = 12.dp),
            shape    = RoundedCornerShape(8.dp),
            colors   = ButtonDefaults.buttonColors(
                containerColor         = Color.Transparent,
                disabledContainerColor = Color.Transparent
            ),
            contentPadding = PaddingValues(0.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Cyan500.copy(alpha = if (enabled) glowAlpha + 0.3f else 0.2f),
                                Cyan400.copy(alpha = if (enabled) glowAlpha else 0.15f)
                            )
                        ),
                        RoundedCornerShape(8.dp)
                    )
                    .border(1.dp, Cyan500.copy(alpha = if (enabled) 0.6f else 0.2f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isCanonicalizing) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text       = "↓  Canonicalize  ↓",
                        color      = if (enabled) Color.White else Zinc500,
                        fontSize   = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f).height(1.dp)
            .background(Brush.horizontalGradient(listOf(Cyan500.copy(alpha = 0.3f), Color.Transparent))))
    }
}

/**
 * Apply the renderer's Y-then-X rotation to [points] and return both the rotated
 * points and the applied row-major 3×3 matrix.
 */
private fun applyViewRotation(points: List<Point3D>, rotXDeg: Float, rotYDeg: Float): Pair<List<Point3D>, FloatArray> {
    val viewR = viewRotationMatrix(rotXDeg, rotYDeg)
    return applyRightRotation(points, viewR) to viewR
}

private fun viewRotationMatrix(rotXDeg: Float, rotYDeg: Float): FloatArray {
    val radX = Math.toRadians(rotXDeg.toDouble()).toFloat()
    val radY = Math.toRadians(rotYDeg.toDouble()).toFloat()
    val cosX = cos(radX); val sinX = sin(radX)
    val cosY = cos(radY); val sinY = sin(radY)

    // Row-vector convention, right multiplication: first Y, then X.
    val ry = floatArrayOf(
        cosY, 0f, sinY,
        0f,   1f, 0f,
        -sinY, 0f, cosY
    )
    val rx = floatArrayOf(
        1f, 0f, 0f,
        0f, cosX, sinX,
        0f, -sinX, cosX
    )
    return multiply3x3(ry, rx)
}

private fun applyRightRotation(points: List<Point3D>, r: FloatArray): List<Point3D> {
    return points.map { p ->
        Point3D(
            p.x * r[0] + p.y * r[3] + p.z * r[6],
            p.x * r[1] + p.y * r[4] + p.z * r[7],
            p.x * r[2] + p.y * r[5] + p.z * r[8]
        )
    }
}

private fun multiply3x3(a: FloatArray, b: FloatArray): FloatArray {
    val out = FloatArray(9)
    for (row in 0..2) {
        for (col in 0..2) {
            var acc = 0f
            for (k in 0..2) {
                acc += a[row * 3 + k] * b[k * 3 + col]
            }
            out[row * 3 + col] = acc
        }
    }
    return out
}

// ─────────────────────────────────────────────────────────────────────────────
// Batch view — horizontal lazy row of cards
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun BatchResultsContent(
    fileNames: List<String>,
    processedClouds: List<ProcessedPointCloud> = emptyList(),
    pointRadius: Float = 3f,
    canonicalizingIndices: Set<Int> = emptySet(),
    onCanonicalize: (rotatedPoints: List<Point3D>, inputRotation: FloatArray, cloudIndex: Int) -> Unit = { _, _, _ -> },
    onCanonicalizeAll: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    // Build a map from filename → cloud for quick lookup
    val cloudByName = processedClouds.associateBy { it.sourceFileName }
    val anyRunning       = canonicalizingIndices.isNotEmpty()
    val allCanonicalized = processedClouds.isNotEmpty() &&
                           processedClouds.all { it.canonicalizedPoints != null }
    val canAll = processedClouds.isNotEmpty() && !allCanonicalized && !anyRunning

    Column(modifier = modifier) {
        // Swipe hint + count + Canonicalize All
        Row(
            modifier              = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(Icons.Default.SwipeRight, null, tint = Zinc500, modifier = Modifier.size(14.dp))
                Text("Scroll to view all results", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("${fileNames.size} files", color = Cyan400, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                Button(
                    onClick        = onCanonicalizeAll,
                    enabled        = canAll,
                    shape          = RoundedCornerShape(6.dp),
                    colors         = ButtonDefaults.buttonColors(
                        containerColor         = Cyan500.copy(alpha = 0.2f),
                        disabledContainerColor = Zinc800.copy(alpha = 0.5f)
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text     = when {
                            anyRunning      -> "Running…"
                            allCanonicalized -> "All Done ✓"
                            else             -> "Canonicalize All"
                        },
                        color    = if (canAll) Cyan300 else Zinc500,
                        fontSize = 10.sp
                    )
                }
            }
        }

        LazyRow(
            modifier        = Modifier.weight(1f),
            contentPadding  = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(fileNames.size) { idx ->
                val name = fileNames[idx]
                BatchResultCardContent(
                    fileName         = name,
                    cloud            = cloudByName[name],
                    pointRadius      = pointRadius,
                    isCanonicalizing = idx in canonicalizingIndices,
                    onCanonicalize   = { pts, viewR -> onCanonicalize(pts, viewR, idx) }
                )
            }
        }
    }
}

@Composable
fun BatchResultCardContent(
    fileName: String,
    cloud: ProcessedPointCloud? = null,
    pointRadius: Float = 3f,
    isCanonicalizing: Boolean = false,
    onCanonicalize: (List<Point3D>, FloatArray) -> Unit = { _, _ -> }
) {
    // Snapshot the current rotation when user taps Canonicalize
    var inputRotX by remember { mutableFloatStateOf(-20f) }
    var inputRotY by remember { mutableFloatStateOf(30f) }

    Column(
        modifier = Modifier
            .width(260.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, Cyan500.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Card header
        Row(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            Text(
                text     = compactFileName(fileName, 26),
                color    = Cyan300,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (cloud != null) Color(0xFF166534) else Zinc800)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text  = if (cloud != null) "Done" else "Pending",
                    color = if (cloud != null) Color(0xFF4ADE80) else Zinc500,
                    fontSize = 10.sp, fontWeight = FontWeight.Bold
                )
            }
        }

        // Before pane — touch-rotatable
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (cloud != null) {
                PointCloudRenderer(
                    points           = cloud.points,
                    title            = "Before",
                    colorMode        = PointColorMode.VIRIDIS,
                    pointRadius      = pointRadius,
                    initialZoom      = DEFAULT_INITIAL_VIEW_ZOOM,
                    onRotationChange = { rx, ry -> inputRotX = rx; inputRotY = ry },
                    modifier         = Modifier.fillMaxSize()
                )
            } else {
                PointCloudPlaceholderContent("Before")
            }
        }

        // Canonicalize button
        CanonicalizeButtonRow(
            enabled          = cloud != null && !isCanonicalizing,
            isCanonicalizing = isCanonicalizing,
            onClick          = {
                if (cloud != null) {
                    val (rotatedPoints, viewR) = applyViewRotation(cloud.points, inputRotX, inputRotY)
                    onCanonicalize(rotatedPoints, viewR)
                }
            }
        )

        // After pane — canonicalized output or placeholder
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (isCanonicalizing) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Cyan400, modifier = Modifier.size(28.dp))
                }
            } else if (cloud?.canonicalizedPoints != null) {
                PointCloudRenderer(
                    points      = cloud.canonicalizedPoints,
                    title       = "After — canonicalized",
                    colorMode   = PointColorMode.PLASMA,
                    pointRadius = pointRadius,
                    initialZoom = DEFAULT_INITIAL_VIEW_ZOOM,
                    modifier    = Modifier.fillMaxSize()
                )
            } else {
                PointCloudPlaceholderContent("After — awaiting canonicalization", isProcessed = true)
            }
        }

        // Mini stats row
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        val (pitchStr, yawStr, rollStr) = eulerAngles(cloud?.predictedRotation)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MiniStat("Points", if (cloud != null) "${cloud.pointCount}" else "—", Cyan300)
            MiniStat("Pitch",  pitchStr, Color(0xFFF87171))
            MiniStat("Yaw",    yawStr,   Color(0xFF4ADE80))
            MiniStat("Roll",   rollStr,  Cyan400)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            MiniStat("Stability", formatMetricDeg(cloud?.stabilityDeg), Cyan300)
            MiniStat("Consistency", formatMetricDeg(cloud?.consistencyDeg), Cyan400)
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp)
        Text(value, color = color, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Metadata panel
// ─────────────────────────────────────────────────────────────────────────────

@Composable
fun MetadataPanelContentArea(cloud: ProcessedPointCloud? = null, modifier: Modifier = Modifier) {
    val pts = cloud?.pointCount?.toString()?.let { formatCount(cloud.pointCount) } ?: "—"

    Box(
        modifier = modifier
            .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.surface)))
            .border(1.dp, Cyan500.copy(alpha = 0.2f), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .padding(16.dp)
    ) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("POINT CLOUD METADATA", color = Cyan400, fontSize = 11.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
            item { MetadataItemContent(label = "Sampled Points", value = pts, valueColor = Cyan300) }
            item {
                MetadataGridContent(
                    title = "Centre Coordinates (after centering)",
                    items = if (cloud != null) {
                        val mean = cloud.points.fold(Triple(0f, 0f, 0f)) { acc, p ->
                            Triple(acc.first + p.x, acc.second + p.y, acc.third + p.z)
                        }.let { Triple(it.first / cloud.points.size, it.second / cloud.points.size, it.third / cloud.points.size) }
                        listOf("X" to "%.3f".format(mean.first), "Y" to "%.3f".format(mean.second), "Z" to "%.3f".format(mean.third))
                    } else listOf("X" to "—", "Y" to "—", "Z" to "—")
                )
            }
            item {
                val (pitchStr, yawStr, rollStr) = eulerAngles(cloud?.predictedRotation)
                MetadataGridContent(
                    title = "Rotation Angles — estimated (deg)",
                    items = listOf("Pitch" to pitchStr, "Yaw" to yawStr, "Roll" to rollStr)
                )
            }
            // Metrics placeholders — to be computed in a future iteration
            item {
                Text("CANONICALIZATION METRICS", color = Cyan400, fontSize = 11.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                    modifier = Modifier.padding(top = 8.dp))
            }
            item {
                MetadataGridContent(
                    title = "Quality Metrics",
                    items = listOf(
                        "Quotient Err" to "—",
                        "Geodesic Err" to "—",
                        "Stability"    to formatMetricDeg(cloud?.stabilityDeg),
                        "Consistency"  to formatMetricDeg(cloud?.consistencyDeg)
                    )
                )
            }
        }
    }
}

private fun formatCount(n: Int): String {
    return if (n >= 1000) "${n / 1000},${"%03d".format(n % 1000)}" else "$n"
}

@Composable
fun MetadataItemContent(label: String, value: String, valueColor: Color = Color.White) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
            .border(1.dp, Cyan500.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
            .padding(12.dp)
    ) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
        val effective = if (valueColor == Color.White) MaterialTheme.colorScheme.onSurface else valueColor
        Text(value, color = effective, fontSize = 14.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun MetadataGridContent(title: String, items: List<Pair<String, String>>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
            .border(1.dp, Cyan500.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
            .padding(12.dp)
    ) {
        Text(title, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, modifier = Modifier.padding(bottom = 8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            items.forEachIndexed { index, item ->
                val color = when (index) {
                    0    -> Color(0xFFF87171)
                    1    -> Color(0xFF4ADE80)
                    else -> Cyan400
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.first,  color = color,       fontSize = 10.sp)
                    Text(item.second, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
