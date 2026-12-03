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

## Project structure

- `app/` — Android application
- `server/pairing_server.js` — Deno pairing service
- `server/DressUp_TryOn_Backend.ipynb` — repository-hosted Google Colab GPU notebook
- `server/colab_runtime.py` — Leffa DressCode garment-conditioned inference adapter
- `server/colab_auto_backend.py` — authenticated Flask API used by the Colab notebook
- `server/index.js` — separate authenticated Express API reference backend
- `gradle/` — version catalog and wrapper properties
- `integrations/COM3D2.UndressUtil/` — upstream COM3D2 game plugin submodule; see [COM3D2_UNDRESSUTIL_INTEGRATION.md](COM3D2_UNDRESSUTIL_INTEGRATION.md)

## Important release notes

- The Colab notebook is included at `server/DressUp_TryOn_Backend.ipynb`. It requires a CUDA runtime, a first-run Detectron2 build, roughly 8.2 GB of Leffa weights/assets, and an ngrok authtoken. The Kaggle notebook remains a separate integration and must be kept in sync independently.
- Configure the Express API environment variables described in `server/SECURITY_DEPLOYMENT.md` before exposing it. Protected endpoints fail closed without `API_ACCESS_TOKEN`.
- MediaPipe models are downloaded on demand into app storage. On-device AI is only selected when compatible hardware and both required models are available; failed downloads or initialization fall back to lightweight processing.
- Colab Leffa DressCode supports upper-body, lower-body and dress conditioning. Lingerie and swimwear currently use the upper-body category mapping.

## COM3D2.UndressUtil

UndressUtil is a separate BepInEx/Unity C# plugin and cannot be loaded by the Android app. Its upstream source is pinned as a submodule under `integrations/COM3D2.UndressUtil/`; see [COM3D2_UNDRESSUTIL_INTEGRATION.md](COM3D2_UNDRESSUTIL_INTEGRATION.md) for build and installation details.
