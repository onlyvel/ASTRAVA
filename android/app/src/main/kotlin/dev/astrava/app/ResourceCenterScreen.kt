package dev.astrava.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.astrava.catalog.CatalogProject
import dev.astrava.catalog.CatalogSort
import dev.astrava.catalog.Category
import dev.astrava.catalog.GameVersion
import dev.astrava.download.DownloadItem
import dev.astrava.download.DownloadState
import dev.astrava.github.Asset
import dev.astrava.github.Release

private const val DISCOVER = "discover"
private const val BROWSE = "browse"

/** What the Resource Center asks the app to do with downloads. */
internal class DownloadActions(
    val start: (CatalogProject, Release, Asset) -> Unit,
    val resume: (String) -> Unit,
    val pause: (String) -> Unit,
    val cancel: (String) -> Unit
)

/** Projects creators have published: what is new and popular, search, and each project's page. */
@Composable
internal fun ResourceCenterScreen(
    hub: HubViewModel,
    installedVersion: String?,
    downloads: List<DownloadItem>,
    actions: DownloadActions,
    onOpenContent: () -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(DISCOVER) }
    val details = hub.details
    if (details != null) {
        BackHandler { hub.close() }
        ProjectPage(hub, details, installedVersion, downloads, actions, onOpenContent)
        return
    }
    if (!hub.connected) {
        StateView(
            "The catalog isn't connected",
            "This build of ASTRA has no project catalog address, so published projects can't be listed. " +
                "Files on your device can still be imported.",
            Modifier.fillMaxSize().pageScroll(), icon = AstravaIcons.Unavailable
        ) { SecondaryButton("Open Content Manager", onOpenContent, icon = AstravaIcons.Resources) }
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val roomForSearch = maxWidth / LocalDensity.current.fontScale >= 620.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
            TabbedHeader(
                listOf(Segment(DISCOVER, "Discover"), Segment(BROWSE, "Browse")), tab, { tab = it }
            ) {
                if (tab == BROWSE) {
                    if (roomForSearch) {
                        SearchField(hub.query.search, { hub.browse(hub.query.copy(search = it), typing = true) },
                            "Search projects", Modifier.width(240.dp))
                    }
                    IconAction(AstravaIcons.Refresh, "Refresh", { hub.browse(hub.query) })
                } else {
                    IconAction(AstravaIcons.Search, "Search projects", { tab = BROWSE })
                    IconAction(AstravaIcons.Refresh, "Refresh", { hub.loadDiscover(force = true) })
                }
            }
            if (tab == BROWSE && !roomForSearch) {
                SearchField(hub.query.search, { hub.browse(hub.query.copy(search = it), typing = true) },
                    "Search projects", Modifier.fillMaxWidth())
            }
            val rest = Modifier.weight(1f).fillMaxWidth()
            if (tab == BROWSE) {
                Browse(hub, rest)
            } else {
                Discover(hub, rest) { sort ->
                    hub.browse(hub.query.copy(search = "", category = null, sort = sort))
                    tab = BROWSE
                }
            }
        }
    }
}

// ---------------------------------------------------------------- discover

