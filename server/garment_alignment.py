"""Validated thin-plate-spline garment alignment with a safe baseline fallback.

Coordinates are pixel-space (x, y), origin at the top-left. The eight named
landmarks must be supplied in canonical order for both garment and target.
Only pixels inside the target control-point convex hull are TPS-warped; pixels
outside the hull retain the previous resized-garment baseline, avoiding TPS
extrapolation into unconstrained regions.
"""
from __future__ import annotations

from dataclasses import dataclass
from typing import Any

import numpy as np
from PIL import Image

LANDMARK_ORDER = (
    "neck_left", "neck_right", "shoulder_left", "shoulder_right",
    "waist_left", "waist_right", "hem_left", "hem_right",
)
MIN_VISIBILITY = 0.5
MIN_LANDMARK_DISTANCE = 2.0
MAX_TPS_CONDITION = 1e12


@dataclass(frozen=True)
class AlignmentResult:
    image: Image.Image
    used_tps: bool
    fallback_reason: str | None
    warped_pixel_count: int
    baseline_pixel_count: int


class LandmarkValidationError(ValueError):
    pass


def _read_landmarks(items: Any, size: tuple[int, int], label: str) -> np.ndarray:
    if not isinstance(items, (list, tuple)) or len(items) != len(LANDMARK_ORDER):
        raise LandmarkValidationError(f"{label} must contain exactly {len(LANDMARK_ORDER)} ordered landmarks")
    width, height = size
    points = []
    names = []
    for item in items:
        if not isinstance(item, dict):
            raise LandmarkValidationError(f"{label} entries must be objects")
        name = item.get("name")
        names.append(name)
        try:
            x, y = float(item["x"]), float(item["y"])
            visibility = float(item.get("visibility", 1.0))
        except (KeyError, TypeError, ValueError) as exc:
            raise LandmarkValidationError(f"{label} coordinates/visibility are invalid") from exc
        if not np.isfinite((x, y, visibility)).all():
            raise LandmarkValidationError(f"{label} contains non-finite coordinates")
        if visibility < MIN_VISIBILITY:
            raise LandmarkValidationError(f"{label} landmark {name!r} is not sufficiently visible")
        if not (0 <= x < width and 0 <= y < height):
            raise LandmarkValidationError(f"{label} landmark {name!r} is outside image bounds")
        points.append((x, y))
    if tuple(names) != LANDMARK_ORDER:
        raise LandmarkValidationError(f"{label} landmark names/order do not match the canonical contract")
    points_array = np.asarray(points, dtype=np.float64)
    distances = np.linalg.norm(points_array[:, None, :] - points_array[None, :, :], axis=2)
    distances += np.eye(len(points_array)) * (MIN_LANDMARK_DISTANCE + 1)
    if float(distances.min()) < MIN_LANDMARK_DISTANCE:
        raise LandmarkValidationError(f"{label} contains duplicate or near-duplicate landmarks")
    if np.linalg.matrix_rank(points_array - points_array.mean(axis=0)) < 2:
        raise LandmarkValidationError(f"{label} landmarks are collinear")
    return points_array


def _convex_hull(points: np.ndarray) -> np.ndarray:
    ordered = sorted(map(tuple, points.tolist()))
    if len(ordered) < 3:
        raise LandmarkValidationError("At least three non-collinear landmarks are required")

    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    lower = []
    for point in ordered:
        while len(lower) >= 2 and cross(lower[-2], lower[-1], point) <= 0:
            lower.pop()
        lower.append(point)
    upper = []
    for point in reversed(ordered):
        while len(upper) >= 2 and cross(upper[-2], upper[-1], point) <= 0:
            upper.pop()
        upper.append(point)
    hull = np.asarray(lower[:-1] + upper[:-1], dtype=np.float64)
    area = 0.5 * abs(float(np.dot(hull[:, 0], np.roll(hull[:, 1], -1)) -
                             np.dot(hull[:, 1], np.roll(hull[:, 0], -1))))
    if area < 4.0:
        raise LandmarkValidationError("Target landmark control hull is degenerate")
    return hull


def _inside_convex_hull(points: np.ndarray, hull: np.ndarray) -> np.ndarray:
    inside = np.ones(len(points), dtype=bool)
    for index in range(len(hull)):
        a = hull[index]
        b = hull[(index + 1) % len(hull)]
        cross = (b[0] - a[0]) * (points[:, 1] - a[1]) - (b[1] - a[1]) * (points[:, 0] - a[0])
        inside &= cross >= -1e-6
    return inside


