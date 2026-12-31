# LeviLauncher runtime integration audit

Status: integration research and safe launch-path correction. This document is not a claim that Minecraft runs inside ASTRA.

## Goal

Host the user's already-installed Minecraft Bedrock game in an Activity owned by ASTRA. ASTRA must not silently launch the official Minecraft Activity as a fallback. ASTRA-managed content storage remains separate from Minecraft's private app data.

## Upstream source reviewed

Repository: https://github.com/LiteLDev/LeviLauncher-Android  
Upstream repository license: Apache-2.0. Preserve the license and required notices when adapting covered source files. This license does not grant rights to Mojang/Microsoft game code, game binaries, trademarks, or separately licensed/prebuilt dependencies.

Relevant upstream files:

- `app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftRuntimePreparer.kt`
- `app/src/main/java/org/levimc/launcher/core/minecraft/GamePackageManager.kt`
- `app/src/main/java/org/levimc/launcher/core/minecraft/MinecraftActivity.kt`
- `app/src/main/java/org/levimc/launcher/util/NativeBridgeHelper.kt`
- `app/src/main/java/org/levimc/launcher/core/versions/GameVersion.java`
- `minecraft/src/main/java/com/mojang/minecraftpe/MainActivity.java`
- `minecraft/build.gradle.kts`
- `minecraft/src/main/AndroidManifest.xml`

## Architecture findings

1. `MinecraftRuntimePreparer` is not a standalone helper. It depends on the upstream account/auth stack, package and version managers, launcher storage, mod/preloader lifecycle, telemetry, and native bridge.
2. `GamePackageManager` creates a package context for the installed game, inspects APK/split APK metadata, and stages native libraries into launcher-owned cache directories. ASTRA must keep any such cache under ASTRA-owned storage and must not read Minecraft private app data.
3. `MinecraftActivity` extends `com.mojang.minecraftpe.MainActivity`, not a generic Android Activity. That class is provided by LeviLauncher’s separate `:minecraft` module and extends AndroidX Games Activity. It is a large Java/JNI compatibility layer, not just a surface wrapper.
4. `NativeBridgeHelper.nativeLoadMinecraftRuntime` is declared in Kotlin, but its implementation is not present in the public source files reviewed.
5. LeviLauncher’s Gradle build expects an externally supplied `libgxcore.so` bundle through `levi.gxcoreBundle` / `LEVI_GXCORE_BUNDLE`. The native bridge implementation and its redistribution rights/build recipe were not established from the reviewed public source.
6. LeviLauncher’s placeholder E2E test is useful for testing an Activity and native loading contract, but does not prove compatibility with the real Minecraft package.
7. The upstream build uses a newer Android toolchain (Java 21, compile SDK 36, NDK 28.2) than ASTRA’s current Java 17 / compile SDK 35 setup. A module transplant would require a deliberate toolchain migration and dependency/license audit.

## Why a direct source transplant is not safe or sufficient

Copying only the Kotlin preparation classes would leave unresolved dependencies and JNI symbols. Creating a fake `MinecraftActivity` or loading `libminecraftpe.so` directly with `dlopen` would not reproduce the game process environment and is not a valid runtime implementation. The earlier ASTRA probe already documents why arbitrary foreign-library loading is intentionally skipped.

Do not import or redistribute `libgxcore.so`, proprietary game libraries, or prebuilt hook archives until their provenance, license, compatibility, and permitted redistribution are verified. Do not bypass Android app sandboxing, SELinux, or memory protections.

## ASTRA changes made

- The launch manager no longer calls `getLaunchIntentForPackage` or starts the official Minecraft Activity.
- It returns `RuntimeUnavailable` when Minecraft is installed but the in-app bridge is not available.
- The Home launch handler reports that limitation instead of claiming that Android launched the game.
- Package inspection remains read-only and reports the missing in-app bridge honestly.
- The instance manager remains out of scope; ASTRA targets one detected installed Minecraft package.

## Required work before real in-app launch can be enabled

1. Establish a legally usable and reproducible native bridge implementation, including its full source/build instructions or explicit redistribution permission.
2. Audit every upstream module and nested dependency, including preloader and native archives, and carry required licenses/notices.
3. Port the minimum required Java/Kotlin Activity contract and its dependencies into ASTRA under a dedicated module, preserving required upstream notices and documenting modifications.
4. Adapt runtime preparation to ASTRA-owned cache/storage paths only. Do not reuse LeviLauncher instance/profile management.
5. Add an ASTRA-owned landscape Minecraft host Activity and process lifecycle only after the bridge is available.
6. Add device tests on the actual Minecraft package/version and target device. Tests must verify rendering, input, audio, lifecycle, resume/pause, and clean exit. Placeholder tests are not sufficient.
7. Only change the launch result to `Launched` after the real game has entered and rendered inside ASTRA.

## Current acceptance status

- External-launch fallback removed: done in ASTRA source.
- LeviLauncher source/dependency audit: done for the files listed above.
- Native bridge implementation and redistribution rights: unresolved.
- Real Minecraft in ASTRA Activity: not implemented / not verified.
- Device-level end-to-end test: not run.
