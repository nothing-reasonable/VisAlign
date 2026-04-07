/**
 * PointCloudViewModel.kt — Coordinates the preprocessing + canonicalization pipeline.
 *
 * Observes [SettingsStore] for dynamic sampling count and model selection,
 * runs the notebook-aligned pipeline (parse → sample → centre → canonicalize),
 * and exposes results as a [StateFlow] of [ProcessingState].
 */
package com.example.visalign.processing

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.visalign.settings.AppSettings
import com.example.visalign.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ─────────────────────────────────────────────────────────────────────────────
// UI state
// ─────────────────────────────────────────────────────────────────────────────

sealed class ProcessingState {
    object Idle : ProcessingState()
    object Loading : ProcessingState()
    data class Success(val clouds: List<ProcessedPointCloud>) : ProcessingState()
    data class Error(val message: String) : ProcessingState()
}

// ─────────────────────────────────────────────────────────────────────────────
// ViewModel
// ─────────────────────────────────────────────────────────────────────────────

class PointCloudViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow<ProcessingState>(ProcessingState.Idle)
    val state: StateFlow<ProcessingState> = _state.asStateFlow()

    private val _canonicalizingIndices = MutableStateFlow<Set<Int>>(emptySet())
    /** Set of cloud indices whose canonicalization is currently in-flight. */
    val canonicalizingIndices: StateFlow<Set<Int>> = _canonicalizingIndices.asStateFlow()

    /** Lazily initialised settings store — reads persisted preferences. */
    val settingsStore: SettingsStore by lazy { SettingsStore(application) }

    /** Lazily initialised canonicalization model (loaded on first process). */
    private val canonModel: CanonicalizationModel by lazy { CanonicalizationModel(application) }

    /**
     * Runs the preprocessing pipeline for one or more URIs:
      *   parse → sample(numPoints) → centre
     *
     * Canonicalization is NOT run here; call [canonicalize] after the user has
     * oriented the cloud to their liking in the Results screen.
     *
     * Settings (sampling count) are read from [settingsStore].
     * Results are emitted as [ProcessingState.Success] with
     * [ProcessedPointCloud.canonicalizedPoints] == null.
     */
    fun process(uris: List<Pair<Uri, String>>) {
        _state.value = ProcessingState.Loading
        viewModelScope.launch {
            try {
                val settings = settingsStore.settings.value
                val resolver = getApplication<Application>().contentResolver

                val results = uris.map { (uri, name) ->
                    // Steps 1–3: parse → sample → centre (no canonicalization yet)
                    PointCloudPreprocessor.preprocess(
                        uri, resolver, name, settings.samplingCount
                    )
                }

                _state.value = ProcessingState.Success(results)
            } catch (e: Exception) {
                _state.value = ProcessingState.Error(e.message ?: "Unknown error")
            }
        }
    }

    /**
     * Run SO(3) canonicalization on [rotatedPoints] (the preprocessed cloud with the
     * user's view rotation baked in) and update [ProcessingState.Success.clouds] at
     * [cloudIndex] with the result.
     *
     * The model is loaded/ensured before inference.
     */
    fun canonicalize(
        rotatedPoints: List<Point3D>,
        cloudIndex: Int = 0,
        inputRotation: FloatArray? = null
    ) {
        if (_state.value !is ProcessingState.Success) return
        _canonicalizingIndices.value = _canonicalizingIndices.value + cloudIndex
        viewModelScope.launch {
            try {
                val settings = settingsStore.settings.value
                ensureModelLoaded(settings)

                val (canonicalized, rotation) = try {
                    canonModel.canonicalize(rotatedPoints)
                } catch (e: Exception) {
                    Pair(null, null)
                }

                val stabilityDeg = estimateStabilityDeg(rotatedPoints, rotation)

                // Read state AFTER inference so concurrent updates from other indices
                // are not overwritten (avoids stale-capture race).
                val latest = _state.value as? ProcessingState.Success ?: return@launch
                val updatedClouds = latest.clouds.toMutableList()
                if (cloudIndex in updatedClouds.indices) {
                    updatedClouds[cloudIndex] =
                        updatedClouds[cloudIndex].copy(
                            canonicalizedPoints = canonicalized,
                            predictedRotation   = rotation,
                            stabilityDeg        = stabilityDeg,
                            inputRotation       = inputRotation?.takeIf { it.size >= 9 }?.copyOf()
                        )
                }
                _state.value = ProcessingState.Success(withConsistencyMetric(updatedClouds))
            } finally {
                _canonicalizingIndices.value = _canonicalizingIndices.value - cloudIndex
            }
        }
    }

    /**
     * Canonicalize every cloud that hasn't been processed yet, using its raw
     * preprocessed points (no view rotation). Runs sequentially so each card's
     * spinner appears and disappears one at a time.
     */
    fun canonicalizeAll() {
        val currentClouds = (_state.value as? ProcessingState.Success)?.clouds ?: return
        val pending = currentClouds.indices.filter { currentClouds[it].canonicalizedPoints == null }
        if (pending.isEmpty()) return
        viewModelScope.launch {
            val settings = settingsStore.settings.value
            ensureModelLoaded(settings)
            for (idx in pending) {
                _canonicalizingIndices.value = _canonicalizingIndices.value + idx
                try {
                    val pts = (_state.value as? ProcessingState.Success)
                        ?.clouds?.getOrNull(idx)?.points
                    if (pts != null) {
                        val (canonicalized, rotation) = try {
                            canonModel.canonicalize(pts)
                        } catch (e: Exception) {
                            Pair(null, null)
                        }
                        val stabilityDeg = estimateStabilityDeg(pts, rotation)
                        val latest = _state.value as? ProcessingState.Success
                        if (latest != null) {
                            val updatedClouds = latest.clouds.toMutableList()
                            if (idx in updatedClouds.indices) {
                                updatedClouds[idx] =
                                    updatedClouds[idx].copy(
                                        canonicalizedPoints = canonicalized,
                                        predictedRotation   = rotation,
                                        stabilityDeg        = stabilityDeg
                                    )
                            }
                            _state.value = ProcessingState.Success(withConsistencyMetric(updatedClouds))
                        }
                    }
                } finally {
                    _canonicalizingIndices.value = _canonicalizingIndices.value - idx
                }
            }
        }
    }

    private suspend fun estimateStabilityDeg(
        basePoints: List<Point3D>,
        baseRotation: FloatArray?,
        samples: Int = 4
    ): Float? = withContext(Dispatchers.Default) {
        if (basePoints.isEmpty() || baseRotation == null || baseRotation.size < 9) return@withContext null

        val netRotations = mutableListOf<FloatArray>()
        // For stability, we compute net rotation: randomR * (predR)^T
        // which should ideally be identity for a stable canonicalization
        val baseRT = transpose3x3(baseRotation)
        netRotations += baseRT

        repeat(samples.coerceAtLeast(1)) {
            val randomR = randomRotationMatrix()
            val rotated = applyRightRotation(basePoints, randomR)
            val predR = try {
                canonModel.canonicalize(rotated).second
            } catch (_: Exception) {
                null
            }
            if (predR != null && predR.size >= 9) {
                // Net rotation: randomR * (predR)^T
                val net = multiply3x3(randomR, transpose3x3(predR))
                netRotations += net
            }
        }

        if (netRotations.size < 2) return@withContext null
        // Use chordal L2 mean instead of quaternion averaging
        val mean = chordalL2Mean(netRotations)
        // Compute rotation angles instead of quaternion distance
        val rmsRad = sqrt(netRotations.map {
            val angle = rotationAngle(it, mean)
            angle * angle
        }.average())
        Math.toDegrees(rmsRad).toFloat()
    }

    private fun withConsistencyMetric(clouds: List<ProcessedPointCloud>): List<ProcessedPointCloud> {
        val consistencyDeg = computeConsistencyDeg(clouds)
        return clouds.map { cloud ->
            if (cloud.predictedRotation != null && cloud.predictedRotation.size >= 9) {
                cloud.copy(consistencyDeg = consistencyDeg)
            } else {
                cloud.copy(consistencyDeg = null)
            }
        }
    }

    private fun computeConsistencyDeg(clouds: List<ProcessedPointCloud>): Float? {
        val quats = clouds.mapNotNull { cloud ->
            consistencyRotation(cloud)?.let { matrixToQuaternion(it) }
        }
        if (quats.size < 2) return null

        val mean = averageQuaternion(quats)
        val rmsRad = sqrt(quats.map {
            val a = quaternionDistanceRad(it, mean)
            a * a
        }.average())
        return Math.toDegrees(rmsRad).toFloat()
    }

    private fun consistencyRotation(cloud: ProcessedPointCloud): FloatArray? {
        val predicted = cloud.predictedRotation?.takeIf { it.size >= 9 } ?: return null
        val input = cloud.inputRotation?.takeIf { it.size >= 9 } ?: return predicted
        // If x' = x * input and model predicts R' in rotated frame, then
        // R' = R * input for row-vector convention, so recover R via R' * input^T.
        return multiply3x3(predicted, transpose3x3(input))
    }

    private fun randomRotationMatrix(random: Random = Random.Default): FloatArray {
        val u1 = random.nextFloat().toDouble()
        val u2 = random.nextFloat().toDouble()
        val u3 = random.nextFloat().toDouble()

        val s1 = sqrt(1.0 - u1)
        val s2 = sqrt(u1)
        val t1 = 2.0 * PI * u2
        val t2 = 2.0 * PI * u3

        val x = (s1 * sin(t1)).toFloat()
        val y = (s1 * cos(t1)).toFloat()
        val z = (s2 * sin(t2)).toFloat()
        val w = (s2 * cos(t2)).toFloat()
        return quaternionToMatrix(floatArrayOf(w, x, y, z))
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

    private fun transpose3x3(m: FloatArray): FloatArray = floatArrayOf(
        m[0], m[3], m[6],
        m[1], m[4], m[7],
        m[2], m[5], m[8]
    )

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

    private fun chordalL2Mean(rotations: List<FloatArray>): FloatArray {
        val quats = rotations.map { matrixToQuaternion(it) }
        return quaternionToMatrix(averageQuaternion(quats))
    }

    private fun rotationAngle(a: FloatArray, b: FloatArray): Double {
        val relative = multiply3x3(transpose3x3(a), b)
        val trace = (relative[0] + relative[4] + relative[8]).toDouble()
        val cosTheta = ((trace - 1.0) / 2.0).coerceIn(-1.0, 1.0)
        return acos(cosTheta)
    }

    private fun quaternionToMatrix(qIn: FloatArray): FloatArray {
        val q = normalizeQuaternion(qIn)
        val w = q[0]
        val x = q[1]
        val y = q[2]
        val z = q[3]

        val xx = x * x
        val yy = y * y
        val zz = z * z
        val xy = x * y
        val xz = x * z
        val yz = y * z
        val wx = w * x
        val wy = w * y
        val wz = w * z

        return floatArrayOf(
            1f - 2f * (yy + zz), 2f * (xy - wz),      2f * (xz + wy),
            2f * (xy + wz),      1f - 2f * (xx + zz), 2f * (yz - wx),
            2f * (xz - wy),      2f * (yz + wx),      1f - 2f * (xx + yy)
        )
    }

    private fun matrixToQuaternion(m: FloatArray): FloatArray {
        val q = FloatArray(4)
        val trace = m[0] + m[4] + m[8]
        if (trace > 0f) {
            val s = (sqrt((trace + 1f).toDouble()).toFloat()) * 2f
            q[0] = 0.25f * s
            q[1] = (m[7] - m[5]) / s
            q[2] = (m[2] - m[6]) / s
            q[3] = (m[3] - m[1]) / s
        } else if (m[0] > m[4] && m[0] > m[8]) {
            val s = (sqrt((1f + m[0] - m[4] - m[8]).toDouble()).toFloat()) * 2f
            q[0] = (m[7] - m[5]) / s
            q[1] = 0.25f * s
            q[2] = (m[1] + m[3]) / s
            q[3] = (m[2] + m[6]) / s
        } else if (m[4] > m[8]) {
            val s = (sqrt((1f + m[4] - m[0] - m[8]).toDouble()).toFloat()) * 2f
            q[0] = (m[2] - m[6]) / s
            q[1] = (m[1] + m[3]) / s
            q[2] = 0.25f * s
            q[3] = (m[5] + m[7]) / s
        } else {
            val s = (sqrt((1f + m[8] - m[0] - m[4]).toDouble()).toFloat()) * 2f
            q[0] = (m[3] - m[1]) / s
            q[1] = (m[2] + m[6]) / s
            q[2] = (m[5] + m[7]) / s
            q[3] = 0.25f * s
        }
        return normalizeQuaternion(q)
    }

    private fun normalizeQuaternion(q: FloatArray): FloatArray {
        val norm = max(1e-8f, sqrt((q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]).toDouble()).toFloat())
        return floatArrayOf(q[0] / norm, q[1] / norm, q[2] / norm, q[3] / norm)
    }

    private fun averageQuaternion(quats: List<FloatArray>): FloatArray {
        val ref = normalizeQuaternion(quats.first())
        var w = 0f
        var x = 0f
        var y = 0f
        var z = 0f
        quats.forEach { qRaw ->
            val q = normalizeQuaternion(qRaw)
            val aligned = if (quatDot(ref, q) < 0f) floatArrayOf(-q[0], -q[1], -q[2], -q[3]) else q
            w += aligned[0]
            x += aligned[1]
            y += aligned[2]
            z += aligned[3]
        }
        return normalizeQuaternion(floatArrayOf(w, x, y, z))
    }

    private fun quaternionDistanceRad(q1In: FloatArray, q2In: FloatArray): Double {
        val q1 = normalizeQuaternion(q1In)
        val q2 = normalizeQuaternion(q2In)
        val d = abs(quatDot(q1, q2)).coerceIn(0f, 1f)
        return 2.0 * acos(d.toDouble())
    }

    private fun quatDot(a: FloatArray, b: FloatArray): Float {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]
    }

    fun reset() {
        _state.value = ProcessingState.Idle
    }

    /**
     * Load (or switch) the canonicalization model based on current settings.
     * No-op if the correct model is already loaded.
     */
    private suspend fun ensureModelLoaded(settings: AppSettings) {
        try {
            canonModel.loadModel(settings.selectedModel)
        } catch (e: Exception) {
            // Model file may not be present yet — canonicalization will be skipped
            // (the .ptl files need to be exported via scripts/export_model.py first)
        }
    }
}
