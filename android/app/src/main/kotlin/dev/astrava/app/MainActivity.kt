package dev.astrava.app

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.astrava.diagnostics.AstraLog
import dev.astrava.download.DownloadState
import dev.astrava.platform.DownloadService
import dev.astrava.platform.ContentLibrary
import dev.astrava.platform.MinecraftIntegration
import dev.astrava.platform.MinecraftLaunchManager
import dev.astrava.platform.PackTransfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.IOException

private const val MISSING_FILE = "ASTRA no longer has this file. Import it again."
private const val ASKED_NOTIFICATIONS = "asked_notifications"

class MainActivity : ComponentActivity() {
    private var coreStatus by mutableStateOf("Connecting to System Core…")
    private var coreTone by mutableStateOf(Tone.PROGRESS)
    private var coreInfo by mutableStateOf(CoreInfo(null, null, null))
    private var minecraft by mutableStateOf(
        MinecraftIntegration.Status(MinecraftIntegration.State.NOT_INSTALLED, "Checking for Minecraft…")
    )
    private var launchNotice by mutableStateOf(Notice("Ready when you are.", Tone.NEUTRAL))
    private var resourceItems by mutableStateOf<List<JSONObject>>(emptyList())
    private var resourceLoadState by mutableStateOf<LoadState>(LoadState.Loading)
    private var resourceNotice by mutableStateOf<Notice?>(null)
    private var projectItems by mutableStateOf<List<JSONObject>>(emptyList())
    private var activeProjectId by mutableStateOf<String?>(null)
    private var projectLoadState by mutableStateOf<LoadState>(LoadState.Loading)
    private var projectNotice by mutableStateOf<Notice?>(null)
    private var worldItems by mutableStateOf<List<JSONObject>>(emptyList())
    private var worldLoadState by mutableStateOf<LoadState>(LoadState.Loading)
    private var assessments by mutableStateOf<Map<String, JSONObject>>(emptyMap())
    private var storageUsage by mutableStateOf<ContentLibrary.Usage?>(null)
    // "pack:<id>" or "world:<id>" picked on Home, to be shown by the Content Manager.
    private var focusItem by mutableStateOf<String?>(null)
    // Resource Center and Projects state, kept while moving between pages.
    private val hub by viewModels<HubViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val barColor = android.graphics.Color.rgb(11, 18, 33)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(barColor),
            navigationBarStyle = SystemBarStyle.dark(barColor)
        )

        setContent {
            val resourcePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) lifecycleScope.launch { importContent(uri) }
            }
            // "pack:<id>" or "world:<id>", kept while the system file picker is open.
            var exportKey by rememberSaveable { mutableStateOf<String?>(null) }
            val packSaver = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/octet-stream")
            ) { uri ->
                val key = exportKey
                exportKey = null
                if (uri != null && key != null) lifecycleScope.launch { saveCopy(key, uri) }
            }
            // Downloads carry on either way; without it their notification is hidden.
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) {}
            val downloadActions = remember {
                // The service keeps ASTRA alive while files arrive.
                fun keepGoing() {
                    DownloadService.start(this)
                    if (Build.VERSION.SDK_INT >= 33 && shouldAskForNotifications()) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                DownloadActions(
                    start = { project, release, asset ->
                        hub.download(project, release, asset)
                        keepGoing()
                    },
                    resume = { id ->
                        runtime.downloads.resume(id)
                        keepGoing()
                    },
                    pause = { id -> runtime.downloads.pause(id) },
                    cancel = { id -> runtime.downloads.cancel(id) }
                )
            }
            AstravaTheme {
                AstravaShell(
                    onImport = { resourcePicker.launch(arrayOf("*/*")) },
                    onSaveCopy = { key, fileName ->
                        exportKey = key
                        packSaver.launch(fileName)
                    },
                    downloadActions = downloadActions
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
                refreshWorldLibrary()
                runtime.content.cleanUp()
            } catch (error: CancellationException) {
                throw error // The screen went away; nothing failed.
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
        refreshMinecraftStatus()
        // The installed game version decides what each pack is compatible with.
        if (resourceItems.isNotEmpty()) lifecycleScope.launch { refreshCompatibility() }
    }

    private fun onCoreFailure(message: String) {
        AstraLog.error(message)
        coreStatus = message
        coreTone = Tone.ERROR
        projectLoadState = LoadState.Failed(message)
        resourceLoadState = LoadState.Failed(message)
        worldLoadState = LoadState.Failed(message)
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
        } catch (error: CancellationException) {
            throw error // The screen went away; nothing failed.
        } catch (error: Exception) {
            projectLoadState = LoadState.Failed(error.message ?: "Unable to load your workspaces.")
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
        } catch (error: CancellationException) {
            throw error // The screen went away; nothing failed.
        } catch (error: Exception) {
            projectNotice = Notice(error.message ?: failure, Tone.ERROR)
        } catch (_: LinkageError) {
            projectNotice = Notice("Native Core unavailable", Tone.ERROR)
        }
    }

    private suspend fun createProject(name: String, description: String) = runProjectAction(
        "project.create", JSONObject().put("name", name).put("description", description),
        "Workspace created.", "The workspace could not be created."
    )

    private suspend fun openProject(id: String) = runProjectAction(
        "project.open", JSONObject().put("id", id),
        "Workspace opened.", "Unable to open the workspace."
    )

    private suspend fun closeProject() = runProjectAction(
        "project.close", JSONObject(),
        "Workspace closed.", "Unable to close the workspace."
    )

    private suspend fun deleteProject(id: String) = runProjectAction(
        "project.delete", JSONObject().put("id", id),
        "Workspace deleted.", "Unable to delete the workspace."
    )

    private suspend fun renameProject(id: String, name: String) = runProjectAction(
        "project.rename", JSONObject().put("id", id).put("name", name),
        "Workspace renamed.", "Unable to rename the workspace."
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
            refreshCompatibility()
        } catch (error: CancellationException) {
            throw error // The screen went away; nothing failed.
        } catch (error: Exception) {
            resourceLoadState = LoadState.Failed(error.message ?: "Unable to load resource library.")
        } catch (_: LinkageError) {
            resourceLoadState = LoadState.Failed("Native Core unavailable")
        }
    }

    private val runtime get() = (application as AstravaApplication).runtime

    private fun JSONObject.objects(key: String): List<JSONObject> {
        val array = optJSONArray(key) ?: return emptyList()
        return List(array.length()) { array.optJSONObject(it) }.filterNotNull()
    }

    /** A missing report only hides the warnings; it never blocks the library. */
    private suspend fun refreshCompatibility() {
        try {
            val payload = JSONObject().put("game_version", minecraft.versionName ?: JSONObject.NULL)
            val data = responseData(runtime.dispatch("resource.compatibility", payload))
            assessments = data.objects("packs").associateBy { it.optString("id") }
        } catch (error: CancellationException) {
            throw error // The screen went away; nothing failed.
        } catch (error: Exception) {
            AstraLog.error("Compatibility check failed", error)
            assessments = emptyMap()
        } catch (_: LinkageError) {
            assessments = emptyMap()
        }
    }

    private suspend fun refreshWorldLibrary() {
        worldLoadState = LoadState.Loading
        try {
            worldItems = responseData(runtime.dispatch("world.list", JSONObject())).objects("worlds")
            worldLoadState = LoadState.Ready
            onCoreReachable()
        } catch (error: CancellationException) {
            throw error // The screen went away; nothing failed.
        } catch (error: Exception) {
            worldLoadState = LoadState.Failed(error.message ?: "Unable to load worlds.")
        } catch (_: LinkageError) {
            worldLoadState = LoadState.Failed("Native Core unavailable")
        }
    }

    /** Packs, add-ons and worlds all arrive through here; the file decides what it is. */
    private suspend fun importContent(uri: Uri) {
        resourceNotice = Notice("Importing…", Tone.PROGRESS)
        val outcome = try {
            val report = runtime.content.import(uri)
            Notice(report.message(), if (report.isFailure) Tone.ERROR else Tone.SUCCESS)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Notice(error.message ?: "Import failed.", Tone.ERROR)
        } catch (_: LinkageError) {
            Notice("Native Core unavailable", Tone.ERROR)
        }
        // Even a failed import may have added some of its packs.
        refreshResourceLibrary()
        refreshWorldLibrary()
        resourceNotice = outcome
    }

    /** Runs one library change, then reloads what it may have touched. */
    private suspend fun changeLibrary(success: String, change: suspend () -> Unit) {
        resourceNotice = try {
            change()
            Notice(success, Tone.SUCCESS)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AstraLog.error("Library change failed", error)
            Notice(error.message ?: "That did not work.", Tone.ERROR)
        } catch (_: LinkageError) {
            Notice("Native Core unavailable", Tone.ERROR)
        }
        refreshResourceLibrary()
        refreshWorldLibrary()
    }

    private suspend fun renameWorld(id: String, name: String) = changeLibrary("World renamed.") {
        responseData(runtime.dispatch("world.rename", JSONObject().put("id", id).put("name", name)))
    }

    private suspend fun renameContent(key: String, name: String) {
        val id = key.substringAfter(':')
        if (key.startsWith("world:")) renameWorld(id, name)
        else changeLibrary("Pack renamed.") { runtime.content.renamePack(id, name) }
    }

    private suspend fun removeContent(key: String) {
        val id = key.substringAfter(':')
        if (key.startsWith("world:")) {
            changeLibrary("World removed from ASTRA.") { runtime.content.removeWorld(id) }
        } else {
            changeLibrary("Pack removed from ASTRA.") { runtime.content.removePack(id) }
        }
    }

    /** Asked once, when the first download starts. */
    private fun shouldAskForNotifications(): Boolean {
        if (Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) return false
        val preferences = getPreferences(MODE_PRIVATE)
        if (preferences.getBoolean(ASKED_NOTIFICATIONS, false)) return false
        preferences.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply()
        return true
    }

    /** Packs and worlds are one library on screen; a failure of either is shown. */
    private fun libraryLoadState(): LoadState {
        val states = listOf(resourceLoadState, worldLoadState)
        return states.firstOrNull { it is LoadState.Failed }
            ?: states.firstOrNull { it == LoadState.Loading }
            ?: LoadState.Ready
    }

    private fun refreshStorageUsage() {
        lifecycleScope.launch { storageUsage = runtime.content.usage() }
    }

    private fun clearTemporaryFiles() {
        lifecycleScope.launch {
            runtime.content.cleanUp(includeNetworkCache = true)
            storageUsage = runtime.content.usage()
        }
    }

    private fun refreshMinecraftStatus() {
        minecraft = MinecraftIntegration.inspect(this)
    }

    /** The hero button: launches, or takes the user to whatever is blocking the launch. */
    private fun onLaunchAction() {
        refreshMinecraftStatus()
        val status = minecraft
        when {
            status.state == MinecraftIntegration.State.INSTALLED -> launchMinecraft()
            status.state == MinecraftIntegration.State.NOT_INSTALLED -> {
                if (!MinecraftIntegration.openStorePage(this)) {
                    launchNotice = Notice("No store or browser can open the Minecraft page.", Tone.ERROR)
                }
            }
            status.disabled -> {
                if (!MinecraftIntegration.openAppSettings(this)) {
                    launchNotice = Notice("Enable Minecraft in Android settings.", Tone.ERROR)
                }
            }
            else -> launchNotice = Notice(status.detail, Tone.ERROR)
        }
    }

    private fun archiveFor(key: String): File? {
        val id = key.substringAfter(':')
        return if (key.startsWith("world:")) ContentLibrary.worldArchive(this, id)
        else ContentLibrary.packArchive(this, id)
    }

    private fun openInMinecraft(key: String) {
        val archive = archiveFor(key)
        resourceNotice = when {
            archive == null -> Notice(MISSING_FILE, Tone.ERROR)
            PackTransfer.openInMinecraft(this, archive) -> Notice(
                "File sent to Minecraft. Check the game for the result; ASTRA cannot see it.",
                Tone.NEUTRAL
            )
            else -> Notice("Minecraft did not accept the file. Use Save a copy instead.", Tone.ERROR)
        }
    }

    private suspend fun saveCopy(key: String, destination: Uri) {
        val archive = archiveFor(key)
        if (archive == null) {
            resourceNotice = Notice(MISSING_FILE, Tone.ERROR)
            return
        }
        resourceNotice = Notice("Saving a copy…", Tone.PROGRESS)
        resourceNotice = try {
            PackTransfer.saveCopy(applicationContext, archive, destination)
            Notice("Copy saved. Open it with Minecraft from your file manager to import it.", Tone.SUCCESS)
        } catch (error: IOException) {
            AstraLog.error("Saving a copy failed", error)
            Notice(error.message ?: "Unable to save the copy.", Tone.ERROR)
        } catch (error: SecurityException) {
            AstraLog.error("Saving a copy failed", error)
            Notice(error.message ?: "Android denied access to that location.", Tone.ERROR)
        }
    }

    /** The file name offered when saving a copy, with the extension Minecraft expects. */
    private fun exportName(key: String, name: String): String {
        val extension = archiveFor(key)?.extension ?: if (key.startsWith("world:")) "mcworld" else "mcpack"
        return PackTransfer.suggestedName(name, extension)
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
                    MinecraftLaunchManager.LaunchResult.RuntimeUnavailable ->
                        launchNotice = Notice("ASTRA's in-app Minecraft runtime is not available yet.", Tone.ERROR)
                    is MinecraftLaunchManager.LaunchResult.Failed ->
                        launchNotice = Notice("Launch failed: ${result.reason}", Tone.ERROR)
                }
            } catch (error: CancellationException) {
                throw error // The screen went away; nothing failed.
            } catch (error: Exception) {
                AstraLog.error("Launch failed", error)
                launchNotice = Notice("Launch unavailable: ${error.message ?: "unknown error"}", Tone.ERROR)
            }
        }
    }

    @Composable
    private fun AstravaShell(
        onImport: () -> Unit,
        onSaveCopy: (String, String) -> Unit,
        downloadActions: DownloadActions
    ) {
        var selected by rememberSaveable { mutableStateOf(AstravaSection.HOME) }
        // Where a tool page was opened from, which is where Back returns.
        var origin by rememberSaveable { mutableStateOf(AstravaSection.SETTINGS) }
        var contentTab by rememberSaveable { mutableStateOf(ContentTab.ALL) }
        var projectsTab by rememberSaveable { mutableStateOf(ProjectsTab.MINE) }
        fun select(section: AstravaSection) {
            if (section != selected) {
                // A finished library message belongs to the page it appeared on.
                if (resourceNotice?.tone != Tone.PROGRESS) resourceNotice = null
                if (section.isTool && !selected.isTool) origin = selected
            } else if (section == AstravaSection.RESOURCE_CENTER) {
                hub.close()
            }
            selected = section
        }
        BackHandler(enabled = selected.isTool) { select(origin) }

        // A download that finishes has added to the library, whatever page is showing.
        LaunchedEffect(Unit) {
            runtime.downloads.items
                .map { items -> items.filter { it.state is DownloadState.Done }.map { it.spec.id }.toSet() }
                .distinctUntilChanged()
                .collect { done ->
                    if (done.isNotEmpty()) {
                        refreshResourceLibrary()
                        refreshWorldLibrary()
                    }
                }
        }

        BoxWithConstraints(Modifier.fillMaxSize().astravaBackdrop()) {
            val compact = maxWidth < 900.dp || maxHeight < 500.dp
            val edge = if (compact) 12.dp else 20.dp
            Row(Modifier.fillMaxSize()) {
                Sidebar(selected = selected, compact = compact, onSelect = { select(it) })
                Column(
                    Modifier.weight(1f).fillMaxHeight()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
                        )
                        .padding(start = edge, end = edge, top = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // A healthy core is reported on Home; trouble is reported everywhere.
                    if (coreTone != Tone.SUCCESS && selected != AstravaSection.HOME) {
                        StatusChip(coreStatus, coreTone)
                    }
                    AnimatedContent(
                        targetState = selected,
                        modifier = Modifier.weight(1f),
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(90)) },
                        label = "section"
                    ) { section ->
                        val back: (() -> Unit)? = if (section.isTool) {
                            { select(origin) }
                        } else null
                        CompositionLocalProvider(LocalBack provides back) {
                            when (section) {
                                AstravaSection.HOME -> HomeDashboard(
                                    dashboardState(),
                                    onLaunch = { onLaunchAction() },
                                    onNavigate = { target ->
                                        // The only Projects row on Home is the open workspace.
                                        if (target == AstravaSection.PROJECTS) projectsTab = ProjectsTab.WORKSPACES
                                        select(target)
                                    },
                                    onOpenItem = { item ->
                                        focusItem = (if (item.isWorld) "world:" else "pack:") + item.id
                                        select(AstravaSection.CONTENT)
                                    },
                                    onImport = onImport,
                                    onDismissNotice = { resourceNotice = null }
                                )
                                AstravaSection.RESOURCE_CENTER -> {
                                    val downloads by runtime.downloads.items.collectAsState()
                                    ResourceCenterScreen(
                                        hub, minecraft.versionName, downloads, downloadActions,
                                        onOpenContent = {
                                            contentTab = ContentTab.ALL
                                            select(AstravaSection.CONTENT)
                                        }
                                    )
                                }
                                AstravaSection.CONTENT -> LibrarySection(
                                    contentTab, { contentTab = it }, onImport, onSaveCopy, downloadActions
                                )
                                AstravaSection.PROJECTS -> ProjectsHubScreen(
                                    hub, projectsTab, { projectsTab = it }
                                ) { header -> WorkspacesSection(header) }
                                else -> ToolSection(section, { contentTab = it }) { select(it) }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun LibrarySection(
        tab: String,
        onTab: (String) -> Unit,
        onImport: () -> Unit,
        onSaveCopy: (String, String) -> Unit,
        downloadActions: DownloadActions
    ) {
        val downloads by runtime.downloads.items.collectAsState()
        ContentScreen(
            tab = tab,
            onTab = onTab,
            packs = resourceItems,
            worlds = worldItems,
            assessments = assessments,
            loadState = libraryLoadState(),
            notice = resourceNotice,
            onDismissNotice = { resourceNotice = null },
            minecraft = minecraft,
            onImport = onImport,
            onRefresh = {
                if (resourceNotice?.tone != Tone.PROGRESS) resourceNotice = null
                lifecycleScope.launch {
                    refreshResourceLibrary()
                    refreshWorldLibrary()
                }
            },
            commands = ContentCommands(
                open = { key -> openInMinecraft(key) },
                save = { key, name -> onSaveCopy(key, exportName(key, name)) },
                rename = { key, name -> lifecycleScope.launch { renameContent(key, name) } },
                remove = { key -> lifecycleScope.launch { removeContent(key) } }
            ),
            history = runtime.content.history,
            downloads = downloads,
            downloadActions = downloadActions,
            focusKey = focusItem,
            onFocusHandled = { focusItem = null }
        )
    }

    @Composable
    private fun WorkspacesSection(header: SectionHeader) {
        ProjectManagerScreen(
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
            },
            header = header
        )
    }

    /** Settings and the tool pages that open from it. */
    @Composable
    private fun ToolSection(
        section: AstravaSection,
        onContentTab: (String) -> Unit,
        onNavigate: (AstravaSection) -> Unit
    ) {
        when (section) {
            AstravaSection.SETTINGS -> SettingsScreen(
                usage = storageUsage,
                onRefreshUsage = { refreshStorageUsage() },
                onCleanUp = { clearTemporaryFiles() },
                onOpenTool = onNavigate
            )
            AstravaSection.GAME_HOST -> GameHostScreen(
                minecraft = minecraft,
                onLaunchExternal = { onLaunchAction() }
            )
            AstravaSection.MODS -> ModsScreen(
                behaviorPacks = resourceItems.count { it.optString("kind") == "behavior_pack" }
                    .takeIf { resourceLoadState == LoadState.Ready || resourceItems.isNotEmpty() },
                onOpenResources = {
                    onContentTab(PackKind.BEHAVIOR.key)
                    onNavigate(AstravaSection.CONTENT)
                }
            )
            AstravaSection.PERFORMANCE -> PerformanceScreen()
            AstravaSection.OVERLAY -> OverlayScreen(onHome = { onNavigate(AstravaSection.HOME) })
            AstravaSection.MCP -> ConnectorsScreen(onAbout = { onNavigate(AstravaSection.ABOUT) })
            AstravaSection.ABOUT -> AboutScreen(coreInfo)
            else -> Unit
        }
    }

    private fun dashboardState(): DashboardState {
        val projectsKnown = projectLoadState == LoadState.Ready || projectItems.isNotEmpty()
        val resourcesKnown = resourceLoadState == LoadState.Ready || resourceItems.isNotEmpty()
        return DashboardState(
            coreStatus = coreStatus,
            coreTone = coreTone,
            minecraft = minecraft,
            launchNotice = launchNotice,
            libraryNotice = resourceNotice,
            projectCount = projectItems.size.takeIf { projectsKnown },
            activeProjectName = projectItems.firstOrNull { it.optString("id") == activeProjectId }?.optString("name"),
            resourceCount = resourceItems.size.takeIf { resourcesKnown },
            worldCount = worldItems.size.takeIf { worldLoadState == LoadState.Ready || worldItems.isNotEmpty() },
            recent = recentItems()
        )
    }

    /** The newest packs and worlds, newest first. */
    private fun recentItems(): List<RecentItem> {
        val packs = resourceItems.map { pack ->
            val kind = PackKind.of(pack)
            pack.optLong("imported_at_unix") to RecentItem(
                pack.optString("id"), pack.optString("name", "Unnamed pack"), kind.label, kind.icon, isWorld = false
            )
        }
        val worlds = worldItems.map { world ->
            world.optLong("imported_at_unix") to RecentItem(
                world.optString("id"), world.optString("name", "Unnamed world"), "World",
                AstravaIcons.Globe, isWorld = true
            )
        }
        return (packs + worlds).sortedByDescending { it.first }.take(3).map { it.second }
    }
}
