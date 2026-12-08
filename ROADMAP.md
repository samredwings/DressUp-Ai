# DressUp-AI Roadmap and Remediation Status

**Status date:** 2026-12-08
**Repository:** `samredwings/DressUp-Ai`
**Default branch:** `main`

This document records the current implementation status after verification against the repository source. A checked item means the code change or automated test exists; it does not imply that a real external GPU service or every physical Android device has been validated.

## Verified baseline

- Android Gradle unit tests pass using the checked-in wrapper (Gradle 9.6.1): **54 tests, 0 failures, 0 errors, 0 skipped** on 2026-12-08.
- The Python Colab backend suite has **16 passing tests** on 2026-12-05, including notebook syntax, preprocessing, authentication, and API contract tests.
- MediaPipe Tasks Vision is pinned to `0.10.26`, which includes Android 16 KB page-size support; the app keeps `minSdk 26`. The MediaPipe segmentation download uses the clothes-capable multiclass model, a bounded 24 MiB download, and SHA-256 verification.
- Downloaded MediaPipe models are loaded from app storage; the device profiler requires both appropriate hardware and the required model files before recommending the on-device AI mode.
- Hosted backends are explicitly routed. Unsupported Lightning AI, Modal, and RunPod entries are marked coming soon and cannot be selected. Hosted failures now remain visible rather than silently converting into a nominal AI success using the local overlay.
- Lingerie and swimwear categories are present in the app. The current Leffa DressCode model has no separate labels for them, so those categories map to its supported `upper_body` input. The public SM4LL-VTON Space maps them to its `top` workflow; provider-side content filtering and output quality may still reject or degrade some inputs.
- The public SM4LL-VTON Space only publishes `top`, `dress`, `eyewear`, and `footwear` workflows; its `bottom` workflow is listed as future functionality. Lower-body-only requests are now explicitly rejected before photo upload on this provider.
- The Colab notebook and server API are in this repository. The notebook uses a pinned Leffa DressCode model and requires a CUDA GPU, approximately 8.2 GB of model assets, a compatible Detectron2 build, and an ngrok token.
- After the latest main-branch merge, the updated debug APK was installed and launched on a Pixel 9 / Android 15 emulator on 2026-12-08; the live home-screen hierarchy was inspected and no fatal startup exception was present. The full document-picker flow (person and garment), local Try-On execution, before/after result dialog, and a persisted history row with both original content URIs had previously been verified using neutral synthetic fixtures on 2026-12-07. The local overlay preview is not photorealistic inference and this does not establish real-photo quality.

## Priority 1 — Build and app startup

- [x] Keep the checked-in Gradle wrapper and the toolchain that currently passes unit tests.
- [x] Correct the README build instructions to match the actual wrapper, SDK, and JDK configuration.
- [x] Compile the Android app and run `testDebugUnitTest` after the code changes.
- [x] Produce the debug APK after the source changes in this remediation pass; verify its v2 signature and package metadata.
- [x] Install and launch the updated APK in the Pixel 9 / Android 15 sandbox emulator; verify the home screen and GPU connection screen, and check app-specific Logcat for fatal app crashes.
- [x] Verify the complete document-picker → Try-On → before/after dialog flow and confirm a history row persists non-empty person, garment, and result URIs.
- [x] Build and lint the minified unsigned release variant; targeted MediaPipe R8 rules resolve missing optional profiling/annotation references. A production-signed release remains blocked on publisher keystore and package identity.
- [ ] Verify a signed release build and installation on physical Android devices.

## Priority 2 — Image selection, privacy, and result review

