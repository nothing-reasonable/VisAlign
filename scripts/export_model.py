"""Export notebook-aligned EQR Experiment D checkpoints to Android .ptl files.

Defaults:
  - Checkpoint: models/eqr_d_phase3_best.pt
  - Outputs:
      app/src/main/assets/models/eqr_canonicalizer.ptl
      app/src/main/assets/models/eqr_hypothesis_only.ptl
"""

from __future__ import annotations

import argparse
from pathlib import Path

from model_export.android_export import export_eqr_android_models


DEFAULT_NUM_POINTS = 2048


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        description="Export notebook-aligned EQR Experiment D checkpoints for Android PyTorch Lite."
    )
    parser.add_argument(
        "--checkpoint",
        type=str,
        default="models/eqr_d_phase3_best.pt",
        help="Path to checkpoint (.pt) containing model_state_dict or a raw state_dict.",
    )
    parser.add_argument(
        "--output-dir",
        type=str,
        default="app/src/main/assets/models",
        help="Directory where exported .ptl files are written.",
    )
    parser.add_argument(
        "--num-points",
        type=int,
        default=DEFAULT_NUM_POINTS,
        help="Trace-time point count. Should match Android preprocessing point count.",
    )
    parser.add_argument(
        "--full-output",
        type=str,
        default="eqr_canonicalizer.ptl",
        help="Output filename for full pipeline model.",
    )
    parser.add_argument(
        "--hyp-output",
        type=str,
        default="eqr_hypothesis_only.ptl",
        help="Output filename for hypothesis-only model.",
    )
    return parser


def main() -> None:
    args = build_parser().parse_args()
    project_root = Path(__file__).resolve().parents[1]

    checkpoint_path = (project_root / args.checkpoint).resolve()
    output_dir = (project_root / args.output_dir).resolve()

    print(f"[1/4] Loading checkpoint: {checkpoint_path}")
    if not checkpoint_path.exists():
        raise FileNotFoundError(f"Checkpoint not found: {checkpoint_path}")

    print("[2/4] Exporting Android Lite models from notebook-aligned EQR Experiment D architecture")
    result = export_eqr_android_models(
        checkpoint_path=checkpoint_path,
        output_dir=output_dir,
        num_points=args.num_points,
        full_output_name=args.full_output,
        hypothesis_output_name=args.hyp_output,
    )

    print("[3/4] Export summary")
    print(
        "  Config: "
        f"hidden={result.config.hidden_channels}, "
        f"out={result.config.out_channels}, "
        f"residual_hidden={result.config.residual_hidden_dim}, "
        f"neighbors={result.config.num_neighbors}"
    )
    if result.checkpoint_epoch is not None:
        print(f"  Checkpoint metadata: epoch={result.checkpoint_epoch}, loss={result.checkpoint_loss}")
    print(
        f"  Full: {result.full_model.path} "
        f"({result.full_model.size_mb:.1f} MB, optimized={result.full_model.optimized_for_mobile})"
    )
    print(
        f"  Hyp : {result.hypothesis_model.path} "
        f"({result.hypothesis_model.size_mb:.1f} MB, optimized={result.hypothesis_model.optimized_for_mobile})"
    )

    print("[4/4] Sanity output shapes")
    print(
        "  Full: canon_pc={}, R={}".format(
            list(result.full_output_shapes[0]),
            list(result.full_output_shapes[1]),
        )
    )
    print(
        "  Hyp : canon_pc={}, R={}".format(
            list(result.hypothesis_output_shapes[0]),
            list(result.hypothesis_output_shapes[1]),
        )
    )
    print("\nExport complete.")


if __name__ == "__main__":
    main()
