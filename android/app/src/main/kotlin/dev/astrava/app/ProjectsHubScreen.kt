package dev.astrava.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.astrava.catalog.CatalogProject
import dev.astrava.catalog.GameVersion

internal object ProjectsTab {
    const val MINE = "mine"
    const val WORKSPACES = "workspaces"
}

/** The top of a Projects view: the two views, then whatever that view can do. */
internal typealias SectionHeader = @Composable (@Composable RowScope.() -> Unit) -> Unit

/**
 * Projects a creator publishes to the Resource Center, and the local workspaces
 * used while making them.
 */
@Composable
internal fun ProjectsHubScreen(
    hub: HubViewModel,
    tab: String,
    onTab: (String) -> Unit,
    workspaces: @Composable (SectionHeader) -> Unit
) {
    if (hub.editor != null) {
        ProjectEditorScreen(hub)
        return
    }
    val header: SectionHeader = { actions ->
        TabbedHeader(
            listOf(
                Segment(ProjectsTab.MINE, "My projects"), Segment(ProjectsTab.WORKSPACES, "Workspaces")
            ),
            tab, onTab, actions
        )
    }
    if (tab == ProjectsTab.MINE) MyProjects(hub, header) else workspaces(header)
}

/** A project in the list: a draft on this device or a listing in the catalog. */
private class Entry(val draft: Draft?, val project: CatalogProject?) {
    val key: String = project?.let { "listing:${it.id}" } ?: "draft:${draft?.id}"
    val name: String = project?.name ?: draft?.form?.name.orEmpty()
    val status: String
        get() = when {
            project == null -> "Draft on this device"
            project.moderation == "hidden" -> "Hidden by a moderator"
            project.status != "published" -> "Unpublished"
            else -> "Published"
        }
    val tone: Tone
        get() = when (status) {
            "Published" -> Tone.SUCCESS
            "Hidden by a moderator" -> Tone.ERROR
            else -> Tone.NEUTRAL
        }
}

@Composable
private fun MyProjects(hub: HubViewModel, header: SectionHeader) {
    LaunchedEffect(Unit) { hub.loadMine() }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val mine = hub.mine
    val entries = hub.drafts.map { Entry(it, null) } + mine.items.map { Entry(null, it) }
    fun find(key: String?) = entries.firstOrNull { it.key == key }

    find(deleting)?.let { entry ->
        val project = entry.project
        AstravaDialog(
            title = if (project != null) "Delete this listing?" else "Delete this draft?",
            icon = AstravaIcons.Trash,
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                if (project != null) hub.deleteProject(project) else hub.deleteDraft(entry.draft?.id.orEmpty())
                deleting = null
            },
            onDismiss = { deleting = null }
        ) {
            Text(
                if (project != null) {
                    "“${entry.name}” leaves the Resource Center, along with its statistics there. " +
                        "Your GitHub repository and its releases stay as they are."
                } else {
                    "The draft “${entry.name}” is removed from this device."
                },
                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyLarge
            )
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        header {
            IconAction(AstravaIcons.Refresh, "Refresh my projects", { hub.loadMine() }, enabled = !mine.loading)
            PrimaryButton("New project", { hub.newProject() }, icon = AstravaIcons.Add)
        }
        hub.projectNotice?.let { NoticeBanner(it) { hub.projectNotice = null } }
        val problem = mine.error
        if (problem != null) NoticeBanner(Notice("Your listings could not be read. $problem", Tone.ERROR))
        if (!hub.connected) {
            NoticeBanner(Notice(
                "The catalog isn't connected in this build. Projects can be saved as drafts, not published.",
                Tone.NEUTRAL
            ))
        }
        if (entries.isEmpty()) {
            val rest = Modifier.weight(1f).fillMaxWidth()
            if (mine.loading) {
                StateView("Loading your projects", "Asking the catalog.", rest, tone = Tone.PROGRESS)
            } else {
                StateView(
                    "No projects yet",
                    "Register a public GitHub repository whose releases carry a .mcpack, .mcaddon, .mcworld " +
                        "or .mctemplate file. People download straight from your releases.",
                    rest.pageScroll(), icon = AstravaIcons.Projects
                ) { PrimaryButton("New project", { hub.newProject() }, icon = AstravaIcons.Add) }
            }
            return@Column
        }
        Workspace(
            Modifier.weight(1f).fillMaxWidth(),
            list = { modifier, twoPane ->
                if (!twoPane) {
                    find(selectedKey)?.let { entry ->
                        AstravaDialog(
                            title = entry.name,
                            icon = AstravaIcons.Projects,
                            confirmLabel = if (entry.project != null) "Edit" else "Continue editing",
                            onConfirm = {
                                selectedKey = null
                                edit(hub, entry)
                            },
                            onDismiss = { selectedKey = null }
                        ) {
                            EntryDetails(hub, entry) {
                                selectedKey = null
                                deleting = entry.key
                            }
                        }
                    }
                }
                val current = if (twoPane) (find(selectedKey) ?: entries.firstOrNull())?.key else null
                LazyColumn(modifier.paneSurface()) {
                    items(entries, key = { it.key }) { entry ->
                        EntryRow(entry, entry.key == current) { selectedKey = entry.key }
                    }
                }
            },
            inspector = { modifier, short ->
                val entry = find(selectedKey) ?: entries.first()
                key(entry.key) {
                    Inspector(
                        modifier,
                        actions = {
                            PrimaryButton(
                                if (entry.project != null) "Edit" else "Continue editing",
                                { edit(hub, entry) }, Modifier.fillMaxWidth(),
                                icon = if (short) null else AstravaIcons.Edit
                            )
                        }
                    ) {
                        InspectorTitle(AstravaIcons.Projects, entry.name, entry.status)
                        EntryDetails(hub, entry) { deleting = entry.key }
                    }
                }
            }
        )
    }
}

