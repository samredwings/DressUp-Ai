# COM3D2.UndressUtil integration

DressUp-Ai references the upstream COM3D2.UndressUtil project as a Git submodule at `integrations/COM3D2.UndressUtil`.

For a fresh clone, include the submodule with:

```sh
git clone --recurse-submodules https://github.com/samredwings/DressUp-Ai.git
```

If the repository is already cloned without submodules, run this from its root:

```sh
git submodule update --init --recursive
```

## What it does

UndressUtil adds COM3D2's undressing window to supported ADV, Recollection, Scout, and Guest modes. It provides the source project's scene configuration and outfit controls, including half-undress support. See the submodule README for supported game versions and full configuration details.

## Runtime boundary

UndressUtil is a BepInEx/Unity C# game plugin that calls COM3D2 APIs. DressUp-Ai is an Android/Kotlin app. The Android app cannot load or call this game plugin, and the plugin cannot be compiled into the Android APK. The submodule keeps the upstream implementation available in this repository without changing the Android app's runtime or Gradle modules.

## Build and install

Build separately using Visual Studio/MSBuild and the solution in `integrations/COM3D2.UndressUtil/`. It targets .NET Framework 3.5 and depends on BepInEx, COM3D2 game libraries, UnityEngine, and COM3D2.API. Install the resulting `COM3D2.UndressUtil.dll` in the game's `BepInEx/plugins` folder. Follow the upstream [`README.md`](integrations/COM3D2.UndressUtil/README.md) for installation and configuration steps.

## Upstream

- Repository: https://github.com/Vin-meido/COM3D2.UndressUtil
- Pinned revision: `e53e7e9772cd2a28abcaa911ddb277dbc085bfd4`
- License: [MIT](integrations/COM3D2.UndressUtil/LICENSE)
- Android app: https://github.com/samredwings/DressUp-Ai
