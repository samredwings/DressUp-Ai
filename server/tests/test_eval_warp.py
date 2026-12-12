import json
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image

from eval_warp import evaluate_cases


class WarpEvaluationTests(unittest.TestCase):
    def test_reports_boundary_and_pattern_distortion_against_baseline(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            truth = np.zeros((16, 16), dtype=np.uint8); truth[4:12, 4:12] = 255
            baseline = np.zeros_like(truth); baseline[2:14, 2:14] = 255
            for name, data in (("truth.png", truth), ("baseline.png", baseline), ("aligned.png", truth)):
                Image.fromarray(data).save(root / name)
            reference = [[0, 0], [10, 0], [10, 10], [0, 10]]
            row = {
                "case_id": "synthetic-case",
                "target_boundary_mask": "truth.png",
                "baseline_boundary_mask": "baseline.png",
                "aligned_boundary_mask": "aligned.png",
                "reference_pattern_points": reference,
                "baseline_pattern_points": [[0, 0], [12, 0], [12, 12], [0, 12]],
                "aligned_pattern_points": reference,
            }
            (root / "manifest.jsonl").write_text(json.dumps(row) + "\n", encoding="utf-8")
            report = evaluate_cases(root)
            self.assertEqual(report["case_count"], 1)
            self.assertGreater(report["mean_boundary_iou_delta"], 0)
            self.assertLess(report["mean_pattern_error_delta"], 0)

    def test_rejects_manifest_paths_outside_corpus(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            row = {"case_id": "bad", "target_boundary_mask": "../bad.png"}
            (root / "manifest.jsonl").write_text(json.dumps(row) + "\n", encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "outside corpus"):
                evaluate_cases(root)


if __name__ == "__main__":
    unittest.main()
