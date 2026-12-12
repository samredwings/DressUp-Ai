# Dress-Up AI App

Android virtual try-on project with optional cloud notebook backends.

## Build prerequisites

- Android Studio with support for Android Gradle Plugin 9.3.1
- JDK 17 or newer (project bytecode target: Java 17)
- Android SDK Platform 37 and the matching Build Tools
- Gradle 9.6.1 (configured in `gradle/wrapper/gradle-wrapper.properties`)
- Kotlin Gradle plugin 2.3.21

The app is configured with `minSdk 26`, `targetSdk 36`, and `compileSdk 37`. The Gradle wrapper JAR is included, so the project can be built from the repository root with `./gradlew testDebugUnitTest` or `./gradlew assembleDebug` after the Android SDK is installed.

Open the project root in Android Studio and allow Gradle sync, or use the checked-in Gradle wrapper from a terminal.

## Verification and CI

Run the Android and backend regression suites, JavaScript syntax checks, and build the debug APK with:

```bash
python -m pip install -r server/test-requirements.txt
PYTHONPATH=server python -m unittest discover -s server/tests -v
(cd server && npm run check && npm test)
./gradlew --no-daemon testDebugUnitTest assembleDebug
```

GitHub Actions runs the backend tests, JavaScript syntax checks, Android unit tests, and debug APK build for pushes to `main`, pull requests targeting `main`, and manual workflow dispatch. The workflow uploads the debug APK as a short-lived build artifact. Dependabot checks the Gradle, npm, and GitHub Actions dependency definitions weekly.

A passing debug build is not a release sign-off. Current `main` uses `applicationId = com.example.dressup`; choose the final publisher-owned application ID before publishing. The release variant is signed only when all four environment variables below are supplied to Gradle; no keystore or signing secret belongs in the repository:

- `DRESSUP_RELEASE_STORE_FILE`
- `DRESSUP_RELEASE_STORE_PASSWORD`
- `DRESSUP_RELEASE_KEY_ALIAS`
- `DRESSUP_RELEASE_KEY_PASSWORD`

Set all four, or leave all four unset. A partial configuration intentionally fails Gradle configuration.

## Project structure

- `app/` — Android application
- `server/pairing_server.js` — Deno pairing service (shared handler and Node tests in `pairing_server_core.mjs` / `pairing_server.test.mjs`)
- `server/DressUp_TryOn_Backend.ipynb` — repository-hosted Google Colab GPU notebook
- `server/colab_runtime.py` — Leffa DressCode garment-conditioned inference adapter
- `server/colab_auto_backend.py` — authenticated Flask API used by the Colab notebook
- `server/index.js` — separate authenticated Express API reference backend
- `gradle/` — version catalog and wrapper properties
- `integrations/COM3D2.UndressUtil/` — upstream COM3D2 game plugin submodule; see [COM3D2_UNDRESSUTIL_INTEGRATION.md](COM3D2_UNDRESSUTIL_INTEGRATION.md)

## Privacy and local deletion

Hosted photo processing is off by default and requires an explicit consent checkbox. The app includes a Delete all local data action for local history, wardrobe, model/cache files and backend credentials. Provider-side copies cannot be deleted by the app. See [PRIVACY.md](PRIVACY.md) for the current data-flow map, regions, retention and limitations.

## Personal non-commercial use and model evaluation

This repository is being completed for personal, non-commercial use. Non-commercial status does not override each model, checkpoint, or dataset licence. In particular, DensePose is CC BY-NC 4.0 (retain attribution), while the DressCode dataset licence is restricted to non-commercial academic research, teaching and publication by an accredited not-for-profit academic institution; ordinary private experimentation is not automatically covered. The released Leffa checkpoint carries MIT repository metadata, but the full training-data rights chain remains unresolved. Do not download the DressCode dataset or redistribute restricted assets unless the applicable terms explicitly allow it. See [MODEL_LICENSES.md](server/MODEL_LICENSES.md).

