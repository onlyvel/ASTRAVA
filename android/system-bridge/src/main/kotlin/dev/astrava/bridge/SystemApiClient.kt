package dev.astrava.bridge

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Public Kotlin-facing client for the versioned ASTRAVA System API.
 * UI code should depend on this client, not on JNI or Rust internals.
 *
 * The database path is derived from ASTRAVA's own application context so callers
 * cannot accidentally point the core at Minecraft's private data directory.
 */
class SystemApiClient {
    suspend fun initialize(context: Context): JSONObject = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val databaseFile: File = appContext.getDatabasePath(DATABASE_NAME)
        val databaseDirectory = databaseFile.parentFile
            ?: error("Unable to resolve ASTRAVA private database directory")
        check(databaseDirectory == appContext.getDatabasePath("_").parentFile) {
            "Database must remain inside ASTRAVA application storage"
        }
        check(databaseDirectory.exists() || databaseDirectory.mkdirs()) {
            "Unable to create ASTRAVA private database directory"
        }

        val result = JSONObject(NativeBridge.nativeInitialize(databaseFile.absolutePath))
        require(result.optString("status") == "ok") {
            result.optJSONObject("error")?.optString("message")
                ?: "Native storage initialization failed"
        }
        result
    }

    suspend fun dispatch(action: String, payload: JSONObject = JSONObject()): JSONObject =
        withContext(Dispatchers.IO) {
            require(action.isNotBlank() && action.length <= 96) {
                "Invalid System API action"
            }

            val request = JSONObject()
                .put("request_id", UUID.randomUUID().toString())
                .put("api_major", EXPECTED_API_MAJOR)
                .put("action", action)
                .put("payload", payload)

            val response = JSONObject(NativeBridge.nativeDispatch(request.toString()))
            val requestId = response.optString("request_id")
            require(requestId.isNotBlank()) { "Native response has no request ID" }
            require(response.optInt("api_major", -1) == EXPECTED_API_MAJOR) {
                "Native response API version mismatch"
            }
            response
        }

    suspend fun getCoreApiVersion(): Int = withContext(Dispatchers.IO) {
        NativeBridge.nativeGetApiVersion()
    }

    companion object {
        const val EXPECTED_API_MAJOR = 1
        private const val DATABASE_NAME = "astrava.db"
    }
}
