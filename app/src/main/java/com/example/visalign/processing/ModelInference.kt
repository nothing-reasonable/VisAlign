/**
 * ModelInference.kt — On-device canonicalization using PyTorch Mobile Lite.
 *
 * Loads a TorchScript (.ptl) model from app assets and provides a
 * [canonicalize] method that takes a preprocessed point cloud and returns
 * the canonicalized (orientation-removed) version.
 *
 * Thread-safe: model switching is guarded by a [Mutex].
 */
package com.example.visalign.processing

import android.content.Context
import com.example.visalign.settings.ModelOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.pytorch.IValue
import org.pytorch.Module
import org.pytorch.Tensor
import java.io.File
import java.io.FileOutputStream

class CanonicalizationModel(private val context: Context) {

    private val mutex = Mutex()
    private var module: Module? = null
    private var currentOption: ModelOption? = null

    // ─────────────────────────────────────────────────────────────────────
    // Model lifecycle
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Load (or switch to) the specified model variant.
     * Copies the .ptl asset to internal storage if needed, then loads it.
     */
    suspend fun loadModel(option: ModelOption) = mutex.withLock {
        if (option == currentOption && module != null) return@withLock
        destroyModuleCompat(module)

        val file = assetToFile(option.assetPath)
        module = loadModuleCompat(file.absolutePath)
        currentOption = option
    }

    // ─────────────────────────────────────────────────────────────────────
    // Inference
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Run canonicalization on a preprocessed point cloud.
     *
        * @param points  Centred points from [PointCloudPreprocessor].
     * @param numPoints  Expected point count (must match the trace-time shape).
     * @return Pair of (canonicalized point cloud, row-major 3×3 rotation matrix as FloatArray(9)).
     *         Rotation matrix is null when running against a legacy single-tensor model.
     * @throws IllegalStateException if no model has been loaded yet.
     */
    suspend fun canonicalize(
        points: List<Point3D>,
        @Suppress("unused") numPoints: Int = points.size
    ): Pair<List<Point3D>, FloatArray?> = withContext(Dispatchers.Default) {
        val mod = module ?: error("Model not loaded. Call loadModel() first.")

        // ── List<Point3D> → float[1][N][3] tensor ────────────────────────
        val n = points.size
        val flat = FloatArray(n * 3)
        for (i in points.indices) {
            flat[i * 3]     = points[i].x
            flat[i * 3 + 1] = points[i].y
            flat[i * 3 + 2] = points[i].z
        }
        val inputTensor = Tensor.fromBlob(flat, longArrayOf(1, n.toLong(), 3))

        // ── Forward pass → Tuple(canon_pc, R) from new model, or single Tensor from old ─
        val output = mod.forward(IValue.from(inputTensor))
        val pcTensor: Tensor
        val rotData: FloatArray?
        if (output.isTuple) {
            val tuple = output.toTuple()
            pcTensor = tuple[0].toTensor()
            rotData  = tuple[1].toTensor().dataAsFloatArray
        } else {
            // Legacy model (pre-tuple export): returns canonicalized point cloud only
            pcTensor = output.toTensor()
            rotData  = null
        }

        // ── Tensor → List<Point3D> ───────────────────────────────────────
        val outData = pcTensor.dataAsFloatArray
        val result = ArrayList<Point3D>(n)
        for (i in 0 until n) {
            result.add(
                Point3D(
                    outData[i * 3],
                    outData[i * 3 + 1],
                    outData[i * 3 + 2]
                )
            )
        }
        Pair(result, rotData)
    }

    /** Check whether a model is currently loaded and ready. */
    fun isReady(): Boolean = module != null

    // ─────────────────────────────────────────────────────────────────────
    // Asset helper — copies a file from assets/ to internal storage
    // (PyTorch module loading requires a filesystem path, not a stream)
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Load a TorchScript module with broad API compatibility across
     * different PyTorch Android variants.
     */
    private fun loadModuleCompat(path: String): Module {
        return try {
            val loaderClass = Class.forName("org.pytorch.LiteModuleLoader")
            val loadMethod = loaderClass.getMethod("load", String::class.java)
            loadMethod.invoke(null, path) as Module
        } catch (_: Throwable) {
            Module.load(path)
        }
    }

    /**
     * Best-effort module cleanup: some PyTorch builds expose destroy(),
     * others rely on GC.
     */
    private fun destroyModuleCompat(mod: Module?) {
        if (mod == null) return
        try {
            mod.javaClass.getMethod("destroy").invoke(mod)
        } catch (_: Throwable) {
            // No explicit destroy API in this runtime.
        }
    }

    private fun assetToFile(assetPath: String): File {
        val outFile = File(context.filesDir, assetPath.replace("/", "_"))

        // Re-copy whenever the asset size differs from the cached file —
        // this picks up re-exported .ptl files without clearing app data.
        val assetSize = context.assets.openFd(assetPath).use { it.length }
        if (outFile.exists() && outFile.length() == assetSize) return outFile

        context.assets.open(assetPath).use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        }
        return outFile
    }
}
