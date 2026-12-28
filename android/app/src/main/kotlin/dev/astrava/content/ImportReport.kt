package dev.astrava.content

/** What one import did, item by item, and the sentence that says so. */
data class ImportReport(
    val added: List<String> = emptyList(),
    val updated: List<String> = emptyList(),
    val worlds: List<String> = emptyList(),
    val skipped: List<String> = emptyList(),
    val failed: List<String> = emptyList()
) {
    val changedLibrary get() = added.isNotEmpty() || updated.isNotEmpty() || worlds.isNotEmpty()

    /** True when nothing was brought in because something went wrong. */
    val isFailure get() = !changedLibrary && failed.isNotEmpty()

    fun message(): String {
        val parts = buildList {
            if (added.isNotEmpty()) add("Added ${describe(added, "pack")}.")
            if (updated.isNotEmpty()) add("Updated ${describe(updated, "pack")}.")
            if (worlds.isNotEmpty()) add("Added world ${worlds.joinToString()}.")
            if (skipped.isNotEmpty()) add("Already in the library: ${names(skipped)}.")
            if (failed.isNotEmpty()) add("Not imported: ${failed.joinToString("; ")}")
        }
        return parts.joinToString(" ").ifEmpty { "Nothing was imported." }
    }

    private fun describe(items: List<String>, noun: String) =
        if (items.size == 1) items.single() else "${items.size} ${noun}s (${names(items)})"

    private fun names(items: List<String>) =
        if (items.size <= 3) items.joinToString() else "${items.take(3).joinToString()} and ${items.size - 3} more"
}
