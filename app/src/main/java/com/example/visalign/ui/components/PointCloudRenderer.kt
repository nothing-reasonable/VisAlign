package com.example.visalign.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Rotate90DegreesCcw
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.visalign.processing.Point3D
import com.example.visalign.ui.theme.*
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Screen-projected point used for depth-sorted rendering. */
private data class Projected(val sx: Float, val sy: Float, val depth: Float, val origZ: Float)

/**
 * How points are coloured.
 * - [VIRIDIS]  — Z-coordinate mapped through the matplotlib viridis palette (purple→teal→yellow).
 * - [PLASMA]   — Z-coordinate mapped through the matplotlib plasma palette (purple→orange→yellow).
 * - [ACCENT]   — uniform accent colour with depth-based alpha (legacy mode).
 */
enum class PointColorMode { VIRIDIS, PLASMA, ACCENT }

/** Linearly interpolate between two [Color]s at fraction [t] ∈ [0,1]. */
private fun lerpColor(a: Color, b: Color, t: Float): Color = Color(
    red   = a.red   + (b.red   - a.red)   * t,
    green = a.green + (b.green - a.green) * t,
    blue  = a.blue  + (b.blue  - a.blue)  * t,
    alpha = 1f
)

/** Sample a simplified 5-stop viridis colormap at [t] ∈ [0,1]. */
private fun viridis(t: Float): Color {
    val stops = listOf(
        Color(0xFF440154), // 0.00 – dark purple
        Color(0xFF31688E), // 0.25 – blue
        Color(0xFF35B779), // 0.50 – teal-green
        Color(0xFFA0DA39), // 0.75 – lime
        Color(0xFFFDE725)  // 1.00 – yellow
    )
    val st = t.coerceIn(0f, 1f) * (stops.size - 1)
    val idx = st.toInt().coerceAtMost(stops.size - 2)
    return lerpColor(stops[idx], stops[idx + 1], st - idx)
}

/** Sample a simplified 5-stop plasma colormap at [t] ∈ [0,1]. */
private fun plasma(t: Float): Color {
    val stops = listOf(
        Color(0xFF0D0887), // 0.00 – deep blue
        Color(0xFF7E03A8), // 0.25 – purple
        Color(0xFFCC4778), // 0.50 – magenta/pink
        Color(0xFFF89441), // 0.75 – orange
        Color(0xFFF0F921)  // 1.00 – yellow
    )
    val st = t.coerceIn(0f, 1f) * (stops.size - 1)
    val idx = st.toInt().coerceAtMost(stops.size - 2)
    return lerpColor(stops[idx], stops[idx + 1], st - idx)
}

private fun wrapDegrees(degrees: Float): Float {
    var d = degrees % 360f
    if (d <= -180f) d += 360f
    if (d > 180f) d -= 360f
    return d
}

// ─────────────────────────────────────────────────────────────────────────────
// Interactive 3-D point-cloud renderer
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Renders a list of [Point3D] points as an interactive 3-D scatter plot.
 *
 * The user can drag to rotate the cloud freely around the X and Y axes.
 * Points are coloured by their **original Z-coordinate** using the chosen
 * [colorMode] (viridis, plasma, or flat accent), matching the matplotlib
 * visualisation in the companion notebook (`c=pc[:,2], cmap='viridis'`).
 *
 * Coordinate convention: right-handed, Y-up, camera looking down −Z.
 */
/**
 * [onRotationChange] is an optional side-channel: called after every drag event
 * with the current (rotX, rotY) so callers can snapshot the orientation when
 * they need it (e.g. on "Canonicalize" press).  The renderer always owns its own
 * rotation state internally — this avoids the stale-capture problem that arises
 * when a plain Float is passed into a pointerInput(Unit) lambda.
 */
