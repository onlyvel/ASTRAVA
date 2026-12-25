package dev.astrava.bridge

/**
 * Thin JNI boundary. Call nativeDispatch from a background dispatcher only.
 * The native library is built from the android/native-bridge Rust cdylib,
 * which delegates requests to launcher_core.
 */
internal object NativeBridge {
    init {
        System.loadLibrary("astrava_core")
    }

    external fun nativeGetApiVersion(): Int
    external fun nativeInitialize(databasePath: String): String
    external fun nativeDispatch(requestJson: String): String
}
