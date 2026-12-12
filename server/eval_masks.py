#!/usr/bin/env python3
"""Evaluate VTON replacement masks against a private, consented holdout.

The manifest contains paths to binary PNG masks, never image bytes. Keep the
holdout directory outside Git. Reports contain aggregate metrics and sample IDs
only; no source photographs or masks are copied into the report.
"""
from __future__ import annotations

import argparse
import json
import sys
from collections import defaultdict
from dataclasses import dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import numpy as np
from PIL import Image

CATEGORIES = {"upper_body", "lower_body", "dresses"}
COVERAGE_FIELDS = ("skin_tone_group", "body_shape_group", "pose_group")


@dataclass(frozen=True)
class SampleMetrics:
    sample_id: str
    category: str
    iou: float
    identity_preservation: float
    source_kind: str


def _load_binary_mask(path: Path) -> np.ndarray:
    if not path.is_file():
        raise ValueError(f"Mask file is missing: {path}")
    with Image.open(path) as image:
        mask = np.asarray(image.convert("L")) >= 128
    if mask.ndim != 2 or mask.size == 0:
        raise ValueError(f"Mask is empty or invalid: {path}")
    return mask


def _validate_consent(record: dict[str, Any], line_number: int) -> str:
    source_kind = record.get("source_kind")
    if source_kind == "synthetic":
        return source_kind
    consent = record.get("consent")
    if not isinstance(consent, dict) or consent.get("status") != "granted":
        raise ValueError(f"Line {line_number}: real-person sample lacks granted consent")
    if not consent.get("record_id") or not consent.get("recorded_at"):
        raise ValueError(f"Line {line_number}: consent record_id and recorded_at are required")
    scope = consent.get("scope")
    if not isinstance(scope, list) or "evaluation" not in scope:
        raise ValueError(f"Line {line_number}: consent scope must include evaluation")
    try:
        timestamp = datetime.fromisoformat(str(consent["recorded_at"]).replace("Z", "+00:00"))
    except ValueError as exc:
        raise ValueError(f"Line {line_number}: consent recorded_at must be ISO-8601") from exc
    if timestamp.tzinfo is None:
        raise ValueError(f"Line {line_number}: consent recorded_at must include a timezone")
    if timestamp > datetime.now(timezone.utc):
        raise ValueError(f"Line {line_number}: consent timestamp is in the future")
    return str(source_kind or "real")


def evaluate_record(record: dict[str, Any], root: Path, line_number: int) -> SampleMetrics:
    sample_id = record.get("sample_id")
    if not isinstance(sample_id, str) or not sample_id.strip():
        raise ValueError(f"Line {line_number}: sample_id is required")
    category = record.get("category")
    if category not in CATEGORIES:
        raise ValueError(f"Line {line_number}: unsupported category {category!r}")
    source_kind = _validate_consent(record, line_number)
    coverage = record.get("coverage")
    if not isinstance(coverage, dict) or any(
        not isinstance(coverage.get(key), str) or not coverage[key].strip()
        for key in COVERAGE_FIELDS
    ):
        raise ValueError(f"Line {line_number}: all coverage groups are required")

    paths = {}
    for key in ("predicted_mask", "ground_truth_mask", "protected_mask"):
        relative = record.get(key)
        if not isinstance(relative, str) or not relative:
            raise ValueError(f"Line {line_number}: {key} path is required")
        candidate = (root / relative).resolve()
        if root.resolve() not in candidate.parents:
            raise ValueError(f"Line {line_number}: {key} must remain inside the holdout directory")
        paths[key] = candidate

    predicted = _load_binary_mask(paths["predicted_mask"])
    expected = _load_binary_mask(paths["ground_truth_mask"])
    protected = _load_binary_mask(paths["protected_mask"])
    if predicted.shape != expected.shape or predicted.shape != protected.shape:
        raise ValueError(f"Line {line_number}: predicted, ground-truth and protected masks must share dimensions")

    intersection = int(np.logical_and(predicted, expected).sum())
    union = int(np.logical_or(predicted, expected).sum())
    iou = 1.0 if union == 0 else intersection / union
    protected_pixels = int(protected.sum())
    if protected_pixels == 0:
        raise ValueError(f"Line {line_number}: protected mask must contain face/hair/hand pixels")
    overwritten = int(np.logical_and(predicted, protected).sum())
    identity_preservation = 1.0 - (overwritten / protected_pixels)
    return SampleMetrics(sample_id, category, iou, identity_preservation, source_kind)