@Composable
fun PointCloudRenderer(
    points: List<Point3D>,
    modifier: Modifier = Modifier,
    title: String = "Point Cloud",
    colorMode: PointColorMode = PointColorMode.VIRIDIS,
    accentColor: Color = Cyan400,
    backgroundColor: Color = Color.Black,
    pointRadius: Float = 3f,
    initialZoom: Float = 1f,
    onRotationChange: ((rotX: Float, rotY: Float) -> Unit)? = null
) {
    // Rotation state — always internal; the `by` delegation means reading
    // rotX/rotY inside the pointerInput lambda always gets the live value.
    var rotX by remember { mutableFloatStateOf(-20f) }   // pitch
    var rotY by remember { mutableFloatStateOf(30f) }    // yaw
    var zoom by remember {
        mutableFloatStateOf(initialZoom.coerceIn(0.3f, 8f))
    }                                                     // pinch zoom (0.3× – 8×)

    // Reset zoom when rendering a different cloud so first view is predictable.
    LaunchedEffect(points, initialZoom) {
        zoom = initialZoom.coerceIn(0.3f, 8f)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .border(1.dp, accentColor.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        zoom  = (zoom * zoomChange).coerceIn(0.3f, 8f)
                        rotY = wrapDegrees(rotY + pan.x * 0.4f)
                        rotX = wrapDegrees(rotX - pan.y * 0.4f)
                        onRotationChange?.invoke(rotX, rotY)
                    }
                }
        ) {
            if (points.isEmpty()) return@Canvas

            val cx = size.width  / 2f
            val cy = size.height / 2f
            val maxRadius = points.maxOf { p ->
                sqrt((p.x * p.x + p.y * p.y + p.z * p.z).toDouble()).toFloat()
            }.coerceAtLeast(1e-4f)
            // Auto-fit display scale to cloud extent so non-normalized inputs remain visible.
            val fitFactor = (1f / maxRadius).coerceIn(0.25f, 5f)
            val scale = minOf(size.width, size.height) * 0.4f * fitFactor * zoom

            val radX = Math.toRadians(rotX.toDouble()).toFloat()
            val radY = Math.toRadians(rotY.toDouble()).toFloat()

            // Precompute trig
            val sinX = sin(radX); val cosX = cos(radX)
            val sinY = sin(radY); val cosY = cos(radY)

            // Pre-compute original-Z range for colour mapping
            val minZ = points.minOf { it.z }
            val maxZ = points.maxOf { it.z }
            val zRange = (maxZ - minZ).coerceAtLeast(0.001f)

            // Project + depth-sort (painter's algorithm)
            val projected = points.map { p ->
                // Rotate around Y axis
                val x1 = p.x * cosY - p.z * sinY
                val z1 = p.x * sinY + p.z * cosY
                val y1 = p.y

                // Rotate around X axis
                val y2 = y1 * cosX - z1 * sinX
                val z2 = y1 * sinX + z1 * cosX

                // Simple perspective: fov ~ 2.5 (field-of-view factor)
                val fov = 2.5f
                val wFactor = 1f / (fov - z2.coerceIn(-1.5f, 1.5f)).coerceAtLeast(0.1f)
                Projected(
                    sx    = cx + x1 * scale * wFactor,
                    sy    = cy - y2 * scale * wFactor,
                    depth = z2,
                    origZ = p.z
                )
            }.sortedBy { it.depth }  // draw far points first

            val minDepth = projected.minOf { it.depth }
            val maxDepth = projected.maxOf { it.depth }
            val depthRange = (maxDepth - minDepth).coerceAtLeast(0.001f)
            val baseRadiusPx = pointRadius.dp.toPx()

            projected.forEach { pt ->
                val depthT = ((pt.depth - minDepth) / depthRange).coerceIn(0f, 1f)
                val zT     = ((pt.origZ - minZ) / zRange).coerceIn(0f, 1f)
                // Depth modulates alpha + size; Z-coordinate drives hue
                val alpha  = 0.45f + 0.55f * depthT
                val radius = baseRadiusPx * (0.6f + 0.6f * depthT)
                val color = when (colorMode) {
                    PointColorMode.VIRIDIS -> viridis(zT).copy(alpha = alpha)
                    PointColorMode.PLASMA  -> plasma(zT).copy(alpha = alpha)
                    PointColorMode.ACCENT  -> accentColor.copy(alpha = alpha)
                }
                drawCircle(
                    color  = color,
                    radius = radius,
                    center = Offset(pt.sx, pt.sy)
                )
            }

            // ── Axis gizmo (bottom-left corner) ──────────────────────────────
            // The gizmo rotates with the cloud using the same sinX/cosX/sinY/cosY.
            val axisLen    = 28.dp.toPx()
            val axisStroke = 2.5f.dp.toPx()
            val gX         = 46.dp.toPx()                 // gizmo origin X
            val gY         = size.height - 46.dp.toPx()   // gizmo origin Y

            // Project a unit direction vector through current rotation
            fun rotAxis(dx: Float, dy: Float, dz: Float): Offset {
                val rx1 = dx * cosY - dz * sinY
                val ry1 = dy
                val rz1 = dx * sinY + dz * cosY
                val ry2 = ry1 * cosX - rz1 * sinX
                return Offset(gX + rx1 * axisLen, gY - ry2 * axisLen)
            }

            val xTip   = rotAxis(1f, 0f, 0f)
            val yTip   = rotAxis(0f, 1f, 0f)
            val zTip   = rotAxis(0f, 0f, 1f)
            val origin = Offset(gX, gY)

            // Dark translucent background disc so the gizmo is always readable
            drawCircle(Color.Black.copy(alpha = 0.45f), radius = 40.dp.toPx(), center = origin)

            val xColor = Color(0xFFEF4444)   // red   — X
            val yColor = Color(0xFF4ADE80)   // green — Y
            val zColor = Color(0xFF60A5FA)   // blue  — Z

            drawLine(xColor, origin, xTip, axisStroke, cap = StrokeCap.Round)
            drawLine(yColor, origin, yTip, axisStroke, cap = StrokeCap.Round)
            drawLine(zColor, origin, zTip, axisStroke, cap = StrokeCap.Round)

            // Endpoint dots
            drawCircle(xColor, 4.dp.toPx(), xTip)
            drawCircle(yColor, 4.dp.toPx(), yTip)
            drawCircle(zColor, 4.dp.toPx(), zTip)

            // Axis labels via native canvas
            val labelOffset = 7.dp.toPx()
            drawIntoCanvas { composeCanvas ->
                val native = composeCanvas.nativeCanvas
                val paint = android.graphics.Paint().apply {
                    textSize       = 10.sp.toPx()
                    isFakeBoldText = true
                    isAntiAlias    = true
                    textAlign      = android.graphics.Paint.Align.CENTER
                }
                fun labelPos(tipX: Float, tipY: Float): Pair<Float, Float> {
                    val dx = tipX - gX; val dy = tipY - gY
                    val len = if (dx == 0f && dy == 0f) 1f else axisLen
                    return Pair(tipX + dx / len * labelOffset, tipY + dy / len * labelOffset + 4.dp.toPx())
                }
                paint.color = android.graphics.Color.rgb(239, 68, 68)
                val (lxX, lxY) = labelPos(xTip.x, xTip.y)
                native.drawText("X", lxX, lxY, paint)
                paint.color = android.graphics.Color.rgb(74, 222, 128)
                val (lyX, lyY) = labelPos(yTip.x, yTip.y)
                native.drawText("Y", lyX, lyY, paint)
                paint.color = android.graphics.Color.rgb(96, 165, 250)
                val (lzX, lzY) = labelPos(zTip.x, zTip.y)
                native.drawText("Z", lzX, lzY, paint)
            }
        }

        // Title label
        Text(
            text  = title,
            color = accentColor.copy(alpha = 0.7f),
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        )

        // Interaction hints
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Rotate90DegreesCcw,
                    contentDescription = null,
                    tint = Zinc600,
                    modifier = Modifier.size(11.dp)
                )
                Text("Drag to rotate", color = Zinc600, fontSize = 9.sp)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ZoomIn,
                    contentDescription = null,
                    tint = Zinc600,
                    modifier = Modifier.size(11.dp)
                )
                Text("Pinch to zoom", color = Zinc600, fontSize = 9.sp)
            }
        }

        // Point count badge
        Text(
            text = "${points.size} pts",
            color = Zinc500,
            fontSize = 9.sp,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
        )
    }
}

/**
 * Lightweight placeholder used before real data is available.
 * Shows 20 mock dots in a simple pattern.
 */
@Composable
fun PointCloudPlaceholderContent(title: String, isProcessed: Boolean = false) {
    val accent = if (isProcessed) Cyan400 else Color.Gray
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black)
            .border(1.dp, if (isProcessed) Cyan500.copy(alpha = 0.2f) else Zinc800, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            title,
            color = if (isProcessed) Cyan500 else Zinc500,
            fontSize = 12.sp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        )
        Box(modifier = Modifier.size(120.dp)) {
            repeat(20) { i ->
                Box(
                    modifier = Modifier
                        .offset(x = (i * 6).dp, y = (if (isProcessed) 60 else i * 3).dp)
                        .size(3.dp)
                        .background(accent, androidx.compose.foundation.shape.CircleShape)
                )
            }
        }
    }
}
