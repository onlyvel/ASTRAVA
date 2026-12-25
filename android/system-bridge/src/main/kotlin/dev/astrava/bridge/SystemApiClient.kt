package dev.astrava.bridge

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Kotlin-facing client for the versioned ASTRAVA System API.
 *
 * All JNI calls run on Dispatchers.IO. The database path is always resolved
 * from ASTRAVA's application context; callers cannot supply an external path.
 */
class SystemApiClient {
    @Volatile
    private var initialized = false

    suspend fun initialize(context: Context): JSONObject = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val nativeApiVersion = NativeBridge.nativeGetApiVersion()
        check(nativeApiVersion == EXPECTED_API_MAJOR) {
            "System API version mismatch: Android expects $EXPECTED_API_MAJOR, native core provides $nativeApiVersion"
        }

        val databaseFile: File = appContext.getDatabasePath(DATABASE_NAME)
        val databaseDirectory = databaseFile.parentFile
            ?: error("Unable to resolve ASTRAVA private database directory")
        val expectedDirectory = appContext.getDatabasePath("_").parentFile
        check(databaseDirectory == expectedDirectory) {
            "Database must remain inside ASTRAVA application storage"
        }
        check(databaseDirectory.exists() || databaseDirectory.mkdirs()) {
            "Unable to create ASTRAVA private database directory"
        }

        val result = JSONObject(NativeBridge.nativeInitialize(databaseFile.absolutePath))
        check(result.optString("status") == STATUS_OK) {
            result.optJSONObject("error")?.optString("message")
                ?.takeIf { it.isNotBlank() }
                ?: "Native storage initialization failed"
        }
        initialized = true
        result
    }

    suspend fun dispatch(
        action: String,
        payload: JSONObject = JSONObject()
    ): JSONObject = withContext(Dispatchers.IO) {
        check(initialized) { "System Core is not initialized. Call initialize() first." }
        require(action.isNotBlank() && action.length <= MAX_ACTION_LENGTH) {
            "Invalid System API action"
        }

        val requestId = UUID.randomUUID().toString()
        val request = JSONObject()
            .put("request_id", requestId)
            .put("api_major", EXPECTED_API_MAJOR)
            .put("action", action)
            .put("payload", payload)

        val requestJson = request.toString()
        require(requestJson.toByteArray(Charsets.UTF_8).size <= MAX_REQUEST_BYTES) {
            "System API request exceeds the 1 MiB limit"
        }

        val response = JSONObject(NativeBridge.nativeDispatch(requestJson))
        check(response.optString("request_id") == requestId) {
            "Native response request ID does not match the request"
        }
        check(response.optInt("api_major", -1) == EXPECTED_API_MAJOR) {
            "Native response API version mismatch"
        }

        val status = response.optString("status")
        check(status == STATUS_OK || status == STATUS_ERROR) {
            "Native response contains an invalid status"
        }
        if (status == STATUS_ERROR) {
            check(response.optJSONObject("error") != null) {
                "Native error response is missing its error details"
            }
        }
        response
    }

    suspend fun getCoreApiVersion(): Int = withContext(Dispatchers.IO) {
        NativeBridge.nativeGetApiVersion()
    }

    companion object {
        const val EXPECTED_API_MAJOR = 1
        private const val DATABASE_NAME = "astrava.db"
        private const val MAX_ACTION_LENGTH = 96
        private const val MAX_REQUEST_BYTES = 1024 * 1024
        private const val STATUS_OK = "ok"
        private const val STATUS_ERROR = "error"
    }
}
