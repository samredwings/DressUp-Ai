import base64
import io
import unittest
import time
from concurrent.futures import ThreadPoolExecutor

from PIL import Image

from colab_runtime import (
    ALLOWED_CATEGORIES,
    ColabTryOnRuntime,
    decode_image_data_uri,
    LeffaDressCodePredictor,
    patch_leffa_checkpoint_loading,
    protect_identity_regions,
)


def image_data_uri(color=(20, 60, 90)):
    image = Image.new("RGB", (96, 128), color)
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    return "data:image/png;base64," + base64.b64encode(buffer.getvalue()).decode("ascii")


class ColabRuntimeTests(unittest.TestCase):
    def test_all_api_categories_are_supported(self):
        self.assertEqual(ALLOWED_CATEGORIES, {"upper_body", "lower_body", "dresses"})

    def test_person_and_selected_garment_reach_model_with_category(self):
        calls = []

        def fake_predictor(person, garment, category, seed):
            calls.append((person.getpixel((0, 0)), garment.getpixel((0, 0)), category, seed))
            return Image.new("RGB", (96, 128), (180, 20, 40))

        runtime = ColabTryOnRuntime(fake_predictor)
        response = runtime.process(image_data_uri((10, 20, 30)), image_data_uri((70, 80, 90)), "lower_body")
        self.assertEqual(len(calls), 1)
        self.assertEqual(calls[0][:3], ((10, 20, 30), (70, 80, 90), "lower_body"))
        self.assertGreaterEqual(calls[0][3], 0)
        self.assertEqual(response["status"], "success")
        generated = decode_image_data_uri(response["image"])
        actual = generated.getpixel((0, 0))
        self.assertTrue(all(abs(a - b) <= 3 for a, b in zip(actual, (180, 20, 40))))

    def test_invalid_category_fails_before_model_call(self):
        called = []
        runtime = ColabTryOnRuntime(lambda *_: called.append(True))
        with self.assertRaisesRegex(ValueError, "Invalid category"):
            runtime.process(image_data_uri(), image_data_uri(), "unknown")
        self.assertEqual(called, [])

    def test_seed_is_forwarded_and_returned_without_modification(self):
        seeds = []
        runtime = ColabTryOnRuntime(lambda _person, _garment, _category, seed: (
            seeds.append(seed) or Image.new("RGB", (96, 128), (1, 2, 3))
        ))
        result = runtime.process(image_data_uri(), image_data_uri(), "upper_body", 0)
        self.assertEqual(seeds, [0])
        self.assertEqual(result["seed"], 0)

    def test_invalid_seed_is_rejected_before_model_call(self):
        calls = []
        runtime = ColabTryOnRuntime(lambda *_: calls.append(True))
        for seed in (-1, 2**31, 1.5, True, "42"):
            with self.subTest(seed=seed), self.assertRaisesRegex(ValueError, "Seed"):
                runtime.process(image_data_uri(), image_data_uri(), "upper_body", seed)
        self.assertEqual(calls, [])

    def test_gpu_predictor_access_is_serialized_across_requests(self):
        active = 0
        maximum_active = 0
        lock = __import__("threading").Lock()

        def predictor(_person, _garment, _category, _seed):
            nonlocal active, maximum_active
            with lock:
                active += 1
                maximum_active = max(maximum_active, active)
            time.sleep(0.04)
            with lock:
                active -= 1
            return Image.new("RGB", (96, 128), (1, 2, 3))

        runtime = ColabTryOnRuntime(predictor)
        with ThreadPoolExecutor(max_workers=4) as executor:
            futures = [executor.submit(runtime.process, image_data_uri(), image_data_uri(), "upper_body", i)
                       for i in range(4)]
            [future.result() for future in futures]
        self.assertEqual(maximum_active, 1)

    def test_malformed_image_payload_is_rejected(self):
        with self.assertRaises(ValueError):
            decode_image_data_uri("data:image/png;base64,not_base64!")

    def test_non_data_uri_is_rejected(self):
        with self.assertRaises(ValueError):
            decode_image_data_uri("https://example.com/photo.png")


    def test_leffa_predictor_uses_the_dresscode_densepose_and_garment_contract(self):
        import numpy as np

        captured = {}

        class FakeParsing:
            def __call__(self, image):
                captured["parse_size"] = image.size
                return Image.new("L", (384, 512), 4), None

        class FakeOpenPose:
            def __call__(self, image):
                captured["pose_size"] = image.size
                return {"pose_keypoints_2d": []}

        class FakeDensePose:
            def predict_iuv(self, image):
                captured["densepose_input"] = image.shape
                array = np.zeros((1024, 768, 3), dtype=np.uint8)
                array[:, :, 0] = 17
                array[:, :, 1] = 80
                array[:, :, 2] = 160
                return array

        class FakeTransform:
            def __call__(self, data):
                captured["person"] = data["src_image"][0].getpixel((0, 0))
                captured["garment"] = data["ref_image"][0].getpixel((0, 0))
                captured["mask_size"] = data["mask"][0].size
                densepose = np.asarray(data["densepose"][0])
                captured["densepose_pixel"] = tuple(densepose[0, 0])
                return data

        class FakeInference:
            def __call__(self, data, **kwargs):
                captured["inference_args"] = kwargs
                return {"generated_image": [Image.new("RGB", (768, 1024), (30, 40, 50))]}

        def resize(image, width, height):
            return image.resize((width, height))

        def mask_builder(parsed, keypoints, category):
            captured["category"] = category
            return Image.new("L", (384, 512), 255)

        predictor = LeffaDressCodePredictor(
            parsing=FakeParsing(),
            openpose=FakeOpenPose(),
            densepose=FakeDensePose(),
            transform=FakeTransform(),
            inference=FakeInference(),
            helpers={"resize_and_center": resize, "get_agnostic_mask_dc": mask_builder},
        )
        person = Image.new("RGB", (120, 160), (10, 20, 30))
        garment = Image.new("RGB", (100, 140), (70, 80, 90))
        result = predictor(person, garment, "lower_body")

        self.assertEqual(result.getpixel((0, 0)), (30, 40, 50))
        self.assertEqual(captured["person"], (10, 20, 30))
        self.assertEqual(captured["garment"], (70, 80, 90))
        self.assertEqual(captured["category"], "lower_body")
        self.assertEqual(captured["parse_size"], (384, 512))
        self.assertEqual(captured["pose_size"], (384, 512))
        self.assertEqual(captured["mask_size"], (768, 1024))
        self.assertEqual(captured["densepose_input"], (1024, 768, 3))
        self.assertEqual(captured["densepose_pixel"], (17, 17, 17))
        self.assertEqual(captured["inference_args"]["num_inference_steps"], 30)
        self.assertEqual(captured["inference_args"]["guidance_scale"], 2.5)

    def test_checkpoint_patch_is_safe_to_apply_twice(self):
        from pathlib import Path
        import tempfile

        original = '''            self.load_state_dict(torch.load(
                pretrained_model, map_location="cpu"))'''
        with tempfile.TemporaryDirectory() as directory:
            source = Path(directory) / "model.py"
            source.write_text(original, encoding="utf-8")
            patch_leffa_checkpoint_loading(source)
            patched = source.read_text(encoding="utf-8")
            self.assertIn("mmap=True", patched)
            self.assertIn("weights_only=True", patched)
            patch_leffa_checkpoint_loading(source)
            self.assertEqual(source.read_text(encoding="utf-8"), patched)


    def test_identity_regions_are_reapplied_after_mask_generation(self):
        import numpy as np

        parsed = np.zeros((512, 384), dtype=np.uint8)
        parsed[20:40, 20:40] = 2   # hair
        parsed[50:80, 50:80] = 11  # head/face
        parsed[100:150, 100:180] = 14  # arm class including hand extension
        mask = Image.new("L", (384, 512), 255)
        points = np.zeros((18, 2), dtype=np.float32)
        points[2] = (80, 90)   # right shoulder
        points[3] = (90, 95)   # right elbow
        points[4] = (100, 100) # right wrist
        points[5] = (220, 90)  # left shoulder
        points[6] = (210, 95)  # left elbow
        points[7] = (200, 100) # left wrist
        result = protect_identity_regions(mask, parsed, {"pose_keypoints_2d": points.reshape(-1).tolist()})
        array = np.asarray(result)
        self.assertEqual(array[25, 25], 0)
        self.assertEqual(array[60, 60], 0)
        self.assertEqual(array[145, 140], 0)  # hand pixels outside the arm corridor
        self.assertEqual(array[300, 300], 255)

    def test_identity_protection_fails_closed_when_no_wrist_is_visible(self):
        import numpy as np
        parsed = np.zeros((512, 384), dtype=np.uint8)
        with self.assertRaisesRegex(ValueError, "visible wrist"):
            protect_identity_regions(Image.new("L", (384, 512), 255), parsed,
                                     {"pose_keypoints_2d": [0.0] * 54})


if __name__ == "__main__":
    unittest.main()

