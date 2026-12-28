package dev.astrava.diagnostics

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A small log kept in ASTRA's private storage and never sent anywhere. It holds
 * what ASTRA itself did and failed to do, plus the trace of an uncaught crash.
 */
object AstraLog {
    private const val MAX_BYTES = 128 * 1024L

    @Volatile
    private var directory: File? = null

    fun install(context: Context) {
        directory = File(context.filesDir, "logs")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            write("CRASH", "Uncaught on ${thread.name}\n${error.stackTraceToString().take(8_000)}")
            previous?.uncaughtException(thread, error)
        }
    }

    fun info(message: String) = write("INFO", message)

    fun error(message: String, cause: Throwable? = null) =
        write("ERROR", if (cause == null) message else "$message: ${cause.javaClass.simpleName}: ${cause.message}")

    /** The newest part of the log, oldest line first. */
    @Synchronized
    fun read(maxChars: Int = 24_000): String {
        val folder = directory ?: return ""
        return listOf("astra.log.1", "astra.log")
            .map { File(folder, it) }
            .filter { it.isFile }
            .joinToString("") { runCatching { it.readText() }.getOrDefault("") }
            .takeLast(maxChars)
    }

    @Synchronized
    fun clear() {
        directory?.listFiles()?.forEach { it.delete() }
    }

    fun size(): Long = directory?.listFiles()?.sumOf { it.length() } ?: 0L

    @Synchronized
    private fun write(level: String, message: String) {
        val folder = directory ?: return
        // Logging must never be the thing that breaks the app.
        runCatching {
            folder.mkdirs()
            val current = File(folder, "astra.log")
            if (current.length() > MAX_BYTES) {
                val old = File(folder, "astra.log.1")
                old.delete()
                current.renameTo(old)
            }
            val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            current.appendText("$time $level $message\n")
        }
    }
}
