# DressUp-AI Google Colab GPU Setup

The Android app opens the repository-hosted notebook:

[`server/DressUp_TryOn_Backend.ipynb`](https://colab.research.google.com/github/samredwings/DressUp-Ai/blob/main/server/DressUp_TryOn_Backend.ipynb)

The notebook runs the **Leffa DressCode virtual try-on model**. Inference uses both the person photo and selected garment photo, plus category-aware human parsing, OpenPose, and DensePose inputs.

## Requirements

- Google Colab runtime with a CUDA GPU (T4 or better recommended; high-RAM runtime is preferable when available).
- Free ngrok account and authtoken for the public HTTPS tunnel.
- Approximately 8.2 GB of model weights and preprocessing assets on first run, plus temporary disk space for runtime dependencies.
- Keep the Colab tab/session active while the Android app is using the backend.

## Connect

1. In the Android app, open **Connect Free GPU** and choose **Google Colab**.
2. In Colab, confirm that a GPU runtime is selected.
3. Enter your ngrok authtoken in the notebook's **Manual settings** cell. The pairing code is passed from the app automatically; the manual pairing field is a fallback.
4. Select **Runtime → Run all**.
5. The notebook installs dependencies, builds Detectron2 against the active Colab PyTorch/CUDA runtime, downloads the pinned Leffa DressCode checkpoint and required parser assets, validates them, and initializes the model.
6. When tunnel registration succeeds, return to the Android app. The app should show the Colab backend as connected.

The first setup is large and can take time. Colab storage is temporary, so later sessions may need to download the model files again.

## Supported garment categories

The DressCode checkpoint accepts `upper_body`, `lower_body`, and `dresses`. The Android app's lingerie and swimwear categories currently map to `upper_body` because the selected checkpoint does not expose separate lingerie or swimwear labels.

## Failure behavior

The notebook stops instead of registering a false connection when CUDA is unavailable, Detectron2 cannot compile, checkpoint files are missing, or the model cannot initialize. The API does not fall back to text-only inpainting or a stretched-garment overlay. Inference failures return an error to the Android app.

## Security and model notes

- The API requires the app's 256-bit pairing token, validates image data URIs, limits request size, and rate-limits calls by client IP.
- Images are processed by the Colab runtime and pass through the configured HTTPS tunnel. Treat the Colab account and ngrok endpoint as part of the data-processing path.
- The Leffa source and model repository advertise MIT licensing. The underlying diffusion base model, training data, and third-party dependencies can have separate terms; review those terms for your intended use.
- No Hugging Face access token or ngrok token is committed to the repository. Enter the ngrok token only in the private Colab session.
