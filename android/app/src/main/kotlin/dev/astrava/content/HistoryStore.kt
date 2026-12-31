package dev.astrava.content

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class HistoryKind { IMPORT, DOWNLOAD }

enum class HistoryOutcome(val label: String) {
    COMPLETED("Added"),
    /** Nothing new: the content was already in the library. */
    SKIPPED("Already there"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class HistoryEntry(
    val kind: HistoryKind,
    val outcome: HistoryOutcome,
    val title: String,
    val detail: String,
    /** `device`, or where a download came from, such as `github:owner/repo@v1.0`. */
    val source: String,
    val sizeBytes: Long = 0,
    val at: Long = System.currentTimeMillis() / 1000,
    val id: String = UUID.randomUUID().toString()
)

/**
 * What ASTRA brought in and when, kept in its private storage and never sent
 * anywhere. Clearing it removes only the list, never any content.
 */
class HistoryStore(private val file: File, private val limit: Int = 300) {
    @Synchronized
    fun list(kind: HistoryKind): List<HistoryEntry> = all().filter { it.kind == kind }

    @Synchronized
    fun add(entry: HistoryEntry) {
        val entries = listOf(entry.copy(title = entry.title.take(160), detail = entry.detail.take(600))) + all()
        write(HistoryKind.entries.flatMap { kind -> entries.filter { it.kind == kind }.take(limit) })
    }

    @Synchronized
    fun clear(kind: HistoryKind) = write(all().filter { it.kind != kind })

    /** A damaged or missing file is an empty history; it is never worth failing an import over. */
    private fun all(): List<HistoryEntry> = runCatching {
        val array = JSONArray(file.readText())
        (0 until array.length()).mapNotNull { index ->
            val json = array.getJSONObject(index)
            runCatching {
                HistoryEntry(
                    kind = HistoryKind.valueOf(json.getString("kind")),
                    outcome = HistoryOutcome.valueOf(json.getString("outcome")),
                    title = json.getString("title"),
                    detail = json.optString("detail"),
                    source = json.optString("source"),
                    sizeBytes = json.optLong("size"),
                    at = json.getLong("at"),
                    id = json.getString("id")
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private fun write(entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.forEach {
            array.put(
                JSONObject().put("kind", it.kind.name).put("outcome", it.outcome.name).put("title", it.title)
                    .put("detail", it.detail).put("source", it.source).put("size", it.sizeBytes)
                    .put("at", it.at).put("id", it.id)
            )
        }
        runCatching {
            file.parentFile?.mkdirs()
            val temporary = File(file.path + ".tmp")
            temporary.writeText(array.toString())
            check(temporary.renameTo(file))
        }
    }
}
