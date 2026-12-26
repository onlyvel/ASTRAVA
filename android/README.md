# Android Host

ASTRA is built with Kotlin, Jetpack Compose, and a Rust JNI core.

## Build layout

- `android/app`: installable Android application module.
- `android/system-bridge`: Kotlin-facing versioned System API client.
- `android/native-bridge`: Rust JNI shared library.
- `core/*`: platform-independent Rust services.

## Build requirements

- JDK 17
- Android SDK Platform 35
- Android NDK 27.2.12479018
- Rust stable
- `cargo-ndk`
- Gradle 8.9

## Build native libraries

From the repository root:

```bash
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 \\
  -o android/app/src/main/jniLibs \\
  build --release -p astrava-android-jni
```

## Build APK

```bash
gradle --no-daemon :app:assembleDebug
```

Output: `android/app/build/outputs/apk/debug/app-debug.apk`.

## Storage isolation contract

ASTRA's private files live under its own Android application context (`filesDir` and its private database directory). Imported `.mcpack` archives are copied into `filesDir/resources/imports`; metadata is maintained in ASTRA's private SQLite database and archive index. No Minecraft-owned path is opened or modified.

Minecraft Bedrock must remain separately installed. Importing a pack into ASTRA only adds it to ASTRA's library; it does not install or activate that pack in Minecraft. Any future transfer must be a separate explicit user action through a supported share/import flow. Never silently write into Minecraft storage.

## Compatibility note

The Android `applicationId` remains `dev.astrava.launcher` during this visual/product rebrand so existing installations can receive updates without uninstalling. Internal Kotlin package names and Rust crate identifiers are implementation identifiers, not the displayed product name.