def evaluate_holdout(root: Path, *, require_real_consented: bool = False,
                     require_coverage: bool = False) -> dict[str, Any]:
    manifest = root / "manifest.jsonl"
    if not manifest.is_file():
        raise ValueError(f"Holdout manifest not found: {manifest}")
    samples: list[SampleMetrics] = []
    coverage_values = {field: set() for field in COVERAGE_FIELDS}
    seen_ids: set[str] = set()
    with manifest.open("r", encoding="utf-8") as stream:
        for line_number, line in enumerate(stream, 1):
            if not line.strip():
                continue
            try:
                record = json.loads(line)
            except json.JSONDecodeError as exc:
                raise ValueError(f"Line {line_number}: invalid JSON: {exc.msg}") from exc
            if not isinstance(record, dict):
                raise ValueError(f"Line {line_number}: each manifest row must be an object")
            sample = evaluate_record(record, root, line_number)
            if sample.sample_id in seen_ids:
                raise ValueError(f"Line {line_number}: duplicate sample_id {sample.sample_id!r}")
            seen_ids.add(sample.sample_id)
            for field in COVERAGE_FIELDS:
                coverage_values[field].add(record["coverage"][field])
            samples.append(sample)

    if not samples:
        raise ValueError("The holdout manifest contains no samples")
    real_count = sum(sample.source_kind != "synthetic" for sample in samples)
    categories_seen = {sample.category for sample in samples}
    coverage_report = {key: sorted(values) for key, values in coverage_values.items()}
    coverage_complete = categories_seen == CATEGORIES and all(len(values) >= 2 for values in coverage_values.values())
    if require_real_consented and real_count == 0:
        raise ValueError("No real-person samples with recorded evaluation consent were supplied")
    if require_coverage and not coverage_complete:
        raise ValueError("Holdout coverage is incomplete: require all garment categories and at least two groups per coverage dimension")

    by_category: dict[str, dict[str, Any]] = {}
    for category in sorted(CATEGORIES):
        subset = [sample for sample in samples if sample.category == category]
        if subset:
            by_category[category] = {
                "samples": len(subset),
                "mean_mask_iou": round(sum(s.iou for s in subset) / len(subset), 6),
                "mean_identity_preservation": round(sum(s.identity_preservation for s in subset) / len(subset), 6),
                "sample_ids": sorted(s.sample_id for s in subset),
            }
    return {
        "sample_count": len(samples),
        "real_consented_sample_count": real_count,
        "synthetic_sample_count": len(samples) - real_count,
        "coverage_complete": coverage_complete,
        "categories_seen": sorted(categories_seen),
        "coverage": coverage_report,
        "by_category": by_category,
        "overall": {
            "mean_mask_iou": round(sum(s.iou for s in samples) / len(samples), 6),
            "mean_identity_preservation": round(sum(s.identity_preservation for s in samples) / len(samples), 6),
        },
        "note": "Aggregate evaluation only. Metrics are descriptive; no acceptance threshold is inferred.",
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--holdout", required=True, type=Path)
    parser.add_argument("--require-real-consented", action="store_true")
    parser.add_argument("--require-coverage", action="store_true")
    parser.add_argument("--output", type=Path, help="Optional JSON report path; keep it outside Git if it contains private sample IDs")
    args = parser.parse_args(argv)
    try:
        report = evaluate_holdout(args.holdout, require_real_consented=args.require_real_consented,
                                  require_coverage=args.require_coverage)
    except (OSError, ValueError) as exc:
        print(f"Mask evaluation failed: {exc}", file=sys.stderr)
        return 2
    encoded = json.dumps(report, indent=2, sort_keys=True)
    if args.output:
        args.output.write_text(encoded + "\n", encoding="utf-8")
    print(encoded)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
