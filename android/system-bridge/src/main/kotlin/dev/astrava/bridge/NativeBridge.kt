package dev.astrava.bridge

/**
 * Thin JNI boundary. Call nativeDispatch from a background dispatcher only.
 * The native library is built from the Rust launcher_core crate.
 */
internal object NativeBridge {
    init {
        System.loadLibrary("astrava_core")
    }

    external fun nativeGetApiVersion(): Int
    external fun nativeDispatch(requestJson: String): String
}
