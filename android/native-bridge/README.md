# Android Native Bridge

The `astrava-android-jni` crate builds the `astrava_core` shared library loaded by `NativeBridge.kt`.

## JNI contract

| Kotlin declaration | Exported JNI symbol |
|---|---|
| `nativeGetApiVersion()` | `Java_dev_astrava_bridge_NativeBridge_nativeGetApiVersion` |
| `nativeDispatch(String)` | `Java_dev_astrava_bridge_NativeBridge_nativeDispatch` |

The bridge is intentionally thin. It converts the incoming Java string, calls `astrava_launcher_core::dispatch_json`, and returns the JSON response. Business logic must remain in Rust core crates. Kotlin calls must run off the main thread through `SystemApiClient`.

## Android build

Requirements for a native Android build host:

- Rust stable toolchain
- Android SDK and NDK
- `cargo-ndk`

Example for common Android ABIs:

```bash
cargo install cargo-ndk
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 \
  -o android/app/src/main/jniLibs \
  build -p astrava-android-jni --release
```

The generated `libastrava_core.so` files must be packaged under the matching ABI folders. The Android Gradle application module and its packaging configuration are not part of this bridge crate yet.

## Safety and limitations

- JNI exports catch Rust panics and return a structured bridge error where possible.
- Invalid or unreadable input returns a structured error.
- This bridge does not grant Minecraft process access, inject code, or bypass platform restrictions.
- Host CI compilation does not prove an Android ABI build; the Android NDK build must be verified separately.
