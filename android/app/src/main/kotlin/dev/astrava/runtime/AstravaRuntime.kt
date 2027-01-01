package dev.astrava.runtime

import android.content.Context
import dev.astrava.app.BuildConfig
import dev.astrava.bridge.SystemApiClient
import dev.astrava.catalog.CatalogClient
import dev.astrava.catalog.CatalogConfig
import dev.astrava.catalog.CreatorKey
import dev.astrava.diagnostics.AstraLog
import dev.astrava.download.DownloadCoordinator
import dev.astrava.download.DownloadEngine
import dev.astrava.github.GitHubClient
import dev.astrava.net.UrlPolicy
import dev.astrava.platform.MinecraftLaunchManager
import dev.astrava.platform.ContentLibrary
import dev.astrava.platform.RemoteImages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.URI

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

    /** ASTRA's pack and world files, kept in step with the records in System Core. */
    val content by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { ContentLibrary(appContext, this) }

    private val network get() = File(appContext.filesDir, ContentLibrary.NETWORK_DIRECTORY)

    val github by lazy { GitHubClient(File(network, "github")) }

    val catalog by lazy { CatalogClient(CatalogConfig(BuildConfig.CATALOG_URL, BuildConfig.CATALOG_KEY)) }

    /** This installation's proof of being a creator. */
    val creatorKey by lazy { CreatorKey(File(appContext.filesDir, "creator/creator.key")) }

    /** Pictures come from the catalog's own storage and from GitHub, nowhere else. */
    val images by lazy {
        val catalogHost = runCatching { URI(BuildConfig.CATALOG_URL).host }.getOrNull()
        RemoteImages(File(network, "images"), UrlPolicy { url ->
            UrlPolicy.GITHUB_DOWNLOAD.allows(url) || (url.protocol == "https" && url.host == catalogHost)
        })
    }

    /** Release downloads; outlives every screen. */
    val downloads by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        DownloadCoordinator(
            DownloadEngine(File(appContext.filesDir, "downloads"), UrlPolicy.GITHUB_DOWNLOAD),
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
            content.history,
            importer = { file, spec -> content.importDownload(file, spec.fileName) },
            log = { message, error -> AstraLog.error(message, error) }
        ).also { it.restore() }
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
                    ?: "ASTRA System Core did not return system information"
            }
            initialized = true
            cachedSystemInfo = JSONObject(response.toString())
            JSONObject(response.toString())
        }
    }

    suspend fun dispatch(action: String, payload: JSONObject = JSONObject()): JSONObject {
        initialize()
        check(initialized) { "ASTRA runtime is not initialized" }
        return api.dispatch(action, payload)
    }

    /**
     * Opens Minecraft only when explicitly called by the host UI.
     * A Launched result confirms Android accepted the launch request; it does
     * not confirm that the game finished loading.
     */
    suspend fun launchMinecraft(): MinecraftLaunchManager.LaunchResult {
        initialize()
        check(initialized) { "ASTRA runtime is not initialized" }
        return withContext(Dispatchers.Main) {
            MinecraftLaunchManager.launch(appContext)
        }
    }

    fun isInitialized(): Boolean = initialized
}
