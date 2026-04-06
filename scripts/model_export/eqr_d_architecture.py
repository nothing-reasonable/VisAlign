from __future__ import annotations

from dataclasses import dataclass
from typing import Tuple

import torch
import torch.nn as nn
import torch.nn.functional as F

EPS = 1e-6


@dataclass(frozen=True)
class EQRConfig:
    hidden_channels: int = 64
    out_channels: int = 128
    residual_hidden_dim: int = 256
    num_neighbors: int = 16


class VNLinear(nn.Module):
    def __init__(self, in_channels: int, out_channels: int):
        super().__init__()
        self.map_to_feat = nn.Linear(in_channels, out_channels, bias=False)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        x_out = self.map_to_feat(x.transpose(1, -1)).transpose(1, -1)
        return x_out


class VNLeakyReLU(nn.Module):
    def __init__(self, in_channels: int, share_nonlinearity: bool = False, negative_slope: float = 0.2):
        super().__init__()
        if share_nonlinearity:
            self.map_to_dir = nn.Linear(in_channels, 1, bias=False)
        else:
            self.map_to_dir = nn.Linear(in_channels, in_channels, bias=False)
        self.negative_slope = negative_slope

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        d = self.map_to_dir(x.transpose(1, -1)).transpose(1, -1)
        dotprod = (x * d).sum(2, keepdim=True)
        mask = (dotprod >= 0).float()
        d_norm_sq = (d * d).sum(2, keepdim=True)
        x_out = self.negative_slope * x + (1 - self.negative_slope) * (
            mask * x + (1 - mask) * (x - (dotprod / (d_norm_sq + EPS)) * d)
        )
        return x_out


class VNBatchNorm(nn.Module):
    def __init__(self, num_features: int, dim: int):
        super().__init__()
        self.dim = dim
        if dim in (3, 4):
            self.bn = nn.BatchNorm1d(num_features)
        elif dim == 5:
            self.bn = nn.BatchNorm2d(num_features)
        else:
            raise ValueError(f"Unsupported VNBatchNorm dim={dim}")

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        norm = torch.norm(x, dim=2) + EPS
        norm_bn = self.bn(norm)
        norm = norm.unsqueeze(2)
        norm_bn = norm_bn.unsqueeze(2)
        x = x / norm * norm_bn
        return x


class VNLinearLeakyReLU(nn.Module):
    def __init__(
        self,
        in_channels: int,
        out_channels: int,
        dim: int = 5,
        share_nonlinearity: bool = False,
        negative_slope: float = 0.2,
    ):
        super().__init__()
        self.negative_slope = negative_slope
        self.map_to_feat = nn.Linear(in_channels, out_channels, bias=False)
        self.batchnorm = VNBatchNorm(out_channels, dim=dim)
        if share_nonlinearity:
            self.map_to_dir = nn.Linear(in_channels, 1, bias=False)
        else:
            self.map_to_dir = nn.Linear(in_channels, out_channels, bias=False)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        p = self.map_to_feat(x.transpose(1, -1)).transpose(1, -1)
        p = self.batchnorm(p)
        d = self.map_to_dir(x.transpose(1, -1)).transpose(1, -1)
        dotprod = (p * d).sum(2, keepdim=True)
        mask = (dotprod >= 0).float()
        d_norm_sq = (d * d).sum(2, keepdim=True)
        x_out = self.negative_slope * p + (1 - self.negative_slope) * (
            mask * p + (1 - mask) * (p - (dotprod / (d_norm_sq + EPS)) * d)
        )
        return x_out


class VNMaxPool(nn.Module):
    def __init__(self, in_channels: int):
        super().__init__()
        self.map_to_dir = nn.Linear(in_channels, in_channels, bias=False)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        d = self.map_to_dir(x.transpose(1, -1)).transpose(1, -1)
        dotprod = (x * d).sum(2, keepdim=True)
        idx = dotprod.max(dim=-1, keepdim=False)[1]
        index_tuple = torch.meshgrid([torch.arange(j, device=x.device) for j in x.size()[:-1]], indexing="ij") + (idx,)
        x_max = x[index_tuple]
        return x_max


class VNEncoder(nn.Module):
    """SO(3)-equivariant encoder: R^{N x 3} -> R^{C x 3 x N}."""

    def __init__(self, in_channels: int = 1, hidden_channels: int = 64, out_channels: int = 128):
        super().__init__()
        self.conv1 = VNLinearLeakyReLU(in_channels, hidden_channels, dim=4)
        self.conv2 = VNLinearLeakyReLU(hidden_channels, hidden_channels, dim=4)
        self.conv3 = VNLinearLeakyReLU(hidden_channels, out_channels, dim=4)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        x = x.permute(0, 2, 1).unsqueeze(1)
        x = self.conv1(x)
        x = self.conv2(x)
        x = self.conv3(x)
        return x


