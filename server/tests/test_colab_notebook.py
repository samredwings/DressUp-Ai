import ast
import json
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NOTEBOOK = ROOT / "server" / "DressUp_TryOn_Backend.ipynb"


class ColabNotebookTests(unittest.TestCase):
    def test_notebook_is_valid_and_declares_gpu_runtime(self):
        notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        self.assertEqual(notebook["nbformat"], 4)
        self.assertEqual(notebook["metadata"]["accelerator"], "GPU")
        self.assertGreaterEqual(len([c for c in notebook["cells"] if c["cell_type"] == "code"]), 8)

    def test_code_cells_are_valid_python_after_ipython_magic_removal(self):
        notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        for index, cell in enumerate(notebook["cells"]):
            if cell["cell_type"] != "code":
                continue
            source = "".join(cell["source"])
            source = "\n".join(line for line in source.splitlines() if not line.lstrip().startswith("%"))
            ast.parse(source, filename=f"notebook-cell-{index}")

    def test_notebook_uses_pinned_garment_conditioned_runtime(self):
        notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        source = "\n".join("".join(cell.get("source", [])) for cell in notebook["cells"])
        self.assertIn("virtual_tryon_dc.pth", source)
        self.assertIn("LeffaDressCodePredictor.load", source)
        self.assertIn("franciszzj/Leffa", source)
        self.assertIn("247691a1c292654867deb35cabb27f18d75a1363", source)
        self.assertIn("LEFFA_MODEL_REVISION", source)
        self.assertNotIn("StableDiffusionInpaintPipeline", source)
        self.assertNotIn("runwayml/stable-diffusion-inpainting", source)


    def test_notebook_waits_for_fragment_config_and_validates_the_public_tunnel_before_registration(self):
        notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        pairing_cell = "".join(notebook["cells"][1]["source"])
        config_cell = "".join(notebook["cells"][2]["source"])
        tunnel_cell = "".join(notebook["cells"][8]["source"])
        self.assertIn("PAIRING_CONFIG_READY = threading.Event()", pairing_cell)
        self.assertIn("PAIRING_CONFIG_READY.wait(timeout=30)", config_cell)
        self.assertIn('health_url = PAIRING_CONFIG["pairing_server"].rstrip("/") + "/health"', config_cell)
        self.assertIn("Pairing service health verified before GPU setup", config_cell)
        self.assertIn("'='.repeat((4 - normalized.length % 4) % 4)", pairing_cell)
        self.assertIn('public_url.rstrip("/") + "/health"', tunnel_cell)
        self.assertLess(tunnel_cell.index("/health"), tunnel_cell.index('"/register"'))

    def test_notebook_uses_waitress_with_health_workers_and_no_flask_dev_server(self):
        notebook = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
        install_source = "".join(notebook["cells"][4]["source"])
        server_source = "".join(notebook["cells"][7]["source"])
        self.assertIn("waitress", install_source)
        self.assertIn("from waitress import serve", server_source)
        self.assertIn('serve(app, host="0.0.0.0", port=7860, threads=4)', server_source)
        self.assertNotIn("app.run(", server_source)
        self.assertNotIn("threaded=False", server_source)

    def test_android_link_points_to_repository_not_missing_project(self):
        source = (ROOT / "app/src/main/java/com/example/engine/autocolab/AutoColabManager.kt").read_text(encoding="utf-8")
        self.assertIn("samredwings/DressUp-Ai/blob/main/server/DressUp_TryOn_Backend.ipynb", source)
        self.assertNotIn("dressup-colab-backend", source)


if __name__ == "__main__":
    unittest.main()