The Leffa runtime now reapplies semantic face/hair/accessory/shoe protection and OpenPose-derived hand protection after the upstream mask helper, so later morphology cannot reopen those pixels. `server/eval_masks.py` evaluates mask IoU and identity-preservation rate against a private, consented holdout. Synthetic tests validate the evaluator only; real holdout evaluation is still required. Keep personal photos, consent records, and evaluation masks outside Git.

## Garment alignment evaluation

`server/garment_alignment.py` implements a validated inverse thin-plate-spline experiment with canonical landmark order, visibility/bounds checks, and a baseline fallback outside the control-point hull. The Leffa model already performs learned flow-field alignment, so the TPS helper is deliberately not injected into its inference path without corpus evidence. `server/eval_warp.py` compares boundary IoU and pattern distortion against baseline; see [ALIGNMENT_EVALUATION.md](server/ALIGNMENT_EVALUATION.md). Keep all real-person photos and annotations in the ignored local `eval/warp-corpus/` directory.

## Important release notes

- The Colab notebook is included at `server/DressUp_TryOn_Backend.ipynb`. It requires a CUDA runtime, a first-run Detectron2 build, roughly 8.2 GB of Leffa weights/assets, and an ngrok authtoken. The app waits up to 45 minutes for first-time setup; the notebook checks pairing-service health before model downloads and checks the public tunnel before registration. The Kaggle notebook remains a separate integration and must be kept in sync independently.
- The Colab pairing result is retry-safe until the app acknowledges it; registrations expire after 60 minutes. Deploy `server/pairing_server.js` separately and configure the HTTPS origin in the notebook and Android build (`-PpairingServerUrl=https://your-service.example` or `DRESSUP_PAIRING_SERVER`). The retired Deno Deploy Classic URL is no longer a default. See [PAIRING_SERVER_SETUP.md](server/PAIRING_SERVER_SETUP.md). Pushing this repository does not by itself deploy an independently hosted service.
- Configure the Express API environment variables described in `server/SECURITY_DEPLOYMENT.md` before exposing it. Protected endpoints fail closed without `API_ACCESS_TOKEN`.
- MediaPipe models are downloaded on demand into app storage. On-device AI is only selected when compatible hardware and both required models are available; failed downloads or initialization fall back to lightweight processing.
- The lightweight local path is a geometric garment overlay preview, not photorealistic virtual try-on. Hosted AI is optional and off by default; enabling it uploads the two selected photos to the configured service, as disclosed in the Try-On dialog. A hosted failure is shown as an error; the app does not silently report a local overlay as an AI result. A separate **Local preview** action lets the user choose that fallback explicitly.
- Saved wardrobe items can be selected again from the Try-On dialog, previewed in My Wardrobe, and removed. Try-on history shows all saved results; generated result files are kept with history for 30 days and removed when their history entry is deleted.
- Colab Leffa DressCode supports upper-body, lower-body and dress conditioning. Lingerie and swimwear currently use the upper-body category mapping.
- The public SM4LL-VTON Hugging Face Space exposes `top` and `dress` workflows (plus eyewear and footwear); it does not currently expose the `bottom` workflow. DressUp AI therefore rejects lower-body-only requests on that provider before uploading either photo. Connect the repository Colab/Leffa backend or another compatible backend for pants and skirts. Provider availability and output quality are not guaranteed.
- The public SM4LL-VTON Space declares a `CC-BY-NC-4.0` license. Review its license and all model/provider terms before commercial distribution; its public endpoint is not a production or commercially-cleared dependency.

## COM3D2.UndressUtil

UndressUtil is a separate BepInEx/Unity C# plugin and cannot be loaded by the Android app. Its upstream source is pinned as a submodule under `integrations/COM3D2.UndressUtil/`; see [COM3D2_UNDRESSUTIL_INTEGRATION.md](COM3D2_UNDRESSUTIL_INTEGRATION.md) for build and installation details.