class VNInvariantLayer(nn.Module):
    """Produces SO(3)-equivariant frame V: R^{C x 3 x N} -> R^{3 x 3 x N}."""

    def __init__(self, in_channels: int):
        super().__init__()
        self.vn1 = VNLinearLeakyReLU(in_channels, in_channels // 2, dim=4)
        self.vn2 = VNLinearLeakyReLU(in_channels // 2, in_channels // 4, dim=4)
        self.vn_lin = VNLinear(in_channels // 4, 3)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        x = self.vn1(x)
        x = self.vn2(x)
        v = self.vn_lin(x)
        return v


class RotationPredictor(nn.Module):
    """SO(3)-equivariant: reduces C->2, mean-pools, Gram-Schmidt -> SO(3)."""

    def __init__(self, in_channels: int):
        super().__init__()
        self.vn_lin = VNLinear(in_channels, 2)

    def forward(self, x: torch.Tensor) -> torch.Tensor:
        basis = self.vn_lin(x)
        basis = basis.mean(dim=-1)
        v1 = basis[:, 0, :]
        v2 = basis[:, 1, :]
        e1 = F.normalize(v1, dim=-1)
        dot = (v2 * e1).sum(dim=-1, keepdim=True)
        e2_proj = v2 - dot * e1
        e2 = F.normalize(e2_proj, dim=-1, eps=1e-6)
        e3 = torch.cross(e1, e2, dim=-1)
        r = torch.stack([e1, e2, e3], dim=1)
        return r


class OrientationHypothesizer(nn.Module):
    """h = psi o phi, SO(3)-equivariant."""

    def __init__(self, hidden_channels: int = 64, out_channels: int = 128):
        super().__init__()
        self.encoder = VNEncoder(1, hidden_channels, out_channels)
        self.rotation_predictor = RotationPredictor(out_channels)
        self.inv_layer = VNInvariantLayer(out_channels)

    def forward(self, x: torch.Tensor) -> Tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
        equiv_feat = self.encoder(x)
        r_hyp = self.rotation_predictor(equiv_feat)
        v = self.inv_layer(equiv_feat)
        return r_hyp, equiv_feat, v


class InvariantFeatureExtractor(nn.Module):
    """phi(PR)(VR)^T = phi(P)V^T, SO(3)-invariant via inner products."""

    def __init__(self, in_channels: int, frame_channels: int = 3):
        super().__init__()
        self.in_channels = in_channels
        self.frame_channels = frame_channels

    def forward(self, phi_feat: torch.Tensor, v_feat: torch.Tensor) -> torch.Tensor:
        inv_feat = torch.einsum("bcin,bdin->bcdn", phi_feat, v_feat)
        b, c, d, n = inv_feat.shape
        return inv_feat.permute(0, 3, 1, 2).reshape(b, n, c * d)


class PointTransformerLayer(nn.Module):
    """Point Transformer layer (Zhao et al., 2021)."""

    def __init__(self, in_dim: int, out_dim: int | None = None, num_neighbors: int = 16):
        super().__init__()
        out_dim = out_dim or in_dim
        self.num_neighbors = num_neighbors
        self.phi = nn.Linear(in_dim, out_dim)
        self.psi = nn.Linear(in_dim, out_dim)
        self.alpha = nn.Linear(in_dim, out_dim)
        self.pos_enc = nn.Sequential(nn.Linear(3, out_dim), nn.ReLU(), nn.Linear(out_dim, out_dim))
        self.gamma = nn.Sequential(nn.Linear(out_dim, out_dim), nn.ReLU(), nn.Linear(out_dim, out_dim))
        self.out_dim = out_dim

    def forward(self, x: torch.Tensor, pos: torch.Tensor) -> torch.Tensor:
        b, n, _ = x.shape
        k = min(self.num_neighbors, n)
        with torch.no_grad():
            dists = torch.cdist(pos, pos)
            _, knn_idx = dists.topk(k, dim=-1, largest=False)
        batch_idx = torch.arange(b, device=x.device).view(b, 1, 1).expand(b, n, k)
        x_neighbors = x[batch_idx, knn_idx]
        pos_neighbors = pos[batch_idx, knn_idx]

        phi_x = self.phi(x).unsqueeze(2)
        psi_x = self.psi(x_neighbors)
        alpha_x = self.alpha(x_neighbors)

        pos_diff = pos.unsqueeze(2) - pos_neighbors
        delta = self.pos_enc(pos_diff)

        attn_input = phi_x - psi_x + delta
        attn_weights = self.gamma(attn_input)
        attn_weights = F.softmax(attn_weights, dim=2)

        out = (attn_weights * (alpha_x + delta)).sum(dim=2)
        return out


class PointTransformerBlock(nn.Module):
    def __init__(self, dim: int, num_neighbors: int = 16):
        super().__init__()
        self.linear_in = nn.Linear(dim, dim)
        self.pt_layer = PointTransformerLayer(dim, dim, num_neighbors)
        self.linear_out = nn.Linear(dim, dim)

    def forward(self, x: torch.Tensor, pos: torch.Tensor) -> torch.Tensor:
        identity = x
        x = self.linear_in(x)
        x = self.pt_layer(x, pos)
        x = self.linear_out(x)
        x = x + identity
        return x


class ResidualPredictor(nn.Module):
    """SO(3)-invariant continuous residual predictor: 6D -> Gram-Schmidt -> SO(3)."""

    def __init__(
        self,
        in_channels: int = 128,
        hidden_dim: int = 256,
        inv_feat_channels: int = 3,
        num_neighbors: int = 16,
    ):
        super().__init__()
        self.inv_feat_extractor = InvariantFeatureExtractor(in_channels, inv_feat_channels)
        inv_feat_dim = in_channels * inv_feat_channels
        self.point_embed = nn.Sequential(nn.Linear(3, hidden_dim), nn.ReLU(), nn.Linear(hidden_dim, hidden_dim))
        self.feat_embed = nn.Sequential(nn.Linear(inv_feat_dim, hidden_dim), nn.ReLU(), nn.Linear(hidden_dim, hidden_dim))
        self.pt_block1 = PointTransformerBlock(hidden_dim, num_neighbors)
        self.pt_block2 = PointTransformerBlock(hidden_dim, num_neighbors)
        self.out_mlp = nn.Sequential(
            nn.Linear(hidden_dim, hidden_dim),
            nn.ReLU(),
            nn.Linear(hidden_dim, hidden_dim // 2),
            nn.ReLU(),
            nn.Linear(hidden_dim // 2, 6),
        )

    def forward(self, canon_pc: torch.Tensor, phi_feat: torch.Tensor, v_feat: torch.Tensor) -> torch.Tensor:
        inv_feat = self.inv_feat_extractor(phi_feat, v_feat)
        point_emb = self.point_embed(canon_pc)
        feat_emb = self.feat_embed(inv_feat)
        combined = point_emb + feat_emb
        combined = self.pt_block1(combined, canon_pc)
        combined = self.pt_block2(combined, canon_pc)
        pooled = combined.mean(dim=1)
        out = self.out_mlp(pooled)
        v1 = out[:, :3]
        v2 = out[:, 3:]
        e1 = F.normalize(v1, dim=-1)
        e2_proj = v2 - (v2 * e1).sum(dim=-1, keepdim=True) * e1
        e2 = F.normalize(e2_proj, dim=-1, eps=1e-6)
        e3 = torch.cross(e1, e2, dim=-1)
        r_residual = torch.stack([e1, e2, e3], dim=1)
        return r_residual


class EQR(nn.Module):
    """Equivariant Quotient-Residual pipeline."""

    def __init__(
        self,
        hidden_channels: int = 64,
        out_channels: int = 128,
        residual_hidden_dim: int = 256,
        num_neighbors: int = 16,
    ):
        super().__init__()
        self.hypothesizer = OrientationHypothesizer(hidden_channels, out_channels)
        self.residual_predictor = ResidualPredictor(
            out_channels,
            residual_hidden_dim,
            inv_feat_channels=3,
            num_neighbors=num_neighbors,
        )

    def forward(self, x: torch.Tensor) -> Tuple[torch.Tensor, torch.Tensor, torch.Tensor, torch.Tensor]:
        r_hyp, equiv_feat, v_feat = self.hypothesizer(x)
        canon_pc = x @ r_hyp.transpose(-1, -2)
        r_res = self.residual_predictor(canon_pc, equiv_feat, v_feat)
        r_final = r_res @ r_hyp
        return r_final, r_hyp, r_res, equiv_feat

    def forward_hypothesis_only(self, x: torch.Tensor) -> Tuple[torch.Tensor, torch.Tensor, torch.Tensor]:
        r_hyp, equiv_feat, v_feat = self.hypothesizer(x)
        return r_hyp, equiv_feat, v_feat

    def canonicalize(self, x: torch.Tensor) -> torch.Tensor:
        r_final, _, _, _ = self.forward(x)
        return x @ r_final.transpose(-1, -2)


class CanonicalizeWrapper(nn.Module):
    """Mobile export wrapper: returns (canon_pc, R_final)."""

    def __init__(self, eqr: EQR):
        super().__init__()
        self.eqr = eqr

    def forward(self, x: torch.Tensor) -> Tuple[torch.Tensor, torch.Tensor]:
        r_final, _, _, _ = self.eqr(x)
        canon_pc = x @ r_final.transpose(-1, -2)
        return canon_pc, r_final


class HypothesisOnlyWrapper(nn.Module):
    """Mobile export wrapper: returns (canon_pc, R_hyp)."""

    def __init__(self, eqr: EQR):
        super().__init__()
        self.hypothesizer = eqr.hypothesizer

    def forward(self, x: torch.Tensor) -> Tuple[torch.Tensor, torch.Tensor]:
        r_hyp, _, _ = self.hypothesizer(x)
        canon_pc = x @ r_hyp.transpose(-1, -2)
        return canon_pc, r_hyp
