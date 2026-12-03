"""Garment-conditioned Colab runtime for DressUp-AI.

The API layer is intentionally separate from model startup so it can be tested
without downloading multi-gigabyte checkpoints or requiring a CUDA device.
"""
from __future__ import annotations

import base64
import io
import re
import sys
from pathlib import Path
from typing import Any, Callable

from PIL import Image, ImageOps, UnidentifiedImageError

ALLOWED_CATEGORIES = frozenset({"upper_body", "lower_body", "dresses"})
MAX_IMAGE_BYTES = 6 * 1024 * 1024
MAX_IMAGE_PIXELS = 20_000_000
MIN_IMAGE_EDGE = 64
_DATA_URI_RE = re.compile(
    r"^data:image/(?:jpeg|jpg|png|webp);base64,([A-Za-z0-9+/]+={0,2})$",
    re.IGNORECASE,
)


def decode_image_data_uri(value: str) -> Image.Image:
    """Decode a bounded image data URI and fully validate it before inference."""
    if not isinstance(value, str) or len(value) > (MAX_IMAGE_BYTES * 4 // 3 + 256):
        raise ValueError("Image payload too large")
    match = _DATA_URI_RE.fullmatch(value)
    if match is None:
        raise ValueError("Unsupported image payload")
    try:
        raw = base64.b64decode(match.group(1), validate=True)
    except (ValueError, base64.binascii.Error) as exc:
        raise ValueError("Invalid base64 image payload") from exc
    if not raw or len(raw) > MAX_IMAGE_BYTES:
        raise ValueError("Image payload too large")
    try:
        with Image.open(io.BytesIO(raw)) as probe:
            width, height = probe.size
            if min(width, height) < MIN_IMAGE_EDGE or width * height > MAX_IMAGE_PIXELS:
                raise ValueError("Invalid image dimensions")
            probe.verify()
        with Image.open(io.BytesIO(raw)) as decoded:
            return ImageOps.exif_transpose(decoded).convert("RGB")
    except (UnidentifiedImageError, OSError) as exc:
        raise ValueError("Invalid image file") from exc


def encode_image_data_uri(image: Image.Image) -> str:
    """Encode a generated RGB image as the mobile API's JPEG data URI."""
    if not isinstance(image, Image.Image):
        raise TypeError("Try-on model must return a PIL image")
    output = io.BytesIO()
    image.convert("RGB").save(output, format="JPEG", quality=90, optimize=True)
    return "data:image/jpeg;base64," + base64.b64encode(output.getvalue()).decode("ascii")


def patch_leffa_checkpoint_loading(model_source: Path) -> None:
    """Load the large DressCode checkpoint through mmap and cast into fp16 weights.

    This avoids holding both a second full checkpoint copy and the final model
    state in Colab host RAM. The source is the upstream Leffa model file.
    """
    source = model_source.read_text(encoding="utf-8")
    original = '''            self.load_state_dict(torch.load(
                pretrained_model, map_location="cpu"))'''
    replacement = '''            state_dict = torch.load(
                pretrained_model,
                map_location="cpu",
                mmap=True,
                weights_only=True,
            )
            self.half()
            self.load_state_dict(state_dict)'''
    if replacement in source:
        return
    if original not in source:
        raise RuntimeError("Unsupported Leffa model.py: checkpoint loading block changed")
    model_source.write_text(source.replace(original, replacement, 1), encoding="utf-8")


class LeffaDressCodePredictor:
    """Thin inference adapter around the upstream Leffa DressCode try-on model."""

    def __init__(self, *, parsing: Any, openpose: Any, densepose: Any,
                 transform: Any, inference: Any, helpers: dict[str, Any]):
        self.parsing = parsing
        self.openpose = openpose
        self.densepose = densepose
        self.transform = transform
        self.inference = inference
        self.helpers = helpers

    @classmethod
    def load(cls, leffa_root: Path, checkpoint_root: Path) -> "LeffaDressCodePredictor":
        import torch

        if not torch.cuda.is_available():
            raise RuntimeError(
                "A CUDA GPU is required for Leffa virtual try-on. In Colab, select Runtime > Change runtime type > T4 GPU."
            )
        required = [
            checkpoint_root / "virtual_tryon_dc.pth",
            checkpoint_root / "densepose/model_final_162be9.pkl",
            checkpoint_root / "densepose/densepose_rcnn_R_50_FPN_s1x.yaml",
            checkpoint_root / "densepose/Base-DensePose-RCNN-FPN.yaml",
            checkpoint_root / "humanparsing/parsing_atr.onnx",
            checkpoint_root / "humanparsing/parsing_lip.onnx",
            checkpoint_root / "openpose/body_pose_model.pth",
            checkpoint_root / "stable-diffusion-inpainting/scheduler/scheduler_config.json",
            checkpoint_root / "stable-diffusion-inpainting/unet/config.json",
            checkpoint_root / "stable-diffusion-inpainting/vae/config.json",
        ]
        missing = [str(path) for path in required if not path.is_file()]
        if missing:
            raise FileNotFoundError("Missing Leffa checkpoint files: " + ", ".join(missing))

        leffa_root = leffa_root.resolve()
        checkpoint_root = checkpoint_root.resolve()
        # The Space bundles Python source for Detectron2 but not its compiled
        # CUDA extension. Use the version compiled for this Colab PyTorch/CUDA.
        vendored_detectron = leffa_root / "detectron2"
        if vendored_detectron.is_symlink():
            vendored_detectron.unlink()
        elif vendored_detectron.is_dir():
            import shutil
            shutil.rmtree(vendored_detectron)
        if str(leffa_root) not in sys.path:
            sys.path.insert(0, str(leffa_root))

        patch_leffa_checkpoint_loading(leffa_root / "leffa/model.py")

        from leffa.inference import LeffaInference
        from leffa.model import LeffaModel
        from leffa.transform import LeffaTransform
        from leffa_utils.densepose_predictor import DensePosePredictor
        from leffa_utils.utils import get_agnostic_mask_dc, resize_and_center
        from preprocess.humanparsing.run_parsing import Parsing
        from preprocess.openpose.run_openpose import OpenPose

        # Use only the DressCode VTON checkpoint. The VITON-HD and pose-transfer
        # checkpoints are intentionally not downloaded or initialized.
        model = LeffaModel(
            pretrained_model_name_or_path=str(checkpoint_root / "stable-diffusion-inpainting"),
            pretrained_model=str(checkpoint_root / "virtual_tryon_dc.pth"),
            dtype="float16",
        )
        inference = LeffaInference(model=model)
        parsing = Parsing(
            atr_path=str(checkpoint_root / "humanparsing/parsing_atr.onnx"),
            lip_path=str(checkpoint_root / "humanparsing/parsing_lip.onnx"),
        )
        openpose = OpenPose(body_model_path=str(checkpoint_root / "openpose/body_pose_model.pth"))
        densepose = DensePosePredictor(
            config_path=str(checkpoint_root / "densepose/densepose_rcnn_R_50_FPN_s1x.yaml"),
            weights_path=str(checkpoint_root / "densepose/model_final_162be9.pkl"),
        )
        # Keep the official project helpers; mask creation is category-aware.
        return cls(
            parsing=parsing,
            openpose=openpose,
            densepose=densepose,
            transform=LeffaTransform(),
            inference=inference,
            helpers={"get_agnostic_mask_dc": get_agnostic_mask_dc,
                     "resize_and_center": resize_and_center},
        )

    def __call__(self, person: Image.Image, garment: Image.Image, category: str) -> Image.Image:
        if category not in ALLOWED_CATEGORIES:
            raise ValueError("Unsupported garment category")
        resize_and_center = self.helpers["resize_and_center"]
        person = resize_and_center(person.convert("RGB"), 768, 1024)
        garment = resize_and_center(garment.convert("RGB"), 768, 1024)

        parsed, _ = self.parsing(person.resize((384, 512)))
        keypoints = self.openpose(person.resize((384, 512)))
        mask = self.helpers["get_agnostic_mask_dc"](parsed, keypoints, category)
        mask = mask.resize((768, 1024))

        import numpy as np
        densepose_array = self.densepose.predict_iuv(np.asarray(person))
        # DressCode's official Leffa preprocessing uses the DensePose I channel
        # replicated to RGB (not the full I/U/V tensor).
        densepose_labels = densepose_array[:, :, 0:1]
        densepose_rgb = np.concatenate([densepose_labels] * 3, axis=-1)
        densepose_image = Image.fromarray(densepose_rgb)
        data = self.transform({
            "src_image": [person],
            "ref_image": [garment],
            "mask": [mask],
            "densepose": [densepose_image],
        })
        import secrets
        output = self.inference(
            data,
            ref_acceleration=False,
            num_inference_steps=30,
            guidance_scale=2.5,
            seed=secrets.randbelow(2**31),
            repaint=False,
        )
        generated = output.get("generated_image", [None])[0]
        if not isinstance(generated, Image.Image):
            raise RuntimeError("Leffa returned no generated image")
        return generated.convert("RGB")


class ColabTryOnRuntime:
    """Validates the Android request, calls the actual VTON model, and encodes output."""

    def __init__(self, predictor: Callable[[Image.Image, Image.Image, str], Image.Image]):
        if not callable(predictor):
            raise TypeError("A garment-conditioned try-on predictor is required")
        self.predictor = predictor

    def process(self, person_data_uri: str, garment_data_uri: str,
                category: str = "upper_body") -> dict[str, str]:
        if category not in ALLOWED_CATEGORIES:
            raise ValueError("Invalid category")
        person = decode_image_data_uri(person_data_uri)
        garment = decode_image_data_uri(garment_data_uri)
        generated = self.predictor(person, garment, category)
        return {"status": "success", "image": encode_image_data_uri(generated)}
