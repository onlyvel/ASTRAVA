# Android Host

The production Android host is built with Kotlin, Jetpack Compose, and a Rust JNI core.

## Build layout

- `android/app`: installable Android application module.
- `android/system-bridge`: Kotlin-facing versioned System API client.
- `android/native-bridge`: Rust JNI shared library (`libastrava_core.so`).
- `core/*`: platform-independent Rust services.

The Android application currently contains a temporary bootstrap screen. The dedicated ASTRAVA UI is developed separately and can replace that screen without changing the System API contract.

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
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 \
  -o android/app/src/main/jniLibs \
  build --release -p astrava-android-jni
```

## Build APK

After the native libraries have been built:

```bash
gradle --no-daemon :app:assembleDebug
```

The APK is generated at:

`android/app/build/outputs/apk/debug/app-debug.apk`

The GitHub Actions workflow `.github/workflows/android-apk.yml` builds the Rust JNI libraries and Android app, then uploads the debug APK as an artifact.

## Data isolation

The app initializes SQLite only through its own Android application context and private database directory. It does not scan, import, copy, or access Minecraft's private worlds, packs, settings, or other app data.
