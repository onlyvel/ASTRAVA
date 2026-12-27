package dev.astrava.host;

/**
 * Calls System.loadLibrary from whichever class loader defines this class.
 * GameRuntimeProbe defines it in the game's class loader, so Android searches the
 * game's library folders and JNI_OnLoad sees the game's Java classes.
 */
public final class NativeLibraryLoader {
    private NativeLibraryLoader() {
    }

    public static void load(String name) {
        System.loadLibrary(name);
    }
}
