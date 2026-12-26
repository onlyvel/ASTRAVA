package dev.astrava.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.astrava.platform.MinecraftLaunchManager
import kotlinx.coroutines.launch
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private var coreStatus by mutableStateOf("Connecting to System Core…")
    private var coreTone by mutableStateOf(Tone.PROGRESS)
    private var coreInfo by mutableStateOf(CoreInfo(null, null, null))
    private var minecraftInstalled by mutableStateOf(false)
    private var minecraftVersion by mutableStateOf<String?>(null)
    private var launchNotice by mutableStateOf(Notice("Ready when you are.", Tone.NEUTRAL))
    private var resourceItems by mutableStateOf<List<JSONObject>>(emptyList())
    private var resourceLoadState by mutableStateOf<LoadState>(LoadState.Loading)
    private var resourceNotice by mutableStateOf<Notice?>(null)
    private var projectItems by mutableStateOf<List<JSONObject>>(emptyList())
    private var activeProjectId by mutableStateOf<String?>(null)
    private var projectLoadState by mutableStateOf<LoadState>(LoadState.Loading)
    private var projectNotice by mutableStateOf<Notice?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val barColor = android.graphics.Color.rgb(11, 18, 33)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(barColor),
            navigationBarStyle = SystemBarStyle.dark(barColor)
        )

        setContent {
            val runtime = (application as AstravaApplication).runtime
            val resourcePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) lifecycleScope.launch {
                    resourceNotice = Notice("Importing selected pack…", Tone.PROGRESS)
                    try {
                        runtime.importResource(uri)
                        refreshResourceLibrary()
                        resourceNotice = Notice("Resource imported successfully.", Tone.SUCCESS)
                    } catch (error: Exception) {
                        resourceNotice = Notice(error.message ?: "Resource import failed.", Tone.ERROR)
                    }
                }
            }
            AstravaTheme {
                AstravaShell(
                    onImportResource = { resourcePicker.launch(arrayOf("*/*")) }
                )
            }
        }

        lifecycleScope.launch {
            val runtime = (application as AstravaApplication).runtime
            try {
                val response = runtime.initialize()
                val data = response.optJSONObject("data")
                val version = data?.optString("core_version")?.takeIf { !it.isNullOrBlank() }
                coreInfo = CoreInfo(
                    version = version,
                    apiMajor = data?.optInt("api_major", -1)?.takeIf { it >= 0 },
                    stage = data?.optString("stage")?.takeIf { !it.isNullOrBlank() }
                )
                coreStatus = if (version != null) "Ready · Core v$version" else "System Core ready"
                coreTone = Tone.SUCCESS

                refreshProjectLibrary()
                refreshResourceLibrary()
            } catch (error: Exception) {
                onCoreFailure("System Core unavailable · ${error.message ?: "initialization failed"}")
            } catch (_: LinkageError) {
                onCoreFailure("Native Core unavailable")
            }
        }
    }

    /** Re-read on every resume, so installing or updating the game is reflected. */
    override fun onResume() {
        super.onResume()
        minecraftInstalled = (application as AstravaApplication).runtime.isMinecraftInstalled()
        minecraftVersion = minecraftVersionName(this)
    }

    private fun onCoreFailure(message: String) {
        coreStatus = message
        coreTone = Tone.ERROR
        projectLoadState = LoadState.Failed(message)
        resourceLoadState = LoadState.Failed(message)
    }

    /** A successful retry after a failed start clears the error shown in the top bar. */
    private fun onCoreReachable() {
        if (coreTone == Tone.ERROR) {
            coreStatus = "System Core ready"
            coreTone = Tone.SUCCESS
        }
    }

    private fun responseData(response: JSONObject): JSONObject {
        check(response.optString("status") == "ok") {
            response.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "System Core request failed"
        }
        return response.optJSONObject("data") ?: JSONObject()
    }

    private suspend fun refreshProjectLibrary() {
        projectLoadState = LoadState.Loading
        try {
            val runtime = (application as AstravaApplication).runtime
            val data = responseData(runtime.dispatch("project.list", JSONObject()))
            val array = data.optJSONArray("projects")
            val items = ArrayList<JSONObject>()
            if (array != null) for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let { items.add(JSONObject(it.toString())) }
            }
            val activeData = responseData(runtime.dispatch("project.active", JSONObject()))
            val session = activeData.optJSONObject("session")
            activeProjectId = session?.optJSONObject("project")?.optString("id")?.takeIf { it.isNotBlank() }
            projectItems = items
            projectLoadState = LoadState.Ready
            onCoreReachable()
        } catch (error: Exception) {
            projectLoadState = LoadState.Failed(error.message ?: "Unable to load project library.")
        } catch (_: LinkageError) {
            projectLoadState = LoadState.Failed("Native Core unavailable")
        }
    }

    /** Runs one project command, reports its outcome, then reloads the library. */
    private suspend fun runProjectAction(
        action: String,
        payload: JSONObject,
        success: String,
        failure: String
    ) {
        projectNotice = null
        try {
            responseData((application as AstravaApplication).runtime.dispatch(action, payload))
            projectNotice = Notice(success, Tone.SUCCESS)
            refreshProjectLibrary()
        } catch (error: Exception) {
            projectNotice = Notice(error.message ?: failure, Tone.ERROR)
        } catch (_: LinkageError) {
            projectNotice = Notice("Native Core unavailable", Tone.ERROR)
        }
    }

    private suspend fun createProject(name: String, description: String) = runProjectAction(
        "project.create", JSONObject().put("name", name).put("description", description),
        "Project created.", "Project creation failed."
    )

    private suspend fun openProject(id: String) = runProjectAction(
        "project.open", JSONObject().put("id", id),
        "Project session opened.", "Unable to open project."
    )

    private suspend fun closeProject() = runProjectAction(
        "project.close", JSONObject(),
        "Project session closed.", "Unable to close project session."
    )

    private suspend fun deleteProject(id: String) = runProjectAction(
        "project.delete", JSONObject().put("id", id),
        "Project deleted.", "Unable to delete project."
    )

    private suspend fun renameProject(id: String, name: String) = runProjectAction(
        "project.rename", JSONObject().put("id", id).put("name", name),
        "Project renamed.", "Unable to rename project."
    )

    private suspend fun refreshResourceLibrary() {
        resourceLoadState = LoadState.Loading
        try {
            val response = (application as AstravaApplication).runtime.dispatch("resource.list", JSONObject())
            val data = responseData(response)
            val array = data.optJSONArray("resources")
            val items = ArrayList<JSONObject>()
            if (array != null) for (index in 0 until array.length()) array.optJSONObject(index)?.let { items.add(JSONObject(it.toString())) }
            resourceItems = items
            resourceLoadState = LoadState.Ready
            onCoreReachable()
        } catch (error: Exception) {
            resourceLoadState = LoadState.Failed(error.message ?: "Unable to load resource library.")
        } catch (_: LinkageError) {
            resourceLoadState = LoadState.Failed("Native Core unavailable")
        }
    }

    private fun launchMinecraft() {
        lifecycleScope.launch {
            launchNotice = Notice("Sending launch request…", Tone.PROGRESS)
            try {
                when (val result = (application as AstravaApplication).runtime.launchMinecraft()) {
                    MinecraftLaunchManager.LaunchResult.Launched ->
                        launchNotice = Notice("Android accepted the launch request.", Tone.SUCCESS)
                    MinecraftLaunchManager.LaunchResult.NotInstalled ->
                        launchNotice = Notice("Minecraft Bedrock is not installed.", Tone.ERROR)
                    MinecraftLaunchManager.LaunchResult.NoLaunchActivity ->
                        launchNotice = Notice("Minecraft has no launch activity.", Tone.ERROR)
                    is MinecraftLaunchManager.LaunchResult.Failed ->
                        launchNotice = Notice("Launch failed: ${result.reason}", Tone.ERROR)
                }
            } catch (error: Exception) {
                launchNotice = Notice("Launch unavailable: ${error.message ?: "unknown error"}", Tone.ERROR)
            }
        }
    }

    @Composable
    private fun AstravaShell(onImportResource: () -> Unit) {
        var selected by rememberSaveable { mutableStateOf(AstravaSection.HOME) }
        BoxWithConstraints(Modifier.fillMaxSize().astravaBackdrop().safeDrawingPadding()) {
            val compact = maxWidth < 840.dp || maxHeight < 480.dp
            val edge = if (compact) 8.dp else 14.dp
            Row(
                Modifier.fillMaxSize().padding(edge),
                horizontalArrangement = Arrangement.spacedBy(edge)
            ) {
                Sidebar(selected = selected, compact = compact, onSelect = { selected = it })
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TopBar(selected.title, coreStatus, coreTone)
                    AnimatedContent(
                        targetState = selected,
                        modifier = Modifier.weight(1f),
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) },
                        label = "section"
                    ) { section ->
                        SectionContent(section, onImportResource) { selected = it }
                    }
                }
            }
        }
    }

    @Composable
    private fun SectionContent(
        section: AstravaSection,
        onImportResource: () -> Unit,
        onNavigate: (AstravaSection) -> Unit
    ) {
        when (section) {
            AstravaSection.HOME -> HomeDashboard(dashboardState(), onLaunch = { launchMinecraft() }, onNavigate = onNavigate)
            AstravaSection.LAUNCHER -> ProjectManagerScreen(
                projects = projectItems,
                activeProjectId = activeProjectId,
                loadState = projectLoadState,
                notice = projectNotice,
                onDismissNotice = { projectNotice = null },
                onCreate = { name, description -> lifecycleScope.launch { createProject(name, description) } },
                onOpen = { id -> lifecycleScope.launch { openProject(id) } },
                onClose = { lifecycleScope.launch { closeProject() } },
                onDelete = { id -> lifecycleScope.launch { deleteProject(id) } },
                onRename = { id, name -> lifecycleScope.launch { renameProject(id, name) } },
                onRefresh = {
                    projectNotice = null
                    lifecycleScope.launch { refreshProjectLibrary() }
                }
            )
            AstravaSection.RESOURCES -> ResourceManagerScreen(
                resources = resourceItems,
                loadState = resourceLoadState,
                notice = resourceNotice,
                onDismissNotice = { resourceNotice = null },
                onImport = onImportResource,
                onRefresh = {
                    if (resourceNotice?.tone != Tone.PROGRESS) resourceNotice = null
                    lifecycleScope.launch { refreshResourceLibrary() }
                }
            )
            AstravaSection.MODS -> ModsScreen(
                behaviorPacks = resourceItems.count { it.optString("kind") == "behavior_pack" }
                    .takeIf { resourceLoadState == LoadState.Ready || resourceItems.isNotEmpty() },
                onOpenResources = { onNavigate(AstravaSection.RESOURCES) }
            )
            AstravaSection.PERFORMANCE -> PerformanceScreen()
            AstravaSection.OVERLAY -> OverlayScreen(onHome = { onNavigate(AstravaSection.HOME) })
            AstravaSection.MCP -> ConnectorsScreen(onAbout = { onNavigate(AstravaSection.ABOUT) })
            AstravaSection.SETTINGS -> SettingsScreen()
            AstravaSection.ABOUT -> AboutScreen(coreInfo)
            AstravaSection.SOCIAL -> Unit
        }
    }

    private fun dashboardState(): DashboardState {
        val projectsKnown = projectLoadState == LoadState.Ready || projectItems.isNotEmpty()
        val resourcesKnown = resourceLoadState == LoadState.Ready || resourceItems.isNotEmpty()
        return DashboardState(
            coreStatus = coreStatus,
            coreTone = coreTone,
            coreVersion = coreInfo.version,
            minecraftInstalled = minecraftInstalled,
            minecraftVersion = minecraftVersion,
            launchNotice = launchNotice,
            projectCount = projectItems.size.takeIf { projectsKnown },
            activeProjectName = projectItems.firstOrNull { it.optString("id") == activeProjectId }?.optString("name"),
            resourceCount = resourceItems.size.takeIf { resourcesKnown },
            enabledResourceCount = resourceItems.count { it.optBoolean("enabled") }.takeIf { resourcesKnown }
        )
    }
}
