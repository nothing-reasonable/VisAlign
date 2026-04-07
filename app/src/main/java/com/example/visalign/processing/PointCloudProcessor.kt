package com.example.visalign.processing

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import kotlin.math.sqrt
import kotlin.random.Random

// ─────────────────────────────────────────────────────────────────────────────
// Data classes
// ─────────────────────────────────────────────────────────────────────────────

/** Immutable 3-D point. */
data class Point3D(val x: Float, val y: Float, val z: Float)

/** Triangle face referencing vertex indices. */
data class Face(val a: Int, val b: Int, val c: Int)

/** Raw parsed mesh: vertices + optional faces. */
data class ParsedMesh(
    val vertices: List<Point3D>,
    val faces: List<Face>
)

/**
 * Result after the full preprocessing pipeline.
 *
 * @property points              Sampled, centred points ("before" state).
 * @property canonicalizedPoints Points after canonicalization model inference ("after" state).
 *                               Null if canonicalization hasn't been run yet.
 * @property predictedRotation   Flattened 3×3 rotation matrix from the model (row-major).
 *                               Null until inference completes.
 * @property stabilityDeg        RMS orientation drift (degrees) estimated over
 *                               random re-rotations of this cloud.
 * @property consistencyDeg      Batch-level orientation consistency (degrees)
 *                               across canonicalized clouds in the current run.
 * @property inputRotation       Optional row-major 3×3 rotation matrix applied
 *                               to [points] before inference (UI/view rotation).
 * @property sourceFileName      Display name of the input file.
 * @property pointCount          Number of points in [points].
 */
data class ProcessedPointCloud(
    val points: List<Point3D>,
    val sourceFileName: String,
    val pointCount: Int = points.size,
    val canonicalizedPoints: List<Point3D>? = null,
    val predictedRotation: FloatArray? = null,
    val stabilityDeg: Float? = null,
    val consistencyDeg: Float? = null,
    val inputRotation: FloatArray? = null
)

// ─────────────────────────────────────────────────────────────────────────────
// File helpers
// ─────────────────────────────────────────────────────────────────────────────

fun ContentResolver.resolveDisplayName(uri: Uri): String =
    query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?: uri.lastPathSegment
        ?: "Unknown File"

// ─────────────────────────────────────────────────────────────────────────────
// Parsers
// ─────────────────────────────────────────────────────────────────────────────

object ObjParser {
    /**
     * Parses a Wavefront OBJ stream.
     * Handles `v` (vertices) and `f` (faces with optional tex/normal slots).
     */
    fun parse(text: String): ParsedMesh {
        val vertices = mutableListOf<Point3D>()
        val faces = mutableListOf<Face>()

        for (line in text.lineSequence()) {
            val parts = line.trim().split(Regex("\\s+"))
            when (parts.firstOrNull()) {
                "v" -> {
                    if (parts.size >= 4) {
                        vertices += Point3D(
                            parts[1].toFloat(),
                            parts[2].toFloat(),
                            parts[3].toFloat()
                        )
                    }
                }
                "f" -> {
                    // Fan-triangulate polygon faces; indices are 1-based and may be "v/vt/vn"
                    val indices = parts.drop(1).map { it.split("/")[0].toInt() - 1 }
                    for (i in 1 until indices.size - 1) {
                        faces += Face(indices[0], indices[i], indices[i + 1])
                    }
                }
            }
        }
        return ParsedMesh(vertices, faces)
    }
}

object PlyParser {
    /**
     * Parses an ASCII PLY file.
     * Reads vertex x/y/z properties and, if present, face lists.
     */
    fun parse(text: String): ParsedMesh {
        val lines = text.lines()
        var inHeader = true
        var vertexCount = 0
        var faceCount = 0
        var xIdx = 0; var yIdx = 1; var zIdx = 2
        val propNames = mutableListOf<String>()
        var expectingElement = ""

        val vertices = mutableListOf<Point3D>()
        val faces = mutableListOf<Face>()

        for (line in lines) {
            val parts = line.trim().split(Regex("\\s+"))
            if (inHeader) {
                when (parts[0]) {
                    "end_header" -> inHeader = false
                    "element" -> {
                        expectingElement = parts[1]
                        if (parts[1] == "vertex") vertexCount = parts[2].toInt()
                        if (parts[1] == "face") faceCount = parts[2].toInt()
                        if (parts[1] == "vertex") propNames.clear()
                    }
                    "property" -> {
                        if (expectingElement == "vertex") propNames += parts.last()
                    }
                }
                xIdx = propNames.indexOf("x").coerceAtLeast(0)
                yIdx = propNames.indexOf("y").coerceAtLeast(1)
                zIdx = propNames.indexOf("z").coerceAtLeast(2)
            } else {
                if (vertices.size < vertexCount) {
                    if (parts.size > zIdx) {
                        vertices += Point3D(
                            parts[xIdx].toFloat(),
                            parts[yIdx].toFloat(),
                            parts[zIdx].toFloat()
                        )
                    }
                } else if (faces.size < faceCount) {
                    // PLY face: first token is vertex count, then indices
                    if (parts.size >= 4) {
                        val count = parts[0].toInt()
                        val idx = parts.drop(1).take(count).map { it.toInt() }
                        for (i in 1 until idx.size - 1) {
                            faces += Face(idx[0], idx[i], idx[i + 1])
                        }
                    }
                }
            }
        }
        return ParsedMesh(vertices, faces)
    }
}

