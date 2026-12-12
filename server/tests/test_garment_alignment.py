import unittest

import numpy as np
from PIL import Image

from garment_alignment import LANDMARK_ORDER, align_garment_tps


def points(width, height, scale=1.0, offset=(0, 0)):
    coords = [
        (30, 15), (70, 15), (15, 35), (85, 35),
        (25, 65), (75, 65), (20, 90), (80, 90),
    ]
    return [
        {"name": name, "x": x * scale + offset[0], "y": y * scale + offset[1], "visibility": 0.99}
        for name, (x, y) in zip(LANDMARK_ORDER, coords)
    ]


class GarmentAlignmentTests(unittest.TestCase):
    def test_valid_landmarks_run_tps_and_report_baseline_outside_control_hull(self):
        yy, xx = np.mgrid[0:100, 0:100]
        image = np.stack((xx * 2, yy * 2, (xx + yy), np.full_like(xx, 255)), axis=-1).clip(0, 255).astype(np.uint8)
        garment = Image.fromarray(image, "RGBA")
        result = align_garment_tps(garment, points(100, 100), points(100, 100), (100, 100))
        self.assertTrue(result.used_tps)
        self.assertGreater(result.warped_pixel_count, 0)
        self.assertGreater(result.baseline_pixel_count, 0)
        self.assertIn("outside control hull", result.fallback_reason)
        self.assertEqual(result.image.size, (100, 100))

    def test_missing_landmarks_fall_back_to_previous_resize_path_observably(self):
        garment = Image.new("RGB", (100, 100), (120, 30, 50))
        result = align_garment_tps(garment, [], points(100, 100), (80, 80))
        self.assertFalse(result.used_tps)
        self.assertIn("exactly 8", result.fallback_reason)
        self.assertEqual(result.image.size, (80, 80))
        self.assertEqual(result.image.getpixel((0, 0))[:3], (120, 30, 50))

    def test_misordered_landmarks_fall_back(self):
        garment = Image.new("RGB", (100, 100), "white")
        source = points(100, 100)
        source[0], source[1] = source[1], source[0]
        result = align_garment_tps(garment, source, points(100, 100), (100, 100))
        self.assertFalse(result.used_tps)
        self.assertIn("names/order", result.fallback_reason)

    def test_low_visibility_and_out_of_bounds_points_fall_back(self):
        garment = Image.new("RGB", (100, 100), "white")
        low = points(100, 100)
        low[0]["visibility"] = 0.1
        result = align_garment_tps(garment, low, points(100, 100), (100, 100))
        self.assertFalse(result.used_tps)
        self.assertIn("not sufficiently visible", result.fallback_reason)
        outside = points(100, 100)
        outside[0]["x"] = 1000
        result = align_garment_tps(garment, outside, points(100, 100), (100, 100))
        self.assertFalse(result.used_tps)
        self.assertIn("outside image bounds", result.fallback_reason)

    def test_degenerate_control_points_fall_back(self):
        garment = Image.new("RGB", (100, 100), "white")
        source = points(100, 100)
        for item in source:
            item["y"] = 50
        result = align_garment_tps(garment, source, points(100, 100), (100, 100))
        self.assertFalse(result.used_tps)
        self.assertIn("collinear", result.fallback_reason)


if __name__ == "__main__":
    unittest.main()
