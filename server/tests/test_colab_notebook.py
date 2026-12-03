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

    def test_android_link_points_to_repository_not_missing_project(self):
        source = (ROOT / "app/src/main/java/com/example/engine/autocolab/AutoColabManager.kt").read_text(encoding="utf-8")
        self.assertIn("samredwings/DressUp-Ai/blob/main/server/DressUp_TryOn_Backend.ipynb", source)
        self.assertNotIn("dressup-colab-backend", source)


if __name__ == "__main__":
    unittest.main()
