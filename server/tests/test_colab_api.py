import sys
import unittest

try:
    import flask  # noqa: F401
except ImportError:
    flask = None

if flask is not None:
    from colab_auto_backend import create_app


@unittest.skipIf(flask is None, "Flask is installed in the Colab runtime and is required to test HTTP routes")
class ColabApiTests(unittest.TestCase):
    def setUp(self):
        self.calls = []

        class FakeRuntime:
            def __init__(inner_self, calls):
                inner_self.calls = calls

            def process(inner_self, person, garment, category, seed=None):
                inner_self.calls.append((person, garment, category, seed))
                return {"status": "success", "image": "data:image/jpeg;base64,ZmFrZQ==", "seed": seed}

        self.app = create_app(FakeRuntime(self.calls), "a" * 64)
        self.client = self.app.test_client()
        self.auth = {"Authorization": "Bearer " + "a" * 64}

    def test_health_is_ready(self):
        response = self.client.get("/health")
        self.assertEqual(response.status_code, 200)
        self.assertTrue(response.json["ready"])

    def test_inference_requires_valid_bearer_token(self):
        response = self.client.post("/tryon", json={"human_img": "p", "garment_img": "g"})
        self.assertEqual(response.status_code, 401)

    def test_authenticated_request_passes_both_images_and_category(self):
        response = self.client.post(
            "/tryon",
            headers=self.auth,
            json={"human_img": "person", "garment_img": "garment", "category": "lower_body", "seed": 17},
        )
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json["status"], "success")
        self.assertEqual(self.calls, [("person", "garment", "lower_body", 17)])
        self.assertEqual(response.json["seed"], 17)

    def test_invalid_seed_returns_client_error_without_inference(self):
        response = self.client.post(
            "/tryon", headers=self.auth,
            json={"human_img": "person", "garment_img": "garment", "seed": -1},
        )
        self.assertEqual(response.status_code, 400)
        self.assertEqual(self.calls, [])

    def test_invalid_token_is_rejected(self):
        response = self.client.post(
            "/tryon",
            headers={"Authorization": "Bearer " + "b" * 64},
            json={"human_img": "p", "garment_img": "g"},
        )
        self.assertEqual(response.status_code, 401)

    def test_model_initialization_must_succeed_before_app_creation(self):
        with self.assertRaises(TypeError):
            create_app(None, "a" * 64)
        with self.assertRaises(ValueError):
            create_app(type("Runtime", (), {"process": lambda *_: {}})(), "short")


if __name__ == "__main__":
    unittest.main()

