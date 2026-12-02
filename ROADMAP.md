# Dress-Up AI Roadmap

**Audit date:** 2026-12-02
**Product:** Android virtual try-on with the existing local preview and optional hosted inference.

This roadmap replaces the stale 2026-11-17 audit. Checkboxes distinguish verified behavior from source that exists but is not yet connected or proven.

## Priority 1 — Reproducible build and app startup

- [x] Keep the checked-in Gradle wrapper and current Android/Kotlin toolchain; the prior missing-wrapper claim is stale.
- [x] Run Android unit tests and assemble a debug APK in ParallelSandbox.
- [x] Install and launch the debug APK on the x86_64 emulator.
- [ ] Verify a signed release build and installation on physical devices.
- [ ] Verify the deployed pairing server, notebooks, and production API configuration.

**Evidence:** The Android sandbox built and installed the debug app. This does not certify a signed release or physical-device compatibility.

## Priority 2 — Person and garment selection, privacy, and result review

- [x] Support document-picker selection and persist selected URI access.
- [x] Decode API 28+ images with ImageDecoder and use a sampled BitmapFactory fallback on API 24–27.
- [x] Show an error when a selected image cannot be decoded.
- [x] Keep garment-category selection and before/after result review.
- [x] Make hosted processing an explicit opt-in, off by default, with an upload disclosure before submission.
- [x] Show which processing path actually produced a result, including local fallback.
- [ ] Add image orientation, crop, and low-memory coverage across more devices.

**Evidence:** The emulator picker returned a valid URI for a progressive 1200×1800 JPEG rejected by the former decoder. Both QA photos decoded and were selected. The hosted switch displayed its upload and quality warning when enabled. With it off, the app completed locally in 645 ms and labeled the result local-overlay-preview.

## Priority 3 — Useful try-on inference and model assets

- [ ] Connect downloaded pose and segmentation models to a verified on-device inference path; the downloader is not wired to activation, and required assets are not bundled.
- [ ] Replace or substantially improve the local rectangular garment overlay. It is a preview, not photorealistic garment replacement.
- [ ] Evaluate open virtual try-on models with licensing, memory, latency, privacy, and device coverage measured before integration.
- [ ] Preserve existing models and providers when adding another engine; additional inference backends must remain optional.
- [ ] Accept image quality only after representative before/after images pass documented visual review.

**Evidence:** The local output leaves original clothing visible and places a poorly fitted garment region over the person. It does not pass the try-on quality bar. OOTDiffusion’s Space is marked CC-BY-NC-SA-4.0. The popular Kolors Space declares Apache-2.0, but its app disables Gradio API exposure and sends both images to a separate service configured by the Space owner. Neither is a stable, verified endpoint for this app. The QA images were not sent to these additional providers.

## Priority 4 — Hosted backend reliability and honest fallback

- [x] Keep the existing Hugging Face, Colab, Kaggle, and self-hosted integrations in source.
- [x] Route to hosted inference only after explicit user opt-in.
- [x] Record a hosted backend only when hosted generation returns successfully.
- [x] Label a local result after hosted failure as a local fallback.
- [ ] Replace or validate the experimental Hugging Face demo endpoint before treating it as a stable service.
- [ ] Test hosted timeouts, retries, backend sleep/restart, image cleanup, and service retention.

**Evidence:** A live request to the current demo took over five minutes and returned a visibly incorrect image with a mismatched person and distorted garment. The previous code could mislabel a local fallback as Hugging Face. The installed local run now reports local-overlay-preview; focused unit tests cover hosted versus local labels.

## Priority 5 — Model management and backend security

- [ ] Connect model download progress, integrity checks, activation, and deletion to a usable settings flow.
- [ ] Document provider privacy, retention, terms, and model licenses next to the hosted opt-in.
- [ ] Audit token storage, pairing, transport security, and log redaction before release.
- [ ] Verify API authorization and pairing against deployed services; source-level checks are not enough.

## Priority 6 — Advanced editing

- [ ] Keep multi-person selection, chat-based edits, and additional garment categories as later optional work.
- [ ] Add these only when the chosen inference backend supports them and tests can verify behavior.

## Priority 7 — Release acceptance

- [x] Run unit tests and produce a debug APK in the sandbox.
- [x] Manually verify app launch, media-picker selection, person/garment selection, and local result flow.
- [x] Verify the hosted switch starts off, shows the upload warning when enabled, and opt-out takes the local route.
- [ ] Verify hosted inference only against an approved and stable backend.
- [ ] Pass quality review across people, poses, garment types, and image conditions.
- [ ] Complete physical-device, API-level, memory, accessibility, and signed-release checks.

**Release status:** Not ready for a quality claim or production release. The debug workflow runs, but neither tested result met virtual try-on quality expectations. Keep the UI description honest until Priority 3 acceptance criteria pass.