- [x] Keep document-picker image selection and persisted URI access.
- [x] Pass selected person and garment URIs through the Try-On callback and save both input URIs with the generated result; add validation and unit tests for history records.
- [x] Keep explicit hosted-processing opt-in and the upload disclosure before submission.
- [x] Distinguish hosted results from local previews and local fallbacks.
- [x] Do not silently replace a failed hosted inference with a local geometric overlay; show an actionable provider error and require an explicit Local preview action.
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
- [x] Upgrade MediaPipe Tasks Vision from `0.10.14` to `0.10.26` without changing `minSdk 26`; verify every packaged native library ELF `PT_LOAD` segment is aligned to at least 16 KB and the APK ZIP entries pass `zipalign -P 16`.
- [x] Fix the on-device SelfieMulticlass clothing-mask alpha encoding: category 4 now writes an opaque ARGB alpha pixel instead of the blue-channel value 255, which could leave the ALPHA_8 mask transparent. Added regression tests for clothing and non-clothing categories.
- [x] Resize the categorical segmentation map to the person-photo dimensions with nearest-neighbour sampling and validate the source buffer size before bitmap conversion. Added regression coverage for resampling and invalid dimensions.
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
- [x] Align Hugging Face category selection with the Space workflows; reject lower-body requests rather than sending them to the full-body dress model. Add focused regression tests.
- [x] Validate generated-file URLs against the known HTTPS Space host and do not retry terminal Gradio `event:error` responses, avoiding duplicate requests on provider-side failures.
- [ ] Re-verify a successful live Hugging Face inference. A one-request smoke test on 2026-12-08 uploaded the public demo images and received an SSE `event:error` with `data: null`; the `/generate` health endpoint is reachable, but generation was not verified in this run.
- [ ] Review SM4LL-VTON Space license (`CC-BY-NC-4.0`) and model/provider terms before any commercial distribution.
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

- [x] Add a GitHub Actions Android workflow for unit tests and debug APK packaging on `main` pushes, pull requests, and manual dispatch. The initial `sdkmanager tools` failure was fixed; hosted run #9 on commit `8ba4ecf` completed successfully and uploaded the debug APK.
- [x] Add a CI guard that checks APK ZIP alignment and every packaged native library ELF `PT_LOAD` segment for 16 KB alignment.
- [x] Extend CI to run debug and minified release builds plus debug/release lint, then check 16 KB ZIP/ELF alignment on both APKs.
- [x] Add weekly Dependabot checks for Gradle, npm, and GitHub Actions definitions.
- [x] Ignore and untrack IDE Gradle-sync state, generated Gradle problem reports, and the generated `changes.patchgit` file.
- [x] Add environment-driven release signing configuration; incomplete signing environment configuration fails early. No signing key or secret is checked in.
- [ ] Select a publisher-owned application ID to replace `com.example.dressup` before Play publication.
- [x] Confirm the GitHub Actions rerun succeeds on `main`: run #9 completed successfully, including `testDebugUnitTest` and `assembleDebug`.

- [x] Run Android unit tests after the current inference-routing and wardrobe-history merge (**54 passed, 0 failed, 0 skipped** on 2026-12-08), including provider workflow mapping, hosted failure recovery, Gradio event parsing, and result URL validation regressions.
- [x] Run the 16-test Python Colab/API/notebook suite (**16 passed** on 2026-12-05).
- [x] Build and signature-verify the current debug APK after the audit remediation changes (about 66 MiB; v2 signature verified).
- [x] Install and run the current APK in the Pixel 9 / Android 15 sandbox emulator; verify the full synthetic-photo local Try-On flow and app-specific logs (2026-12-07).
- [x] Reinstall the latest merged APK on Pixel 9 / Android 15, launch it, inspect the home-screen UI hierarchy, and check that no fatal startup exception is logged (2026-12-08).
- [ ] Verify a complete hosted Leffa try-on on a real Colab GPU.
- [ ] Pass the visual quality review and complete physical-device, API-level, memory, accessibility, and signed-release checks.

**Release status: not production-ready.** Android/Python tests (54/16), debug APK packaging and v2 signature verification, the previously verified synthetic-photo local Try-On flow on Pixel 9 / Android 15, and hosted GitHub Actions run #9 on commit `8ba4ecf` pass. MediaPipe `0.10.26` is verified with 16 KB ELF and APK ZIP alignment locally; a 16 KB-page Android runtime device test remains open. The minified unsigned release APK also builds and passes the same 16 KB checks; it is not production-signed. It was signed with the local debug key only for a Pixel 9 / Android 15 launch smoke test and remained running without an app-specific fatal crash; that device reports 4 KB pages. Real Colab GPU inference, a successful current Hugging Face generation smoke test, production provider reliability, realistic visual quality acceptance, physical-device/API-level QA, final app ID selection, signed release validation, third-party licensing, and credential-history cleanup remain open. The detailed finding-by-finding audit reconciliation is in [AUDIT_REMEDIATION.md](AUDIT_REMEDIATION.md).
