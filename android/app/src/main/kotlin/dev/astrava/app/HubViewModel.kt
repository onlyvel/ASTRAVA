package dev.astrava.app

import android.app.Application
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.astrava.catalog.BrowseQuery
import dev.astrava.catalog.CatalogException
import dev.astrava.catalog.CatalogProject
import dev.astrava.catalog.CatalogSort
import dev.astrava.catalog.ProjectForm
import dev.astrava.catalog.ProjectRules
import dev.astrava.diagnostics.AstraLog
import dev.astrava.download.DownloadSpec
import dev.astrava.github.Asset
import dev.astrava.github.Release
import dev.astrava.github.RepoRef
import dev.astrava.github.Repository
import dev.astrava.github.latest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A list from the catalog and how loading it went. */
internal data class Page(
    val items: List<CatalogProject> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val more: Boolean = false
)

/** The project being looked at. [releases] is null until they have been read. */
internal data class Details(
    val project: CatalogProject,
    val releases: List<Release>? = null,
    val error: String? = null,
    /** True when GitHub could not be asked and these are older copies. */
    val stale: Boolean = false
)

/** A repository as checked against the publishing rules. */
internal data class RepoCheck(
    val url: String,
    val running: Boolean = false,
    val repository: Repository? = null,
    val releases: List<Release> = emptyList(),
    val problems: List<String> = emptyList(),
    val error: String? = null
) {
    val passed get() = repository != null && problems.isEmpty()
}

/** A project kept on this device until it is published. */
internal data class Draft(val id: String, val form: ProjectForm, val updatedAt: Long)

internal data class Editor(
    val form: ProjectForm = ProjectForm(),
    val tagText: String = "",
    val screenshotText: String = "",
    /** The local draft being edited, if any. */
    val draftId: String? = null,
    /** The published project being edited, if any. */
    val published: CatalogProject? = null,
    /** A newly chosen icon, already sized for upload. */
    val icon: ByteArray? = null,
    val check: RepoCheck? = null,
    /** Field problems, shown once publishing or saving was tried. */
    val problems: Map<String, String> = emptyMap(),
    val busy: Boolean = false,
    val notice: Notice? = null,
    /** True while there are changes that closing would lose. */
    val dirty: Boolean = false
) {
    val hasIcon get() = icon != null || published?.iconUrl != null
}

/** What a creator sees about one of their projects. */
internal data class Statistics(val releases: List<Release>? = null, val error: String? = null)

/**
 * State of the Resource Center and Projects. It outlives page changes, so going
 * back does not reload everything.
 */
internal class HubViewModel(application: Application) : AndroidViewModel(application) {
    private val runtime = (application as AstravaApplication).runtime
    private val catalog get() = runtime.catalog

    val connected get() = runtime.catalog.isConfigured

    // ------------------------------------------------------------ discover

    var featured by mutableStateOf(Page())
        private set
    var trending by mutableStateOf(Page())
        private set
    var updated by mutableStateOf(Page())
        private set

    fun loadDiscover(force: Boolean = false) {
        if (!connected || (!force && (trending.loaded || trending.loading))) return
        featured = featured.copy(loading = true, error = null)
        trending = trending.copy(loading = true, error = null)
        updated = updated.copy(loading = true, error = null)
        viewModelScope.launch {
            val first = async { page(BrowseQuery(featuredOnly = true, sort = CatalogSort.UPDATED, limit = 10)) }
            val second = async { page(BrowseQuery(sort = CatalogSort.TRENDING, limit = 12)) }
            val third = async { page(BrowseQuery(sort = CatalogSort.UPDATED, limit = 12)) }
            featured = first.await()
            trending = second.await()
            updated = third.await()
        }
    }

    // ------------------------------------------------------------ browse

    var query by mutableStateOf(BrowseQuery(sort = CatalogSort.UPDATED))
        private set
    var results by mutableStateOf(Page())
        private set
    private var search: Job? = null

    /** Changes what is listed; typing waits briefly before asking. */
    fun browse(next: BrowseQuery, typing: Boolean = false) {
        query = next.copy(offset = 0)
        if (!connected) return
        search?.cancel()
        results = results.copy(loading = true, error = null)
        search = viewModelScope.launch {
            if (typing) delay(350)
            results = page(query)
        }
    }

    fun browseIfEmpty() {
        if (!results.loaded && !results.loading) browse(query)
    }

