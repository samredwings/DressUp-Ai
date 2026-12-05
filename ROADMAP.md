# DressUp-AI Roadmap and Remediation Status

**Status date:** 2026-12-05
**Repository:** `samredwings/DressUp-Ai`
**Default branch:** `main`

This document records the current implementation status after verification against the repository source. A checked item means the code change or automated test exists; it does not imply that a real external GPU service or every physical Android device has been validated.

## Verified baseline

- Android Gradle unit tests pass using the checked-in wrapper (Gradle 9.6.1): **29 tests, 0 failures, 0 errors** on 2026-12-05.
- The Python Colab backend suite has **16 passing tests** on 2026-12-05, including notebook syntax, preprocessing, authentication, and API contract tests.
- The MediaPipe segmentation download uses the clothes-capable multiclass model, a bounded 24 MiB download, and SHA-256 verification.
- Downloaded MediaPipe models are loaded from app storage; the device profiler requires both appropriate hardware and the required model files before recommending the on-device AI mode.
- Hosted backends are explicitly routed. Unsupported Lightning AI, Modal, and RunPod entries are marked coming soon and cannot be selected.
- Lingerie and swimwear categories are present in the app. The current Leffa DressCode model has no separate labels for them, so those categories map to its supported `upper_body` input.
- The Colab notebook and server API are in this repository. The notebook uses a pinned Leffa DressCode model and requires a CUDA GPU, approximately 8.2 GB of model assets, a compatible Detectron2 build, and an ngrok token.
- The debug APK was assembled, v2-signature-verified, installed, and launched on a Pixel 9 / Android 15 emulator on 2026-12-05. Document-picker image selection and the lightweight local overlay were exercised with neutral synthetic fixtures; this does not establish real-photo try-on quality.

## Priority 1 — Build and app startup

- [x] Keep the checked-in Gradle wrapper and the toolchain that currently passes unit tests.
- [x] Correct the README build instructions to match the actual wrapper, SDK, and JDK configuration.
- [x] Compile the Android app and run `testDebugUnitTest` after the code changes.
- [x] Produce the debug APK after the source changes in this remediation pass; verify its v2 signature and package metadata.
- [x] Install and launch the updated APK in the Pixel 9 / Android 15 sandbox emulator; verify the home screen and GPU connection screen, and check Logcat for fatal app crashes.
- [ ] Verify a signed release build and installation on physical Android devices.

## Priority 2 — Image selection, privacy, and result review

- [x] Keep document-picker image selection and persisted URI access.
- [x] Keep explicit hosted-processing opt-in and the upload disclosure before submission.
- [x] Distinguish hosted results from local previews and local fallbacks.
- [x] Preserve generated garment pixels in `ImageEnhancer`; the former `DST_IN`/original-image overlay defect is not present in the current implementation.
- [ ] Extend orientation, crop, low-memory, and image-format tests across more Android API levels and devices.
- [ ] Re-run visual before/after review with representative real-person and garment photos after the final APK is installed. The current emulator review used synthetic test fixtures only.

## Priority 3 — Try-on inference and model assets

- [x] Download the correct MediaPipe multiclass clothes-segmentation model with integrity checking.
- [x] Load downloaded pose and segmentation models from app storage into MediaPipe.
- [x] Gate on-device AI selection on hardware capability and model availability; expose download progress and fall back to lightweight processing on failure.
- [x] Add explicit lingerie and swimwear categories and local region handling.
- [x] Add an optional Colab Leffa DressCode garment-conditioned backend. It passes both the person and garment images with a supported category; it does not use text-only inpainting or a synthetic overlay as a fallback.
- [ ] Run the notebook on a real Colab CUDA GPU and verify model initialization, tunnel registration, and a full end-to-end try-on request. This has not been tested in the Android sandbox.
- [x] Fix the on-device SelfieMulticlass clothing-mask alpha encoding: category 4 now writes an opaque ARGB alpha pixel instead of the blue-channel value 255, which could leave the ALPHA_8 mask transparent. Added regression tests for clothing and non-clothing categories.
- [ ] Improve the lightweight local rectangular garment preview; it is not a photorealistic virtual try-on engine.
- [ ] Accept try-on quality only after documented visual review across people, poses, garments, and image conditions.

## Priority 4 — Hosted backend reliability

