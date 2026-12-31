package dev.astrava.host

import android.content.Context
import android.os.Build
import dev.astrava.platform.MinecraftLaunchManager
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Non-invasive first-stage runtime inspection.
 *
 * Inspects the installed game's package metadata, APK native-library inventory,
 * assets and DEX presence. It deliberately does not define Minecraft classes or
 * load foreign native libraries into ASTRA's process: doing so does not reproduce
 * Android's official game process and can abort in the game's allocator.
 */
internal class GameRuntimeProbe(
    private val context: Context,
    private val report: (String) -> Unit
) {
    fun run() {
        val game = step("Find Minecraft") {
            val info = context.packageManager.getPackageInfo(
                MinecraftLaunchManager.MINECRAFT_PACKAGE, 0
            )
            info to "${info.versionName} (target API ${info.applicationInfo?.targetSdkVersion})"
        } ?: return
        val application = game.applicationInfo
            ?: return fail("Find Minecraft", "Android returned no app record")
        val apks = (listOf(application.sourceDir) + application.splitSourceDirs.orEmpty())
            .filter { it.isNotBlank() }
        val abi = processAbi()
            ?: return fail("Read game libraries", "Android did not report a supported process ABI")

        val libraries = step("Read game libraries") {
            check(apks.isNotEmpty()) { "Android returned no base or split APK paths" }
            val found = librariesByAbi(apks)
            val names = found[abi].orEmpty()
            check(names.isNotEmpty()) {
                "no $abi libraries; APKs contain: ${found.keys.ifEmpty { setOf("none") }.joinToString()}"
            }
            check("libminecraftpe.so" in names) {
                "libminecraftpe.so is missing for $abi; found: ${names.keys.joinToString().ifEmpty { "none" }}"
            }
            val detail = names.entries.joinToString("\n") { (name, size) ->
                "  $name  ${size / 1024} KiB"
            }
            names.keys to "required game library present; ${names.size} libraries for $abi in ${apks.size} APK file(s)\n$detail"
        } ?: return

        report(
            "INFO Protection library (libpairipcore.so): " +
                if ("libpairipcore.so" in libraries) "present" else "not found"
        )

        step("Read game assets") {
            val assets = context.createPackageContext(
                MinecraftLaunchManager.MINECRAFT_PACKAGE, 0
            ).assets
            val entries = assets.list("").orEmpty()
            check(entries.isNotEmpty()) { "the asset list is empty" }
            Unit to "${entries.size} top-level entries"
        } ?: return

        step("Inspect game DEX") {
            val dexCount = apks.sumOf { apk ->
                ZipFile(apk).use { zip ->
                    val entries = zip.entries()
                    var count = 0
                    while (entries.hasMoreElements()) {
                        if (entries.nextElement().name.endsWith(".dex")) count++
                    }
                    count
                }
            }
            check(dexCount > 0) { "no DEX files found in installed APK set" }
            Unit to "$dexCount DEX file(s) present; game classes were not loaded into ASTRA"
        } ?: return

        report(
            "INFO Native library loading skipped: loading libminecraftpe.so inside ASTRA " +
                "does not reproduce Minecraft's official process environment."
        )
        report(
            "INFO Native libraries found: ${libraries.size}; process ABI: $abi."
        )
        report(
            "RESULT Static runtime inspection passed. Native in-process compatibility remains unverified."
        )
    }

    private fun <T> step(name: String, block: () -> Pair<T, String>): T? {
        report("> $name")
        return try {
            val (value, detail) = block()
            report("OK $name: $detail")
            value
        } catch (error: Exception) {
            fail(name, "${error.javaClass.simpleName}: ${error.message}")
            null
        }
    }

    private fun fail(name: String, reason: String) {
        report("FAIL $name: $reason")
    }

    private fun processAbi(): String? =
        if (android.os.Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS.firstOrNull()
        else Build.SUPPORTED_32_BIT_ABIS.firstOrNull()

    private fun librariesByAbi(apks: List<String>): Map<String, Map<String, Long>> {
        val result = sortedMapOf<String, MutableMap<String, Long>>()
        for (apk in apks) {
            ZipFile(apk).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry: ZipEntry = entries.nextElement()
                    val parts = entry.name.split('/')
                    if (parts.size == 3 && parts[0] == "lib" && parts[2].endsWith(".so")) {
                        result.getOrPut(parts[1]) { sortedMapOf() }[parts[2]] = entry.size
                    }
                }
            }
        }
        return result
    }
}
