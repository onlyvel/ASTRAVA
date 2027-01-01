package dev.astrava.download

import dev.astrava.content.HistoryEntry
import dev.astrava.content.HistoryKind
import dev.astrava.content.HistoryOutcome
import dev.astrava.content.HistoryStore
import dev.astrava.content.ImportReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

sealed interface DownloadState {
    data object Queued : DownloadState
    data class Running(val bytes: Long) : DownloadState
    data object Importing : DownloadState
    /** Stopped with what arrived kept on disk. */
    data class Paused(val bytes: Long, val reason: String? = null) : DownloadState
    data class Failed(val message: String, val canRetry: Boolean) : DownloadState
    data class Done(val message: String) : DownloadState
}

data class DownloadItem(val spec: DownloadSpec, val state: DownloadState) {
    val isActive get() = state is DownloadState.Queued || state is DownloadState.Running ||
        state is DownloadState.Importing
}

/**
 * Runs downloads one at a time (a low-memory phone has room for one), then hands
 * each verified file to the content library.
 */
class DownloadCoordinator(
    private val engine: DownloadEngine,
    private val scope: CoroutineScope,
    private val history: HistoryStore,
    private val importer: suspend (File, DownloadSpec) -> ImportReport,
    private val log: (String, Throwable?) -> Unit = { _, _ -> }
) {
    private val queue = Mutex()
    private val jobs = HashMap<String, Job>()
    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = _items.asStateFlow()

    /** Lists what an earlier run left unfinished; nothing restarts until asked. */
    fun restore() {
        val known = _items.value.map { it.spec.id }.toSet()
        val left = engine.pending().filter { it.id !in known }
            .map { DownloadItem(it, DownloadState.Paused(engine.bytesOnDisk(it.id))) }
        if (left.isNotEmpty()) _items.update { it + left }
    }

    @Synchronized
    fun start(spec: DownloadSpec) {
        val existing = _items.value.firstOrNull { it.spec.id == spec.id }
        if (existing?.isActive == true) return
        engine.remember(spec)
        _items.update { list ->
            listOf(DownloadItem(spec, DownloadState.Queued)) + list.filter { it.spec.id != spec.id }
        }
        jobs[spec.id] = scope.launch { queue.withLock { run(spec) } }
    }

    fun resume(id: String) {
        _items.value.firstOrNull { it.spec.id == id }?.let { start(it.spec) }
    }

    @Synchronized
    fun pause(id: String) {
        val item = _items.value.firstOrNull { it.spec.id == id } ?: return
        if (item.state !is DownloadState.Running && item.state !is DownloadState.Queued) return
        jobs.remove(id)?.cancel()
        set(id, DownloadState.Paused(engine.bytesOnDisk(id)))
    }

    fun pauseAll() = _items.value.forEach { pause(it.spec.id) }

    /** Stops a download and throws away what arrived. */
    @Synchronized
    fun cancel(id: String) {
        val item = _items.value.firstOrNull { it.spec.id == id } ?: return
        if (item.state is DownloadState.Importing) return
        val job = jobs.remove(id)
        _items.update { list -> list.filter { it.spec.id != id } }
        if (item.state !is DownloadState.Done) {
            if (item.state !is DownloadState.Failed) record(item.spec, HistoryOutcome.CANCELLED, "Cancelled.")
            job?.cancel()
            // The file is removed once the transfer has let go of it.
            if (job == null) engine.discard(id) else job.invokeOnCompletion { engine.discard(id) }
        }
    }

    private suspend fun run(spec: DownloadSpec) {
        val id = spec.id
        try {
            set(id, DownloadState.Running(engine.bytesOnDisk(id)))
            val file = engine.fetch(spec) { bytes, _ -> progress(id, bytes) }
            set(id, DownloadState.Importing)
            val report = importer(file, spec)
            val outcome = when {
                report.isFailure -> HistoryOutcome.FAILED
                report.changedLibrary -> HistoryOutcome.COMPLETED
                else -> HistoryOutcome.SKIPPED
            }
            record(spec, outcome, report.message())
            engine.discard(id)
            set(
                id,
                if (report.isFailure) DownloadState.Failed(report.message(), canRetry = false)
                else DownloadState.Done(report.message())
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: DownloadException) {
            log("Download of ${spec.fileName} failed", error)
            val message = error.message ?: "Download failed."
            when (error) {
                is DownloadException.Interrupted, is DownloadException.RateLimited, is DownloadException.NoSpace ->
                    set(id, DownloadState.Paused(engine.bytesOnDisk(id), message))
                is DownloadException.Unavailable, is DownloadException.Corrupt -> {
                    record(spec, HistoryOutcome.FAILED, message)
                    engine.discard(id)
                    set(id, DownloadState.Failed(message, canRetry = error is DownloadException.Corrupt))
                }
            }
        } catch (error: Exception) {
            log("Import of ${spec.fileName} failed", error)
            val message = error.message ?: "The file could not be added."
            record(spec, HistoryOutcome.FAILED, message)
            // An archive the library rejects will be rejected again.
            engine.discard(id)
            set(id, DownloadState.Failed(message, canRetry = false))
        }
    }

    private fun record(spec: DownloadSpec, outcome: HistoryOutcome, detail: String) = history.add(
        HistoryEntry(HistoryKind.DOWNLOAD, outcome, spec.title, detail, spec.source, spec.size)
    )

    private fun progress(id: String, bytes: Long) = _items.update { list ->
        list.map {
            if (it.spec.id == id && it.state is DownloadState.Running) it.copy(state = DownloadState.Running(bytes)) else it
        }
    }

    private fun set(id: String, state: DownloadState) = _items.update { list ->
        list.map { if (it.spec.id == id) it.copy(state = state) else it }
    }
}
