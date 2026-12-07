# DressUp-AI audit remediation

**Review date:** 8 December 2026
**Repository:** `samredwings/DressUp-Ai`
**Audit snapshot:** `DRS-AUD-01`, source tree prefix `1953867`
**Reviewed base:** `ad9245efb4542fc3b76c83cda85d307219f505df`
**Target branch:** `main`

## Executive summary

The supplied HTML audit is a useful record of an older source tree, but it is not a valid description of the current `main` branch. The current branch already compiled before this remediation pass, and several of the audit's critical code examples had already been corrected. This pass fixed the confirmed remaining defects, added regression coverage and build automation, and verified a complete synthetic-fixture local Try-On flow on a Pixel 9 / Android 15 emulator.

The app is **not production-ready**. The local engine is explicitly a lightweight geometric overlay preview, not photorealistic virtual try-on. Real hosted GPU inference, image-quality acceptance, a publisher-selected application ID, production signing material, legal/licensing review, and physical-device testing remain outstanding.

## Reconciliation of the HTML audit

| Audit item | Current status | Evidence / remediation |
|---|---|---|
| B-01 / B-02 — missing `ProcessingMode` and profiler methods | **Already resolved before this pass** | Current `DeviceProfiler`, `TryOnPipelineV3`, and backend routing compile successfully. A baseline `testDebugUnitTest assembleDebug` succeeded before changes. |
| B-03 — missing `RadialGradient` import | **Stale finding** | Current `ImageEnhancer.kt` no longer uses the old radial feathering implementation or `RadialGradient`. |
| B-04 — raw Kotlin generics | **Already resolved before this pass** | Current source semantically compiles under the checked-in Android/Gradle toolchain. |
| F-01 — no image picker | **Already resolved before this pass** | `HomeScreen` uses `OpenDocument`, maintains persisted URI read grants, decodes both photos, and invokes the Try-On callback. The complete two-image picker flow was exercised on the emulator. |
| F-02 — incorrect `ALPHA_8` mask alpha | **Previous fix retained; dimension issue also fixed here** | Clothes category 4 writes an opaque ARGB pixel. This pass additionally rescales the categorical MediaPipe mask to the source photo dimensions with nearest-neighbour sampling and validates buffer dimensions. Tests cover the alpha value and mask resampling. |
| F-03 — skin-preservation step erases generated clothing | **Old `DST_IN` implementation is no longer present** | Current `ImageEnhancer` preserves likely exposed-skin source pixels in a copy of the generated image; it does not apply the former `DST_IN` mask/whole-original overlay. Its colour heuristic is approximate and still needs real-photo quality review. |
| F-04 — no packaged model assets | **Audit's conclusion is stale** | Current `ModelManager` downloads models into app storage, and `TryOnPipelineV3` loads mapped model buffers. Assets are not required to be bundled in the APK for that download path. |
| F-05 — hosted backend cannot be selected | **Already resolved before this pass** | The Try-On dialog has an explicit hosted-AI opt-in switch and upload/temporary-storage disclosure; `preferCloud` is passed through to the pipeline. It is off by default. |
| F-06 — backend labels are misleading | **Already resolved before this pass** | Current `TryOnBackendLabels` distinguishes hosted providers, local preview, on-device preview, and local fallback. |
| F-07 — empty person/garment source URIs in history | **Fixed in this pass** | Selected content URIs now flow from `HomeScreen` through `MainActivity` and `TryOnViewModel`. A validated history-record factory stores person, garment, and result URIs. Two unit tests cover complete and invalid records. The emulator's Room row was queried and contained both non-empty content URIs. |
| F-08 — inert cards and false model availability | **Fixed in this pass** | Removed the non-functional “See All” button, removed click semantics from static outfit cards, removed the unsupported “2 available” model control, and corrected the local/hosted processing description. |
| G-01 — no CI | **Implemented and hosted successfully** | Added `.github/workflows/android-ci.yml`; run #9 on commit `8ba4ecf` completed successfully, ran `testDebugUnitTest assembleDebug`, and uploaded the debug APK. |
| G-02 — release signing and `com.example` application ID | **Partially addressed; release gate remains** | Added environment-based release signing configuration. It requires all four `DRESSUP_RELEASE_*` variables or none. No signing key is committed. The current application ID remains `com.example.dressup`; the publisher must choose its permanent ID before publication. |
| G-03 — kapt / RenderScript / Gradle migration | **Partially stale; migration debt remains** | The current `ImageEnhancer` has no `android.renderscript` imports or `ScriptIntrinsic*` references. The build still emits AGP 9.3.1 legacy DSL/variant API and Kotlin Android plugin deprecation warnings. Migration should be a separately tested change, not bundled into this repair. |
| G-04 — generated IDE/build artifacts tracked | **Fixed in this pass** | Untracked `.cg/gradle-sync`, generated `build/reports`, and `changes.patchgit`; added ignore rules. |
| G-05 — no license / third-party submodule | **Not changed; owner/legal decision required** | No project license was invented. Review the separate COM3D2/BepInEx submodule's terms and choose a project license before redistribution. |
| G-06 — Deno pairing and Express API in one folder | **Documented architecture, not proven defect** | README identifies `pairing_server.js` as the Deno pairing service and `index.js` as a separate Express API reference backend. Their separate deploy/security configuration remains required. |
| G-07 — no dependency automation | **Implemented in this pass** | Added weekly Dependabot updates for Gradle, npm (`server`), and GitHub Actions. There is no Python dependency manifest in `server`, so no pip update entry was added. |