    fun loadMore() {
        if (results.loading || !results.more) return
        val next = query.copy(offset = results.items.size)
        results = results.copy(loading = true, error = null)
        search = viewModelScope.launch {
            val page = page(next)
            results = if (page.error != null) results.copy(loading = false, error = page.error) else
                page.copy(items = results.items + page.items.filter { new -> results.items.none { it.id == new.id } })
        }
    }

    private suspend fun page(request: BrowseQuery): Page = try {
        val items = io { catalog.browse(request) }
        Page(items, loaded = true, more = items.size == request.limit)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Page(loaded = false, error = describe(error))
    }

    // ------------------------------------------------------------ details

    var details by mutableStateOf<Details?>(null)
        private set
    private var detailsJob: Job? = null

    fun open(project: CatalogProject) {
        details = Details(project)
        detailsJob?.cancel()
        detailsJob = viewModelScope.launch {
            // GitHub is the source; the catalog's copy covers rate limits and outages.
            val ref = RepoRef(project.owner, project.repo)
            details = try {
                val live = io { runtime.github.releases(ref) }
                Details(project, live.value, stale = live.stale)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                try {
                    Details(project, io { catalog.releases(project.id) }, stale = true)
                } catch (fallback: CancellationException) {
                    throw fallback
                } catch (_: Exception) {
                    Details(project, error = describe(error))
                }
            }
            // Brings the public listing up to date; the server decides whether it is time.
            try {
                val fresh = io { catalog.refresh(project.id, null) }
                details = details?.takeIf { it.project.id == fresh.id }?.copy(project = fresh) ?: details
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                AstraLog.info("Listing was not refreshed: ${describe(error)}")
            }
        }
    }

    fun close() {
        detailsJob?.cancel()
        details = null
    }

    fun download(project: CatalogProject, release: Release, asset: Asset) {
        runtime.downloads.start(
            DownloadSpec(
                id = "gh-${asset.id}",
                url = asset.url,
                fileName = asset.name,
                size = asset.size,
                sha256 = asset.sha256,
                title = project.name,
                source = "github:${project.owner}/${project.repo}@${release.tag}"
            )
        )
    }

    // ------------------------------------------------------------ my projects

    var mine by mutableStateOf(Page())
        private set
    var drafts by mutableStateOf<List<Draft>>(emptyList())
        private set
    var projectNotice by mutableStateOf<Notice?>(null)
    var statistics by mutableStateOf<Map<String, Statistics>>(emptyMap())
        private set

    private val draftDirectory get() = File(getApplication<Application>().filesDir, "creator/drafts")

    fun loadMine() {
        viewModelScope.launch {
            loadDrafts()
            // Asking without a key would only create one nobody has used.
            if (connected && runtime.creatorKey.exists()) {
                mine = mine.copy(loading = true, error = null)
                mine = try {
                    Page(io { catalog.mine(runtime.creatorKey.value()) }, loaded = true)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    mine.copy(loading = false, error = describe(error))
                }
            } else {
                mine = Page(loaded = true)
            }
        }
    }