@Composable
private fun Discover(hub: HubViewModel, modifier: Modifier, onSeeAll: (CatalogSort) -> Unit) {
    LaunchedEffect(Unit) { hub.loadDiscover() }
    val trending = hub.trending
    val updated = hub.updated
    val loading = trending.loading || updated.loading
    val error = trending.error ?: updated.error
    val nothing = trending.items.isEmpty() && updated.items.isEmpty()

    BoxWithConstraints(modifier) {
        val wide = maxWidth / LocalDensity.current.fontScale >= 640.dp
        when {
            nothing && loading -> StateView(
                "Loading the catalog", "Asking for published projects.", Modifier.fillMaxSize(), tone = Tone.PROGRESS
            )
            nothing && error != null -> StateView(
                "The catalog didn't answer", error, Modifier.fillMaxSize().pageScroll(),
                icon = AstravaIcons.Alert, tone = Tone.ERROR
            ) { SecondaryButton("Try again", { hub.loadDiscover(force = true) }, icon = AstravaIcons.Refresh) }
            nothing -> StateView(
                "Nothing published yet",
                "Projects appear here once creators publish them. You can publish yours from Projects.",
                Modifier.fillMaxSize().pageScroll(), icon = AstravaIcons.Compass
            )
            else -> LazyColumn(
                Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
            ) {
                if (hub.featured.items.isNotEmpty()) {
                    item(key = "featured") { Featured(hub.featured.items) { hub.open(it) } }
                }
                item(key = "lists") {
                    val ranked: @Composable (Modifier) -> Unit = { width ->
                        Listing("Trending this week", width, { onSeeAll(CatalogSort.TRENDING) }) {
                            trending.items.forEachIndexed { index, project ->
                                ProjectRow(
                                    project, rank = index + 1,
                                    figure = "${formatCount(project.weekDownloads)} downloads"
                                ) { hub.open(project) }
                            }
                        }
                    }
                    val recent: @Composable (Modifier) -> Unit = { width ->
                        Listing("Recently updated", width, { onSeeAll(CatalogSort.UPDATED) }) {
                            updated.items.forEach { project ->
                                ProjectRow(
                                    project,
                                    figure = project.latestReleaseAt?.let { formatDate(it) }.orEmpty()
                                ) { hub.open(project) }
                            }
                        }
                    }
                    if (wide) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                            ranked(Modifier.weight(1f))
                            recent(Modifier.weight(1f))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                            ranked(Modifier.fillMaxWidth())
                            recent(Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

/** The projects ASTRA's maintainers picked out. */
@Composable
private fun Featured(projects: List<CatalogProject>, onOpen: (CatalogProject) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Featured")
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
            items(projects, key = { it.id }) { project ->
                Tappable(
                    onClick = { onOpen(project) },
                    modifier = Modifier.width(320.dp).heightIn(min = 104.dp),
                    shape = Astrava.PanelShape,
                    fill = SolidColor(Astrava.Elevated)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RemoteImage(project.iconUrl, 72.dp, Modifier.size(72.dp))
                        Column(Modifier.weight(1f)) {
                            Text(project.name, color = Astrava.White, style = MaterialTheme.typography.titleMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("by ${project.owner}", color = Astrava.Silver,
                                style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            Text(project.summary, color = Astrava.TextSecondary,
                                style = MaterialTheme.typography.bodySmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Listing(title: String, modifier: Modifier, onSeeAll: () -> Unit, content: @Composable () -> Unit) {
    Column(modifier.paneSurface()) {
        SectionTitle(title, Modifier.hairlineBelow().padding(start = 14.dp, end = 4.dp)) {
            IconAction(AstravaIcons.Chevron, "See all: $title", onSeeAll)
        }
        content()
    }
}

@Composable
private fun ProjectRow(
    project: CatalogProject,
    figure: String,
    rank: Int? = null,
    onOpen: () -> Unit
) {
    val tick = rememberTapFeedback()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).hairlineBelow()
            .clickable(role = Role.Button) {
                tick()
                onOpen()
            }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (rank != null) {
            Text(rank.toString(), modifier = Modifier.width(28.dp),
                color = if (rank <= 3) Astrava.White else Astrava.TextSecondary,
                style = MaterialTheme.typography.titleMedium)
        }
        RemoteImage(project.iconUrl, 40.dp, Modifier.size(40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(project.name, color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(project.summary, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Text(figure, color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

// ---------------------------------------------------------------- browse

@Composable
private fun Browse(hub: HubViewModel, modifier: Modifier) {
    LaunchedEffect(Unit) { hub.browseIfEmpty() }
    val query = hub.query
    val page = hub.results

    BoxWithConstraints(modifier) {
        val wide = maxWidth / LocalDensity.current.fontScale >= 600.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
            if (wide) {
                Column(Modifier.width(168.dp).fillMaxHeight().pageScroll()) {
                    ChoiceRow("All categories", query.category == null, Modifier.fillMaxWidth()) {
                        hub.browse(query.copy(category = null))
                    }
                    Category.entries.forEach { category ->
                        ChoiceRow(category.label, query.category == category, Modifier.fillMaxWidth()) {
                            hub.browse(query.copy(category = category))
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().paneSurface()) {
                if (!wide) {
                    SegmentedTabs(
                        listOf(Segment("", "All categories")) + Category.entries.map { Segment(it.id, it.label) },
                        query.category?.id.orEmpty(),
                        { hub.browse(query.copy(category = Category.of(it))) },
                        Modifier.fillMaxWidth().hairlineBelow()
                    )
                }
                SegmentedTabs(
                    CatalogSort.entries.map { Segment(it.name, it.label) },
                    query.sort.name,
                    { hub.browse(query.copy(sort = CatalogSort.valueOf(it))) },
                    Modifier.fillMaxWidth().hairlineBelow()
                )
                if (page.loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = Astrava.Silver, trackColor = Astrava.Line)
                }
                val rest = Modifier.weight(1f).fillMaxWidth()
                val problem = page.error
                when {
                    page.items.isNotEmpty() -> LazyColumn(rest) {
                        if (problem != null) {
                            item { Column(Modifier.padding(8.dp)) { NoticeBanner(Notice(problem, Tone.ERROR)) } }
                        }
                        items(page.items, key = { it.id }) { project ->
                            ProjectRow(
                                project,
                                figure = "${formatCount(project.totalDownloads)} downloads"
                            ) { hub.open(project) }
                        }
                        if (page.more) {
                            item {
                                SecondaryButton("Load more", { hub.loadMore() },
                                    Modifier.fillMaxWidth().padding(10.dp), busy = page.loading)
                            }
                        }
                    }
                    page.loading -> Spacer(rest)
                    problem != null -> StateView(
                        "The catalog didn't answer", problem, rest.pageScroll(),
                        icon = AstravaIcons.Alert, tone = Tone.ERROR
                    ) { SecondaryButton("Try again", { hub.browse(query) }, icon = AstravaIcons.Refresh) }
                    else -> StateView(
                        "No projects match",
                        if (query.search.isBlank()) "Nothing is published in this category yet."
                        else "Nothing matches “${query.search.trim()}”.",
                        rest.pageScroll(), icon = AstravaIcons.Search
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- a project

private const val OVERVIEW = "overview"
private const val VERSIONS = "versions"

@Composable
private fun ProjectPage(
    hub: HubViewModel,
    details: Details,
    installedVersion: String?,
    downloads: List<DownloadItem>,
    actions: DownloadActions,
    onOpenContent: () -> Unit
) {
    val project = details.project
    val context = LocalContext.current
    var tab by rememberSaveable(project.id) { mutableStateOf(OVERVIEW) }
    var choosing by remember(project.id) { mutableStateOf(false) }
    val releases = details.releases
    val newest = releases?.let { hub.downloadable(it) }
    val offered = newest?.assets?.filter { it.supported }.orEmpty()
    // The first of these that is known about decides what the main button shows.
    val current = offered.firstNotNullOfOrNull { asset -> downloads.firstOrNull { it.spec.id == "gh-${asset.id}" } }

    if (choosing && newest != null && offered.isNotEmpty()) {
        var picked by remember { mutableStateOf(0) }
        AstravaDialog(
            title = "Which file?",
            icon = AstravaIcons.Download,
            confirmLabel = "Download",
            onConfirm = {
                choosing = false
                actions.start(project, newest, offered[picked.coerceIn(offered.indices)])
            },
            onDismiss = { choosing = false }
        ) {
            offered.forEachIndexed { index, asset ->
                ChoiceRow("${asset.name}, ${formatBytes(asset.size)}", picked == index, Modifier.fillMaxWidth()) {
                    picked = index
                }
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(AstravaIcons.Back, "Back to the list", { hub.close() })
            Spacer(Modifier.width(4.dp))
            RemoteImage(project.iconUrl, 48.dp, Modifier.size(48.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                Text(project.name, color = Astrava.White, style = MaterialTheme.typography.titleLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull("by ${project.owner}", project.category?.label).joinToString(", "),
                    color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            IconAction(AstravaIcons.Github, "Open the repository on GitHub", {
                context.openWeb("https://github.com/${project.owner}/${project.repo}")
            })
            Spacer(Modifier.width(8.dp))
            when {
                current?.state is DownloadState.Done ->
                    SecondaryButton("In your library", onOpenContent, icon = AstravaIcons.Check)
                current != null && current.isActive ->
                    PrimaryButton("Downloading", {}, busy = true)
                else -> PrimaryButton(
                    "Download",
                    {
                        val release = newest ?: return@PrimaryButton
                        if (offered.size == 1) actions.start(project, release, offered.first())
                        else choosing = true
                    },
                    icon = AstravaIcons.Download,
                    enabled = offered.isNotEmpty()
                )
            }
        }
        Workspace(
            Modifier.weight(1f).fillMaxWidth(),
            list = { modifier, twoPane ->
                Column(modifier.paneSurface()) {
                    SegmentedTabs(
                        listOf(
                            Segment(OVERVIEW, "Overview"),
                            Segment(VERSIONS, "Versions", releases?.size ?: project.releaseCount)
                        ),
                        tab, { tab = it }, Modifier.fillMaxWidth().hairlineBelow()
                    )
                    if (current != null && current.state !is DownloadState.Done) {
                        Row(
                            Modifier.fillMaxWidth().hairlineBelow().padding(start = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f).padding(vertical = 8.dp)) { DownloadProgress(current) }
                            DownloadControls(current, actions.resume, actions.pause, actions.cancel)
                        }
                    }
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val fit = GameVersion.fit(installedVersion, project.minecraftMin, project.minecraftMax)
                        if (fit == GameVersion.Fit.NEEDS_NEWER) {
                            item {
                                NoticeBanner(Notice(
                                    "Needs Minecraft ${project.minecraftMin} or newer. This device has $installedVersion.",
                                    Tone.ERROR
                                ))
                            }
                        }
                        val problem = details.error
                        if (problem != null) {
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NoticeBanner(Notice("Releases could not be read. $problem", Tone.ERROR))
                                    SecondaryButton("Try again", { hub.open(project) }, icon = AstravaIcons.Refresh)
                                }
                            }
                        }
                        if (details.stale) {
                            item {
                                NoticeBanner(Notice(
                                    "GitHub couldn't be asked just now, so these release details may be out of date.",
                                    Tone.NEUTRAL
                                ))
                            }
                        }
                        if (tab == OVERVIEW) {
                            item {
                                Text(project.summary, color = Astrava.White,
                                    style = MaterialTheme.typography.bodyLarge)
                            }
                            if (project.screenshots.isNotEmpty()) {
                                item {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(project.screenshots) { url ->
                                            RemoteImage(url, 240.dp, Modifier.size(240.dp, 135.dp),
                                                description = "Screenshot of ${project.name}")
                                        }
                                    }
                                }
                            }
                            item { PlainMarkdown(project.description) }
                            if (!twoPane) item { Facts(project, releases, details.stale, installedVersion) }
                        } else if (releases == null) {
                            if (problem == null) {
                                item {
                                    Text("Reading releases from GitHub…", color = Astrava.TextSecondary,
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        } else if (releases.isEmpty()) {
                            item {
                                Text("This project has no published release any more.",
                                    color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                            }
                        } else {
                            items(releases, key = { it.id }) { release ->
                                ReleaseBlock(project, release, downloads, actions, onOpenContent)
                            }
                        }
                    }
                }
            },
            inspector = { modifier, _ ->
                Inspector(modifier) { Facts(project, releases, details.stale, installedVersion) }
            }
        )
    }
}

@Composable
private fun ReleaseBlock(
    project: CatalogProject,
    release: Release,
    downloads: List<DownloadItem>,
    actions: DownloadActions,
    onOpenContent: () -> Unit
) {
    var notes by rememberSaveable(release.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().hairlineBelow().padding(bottom = 8.dp)) {
        SectionTitle(release.title) {
            Text(
                listOfNotNull(
                    release.tag.takeIf { it != release.title },
                    formatDate(release.publishedAt),
                    "pre-release".takeIf { release.prerelease }
                ).joinToString(", "),
                color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1
            )
        }
        if (release.assets.isEmpty()) {
            Text("No files attached.", color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        release.assets.forEach { asset ->
            val item = downloads.firstOrNull { it.spec.id == "gh-${asset.id}" }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(asset.name, color = Astrava.White, style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${formatBytes(asset.size)}, ${formatCount(asset.downloads)} downloads",
                        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
                    )
                    if (item != null) DownloadProgress(item)
                }
                when {
                    !asset.supported -> Text("Not a Minecraft file", color = Astrava.TextSecondary,
                        style = MaterialTheme.typography.labelSmall)
                    item == null -> IconAction(AstravaIcons.Download, "Download ${asset.name}", {
                        actions.start(project, release, asset)
                    })
                    item.state is DownloadState.Done ->
                        IconAction(AstravaIcons.Check, "Show in Content Manager", onOpenContent,
                            tint = Astrava.Success)
                    else -> DownloadControls(item, actions.resume, actions.pause, actions.cancel)
                }
            }
        }
        if (release.notes.isNotBlank()) {
            SecondaryButton(if (notes) "Hide release notes" else "Release notes", { notes = !notes })
            if (notes) PlainMarkdown(release.notes, Modifier.padding(top = 8.dp))
        }
    }
}

/** Compatibility, the repository behind the project, and how often it was downloaded. */
@Composable
private fun Facts(project: CatalogProject, releases: List<Release>?, stale: Boolean, installedVersion: String?) {
    val context = LocalContext.current
    val fit = GameVersion.fit(installedVersion, project.minecraftMin, project.minecraftMax)
    // GitHub's own counts are newer than the catalog's when they could be read.
    val total = if (releases != null && !stale) releases.sumOf { release -> release.assets.sumOf { it.downloads } }
    else project.totalDownloads
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Compatibility")
        Column {
            DataRow("Minecraft", GameVersion.describe(project.minecraftMin, project.minecraftMax))
            DataRow(
                "This device",
                when (fit) {
                    GameVersion.Fit.COMPATIBLE -> "Version matches"
                    GameVersion.Fit.NEEDS_NEWER -> "Minecraft is too old"
                    GameVersion.Fit.TOO_NEW -> "Newer than stated"
                    GameVersion.Fit.UNKNOWN -> if (installedVersion == null) "Minecraft not found" else "Not stated"
                },
                valueColor = when (fit) {
                    GameVersion.Fit.COMPATIBLE -> Astrava.Success
                    GameVersion.Fit.NEEDS_NEWER -> Astrava.Danger
                    else -> Astrava.White
                },
                divider = false
            )
        }
        SectionTitle("GitHub")
        Column {
            DataRow("Repository", "${project.owner}/${project.repo}")
            DataRow("Creator", project.owner)
            DataRow("Stars", formatCount(project.stars.toLong()))
            DataRow("License", project.license ?: "Not stated")
            DataRow("Latest release", project.latestTag ?: "None")
            DataRow("Downloads", formatCount(total))
            DataRow("Past 7 days", formatCount(project.weekDownloads), divider = project.tags.isNotEmpty())
            if (project.tags.isNotEmpty()) DataRow("Tags", project.tags.joinToString(", "), divider = false)
        }
        SecondaryButton("Creator on GitHub", { context.openWeb("https://github.com/${project.owner}") },
            Modifier.fillMaxWidth(), icon = AstravaIcons.Person)
    }
}
