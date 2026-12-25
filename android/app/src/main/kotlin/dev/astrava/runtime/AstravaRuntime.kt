package dev.astrava.runtime

import android.content.Context
import dev.astrava.bridge.SystemApiClient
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

    fun isInitialized(): Boolean = initialized
}