    private suspend fun loadDrafts() {
        drafts = try {
            val list = core("creator.project.list").optJSONArray("projects") ?: JSONArray()
            (0 until list.length()).map { index ->
                val record = list.getJSONObject(index)
                val id = record.getString("id")
                Draft(id, draftForm(id, record), record.optLong("updated_at_unix"))
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            projectNotice = Notice("Drafts could not be read: ${describe(error)}", Tone.ERROR)
            emptyList()
        }
    }

    /** The whole form is kept beside the record, which holds only the core fields. */
    private suspend fun draftForm(id: String, record: JSONObject): ProjectForm = withContext(Dispatchers.IO) {
        runCatching { ProjectForm.fromJson(JSONObject(File(draftDirectory, "$id.json").readText())) }.getOrElse {
            ProjectForm.fromJson(record)
        }
    }

    fun loadStatistics(project: CatalogProject) {
        viewModelScope.launch {
            val result = try {
                Statistics(io { runtime.github.releases(RepoRef(project.owner, project.repo)) }.value)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Statistics(error = describe(error))
            }
            statistics = statistics + (project.id to result)
        }
    }

    fun refreshProject(project: CatalogProject) = perform("Releases updated.") {
        statistics = statistics - project.id
        catalog.refresh(project.id, runtime.creatorKey.value())
    }

    fun setPublished(project: CatalogProject, published: Boolean) =
        perform(if (published) "Published." else "Unpublished. It is no longer listed.") {
            catalog.setPublished(runtime.creatorKey.value(), project.id, published)
        }

    /** Removes the listing; the GitHub repository and its releases stay as they are. */
    fun deleteProject(project: CatalogProject) = perform("Listing deleted. Your repository is unchanged.") {
        catalog.delete(runtime.creatorKey.value(), project.id)
    }

    private fun perform(success: String, action: () -> Unit) {
        projectNotice = Notice("Working…", Tone.PROGRESS)
        viewModelScope.launch {
            projectNotice = try {
                io(action)
                Notice(success, Tone.SUCCESS)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Notice(describe(error), Tone.ERROR)
            }
            loadMine()
        }
    }

    fun deleteDraft(id: String) {
        viewModelScope.launch {
            try {
                removeDraft(id)
                projectNotice = Notice("Draft deleted.", Tone.SUCCESS)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                projectNotice = Notice(describe(error), Tone.ERROR)
            }
            loadDrafts()
        }
    }

    private suspend fun removeDraft(id: String) {
        core("creator.project.delete", JSONObject().put("id", id))
        withContext(Dispatchers.IO) {
            File(draftDirectory, "$id.json").delete()
            File(draftDirectory, "$id.png").delete()
        }
    }

    // ------------------------------------------------------------ editor

    var editor by mutableStateOf<Editor?>(null)
        private set

    fun newProject() {
        editor = Editor()
    }

    fun edit(draft: Draft) {
        editor = editorFor(draft.form).copy(draftId = draft.id)
        viewModelScope.launch {
            val icon = withContext(Dispatchers.IO) {
                runCatching { File(draftDirectory, "${draft.id}.png").readBytes() }.getOrNull()
            }
            editor = editor?.takeIf { it.draftId == draft.id }?.copy(icon = icon) ?: editor
        }
    }

    fun edit(project: CatalogProject) {
        editor = editorFor(ProjectForm.of(project)).copy(published = project)
    }

    private fun editorFor(form: ProjectForm) =
        Editor(form, form.tags.joinToString(", "), form.screenshots.joinToString("\n"))

    fun closeEditor() {
        editor = null
    }

    fun change(form: ProjectForm) {
        editor = editor?.let {
            val check = it.check?.takeIf { check -> check.url == form.repositoryUrl }
            it.copy(form = form, check = check, problems = emptyMap(), notice = null, dirty = true)
        }
    }

    fun changeTags(text: String) {
        editor = editor?.let {
            it.copy(tagText = text, form = it.form.copy(tags = ProjectRules.parseTags(text)),
                problems = emptyMap(), dirty = true)
        }
    }

    fun changeScreenshots(text: String) {
        editor = editor?.let {
            val links = text.split('\n', ' ').map(String::trim).filter(String::isNotEmpty)
            it.copy(screenshotText = text, form = it.form.copy(screenshots = links),
                problems = emptyMap(), dirty = true)
        }
    }

    fun setIcon(icon: ByteArray?, problem: String? = null) {
        editor = editor?.copy(
            icon = icon ?: editor?.icon,
            notice = problem?.let { Notice(it, Tone.ERROR) },
            dirty = icon != null || editor?.dirty == true
        )
    }

    /** Reads the repository and its releases the same way the backend will. */
    fun checkRepository() {
        val url = editor?.form?.repositoryUrl ?: return
        val ref = RepoRef.parse(url)
        if (ref == null) {
            editor = editor?.copy(
                check = RepoCheck(url, error = "Enter a GitHub repository address, such as github.com/owner/name.")
            )
            return
        }
        editor = editor?.copy(check = RepoCheck(url, running = true), notice = null)
        viewModelScope.launch {
            val result = try {
                val repository = io { runtime.github.repository(ref, force = true) }.value
                val releases = io { runtime.github.releases(repository.ref, force = true) }.value
                RepoCheck(url, repository = repository, releases = releases,
                    problems = ProjectRules.repositoryProblems(repository, releases))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                RepoCheck(url, error = describe(error))
            }
            editor = editor?.takeIf { it.form.repositoryUrl == url }?.let { current ->
                val repository = result.repository
                // Fill in what the repository already says, without replacing what was typed.
                val form = if (repository == null) current.form else current.form.copy(
                    name = current.form.name.ifBlank { repository.name.take(ProjectRules.MAX_NAME) },
                    summary = current.form.summary.ifBlank { repository.description.take(ProjectRules.MAX_SUMMARY) },
                    license = current.form.license.ifBlank { repository.license.orEmpty() }
                )
                current.copy(form = form, check = result.copy(url = form.repositoryUrl))
            } ?: editor
        }
    }

    /** The line to commit, and GitHub's page with it filled in once the repository is known. */
    fun verificationLine(): String = runtime.creatorKey.verificationLine()

    fun verificationUrl(repository: Repository): String = runtime.creatorKey.newFileUrl(repository)

    fun saveDraft() {
        val current = editor ?: return
        val ref = RepoRef.parse(current.form.repositoryUrl)
        val problems = buildMap {
            if (ref == null) put("repository", "Enter the repository address first.")
            if (current.form.name.isBlank()) put("name", "A draft needs a name.")
            if (current.form.summary.isBlank()) put("summary", "A draft needs a summary.")
            if (current.form.category == null) put("category", "Choose a category.")
        }
        if (problems.isNotEmpty() || ref == null) {
            editor = current.copy(problems = problems, notice = Notice("Fill in the marked fields to save.", Tone.ERROR))
            return
        }
        editor = current.copy(busy = true, notice = null)
        viewModelScope.launch {
            try {
                val id = storeDraft(current, ref)
                editor = editor?.copy(
                    draftId = id, busy = false, dirty = false,
                    notice = Notice("Draft saved on this device.", Tone.SUCCESS)
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                editor = editor?.copy(busy = false, notice = Notice(describe(error), Tone.ERROR))
            }
            loadDrafts()
        }
    }

    private suspend fun storeDraft(current: Editor, ref: RepoRef): String {
        val form = current.form
        val payload = JSONObject()
            .put("name", form.name.trim())
            .put("summary", form.summary.trim())
            .put("description", form.description.trim())
            .put("repository_url", ref.webUrl)
            .put("category", form.category?.id.orEmpty())
            .put("tags", JSONArray(form.tags))
        val data = if (current.draftId == null) core("creator.project.create", payload)
        else core("creator.project.update", payload.put("id", current.draftId))
        val id = data.getJSONObject("project").getString("id")
        withContext(Dispatchers.IO) {
            draftDirectory.mkdirs()
            File(draftDirectory, "$id.json").writeText(form.toJson().toString())
            current.icon?.let { File(draftDirectory, "$id.png").writeBytes(it) }
        }
        return id
    }

    /** Publishes a new project or saves changes to a published one. */
    fun publish(onDone: () -> Unit) {
        val current = editor ?: return
        val problems = ProjectRules.formProblems(current.form, current.hasIcon)
        if (problems.isNotEmpty()) {
            editor = current.copy(problems = problems, notice = Notice("Fix the marked fields first.", Tone.ERROR))
            return
        }
        editor = current.copy(busy = true, problems = emptyMap(), notice = Notice("Checking with GitHub…", Tone.PROGRESS))
        viewModelScope.launch {
            try {
                val icon = current.icon?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
                io {
                    val key = runtime.creatorKey.value()
                    val published = current.published
                    if (published != null) catalog.update(key, published.id, current.form, icon)
                    else catalog.publish(key, current.form, icon.orEmpty())
                }
                current.draftId?.let { removeDraft(it) }
                editor = null
                projectNotice = Notice(
                    if (current.published != null) "Changes published." else "Published. It is now listed.",
                    Tone.SUCCESS
                )
                loadMine()
                loadDiscover(force = true)
                onDone()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                editor = editor?.copy(busy = false, notice = Notice(describe(error), Tone.ERROR))
            }
        }
    }

    // ------------------------------------------------------------ helpers

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private suspend fun core(action: String, payload: JSONObject = JSONObject()): JSONObject {
        val response = runtime.dispatch(action, payload)
        check(response.optString("status") == "ok") {
            response.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "System Core request failed"
        }
        return response.optJSONObject("data") ?: JSONObject()
    }

    private fun describe(error: Throwable): String {
        if (error !is CatalogException && error !is java.io.IOException) AstraLog.error("Hub request failed", error)
        return error.message ?: "That did not work."
    }

    /** The newest stable release with something ASTRA can import. */
    fun downloadable(releases: List<Release>): Release? =
        releases.filter { release -> release.assets.any { it.supported } }.latest()
}