- [x] Route self-hosted, Colab, Kaggle, and Hugging Face requests to their explicit clients.
- [x] Remove silent fall-through to Hugging Face for unknown or unsupported backend IDs.
- [x] Set the detected self-hosted endpoint on the client when the connection succeeds.
- [x] Mark Lightning AI, Modal, and RunPod as coming soon until their connection and inference implementations exist.
- [x] Replace the dead Colab notebook URL with the notebook stored in this repository.
- [x] Require the Colab pairing token for inference requests; validate JSON images and categories and fail closed when inference fails.
- [x] Verify the current public Hugging Face Space API contract: `/gradio_api/info` returned HTTP 200 and advertised `/generate`; a synthetic fixture request completed and returned a WebP result on 2026-12-05. The Space reported CPU Basic runtime and queued processing, so this does **not** establish stable production availability.
- [x] Align automatic Hugging Face discovery with the actual Gradio Space `/generate` health contract instead of the unrelated legacy Inference API status hostname. Add regression tests and verify Auto-Connect selects Hugging Face in the Android emulator.
- [ ] Test hosted timeouts, retries, sleeping/restarting services, image cleanup, retention, real-photo output quality, and sustained provider availability.
- [ ] Verify the deployed pairing server and Colab tunnel end to end.

## Priority 5 — Security and model management

- [x] Keep `local.properties` out of the current tracked tree and in `.gitignore`.
- [x] Validate the Colab API's 256-bit pairing token and Bearer authorization in automated tests.
- [x] Validate and size-limit image payloads; rate-limit the Colab endpoint.
- [x] Verify the Leffa source and model revisions are pinned in the notebook.
- [ ] **Revoke the Hugging Face token that was exposed in the historical `local.properties` file.** This must be done by the account owner in Hugging Face token settings; deleting a Git file does not invalidate a token.
- [ ] Purge `local.properties` from GitHub's public commit history. A cleaned history was generated and verified locally, but the connected GitHub operation could not upload the rewritten commit graph without a normal authenticated Git force-push. `main` has not been rewritten. See the command below.
- [ ] Connect model deletion and storage cleanup to a usable settings flow.
- [ ] Verify deployed-service authorization, provider retention, and log redaction before release.

### Required history cleanup (run from an authenticated local Git environment)

```bash
git clone https://github.com/samredwings/DressUp-Ai.git
cd DressUp-Ai
python -m pip install git-filter-repo
git filter-repo --sensitive-data-removal --path local.properties --invert-paths
git remote add origin https://github.com/samredwings/DressUp-Ai.git
git push --force --mirror origin
```

After the rewrite, collaborators should discard old clones and clone again. Verify with:

```bash
git log --all -- local.properties
git rev-list --objects --all | grep 'local.properties'
```

Both commands should return no matches. GitHub may also retain cached views or pull-request references; follow GitHub's sensitive-data-removal guidance if the old commit remains directly accessible. The exposed token must still be revoked independently.

## Priority 6 — Category and advanced editing

- [x] Include lingerie and swimwear in the category enum and selection UI.
- [x] Map categories to labels supported by the selected hosted model instead of sending unsupported strings.
- [ ] Add model-specific lingerie/swimwear conditioning only when a selected model supports it and results can be verified.
- [ ] Keep multi-person selection and chat-based editing as later optional work.

## Priority 7 — Release acceptance

- [x] Run Android unit tests after the remediation changes (**31 passed, 0 failed** on 2026-12-05, including two new clothes-mask encoding tests).
- [x] Run the 16-test Python Colab/API/notebook suite (**16 passed** on 2026-12-05).
- [x] Build and signature-verify the current debug APK after the source changes in this pass, including the clothes-mask correction (68,354,111 bytes; v2 signature verified).
- [x] Install and run the current APK in the sandbox emulator; verify app startup and backend auto-connect, and scan Logcat for fatal crashes.
- [ ] Verify a complete hosted Leffa try-on on a real Colab GPU.
- [ ] Pass the visual quality review and complete physical-device, API-level, memory, accessibility, and signed-release checks.

**Release status: not production-ready.** Android/Python tests (31/16), debug APK packaging and v2 signature verification, previous emulator startup checks, and a one-off Hugging Face synthetic inference smoke test pass. The latest segmentation-mask correction has not yet been exercised in an attached emulator. Real Colab GPU inference, production provider reliability, realistic visual quality acceptance, physical-device/API-level QA, signed release validation, and credential-history cleanup remain open.