private fun edit(hub: HubViewModel, entry: Entry) {
    val project = entry.project
    if (project != null) hub.edit(project) else entry.draft?.let { hub.edit(it) }
}

@Composable
private fun EntryRow(entry: Entry, selected: Boolean, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .facetPlate(selected)
            .hairlineBelow()
            .clickable(role = Role.Button) {
                tick()
                onClick()
            }
            .padding(start = 12.dp, end = 22.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RemoteImage(entry.project?.iconUrl, 40.dp, Modifier.size(40.dp), fallback = AstravaIcons.Projects)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.name, color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                entry.status,
                color = if (entry.tone == Tone.NEUTRAL) Astrava.TextSecondary else entry.tone.color(),
                style = MaterialTheme.typography.bodySmall, maxLines = 1
            )
        }
        entry.project?.let {
            Text("${formatCount(it.totalDownloads)} downloads", color = Astrava.TextSecondary,
                style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

/** Publishing status, facts, download counts per release and what can be done. */
@Composable
private fun EntryDetails(hub: HubViewModel, entry: Entry, onDelete: () -> Unit) {
    val project = entry.project
    if (project == null) {
        val draft = entry.draft ?: return
        val form = draft.form
        Column {
            DataRow("Repository", form.repositoryUrl.removePrefix("https://github.com/"))
            DataRow("Category", form.category?.label ?: "Not chosen")
            DataRow("Saved", formatDate(draft.updatedAt), divider = false)
        }
        Text(form.summary, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium)
        SecondaryButton("Delete draft", onDelete, Modifier.fillMaxWidth(), icon = AstravaIcons.Trash,
            color = Astrava.Danger)
        return
    }

    val context = LocalContext.current
    val statistics = hub.statistics[project.id]
    LaunchedEffect(project.id, statistics == null) { if (statistics == null) hub.loadStatistics(project) }

    if (project.moderation == "hidden") {
        NoticeBanner(Notice(
            project.moderationNote ?: "A moderator has hidden this project from the catalog.", Tone.ERROR
        ))
    }
    Column {
        DataRow("Repository", "${project.owner}/${project.repo}")
        DataRow("Category", project.category?.label ?: "Unknown")
        DataRow("Minecraft", GameVersion.describe(project.minecraftMin, project.minecraftMax))
        DataRow("Latest release", project.latestTag ?: "None")
        DataRow("Downloads", formatCount(project.totalDownloads))
        DataRow("Past 7 days", formatCount(project.weekDownloads), divider = false)
    }
    SectionTitle("Downloads by release")
    val releases = statistics?.releases
    val problem = statistics?.error
    when {
        problem != null -> Text(problem, color = Astrava.Danger, style = MaterialTheme.typography.bodySmall)
        releases == null -> Text("Reading from GitHub…", color = Astrava.TextSecondary,
            style = MaterialTheme.typography.bodySmall)
        releases.isEmpty() -> Text("No published release.", color = Astrava.TextSecondary,
            style = MaterialTheme.typography.bodySmall)
        else -> Column {
            releases.take(20).forEach { release ->
                DataRow(release.tag, formatCount(release.assets.sumOf { it.downloads }))
            }
        }
    }
    val published = project.status == "published"
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        SecondaryButton(
            if (published) "Unpublish" else "Publish",
            { hub.setPublished(project, !published) }, Modifier.weight(1f)
        )
        IconAction(AstravaIcons.Refresh, "Check GitHub for new releases", { hub.refreshProject(project) })
        IconAction(AstravaIcons.Github, "Open on GitHub", {
            context.openWeb("https://github.com/${project.owner}/${project.repo}")
        })
        IconAction(AstravaIcons.Trash, "Delete listing", onDelete, tint = Astrava.Danger)
    }
}
