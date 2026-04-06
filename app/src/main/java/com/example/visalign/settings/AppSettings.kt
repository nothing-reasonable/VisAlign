/**
 * AppSettings.kt — Application settings data model and model option definitions.
 *
 * Defines the immutable [AppSettings] data class that holds all user-configurable
 * parameters (appearance, point cloud processing, visualization, and model selection),
 * plus the [ModelOption] enum listing available canonicalization models.
 */
package com.example.visalign.settings

// ─────────────────────────────────────────────────────────────────────────────
// Available canonicalization models
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Enumerates the TorchScript (.ptl) models bundled in app assets.
 *
 * @property displayName  Human-readable name shown in the settings UI.
 * @property assetPath    Path inside `assets/` to the .ptl file.
 * @property description  Short explanation shown under the selector.
 */
enum class ModelOption(
    val displayName: String,
    val assetPath: String,
    val description: String
) {
    FULL_EQR(
        displayName = "EQR Full (Phase 3)",
        assetPath   = "models/eqr_canonicalizer.ptl",
        description = "Full pipeline: hypothesis + residual correction. Most accurate."
    ),
    HYPOTHESIS_ONLY(
        displayName = "EQR Hypothesis Only",
        assetPath   = "models/eqr_hypothesis_only.ptl",
        description = "Stage 1 only (VNN encoder). Faster, lower memory usage."
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// Settings data class
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Immutable snapshot of all user-configurable settings.
 *
 * @property isDarkMode      Whether the app uses the dark theme (default: true).
 * @property samplingCount   Number of points to sample from input meshes (512–4096).
 * @property pointRadius     Radius (in dp-like units) of each dot in the 3-D viewer (1–8).
 * @property selectedModel   Which canonicalization model to use for inference.
 */
data class AppSettings(
    val isDarkMode: Boolean         = true,
    val samplingCount: Int          = 2048,
    val pointRadius: Float          = 3f,
    val selectedModel: ModelOption  = ModelOption.FULL_EQR
) {
    companion object {
        /** Minimum allowed sampling count. */
        const val MIN_SAMPLING = 512
        /** Maximum allowed sampling count. */
        const val MAX_SAMPLING = 4096
        /** Step size for the sampling slider. */
        const val SAMPLING_STEP = 256

        /** Minimum point radius. */
        const val MIN_RADIUS = 1f
        /** Maximum point radius. */
        const val MAX_RADIUS = 8f
        /** Step size for the radius slider. */
        const val RADIUS_STEP = 0.5f
    }
}
