package dev.astrava.bridge

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

/**
 * Public Kotlin-facing client for the versioned ASTRAVA System API.
 * UI code should depend on this client, not on JNI or Rust internals.
 */
class SystemApiClient {
    suspend fun initialize(databasePath: String): JSONObject = withContext(Dispatchers.IO) {
        require(databasePath.isNotBlank()) { "Database path is required" }
        val result = JSONObject(NativeBridge.nativeInitialize(databasePath))
        require(result.optString("status") == "ok") {
            result.optJSONObject("error")?.optString("message") ?: "Native storage initialization failed"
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
    }
}