object XyzParser {
    /** Parses space/tab/comma separated XYZ (and optionally XYZRGB) files. */
    fun parse(text: String): ParsedMesh {
        val vertices = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line ->
                val parts = line.split(Regex("[,\\s]+"))
                if (parts.size >= 3) {
                    runCatching {
                        Point3D(parts[0].toFloat(), parts[1].toFloat(), parts[2].toFloat())
                    }.getOrNull()
                } else null
            }.toList()
        return ParsedMesh(vertices, emptyList())
    }
}

object PtParser {
    /**
     * Parses a PyTorch tensor file (.pt) produced by torch.save(tensor) where
     * tensor is a float32 [N, 3] point cloud (as used by the ShapeNet pipeline).
     *
     * PyTorch >= 1.6 serialises tensors as ZIP archives. The raw float32 data
     * lives in the entry ending with "data/0". We use ZipFile (central-directory
     * based) rather than ZipInputStream (local-header based) because PyTorch's
     * ZIP writer omits the size from local file headers, which confuses
     * ZipInputStream on Android.
     */
    fun parse(stream: InputStream): ParsedMesh {
        // Materialise to a temp file so ZipFile can seek to the central directory.
        val tmp = File.createTempFile("pt_tensor_", ".zip")
        try {
            tmp.outputStream().use { out -> stream.copyTo(out) }
            ZipFile(tmp).use { zf ->
                val entry = zf.entries().asSequence()
                    .firstOrNull { it.name.endsWith("data/0") }
                    ?: error("No tensor data found in .pt file — expected a ZIP entry ending with 'data/0'")

                val raw = zf.getInputStream(entry).readBytes()
                val numFloats = raw.size / 4
                require(numFloats % 3 == 0) {
                    ".pt tensor byte count (${raw.size}) is not a multiple of 12 (float32 × 3)"
                }
                val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                val vertices = ArrayList<Point3D>(numFloats / 3)
                repeat(numFloats / 3) {
                    vertices.add(Point3D(buf.float, buf.float, buf.float))
                }
                return ParsedMesh(vertices, emptyList())
            }
        } finally {
            tmp.delete()
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Preprocessing pipeline (mirrors the notebook's data pipeline)
// ─────────────────────────────────────────────────────────────────────────────

object PointCloudPreprocessor {

    /** Default number of points to sample (overridable via settings). */
    const val DEFAULT_NUM_POINTS = 2048

    // ── Step 1+2: Parse file and sample points ───────────────────────────────

    /**
     * Reads a file from a Uri, picks the right parser based on extension,
     * and returns raw vertices sampled to [numPoints].
     *
     * @param numPoints  Target sample count (defaults to [DEFAULT_NUM_POINTS]).
     */
    suspend fun parseAndSample(
        uri: Uri,
        contentResolver: ContentResolver,
        fileName: String,
        numPoints: Int = DEFAULT_NUM_POINTS
    ): List<Point3D> = withContext(Dispatchers.IO) {
        val random = Random(fileName.hashCode().toLong())

        // .pt files are binary tensors — bypass text reading
        if (fileName.endsWith(".pt", ignoreCase = true)) {
            val mesh = contentResolver.openInputStream(uri)
                ?.use { PtParser.parse(it) }
                ?: error("Could not open $fileName")
            return@withContext sampleFromMesh(mesh, numPoints, random)
        }

        val text = contentResolver.openInputStream(uri)
            ?.bufferedReader()
            ?.readText()
            ?: error("Could not open $fileName")

        val mesh = when {
            fileName.endsWith(".obj", ignoreCase = true) -> ObjParser.parse(text)
            fileName.endsWith(".ply", ignoreCase = true) -> PlyParser.parse(text)
            fileName.endsWith(".xyz", ignoreCase = true) ||
            fileName.endsWith(".pcd", ignoreCase = true) ||
            fileName.endsWith(".txt", ignoreCase = true) -> XyzParser.parse(text)
            else -> XyzParser.parse(text)   // best-effort fallback
        }

        // Seed from filename hash so the same file always produces the same sample
        // (prevents different results between single-mode and batch-mode runs)
        sampleFromMesh(mesh, numPoints, random)
    }

    /**
     * If the mesh has faces, performs area-weighted surface sampling (like
     * torch_geometric's SamplePoints). Falls back to vertex subsampling when
     * there are no faces (pure point clouds).
     *
     * @param numPoints  Target sample count.
     */
    fun sampleFromMesh(mesh: ParsedMesh, numPoints: Int = DEFAULT_NUM_POINTS, random: Random = Random.Default): List<Point3D> {
        return if (mesh.faces.isNotEmpty()) {
            samplePointsFromFaces(mesh.vertices, mesh.faces, numPoints, random)
        } else {
            subsampleVertices(mesh.vertices, numPoints, random)
        }
    }

    /** Area-weighted random sampling from triangle faces. */
    private fun samplePointsFromFaces(
        vertices: List<Point3D>,
        faces: List<Face>,
        numPoints: Int,
        random: Random
    ): List<Point3D> {
        // Compute triangle areas
        val areas = faces.map { f ->
            val a = vertices[f.a]; val b = vertices[f.b]; val c = vertices[f.c]
            triangleArea(a, b, c)
        }
        val totalArea = areas.sum().coerceAtLeast(1e-10f)
        val cumulative = areas.runningFold(0f) { acc, v -> acc + v / totalArea }

        val result = ArrayList<Point3D>(numPoints)
        repeat(numPoints) {
            val r = random.nextFloat()
            val faceIdx = cumulative.indexOfFirst { it >= r }.coerceIn(1, faces.size) - 1
            result += randomPointInTriangle(
                vertices[faces[faceIdx].a],
                vertices[faces[faceIdx].b],
                vertices[faces[faceIdx].c],
                random
            )
        }
        return result
    }

    /** Uniform random subsampling / upsampling for pure point clouds. */
    private fun subsampleVertices(vertices: List<Point3D>, numPoints: Int, random: Random): List<Point3D> {
        if (vertices.isEmpty()) return emptyList()
        if (vertices.size == numPoints) return vertices
        if (vertices.size > numPoints) {
            return vertices.shuffled(random).take(numPoints)
        }
        // Upsample: repeat-pad with random picks
        val result = vertices.toMutableList()
        while (result.size < numPoints) {
            result += vertices[random.nextInt(vertices.size)]
        }
        return result
    }

    // ── Step 3: Centre ───────────────────────────────────────────────────────

    /** Subtracts the centroid so the cloud is centred at the origin. */
    fun center(points: List<Point3D>): List<Point3D> {
        if (points.isEmpty()) return points
        val cx = points.map { it.x }.average().toFloat()
        val cy = points.map { it.y }.average().toFloat()
        val cz = points.map { it.z }.average().toFloat()
        return points.map { Point3D(it.x - cx, it.y - cy, it.z - cz) }
    }

    // ── Optional: Normalize to unit sphere (not used by notebook EQR pipeline) ─

    /**
     * Optional utility: divides every coordinate by the maximum Euclidean
     * distance from the origin so the cloud fits in the unit sphere.
     */
    fun normalize(points: List<Point3D>): List<Point3D> {
        if (points.isEmpty()) return points
        val maxDist = points.maxOf { dist(it) }.coerceAtLeast(1e-10f)
        return points.map { Point3D(it.x / maxDist, it.y / maxDist, it.z / maxDist) }
    }

    // ── Full pipeline ────────────────────────────────────────────────────────

    /**
     * Runs the notebook-aligned preprocessing pipeline:
     * parse → sample → centre.
     *
     * @param numPoints  Target sample count (from settings).
     */
    suspend fun preprocess(
        uri: Uri,
        contentResolver: ContentResolver,
        fileName: String,
        numPoints: Int = DEFAULT_NUM_POINTS
    ): ProcessedPointCloud {
        val sampled    = parseAndSample(uri, contentResolver, fileName, numPoints)
        val centred    = center(sampled)
        return ProcessedPointCloud(points = centred, sourceFileName = fileName)
    }

    // ── Geometry helpers ─────────────────────────────────────────────────────

    private fun triangleArea(a: Point3D, b: Point3D, c: Point3D): Float {
        val ux = b.x - a.x; val uy = b.y - a.y; val uz = b.z - a.z
        val vx = c.x - a.x; val vy = c.y - a.y; val vz = c.z - a.z
        val cx = uy * vz - uz * vy
        val cy = uz * vx - ux * vz
        val cz = ux * vy - uy * vx
        return 0.5f * sqrt(cx * cx + cy * cy + cz * cz)
    }

    private fun randomPointInTriangle(a: Point3D, b: Point3D, c: Point3D, random: Random): Point3D {
        var r1 = random.nextFloat(); var r2 = random.nextFloat()
        if (r1 + r2 > 1f) { r1 = 1f - r1; r2 = 1f - r2 }
        val r3 = 1f - r1 - r2
        return Point3D(
            r3 * a.x + r1 * b.x + r2 * c.x,
            r3 * a.y + r1 * b.y + r2 * c.y,
            r3 * a.z + r1 * b.z + r2 * c.z
        )
    }

    private fun dist(p: Point3D) = sqrt(p.x * p.x + p.y * p.y + p.z * p.z)
}
