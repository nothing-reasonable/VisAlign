# VisAlign — On-Device 3D Point Cloud Canonicalization

> **"Bring Every 3D Model to its True North"**

VisAlign takes any 3D shape that has been scanned or reconstructed at a random orientation and automatically rotates it into a consistent *canonical* pose — so every chair always faces the same direction, every car always points the same way, and so on.

---

## Table of Contents

1. [What problem does this solve?](#what-problem-does-this-solve)
2. [Repo structure at a glance](#repo-structure-at-a-glance)
3. [The AI model — EQR](#the-ai-model--eqr)
4. [Android app](#android-app)
5. [Web UI prototype](#web-ui-prototype)
6. [Model export pipeline](#model-export-pipeline)
7. [End-to-end data flow](#end-to-end-data-flow)
8. [Getting started](#getting-started)

---

## What problem does this solve?

When you acquire a 3D object — from a LiDAR scan, photogrammetry, NeRF, or a 3D Gaussian Splatting reconstruction — it comes out oriented however the scanner happened to be pointing. Two scans of the same chair might differ by an arbitrary 3D rotation.

**Canonicalization** finds the rotation that maps any input orientation to one agreed-upon standard orientation. This matters for:

- Comparing shapes (retrieval, similarity search)
- Feeding consistent poses into downstream ML models
- Visualizing a collection of objects so they "all sit the same way"

VisAlign does this *on-device* using a neural network that runs entirely inside an Android phone — no server needed.

---

## Repo structure at a glance

```
VisAlign/
├── app/                        # Android application (Kotlin + Jetpack Compose)
│   └── src/main/
│       ├── assets/models/      # Bundled TorchScript (.ptl) model files
│       └── java/com/example/visalign/
│           ├── MainActivity.kt          # App entry point, navigation shell
│           ├── processing/
│           │   ├── PointCloudProcessor.kt  # File parsers + preprocessing pipeline
│           │   ├── ModelInference.kt       # PyTorch Mobile inference wrapper
│           │   └── PointCloudViewModel.kt  # ViewModel: coordinates everything
│           ├── settings/
│           │   ├── AppSettings.kt          # Settings data class + model enum
│           │   └── SettingsStore.kt        # SharedPreferences persistence
│           └── ui/
│               ├── components/
│               │   ├── PointCloudRenderer.kt  # Interactive Canvas 3-D viewer
│               │   └── SettingsDialog.kt      # Full-screen settings UI
│               └── screens/
│                   ├── UploadScreen.kt         # File upload + mode selection
│                   └── ResultsScreen.kt        # Before/after viewer + metrics
│
├── scripts/                    # Python model export utilities
│   ├── export_model.py         # Entry-point CLI
│   └── model_export/
│       ├── eqr_d_architecture.py   # EQR neural network definition (PyTorch)
│       └── android_export.py       # Checkpoint loading + TorchScript tracing
│
├── models/                     # Pre-trained checkpoint
│   └── eqr_d_phase3_best.pt    # Trained EQR weights
│
├── notebook/
│   └── eqr_x_choir.ipynb       # Training / experimentation notebook
│
├── samplept/                   # Sample .pt point cloud for testing
│
└── uisrc/                      # React/TypeScript web UI prototype
    ├── main.tsx
    └── app/
        ├── App.tsx
        └── components/
            ├── UploadArea.tsx       # Drag-and-drop file picker
            ├── ProcessButton.tsx    # Animated process trigger
            ├── PointCloudViewer.tsx # Three.js 3-D viewer
            └── MetadataPanel.tsx    # Rotation/center metadata display
```

---

## The AI model — EQR

The heart of VisAlign is the **Equivariant Quotient-Residual (EQR)** network defined in `scripts/model_export/eqr_d_architecture.py`.

### The core idea

A good canonicalization network must be **SO(3)-equivariant**: if you rotate the input point cloud by R, the predicted rotation should also shift by R. Plain convolutional networks break this property. EQR achieves it using **Vector Neuron (VN)** layers, which operate on sets of 3D vectors rather than scalars, so rotation equivariance is built into the math.

### Architecture in two stages

```
Input: point cloud [B, N, 3]
          │
          ▼
┌─────────────────────────────┐
│   Stage 1 — Hypothesizer    │   SO(3)-equivariant
│                             │
│  VNEncoder                  │   3 × VNLinearLeakyReLU layers
│    → equiv_feat [B, C, 3, N]│   operating on (channel × 3D-vector) tensors
│                             │
│  RotationPredictor          │   VNLinear → mean-pool over points
│    → R_hyp [B, 3, 3]        │   → Gram-Schmidt orthonormalization → SO(3)
│                             │
│  VNInvariantLayer           │   produces a per-point frame V [B, 3, 3, N]
│    → v_feat [B, 3, 3, N]    │   used to make Stage 2 invariant
└─────────────────────────────┘
          │
          │  canon_pc = X @ R_hyp^T   (rotate to rough canonical frame)
          ▼
┌─────────────────────────────┐
│   Stage 2 — ResidualPredictor│  SO(3)-invariant (works in canonical frame)
│                             │
│  InvariantFeatureExtractor  │   inner products φ·V^T → rotation-invariant feats
│                             │
│  PointTransformerBlock × 2  │   local attention over k-NN neighbours
│   (Zhao et al., 2021)       │   position-encoded relative differences
│                             │
│  Output MLP → 6D vector     │   6D continuous rotation representation
│    → R_res [B, 3, 3]        │   → Gram-Schmidt → SO(3)
└─────────────────────────────┘
          │
          │  R_final = R_res @ R_hyp
          │  canon_pc = X @ R_final^T
          ▼
Output: (canonicalized point cloud [B, N, 3], rotation matrix R_final [B, 3, 3])
```

**Why two stages?** Stage 1 gives a rough orientation using globally equivariant features. Stage 2 refines this by looking at fine-grained local structure — but since it operates in an already roughly-aligned frame and uses invariant features, it doesn't need equivariance itself.

### Export variants

Two `.ptl` files are bundled with the app:

| File | Class | What it does |
|------|-------|--------------|
| `eqr_canonicalizer.ptl` | `CanonicalizeWrapper` | Full pipeline (Stage 1 + 2). Most accurate. |
| `eqr_hypothesis_only.ptl` | `HypothesisOnlyWrapper` | Stage 1 only. Faster, lower memory. |

Both return a `(canon_pc, R)` tuple so the app can display the rotation matrix.

---

## Android app

The Android app is built with **Kotlin** and **Jetpack Compose** (Material 3), targeting Android API 29+.

### Screen flow

```
Launch
  └─▶ UploadScreen
        ├── choose RepresentationType: Mesh | 3DGS
        ├── choose ProcessMode: Singular | Batch
        ├── pick file(s) via system file picker
        └── tap Process
              └─▶ ResultsScreen (after preprocessing completes)
                    ├── interactive 3-D viewer (before / after canonicalization)
                    ├── per-cloud Canonicalize button (runs model on demand)
                    ├── Canonicalize All (batch)
                    └── metrics: stability °, consistency °, rotation matrix
```

### Key classes

#### `PointCloudProcessor.kt` — file parsing and preprocessing

Handles all the file I/O. Accepts `.obj`, `.ply`, `.xyz`, `.pcd`, `.txt`, and `.pt` (raw PyTorch tensor) files. For mesh files it performs **area-weighted surface sampling** (identical to `torch_geometric.transforms.SamplePoints`) so that dense regions don't get over-represented. For pure point clouds it sub/up-samples uniformly. After sampling, it **centres** the cloud at the origin (subtracts the centroid) — exactly matching the training-time pipeline.

```
URI  →  parser (ObjParser / PlyParser / XyzParser / PtParser)
     →  sampleFromMesh (area-weighted or vertex-subsampling)
     →  center (subtract centroid)
     →  ProcessedPointCloud (points, sourceFileName)
```

The random seed for sampling is derived from the filename hash so that running the same file in singular mode and batch mode always produces identical point sets.

#### `ModelInference.kt` — PyTorch Mobile inference

Wraps `org.pytorch.Module`. On first use it copies the `.ptl` asset from the APK's `assets/` folder to the device's private storage (PyTorch requires a real filesystem path, not an asset stream). The copy is skipped if the file hasn't changed (size comparison). The model switch is guarded by a `Mutex` to prevent races.

The `canonicalize()` method:
1. Converts `List<Point3D>` → a `float[1][N][3]` tensor
2. Runs a forward pass
3. Unpacks the `(canon_pc, R)` tuple output
4. Returns `List<Point3D>` + the 9-element row-major rotation matrix

#### `PointCloudViewModel.kt` — pipeline coordinator

The ViewModel owns the two `StateFlow`s the UI observes:

- `state: ProcessingState` — `Idle | Loading | Success(clouds) | Error(msg)`
- `canonicalizingIndices: Set<Int>` — which cloud cards are spinning

**`process(uris)`** — runs preprocessing (parse + sample + centre) for all URIs. Does *not* run the neural network yet; that only happens on demand.

**`canonicalize(rotatedPoints, index)`** — takes the cloud as currently rotated in the 3-D viewer (so the user's manual rotations are baked in before inference), runs the model, stores the result, and computes:
  - **Stability (°)**: how consistently the model responds to random re-rotations of the same cloud. Computed by applying 4 random SO(3) rotations, running the model on each, computing the net rotation (`R_random @ R_pred^T`), converting to quaternions, and measuring the RMS angular spread.
  - **Consistency (°)**: across all canonicalized clouds in a batch, how tightly do their predicted rotations cluster? Measured as RMS angular distance from the quaternion mean.

#### `PointCloudRenderer.kt` — custom Canvas 3-D viewer

A pure-Compose `Canvas`-based 3-D point renderer (no OpenGL). It:
- Projects 3D points onto screen using a simple perspective projection
- Sorts points back-to-front for painter's algorithm depth ordering
- Colours points by Z-depth using **viridis** or **plasma** matplotlib colourmaps (5-stop piecewise linear approximations)
- Handles **pinch-to-zoom** and **drag-to-rotate** gestures
- Exposes the current view rotation so the ViewModel can bake it into the input before inference

#### `SettingsDialog.kt` — settings panel

A full-screen dialog with four sections:
- **Appearance**: dark/light mode toggle
- **Point Cloud**: sampling count slider (512–4096, step 256)
- **Visualization**: point radius slider (1–8 dp, step 0.5)
- **Model**: radio buttons to switch between the two model variants

Settings are persisted via `SettingsStore` which wraps `SharedPreferences`. The `StateFlow<AppSettings>` is consumed by both the UI and the ViewModel, so changes take effect immediately on the next `process()` or `canonicalize()` call.

---

## Web UI prototype

`uisrc/` contains a **React + TypeScript + Three.js** prototype that mirrors the Android app's UX as a web page. It is designed in Figma and then coded as a responsive mobile-width layout.

**What it does today:**
- Drag-and-drop file upload (accepts the same file extensions)
- Animated "process" button
- Results view with two side-by-side Three.js viewers (Before / After)
- Metadata panel showing point count, centroid, and Euler angles

**Important:** The web prototype currently uses *simulated* data. After "processing", it generates a random sphere point cloud and applies a random rotation as the "before" state and the centred sphere as the "after" state. It does **not** connect to the EQR model — it is a design/demo scaffold only.

---

## Model export pipeline

Before the Android app can run inference, the trained checkpoint must be converted to a mobile-optimised TorchScript format.

```bash
# From the repo root
python scripts/export_model.py \
    --checkpoint models/eqr_d_phase3_best.pt \
    --output-dir app/src/main/assets/models \
    --num-points 2048
```

What happens inside `export_model.py` → `android_export.py`:

1. **Load checkpoint** — supports both raw `state_dict` files and dicts containing `model_state_dict` + `epoch` + `loss`.
2. **Infer config** — reads tensor shapes from the state dict to reconstruct `hidden_channels`, `out_channels`, and `residual_hidden_dim` automatically — no hard-coded constants.
3. **Build EQR model** — instantiates the full `EQR` class and loads the weights.
4. **Wrap for export** — `CanonicalizeWrapper` and `HypothesisOnlyWrapper` expose simple `(canon_pc, R)` interfaces.
5. **TorchScript trace** — `torch.jit.trace()` (falls back to `torch.jit.script()` on failure).
6. **Mobile optimisation** — calls `torch.utils.mobile_optimizer.optimize_for_mobile()` when available.
7. **Save as Lite** — `._save_for_lite_interpreter()` produces the `.ptl` format required by `pytorch_android_lite`.
8. **Sanity check** — runs a forward pass and prints output tensor shapes.

The exported `.ptl` files are checked in to `app/src/main/assets/models/` and shipped inside the APK. The `build.gradle.kts` marks `.ptl` as `noCompress` so Android doesn't try to compress already-compressed binary data.

---

## End-to-end data flow

```
User picks a .ply file
        │
        ▼ (UploadScreen)
PointCloudPreprocessor.preprocess()
  ├── PlyParser.parse()        reads ASCII PLY header + vertex/face data
  ├── sampleFromMesh()         area-weighted surface sampling → 2048 points
  └── center()                 subtract centroid → zero-mean cloud
        │
        ▼
ProcessedPointCloud(points=[2048 × Point3D], canonicalizedPoints=null)
        │
        ▼ (ResultsScreen — user drags to rotate, taps Canonicalize)
PointCloudViewModel.canonicalize(rotatedPoints, index)
  ├── ensureModelLoaded()      copy .ptl asset → load Module (once)
  ├── CanonicalizationModel.canonicalize(rotatedPoints)
  │     ├── List<Point3D> → Tensor[1, 2048, 3]
  │     ├── Module.forward()   EQR on-device inference
  │     └── Tensor → List<Point3D> + FloatArray(9) rotation matrix
  ├── estimateStabilityDeg()   4 random rotations → RMS quaternion spread
  └── withConsistencyMetric()  across batch → RMS quaternion spread
        │
        ▼
ProcessedPointCloud(
  points            = original (before)
  canonicalizedPoints = EQR output (after)
  predictedRotation = 3×3 rotation matrix
  stabilityDeg      = model's rotation consistency under re-rotations
  consistencyDeg    = batch-level alignment consistency
)
        │
        ▼ (ResultsScreen — PointCloudRenderer)
Interactive side-by-side 3-D Canvas viewer
  + rotation matrix Euler angles (pitch / yaw / roll)
  + stability and consistency metrics
```

---

## Getting started

### Requirements

| Layer | Tooling |
|-------|---------|
| Android app | Android Studio Hedgehog+, JDK 8+, Android SDK 34 |
| Model export | Python ≥ 3.9, PyTorch ≥ 2.0 |
| Web prototype | Node.js ≥ 18 |

### Build the Android app

1. Open the repo root in Android Studio (it will detect `settings.gradle.kts` automatically).
2. Ensure `app/src/main/assets/models/eqr_canonicalizer.ptl` and `eqr_hypothesis_only.ptl` are present (they are checked in). If you need to re-export from a new checkpoint, see the next section.
3. Run on a device or emulator (API 29+): **Run → Run 'app'**.

### Re-export models from a new checkpoint

```bash
pip install torch torchvision
python scripts/export_model.py --checkpoint path/to/checkpoint.pt
```

The script writes the `.ptl` files directly into `app/src/main/assets/models/` and prints sizes and output shapes as a sanity check.

### Run the web prototype

```bash
cd uisrc
npm install
npm run dev
```

Open `http://localhost:5173`. The prototype is self-contained and needs no backend.

### Run the training notebook

Open `notebook/eqr_x_choir.ipynb` in Jupyter. The notebook trains and evaluates the EQR model. A sample `.pt` point cloud for quick testing is in `samplept/`.
