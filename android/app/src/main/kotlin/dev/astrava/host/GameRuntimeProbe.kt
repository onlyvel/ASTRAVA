package dev.astrava.host

import android.content.Context
import android.os.Build
import dalvik.system.DexClassLoader
import dev.astrava.platform.MinecraftLaunchManager
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * First stage of an in-app game host: can this process open the installed
 * Minecraft's code, assets and native libraries at all?
 *
 * It reads the installed APK files, which Android makes readable to other apps,
 * and loads them unchanged. Nothing is patched, no protection is bypassed, and
 * the game is not started. Run it only in the disposable host process, because a
 * library may abort the process while loading.
 */
internal class GameRuntimeProbe(private val context: Context, private val report: (String) -> Unit) {

    fun run() {
        val game = step("Find Minecraft") {
            val info = context.packageManager.getPackageInfo(MinecraftLaunchManager.MINECRAFT_PACKAGE, 0)
            info to "${info.versionName} (target API ${info.applicationInfo?.targetSdkVersion})"
        } ?: return
        val application = game.applicationInfo ?: return fail("Find Minecraft", "Android returned no app record")
        val apks = listOf(application.sourceDir) + application.splitSourceDirs.orEmpty()
        val abi = processAbi()

        val libraries = step("Read game libraries") {
            val found = librariesByAbi(apks)
            val extracted = File(application.nativeLibraryDir.orEmpty()).list()?.filter { it.endsWith(".so") }.orEmpty()
            val names = (found[abi].orEmpty().keys + extracted).toSortedSet()
            check(names.isNotEmpty()) {
                "no $abi libraries; the APKs contain: ${found.keys.ifEmpty { setOf("none") }.joinToString()}"
            }
            val detail = names.joinToString("\n") { name ->
                "  $name" + (found[abi]?.get(name)?.let { "  ${it / 1024} KiB" } ?: "  (extracted)")
            }
            names to "${names.size} for $abi in ${apks.size} APK file(s)\n$detail"
        } ?: return

        report(
            "INFO Protection library (libpairipcore.so): " +
                if ("libpairipcore.so" in libraries) "present" else "not found"
        )

        step("Read game assets") {
            val assets = context.createPackageContext(MinecraftLaunchManager.MINECRAFT_PACKAGE, 0).assets
            val entries = assets.list("").orEmpty()
            check(entries.isNotEmpty()) { "the asset list is empty" }
            Unit to "${entries.size} top-level entries"
        }

        // Game files come first so their classes win; ASTRA's APK is last and only
        // contributes NativeLibraryLoader. The boot loader as parent keeps ASTRA's
        // own libraries (AndroidX, Kotlin) from mixing with the game's.
        val searchPath = (apks.map { "$it!/lib/$abi" } + listOfNotNull(application.nativeLibraryDir))
            .joinToString(File.pathSeparator)
        val loader = DexClassLoader(
            (apks + context.applicationInfo.sourceDir).joinToString(File.pathSeparator),
            context.codeCacheDir.absolutePath,
            searchPath,
            Context::class.java.classLoader
        )

        step("Read game classes") {
            val name = context.packageManager
                .getLaunchIntentForPackage(MinecraftLaunchManager.MINECRAFT_PACKAGE)
                ?.component?.className
                ?: error("Minecraft has no launch activity")
            val chain = generateSequence(Class.forName(name, false, loader) as Class<*>?) { it.superclass }
                .map { it.name }
                .takeWhile { it != "android.app.Activity" }
                .toList()
            Unit to chain.joinToString(" → ")
        }

        val load = loader.loadClass(NativeLibraryLoader::class.java.name)
            .getMethod("load", String::class.java)
        var gameLibraryLoaded = false
        for (library in LOAD_ORDER.filter { "lib$it.so" in libraries }) {
            val loaded = step("Load lib$library.so") {
                try {
                    load.invoke(null, library)
                } catch (error: InvocationTargetException) {
                    throw error.targetException
                }
                Unit to "loaded"
            } != null
            if (library == "minecraftpe") gameLibraryLoaded = loaded
        }

        report(
            if (gameLibraryLoaded) {
                "RESULT The game's main library loads inside ASTRA. The game was not started."
            } else {
                "RESULT The game's main library did not load inside ASTRA."
            }
        )
    }

    /** Reports the step before running it, so a crash still names what was being done. */
    private fun <T> step(name: String, block: () -> Pair<T, String>): T? {
        report("> $name")
        return try {
            val (value, detail) = block()
            report("OK $name: $detail")
            value
        } catch (error: Throwable) {
            fail(name, "${error.javaClass.simpleName}: ${error.message}")
            null
        }
    }

    private fun fail(name: String, reason: String) = report("FAIL $name: $reason")

    /** ABI of this process, which game libraries must match. */
    private fun processAbi(): String = if (android.os.Process.is64Bit()) {
        Build.SUPPORTED_64_BIT_ABIS.first()
    } else {
        Build.SUPPORTED_32_BIT_ABIS.first()
    }

    /** ABI name to (library file name to size), across the base and split APKs. */
    private fun librariesByAbi(apks: List<String>): Map<String, Map<String, Long>> {
        val result = sortedMapOf<String, MutableMap<String, Long>>()
        for (apk in apks) {
            ZipFile(apk).use { zip ->
                for (entry: ZipEntry in zip.entries()) {
                    val parts = entry.name.split('/')
                    if (parts.size == 3 && parts[0] == "lib" && parts[2].endsWith(".so")) {
                        result.getOrPut(parts[1]) { sortedMapOf() }[parts[2]] = entry.size
                    }
                }
            }
        }
        return result
    }

    private companion object {
        /** Dependencies first; libraries the installed version does not have are skipped. */
        val LOAD_ORDER = listOf(
            "c++_shared", "fmod", "MediaDecoders_Android", "HttpClient.Android", "pairipcore", "minecraftpe"
        )
    }
}
