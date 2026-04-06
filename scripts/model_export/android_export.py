from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
from typing import Any, Dict, Optional, Tuple

import torch

from .eqr_d_architecture import CanonicalizeWrapper, EQR, EQRConfig, HypothesisOnlyWrapper


@dataclass(frozen=True)
class ExportArtifactInfo:
    path: Path
    optimized_for_mobile: bool
    size_mb: float


@dataclass(frozen=True)
class ExportResult:
    config: EQRConfig
    full_model: ExportArtifactInfo
    hypothesis_model: ExportArtifactInfo
    full_output_shapes: Tuple[Tuple[int, ...], Tuple[int, ...]]
    hypothesis_output_shapes: Tuple[Tuple[int, ...], Tuple[int, ...]]
    checkpoint_epoch: Optional[Any]
    checkpoint_loss: Optional[Any]


def load_checkpoint_state_dict(checkpoint_path: Path) -> Tuple[Dict[str, torch.Tensor], Optional[Any], Optional[Any]]:
    checkpoint = torch.load(str(checkpoint_path), map_location="cpu", weights_only=False)
    if isinstance(checkpoint, dict) and "model_state_dict" in checkpoint:
        state_dict = checkpoint["model_state_dict"]
        epoch = checkpoint.get("epoch")
        loss = checkpoint.get("loss")
    else:
        state_dict = checkpoint
        epoch = None
        loss = None

    if not isinstance(state_dict, dict):
        raise ValueError(
            "Expected a checkpoint with a state_dict or model_state_dict. "
            f"Got type={type(state_dict)!r}."
        )
    return state_dict, epoch, loss


def infer_config_from_state_dict(state_dict: Dict[str, torch.Tensor], num_neighbors: int = 16) -> EQRConfig:
    try:
        hidden_channels = int(state_dict["hypothesizer.encoder.conv1.map_to_feat.weight"].shape[0])
        out_channels = int(state_dict["hypothesizer.encoder.conv3.map_to_feat.weight"].shape[0])
        residual_hidden_dim = int(state_dict["residual_predictor.point_embed.0.weight"].shape[0])
    except KeyError as exc:
        raise KeyError(
            "Could not infer EQR dimensions from checkpoint keys. "
            "Expected notebook-aligned keys under hypothesizer and residual_predictor."
        ) from exc

    return EQRConfig(
        hidden_channels=hidden_channels,
        out_channels=out_channels,
        residual_hidden_dim=residual_hidden_dim,
        num_neighbors=num_neighbors,
    )


def build_eqr_model(state_dict: Dict[str, torch.Tensor], num_neighbors: int = 16) -> Tuple[EQR, EQRConfig]:
    config = infer_config_from_state_dict(state_dict, num_neighbors=num_neighbors)
    model = EQR(
        hidden_channels=config.hidden_channels,
        out_channels=config.out_channels,
        residual_hidden_dim=config.residual_hidden_dim,
        num_neighbors=config.num_neighbors,
    )
    model.load_state_dict(state_dict)
    model.eval()
    return model, config


def trace_or_script(module: torch.nn.Module, example_input: torch.Tensor) -> torch.jit.ScriptModule:
    try:
        return torch.jit.trace(module, example_input)
    except Exception:
        return torch.jit.script(module)


def optimize_for_mobile_if_available(module: torch.jit.ScriptModule) -> Tuple[torch.jit.ScriptModule, bool]:
    try:
        from torch.utils.mobile_optimizer import optimize_for_mobile
    except ImportError:
        return module, False
    return optimize_for_mobile(module), True


def export_eqr_android_models(
    checkpoint_path: Path,
    output_dir: Path,
    num_points: int,
    full_output_name: str,
    hypothesis_output_name: str,
) -> ExportResult:
    output_dir.mkdir(parents=True, exist_ok=True)

    state_dict, epoch, loss = load_checkpoint_state_dict(checkpoint_path)
    model, config = build_eqr_model(state_dict, num_neighbors=16)

    dummy = torch.randn(1, num_points, 3)

    full_wrapper = CanonicalizeWrapper(model).eval()
    full_ts = trace_or_script(full_wrapper, dummy)
    full_ts, full_optimized = optimize_for_mobile_if_available(full_ts)
    full_path = output_dir / full_output_name
    full_ts._save_for_lite_interpreter(str(full_path))

    hyp_wrapper = HypothesisOnlyWrapper(model).eval()
    hyp_ts = trace_or_script(hyp_wrapper, dummy)
    hyp_ts, hyp_optimized = optimize_for_mobile_if_available(hyp_ts)
    hyp_path = output_dir / hypothesis_output_name
    hyp_ts._save_for_lite_interpreter(str(hyp_path))

    with torch.no_grad():
        canon_full, r_full = full_ts(dummy)
        canon_hyp, r_hyp = hyp_ts(dummy)

    full_shapes = (tuple(canon_full.shape), tuple(r_full.shape))
    hyp_shapes = (tuple(canon_hyp.shape), tuple(r_hyp.shape))

    return ExportResult(
        config=config,
        full_model=ExportArtifactInfo(
            path=full_path,
            optimized_for_mobile=full_optimized,
            size_mb=full_path.stat().st_size / 1e6,
        ),
        hypothesis_model=ExportArtifactInfo(
            path=hyp_path,
            optimized_for_mobile=hyp_optimized,
            size_mb=hyp_path.stat().st_size / 1e6,
        ),
        full_output_shapes=full_shapes,
        hypothesis_output_shapes=hyp_shapes,
        checkpoint_epoch=epoch,
        checkpoint_loss=loss,
    )