## Additional reliability fixes

- The ViewModel rethrows coroutine cancellation and logs a non-cancellation history persistence exception without converting a successful generation into an app crash.
- The pipeline rethrows cancellation rather than reporting it as a failed generation or starting a cloud-to-local fallback after cancellation.
- The first hosted CI attempt exposed an obsolete `sdkmanager tools` default in `setup-android@v3`; the workflow was amended to install only `platform-tools` before the explicit API 37 install step. Hosted run #9 then passed.
- The first minified release build exposed three optional MediaPipe references missing from the published AAR (`Memoized`, `CalculatorProfileProto`, and `GraphTemplateProto`). Added narrowly scoped `-dontwarn` rules for those unused optional APIs; `assembleRelease` and `lintRelease` now pass. The release output is unsigned because production signing credentials and publisher identity have not been supplied.
- Android lint identified that MediaPipe `0.10.14` ships a native JNI library with 4 KB ELF segment alignment. MediaPipe `0.10.26` adds 16 KB support and retains compatibility with the app’s minSdk 26. The app now pins `0.10.26`; all nine packaged `.so` files were inspected and all `PT_LOAD` segments report `0x4000` or greater.
- Added `scripts/verify_16kb_native_alignment.py` to check both APK ZIP alignment (`zipalign -P 16`) and ELF segment alignment for every native library in CI.
- The local categorical mask uses nearest-neighbour resampling; bilinear interpolation is deliberately avoided because it would invent category IDs between segmentation classes.

## Verification performed on 7 December 2026 (Asia/Dhaka)

| Check | Result |
|---|---|
| Baseline `./gradlew testDebugUnitTest assembleDebug` before remediation | Passed on current `main` |
| `./gradlew testDebugUnitTest assembleDebug --no-daemon` after remediation | **Passed** |
| Android unit test result XML | **35 tests; 0 failures; 0 errors; 0 skipped** |
| Debug APK | Approximately 66 MiB; package `com.example.dressup`, versionCode 4, versionName `4.0-prod`, minSdk 26, targetSdk 36, compileSdk 37 |
| APK signature | APK Signature Scheme v2 verified |
| Pixel 9 / Android 15 installation and launch | Passed; `MainActivity` remained foregrounded |
| Document picker and local Try-On | Selected separate synthetic person and garment images; result displayed in the Before/After dialog in about 498 ms |
| History persistence | Room row confirmed non-empty person URI, garment URI, result URI, category, and `local-overlay-preview` backend label |
| App-specific fatal crash log | No app-specific `FATAL EXCEPTION` observed during this run |
| GitHub Actions hosted workflow | **Run #9 passed** on commit `8ba4ecf`; Android SDK setup, API 37 install, Gradle setup, `testDebugUnitTest`, `assembleDebug`, and APK upload all completed successfully. |
| MediaPipe native 16 KB support | Upgraded to `0.10.26`; all nine packaged `.so` files have ELF `PT_LOAD` alignment `0x4000` or greater, and `zipalign -c -P 16` passed. A physical 16 KB-page device test remains open. |
| Android lint | `lintDebug` completes successfully; remaining warnings include AGP legacy variant APIs, KAPT migration, unused resources, and advisory dependency updates. |
| Minified release build | `assembleRelease` and `lintRelease` pass after targeted MediaPipe R8 missing-class rules. The output is unsigned and is not a publishable release. |
| Minified release runtime smoke test | The unsigned release APK was signed with the local debug key only for testing, installed and launched on Pixel 9 / Android 15 (4 KB page-size device); the app process remained alive and no app-specific fatal exception appeared. This is not a production signature or a 16 KB runtime test. |
| Real-person visual quality / hosted GPU inference | Not validated by this test |

The emulator flow used neutral synthetic fixtures. The generated result screen labelled the engine `local-overlay-preview` and explicitly explained that it is a simple overlay, not photorealistic replacement. A system `droid.bluetooth` SIGABRT was observed in device logs during boot; it was outside the `com.example.dressup` process and did not prevent the app from staying in the foreground.

## Remaining production gates

1. Select and reserve the final publisher-owned Android `applicationId`; changing it will create a new package identity.
2. Provide a protected release keystore and the four `DRESSUP_RELEASE_*` environment variables, then build and verify a signed release APK/AAB.
3. Run the 16 KB-page Android runtime test on a device/emulator configured with 16 KB memory pages; CI now guards native ELF and APK ZIP alignment.
4. Validate the optional hosted Leffa pipeline on a real Colab CUDA runtime, including model initialization, tunnel pairing, upload/download, timeouts, cleanup, and sustained availability.
5. Complete visual review using representative consented photos, poses, skin tones, and garment types. Do not market the local overlay as photorealistic AI.
6. Test physical devices and supported API levels, low-memory conditions, rotation, URI permission retention, and accessibility.
7. Resolve project and submodule licensing; rotate any credentials exposed in historical Git content and complete any required history cleanup.
8. Continue the AGP/Kotlin/KAPT deprecation migration and expand backend/security integration tests.

## Current release verdict

**Debug build, synthetic emulator workflow, hosted CI run #9, static 16 KB native alignment, minified unsigned release build, and Android 15 release smoke test: verified. Production/release: not ready.** The most important code findings from the supplied HTML audit that remained true—blank history source URIs, mask dimension mismatch, and misleading/inert UI affordances—have been fixed and regression-tested. The remaining unchecked items require publisher decisions, external infrastructure, licensing review, or broader quality validation.