def _tps_weights(control_points: np.ndarray, values: np.ndarray) -> np.ndarray:
    delta = control_points[:, None, :] - control_points[None, :, :]
    radius_squared = np.sum(delta * delta, axis=2)
    kernel = np.zeros_like(radius_squared)
    nonzero = radius_squared > 0
    kernel[nonzero] = radius_squared[nonzero] * np.log(radius_squared[nonzero] + 1e-12)
    polynomial = np.column_stack((np.ones(len(control_points)), control_points))
    system = np.block([
        [kernel, polynomial],
        [polynomial.T, np.zeros((3, 3), dtype=np.float64)],
    ])
    condition = float(np.linalg.cond(system))
    if not np.isfinite(condition) or condition > MAX_TPS_CONDITION:
        raise LandmarkValidationError("Landmark configuration is numerically degenerate")
    rhs = np.vstack((values, np.zeros((3, values.shape[1]), dtype=np.float64)))
    try:
        return np.linalg.solve(system, rhs)
    except np.linalg.LinAlgError as exc:
        raise LandmarkValidationError("Thin-plate-spline solve failed") from exc


def _sample_bilinear(image: np.ndarray, coordinates: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    height, width = image.shape[:2]
    x, y = coordinates[:, 0], coordinates[:, 1]
    valid = np.isfinite(coordinates).all(axis=1) & (x >= 0) & (x <= width - 1) & (y >= 0) & (y <= height - 1)
    x0 = np.floor(np.clip(x, 0, width - 1)).astype(np.int64)
    y0 = np.floor(np.clip(y, 0, height - 1)).astype(np.int64)
    x1 = np.minimum(x0 + 1, width - 1)
    y1 = np.minimum(y0 + 1, height - 1)
    dx = (x - x0)[:, None]
    dy = (y - y0)[:, None]
    top = image[y0, x0].astype(np.float64) * (1 - dx) + image[y0, x1].astype(np.float64) * dx
    bottom = image[y1, x0].astype(np.float64) * (1 - dx) + image[y1, x1].astype(np.float64) * dx
    sampled = top * (1 - dy) + bottom * dy
    return np.clip(sampled, 0, 255).astype(np.uint8), valid


def align_garment_tps(garment: Image.Image, source_landmarks: Any,
                      target_landmarks: Any, output_size: tuple[int, int]) -> AlignmentResult:
    """Warp garment with inverse TPS inside the target hull; baseline elsewhere.

    Invalid/missing/degenerate landmarks return the previous resized-garment
    path and a visible fallback reason. No TPS extrapolation is applied outside
    the target landmark convex hull.
    """
    if not isinstance(garment, Image.Image):
        raise TypeError("garment must be a PIL image")
    width, height = output_size
    if width < 2 or height < 2:
        raise ValueError("output_size must be at least 2x2")
    baseline = garment.convert("RGBA").resize(output_size, Image.Resampling.LANCZOS)
    try:
        source_points = _read_landmarks(source_landmarks, garment.size, "source")
        target_points = _read_landmarks(target_landmarks, output_size, "target")
        hull = _convex_hull(target_points)
        weights = _tps_weights(target_points, source_points)

        min_x = max(0, int(np.floor(hull[:, 0].min())))
        max_x = min(width - 1, int(np.ceil(hull[:, 0].max())))
        min_y = max(0, int(np.floor(hull[:, 1].min())))
        max_y = min(height - 1, int(np.ceil(hull[:, 1].max())))
        grid_x, grid_y = np.meshgrid(np.arange(min_x, max_x + 1), np.arange(min_y, max_y + 1))
        target_grid = np.column_stack((grid_x.ravel(), grid_y.ravel())).astype(np.float64)
        inside = _inside_convex_hull(target_grid, hull)
        constrained = target_grid[inside]
        if not len(constrained):
            raise LandmarkValidationError("No output pixels lie inside the landmark control hull")

        delta = constrained[:, None, :] - target_points[None, :, :]
        radius_squared = np.sum(delta * delta, axis=2)
        kernel = np.zeros_like(radius_squared)
        nonzero = radius_squared > 0
        kernel[nonzero] = radius_squared[nonzero] * np.log(radius_squared[nonzero] + 1e-12)
        polynomial = np.column_stack((np.ones(len(constrained)), constrained))
        mapped = np.column_stack((kernel, polynomial)) @ weights

        source = np.asarray(garment.convert("RGBA"))
        sampled, valid = _sample_bilinear(source, mapped)
        output = np.asarray(baseline).copy()
        hull_indices = np.flatnonzero(inside)
        target_indices = constrained.astype(np.int64)
        valid_targets = target_indices[valid]
        if len(valid_targets):
            output[valid_targets[:, 1], valid_targets[:, 0]] = sampled[valid]
        warped_count = int(valid.sum())
        baseline_count = width * height - warped_count
        if warped_count == 0:
            raise LandmarkValidationError("TPS mapped no pixels into the source garment; baseline retained")
        return AlignmentResult(Image.fromarray(output, mode="RGBA"), True,
                               "baseline retained outside control hull or source bounds",
                               warped_count, baseline_count)
    except (LandmarkValidationError, np.linalg.LinAlgError) as exc:
        return AlignmentResult(baseline, False, str(exc), 0, width * height)
