import json
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

from eval_masks import evaluate_holdout, evaluate_record


class MaskEvaluationTests(unittest.TestCase):
    def _sample(self, root: Path, sample_id="sample-1", category="upper_body"):
        masks = root / "masks"
        masks.mkdir(exist_ok=True)
        predicted = np.zeros((8, 8), dtype=np.uint8)
        predicted[2:6, 2:6] = 255
        truth = predicted.copy()
        protected = np.zeros((8, 8), dtype=np.uint8)
        protected[0:2, 0:3] = 255
        for name, data in (("predicted.png", predicted), ("truth.png", truth), ("protected.png", protected)):
            Image.fromarray(data).save(masks / name)
        return {
            "sample_id": sample_id,
            "category": category,
            "source_kind": "synthetic",
            "coverage": {"skin_tone_group": "synthetic-a", "body_shape_group": "synthetic-a", "pose_group": "front"},
            "predicted_mask": "masks/predicted.png",
            "ground_truth_mask": "masks/truth.png",
            "protected_mask": "masks/protected.png",
        }

    def test_perfect_mask_scores_one_and_protected_regions_are_preserved(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            sample = self._sample(root)
            result = evaluate_record(sample, root, 1)
            self.assertEqual(result.iou, 1.0)
            self.assertEqual(result.identity_preservation, 1.0)

    def test_overwriting_protected_pixels_reduces_identity_preservation(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            sample = self._sample(root)
            predicted = np.asarray(Image.open(root / sample["predicted_mask"]).convert("L")).copy()
            predicted[0, 0] = 255
            Image.fromarray(predicted).save(root / sample["predicted_mask"])
            result = evaluate_record(sample, root, 1)
            self.assertLess(result.identity_preservation, 1.0)

    def test_real_person_sample_requires_explicit_evaluation_consent(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            sample = self._sample(root)
            sample["source_kind"] = "volunteer"
            with self.assertRaisesRegex(ValueError, "lacks granted consent"):
                evaluate_record(sample, root, 1)

    def test_real_person_sample_requires_evaluation_scope_and_timestamp(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            sample = self._sample(root)
            sample["source_kind"] = "self"
            sample["consent"] = {"status": "granted", "record_id": "consent-1", "recorded_at": "2026-12-01T10:00:00Z", "scope": ["personal-use"]}
            with self.assertRaisesRegex(ValueError, "scope must include evaluation"):
                evaluate_record(sample, root, 1)

    def test_manifest_report_contains_aggregate_metrics_without_private_image_data(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            sample = self._sample(root)
            (root / "manifest.jsonl").write_text(json.dumps(sample) + "\n", encoding="utf-8")
            report = evaluate_holdout(root)
            self.assertEqual(report["sample_count"], 1)
            self.assertEqual(report["synthetic_sample_count"], 1)
            self.assertEqual(report["overall"]["mean_mask_iou"], 1.0)
            self.assertNotIn("person_image", report)

    def test_holdout_paths_cannot_escape_the_dataset_directory(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            sample = self._sample(root)
            sample["predicted_mask"] = "../../outside.png"
            with self.assertRaisesRegex(ValueError, "inside the holdout directory"):
                evaluate_record(sample, root, 1)


if __name__ == "__main__":
    unittest.main()
