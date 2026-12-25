package dev.astrava.runtime

import android.content.Context
import android.net.Uri
import dev.astrava.bridge.SystemApiClient
import dev.astrava.platform.MinecraftLaunchManager
import dev.astrava.platform.ResourceImportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Process-scoped lifecycle coordinator for the Android host and native core.
 *
 * Initialization is serialized and cached so Activity recreation cannot open
 * competing SQLite connections or repeat native bootstrap unnecessarily.
 */
class AstravaRuntime(context: Context) {
    private val appContext = context.applicationContext
    private val api = SystemApiClient()
    private val initializationMutex = Mutex()
    private val resourceImportManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        ResourceImportManager(appContext, this)
    }

    @Volatile
    private var initialized = false

    @Volatile
    private var cachedSystemInfo: JSONObject? = null

    suspend fun initialize(): JSONObject = initializationMutex.withLock {
        cachedSystemInfo?.let { return@withLock JSONObject(it.toString()) }

        withContext(Dispatchers.IO) {
            api.initialize(appContext)
            val response = api.dispatch("system.info")
            check(response.optString("status") == "ok") {
                response.optJSONObject("error")?.optString("message")
                    ?.takeIf { it.isNotBlank() }
                    ?: "ASTRAVA System Core did not return system information"
            }
            initialized = true
            cachedSystemInfo = JSONObject(response.toString())
            JSONObject(response.toString())
        }
    }

    suspend fun dispatch(action: String, payload: JSONObject = JSONObject()): JSONObject {
        initialize()
        check(initialized) { "ASTRAVA runtime is not initialized" }
        return api.dispatch(action, payload)
    }

    /**
     * Reports whether Android can see the official Minecraft Bedrock package.
     * This does not inspect Minecraft's files or application data.
     */
    fun isMinecraftInstalled(): Boolean =
        MinecraftLaunchManager.isInstalled(appContext)

    /**
     * Opens Minecraft only when explicitly called by the host UI.
     * A Launched result confirms Android accepted the launch request; it does
     * not confirm that the game finished loading.
     */
    suspend fun launchMinecraft(): MinecraftLaunchManager.LaunchResult {
        initialize()
        check(initialized) { "ASTRAVA runtime is not initialized" }
        return withContext(Dispatchers.Main) {
            MinecraftLaunchManager.launch(appContext)
        }
    }

    /**
     * Imports a user-selected .mcpack into ASTRAVA-private storage.
     * The URI must come from an explicit Android document-picker selection.
     */
    suspend fun importResource(uri: Uri): JSONObject {
        initialize()
        check(initialized) { "ASTRAVA runtime is not initialized" }
        return resourceImportManager.import(uri)
    }

    fun isInitialized(): Boolean = initialized
}
