#!/usr/bin/env python3
"""Compare aligned garment boundaries and pattern geometry against baseline.

The private corpus is a directory containing manifest.jsonl and binary PNG
masks. Pattern points are annotated in pixel-space and remain local; reports
contain aggregate values and case IDs only.
"""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

import numpy as np
from PIL import Image


def _mask(root: Path, relative: str) -> np.ndarray:
    path = (root / relative).resolve()
    if root.resolve() not in path.parents or not path.is_file():
        raise ValueError(f"Mask path is missing or outside corpus: {relative}")
    with Image.open(path) as image:
        result = np.asarray(image.convert("L")) >= 128
    if result.ndim != 2 or not result.any():
        raise ValueError(f"Mask is empty or invalid: {relative}")
    return result


def _iou(left: np.ndarray, right: np.ndarray) -> float:
    if left.shape != right.shape:
        raise ValueError("Boundary masks must share dimensions")
    union = np.logical_or(left, right).sum()
    return 1.0 if union == 0 else float(np.logical_and(left, right).sum() / union)


def _pattern_error(points: Any, reference: Any) -> float:
    actual = np.asarray(points, dtype=np.float64)
    expected = np.asarray(reference, dtype=np.float64)
    if actual.ndim != 2 or expected.ndim != 2 or actual.shape != expected.shape or actual.shape[0] < 4 or actual.shape[1] != 2:
        raise ValueError("Pattern landmarks must be matching Nx2 arrays with N >= 4")
    if not np.isfinite(actual).all() or not np.isfinite(expected).all():
        raise ValueError("Pattern landmarks must be finite")
    errors = []
    for i in range(len(actual)):
        for j in range(i + 1, len(actual)):
            reference_distance = float(np.linalg.norm(expected[i] - expected[j]))
            if reference_distance < 1e-6:
                continue
            actual_distance = float(np.linalg.norm(actual[i] - actual[j]))
            errors.append(abs(actual_distance - reference_distance) / reference_distance)
    if not errors:
        raise ValueError("Pattern reference points are degenerate")
    return float(np.mean(errors))


def evaluate_cases(root: Path) -> dict[str, Any]:
    manifest = root / "manifest.jsonl"
    if not manifest.is_file():
        raise ValueError(f"Warp corpus manifest not found: {manifest}")
    cases = []
    seen = set()
    with manifest.open(encoding="utf-8") as stream:
        for line_no, line in enumerate(stream, 1):
            if not line.strip():
                continue
            try:
                item = json.loads(line)
            except json.JSONDecodeError as exc:
                raise ValueError(f"Line {line_no}: invalid JSON") from exc
            case_id = item.get("case_id")
            if not isinstance(case_id, str) or not case_id or case_id in seen:
                raise ValueError(f"Line {line_no}: missing or duplicate case_id")
            seen.add(case_id)
            truth = _mask(root, item["target_boundary_mask"])
            baseline = _mask(root, item["baseline_boundary_mask"])
            aligned = _mask(root, item["aligned_boundary_mask"])
            baseline_iou = _iou(baseline, truth)
            aligned_iou = _iou(aligned, truth)
            baseline_pattern_error = _pattern_error(item["baseline_pattern_points"], item["reference_pattern_points"])
            aligned_pattern_error = _pattern_error(item["aligned_pattern_points"], item["reference_pattern_points"])
            cases.append({
                "case_id": case_id,
                "baseline_boundary_iou": round(baseline_iou, 6),
                "aligned_boundary_iou": round(aligned_iou, 6),
                "boundary_iou_delta": round(aligned_iou - baseline_iou, 6),
                "baseline_pattern_relative_error": round(baseline_pattern_error, 6),
                "aligned_pattern_relative_error": round(aligned_pattern_error, 6),
                "pattern_error_delta": round(aligned_pattern_error - baseline_pattern_error, 6),
            })
    if not cases:
        raise ValueError("Warp corpus contains no cases")
    return {
        "case_count": len(cases),
        "mean_boundary_iou_delta": round(float(np.mean([c["boundary_iou_delta"] for c in cases])), 6),
        "mean_pattern_error_delta": round(float(np.mean([c["pattern_error_delta"] for c in cases])), 6),
        "cases": cases,
        "note": "Descriptive comparison only; no warp is accepted without reviewed visual cases and documented thresholds.",
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cases", required=True, type=Path)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args(argv)
    try:
        report = evaluate_cases(args.cases)
    except (OSError, KeyError, TypeError, ValueError) as exc:
        print(f"Warp evaluation failed: {exc}", file=sys.stderr)
        return 2
    encoded = json.dumps(report, indent=2, sort_keys=True)
    if args.output:
        args.output.write_text(encoded + "\n", encoding="utf-8")
    print(encoded)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
