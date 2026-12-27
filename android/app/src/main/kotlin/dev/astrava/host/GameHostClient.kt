package dev.astrava.host

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Launcher side of the host process: starts one test run and follows its report. */
object GameHostClient {
    private const val TIMEOUT_MILLIS = 60_000L
    private const val POLL_MILLIS = 250L
    private const val CRASH_WAIT_MILLIS = 700L
    private const val CRASH_ATTEMPTS = 10

    /** Returns the finished report; [onProgress] receives it as it grows. */
    suspend fun runTest(context: Context, onProgress: (String) -> Unit): String {
        val app = context.applicationContext
        val file = GameHostService.reportFile(app)
        withContext(Dispatchers.IO) { file.delete() }
        var died = false
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) = Unit
            override fun onServiceDisconnected(name: ComponentName) {
                died = true
            }
        }
        val startedAt = System.currentTimeMillis()
        if (!app.bindService(Intent(app, GameHostService::class.java), connection, Context.BIND_AUTO_CREATE)) {
            app.unbindService(connection)
            return "FAIL Android refused to start the game host process."
        }
        var lines = emptyList<String>()
        var finished = false
        try {
            var waited = 0L
            while (!finished && !died && waited < TIMEOUT_MILLIS) {
                delay(POLL_MILLIS)
                waited += POLL_MILLIS
                lines = withContext(Dispatchers.IO) { if (file.isFile) file.readLines() else emptyList() }
                finished = GameHostService.END in lines
                onProgress(present(lines))
            }
        } finally {
            app.unbindService(connection)
        }
        // The last lines may have been written just before the process stopped.
        lines = withContext(Dispatchers.IO) { if (file.isFile) file.readLines() else lines }
        return buildString {
            appendLine(header(app))
            append(present(lines))
            if (GameHostService.END !in lines) {
                val during = lines.lastOrNull { it.startsWith("> ") }?.removePrefix("> ") ?: "starting"
                appendLine()
                appendLine(
                    if (died) "RESULT The game host process stopped during: $during"
                    else "RESULT No answer after ${TIMEOUT_MILLIS / 1000} s during: $during"
                )
            }
            if (GameHostService.END !in lines && died) appendCrash(app, startedAt)
        }.trim()
    }

    /** Android records the exit, and then its crash record, shortly after the death. */
    private suspend fun StringBuilder.appendCrash(context: Context, since: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        var exit: ApplicationExitInfo? = null
        var detail = ""
        for (attempt in 1..CRASH_ATTEMPTS) {
            delay(CRASH_WAIT_MILLIS)
            exit = lastExit(context, since)
            val native = exit?.reason == ApplicationExitInfo.REASON_CRASH_NATIVE
            if (native) detail = withContext(Dispatchers.IO) { crashDetail(exit) }
            if (detail.isNotEmpty() || (exit != null && !native)) break
        }
        val found = exit ?: return
        appendLine("Android reports: ${describe(found)}")
        if (detail.isNotEmpty()) appendLine(detail)
        else if (found.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) {
            appendLine("Android kept no crash details for this exit.")
        }
    }

    /** Android keeps a crash record for native crashes from Android 12 on. */
    private fun crashDetail(exit: ApplicationExitInfo?): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return ""
        return runCatching {
            exit?.traceInputStream?.use { TombstoneSummary.of(it.readBytes()) }
        }.getOrNull().orEmpty()
    }

    /** Progress markers are only needed for steps that never reported a result. */
    private fun present(lines: List<String>): String = lines
        .filterIndexed { index, line -> line != GameHostService.END && !(line.startsWith("> ") && index < lines.lastIndex) }
        .joinToString("\n")

    private fun header(context: Context): String {
        val version = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()
        return "ASTRA $version runtime test\n${Build.MANUFACTURER} ${Build.MODEL}, " +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    }

    private fun lastExit(context: Context, since: Long): ApplicationExitInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return manager.getHistoricalProcessExitReasons(context.packageName, 0, 8)
            .firstOrNull { it.processName.endsWith(":gamehost") && it.timestamp >= since }
    }

    private fun describe(exit: ApplicationExitInfo): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ""
        val kind = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
            ApplicationExitInfo.REASON_CRASH -> "Java crash"
            ApplicationExitInfo.REASON_SIGNALED -> "killed by signal"
            ApplicationExitInfo.REASON_EXIT_SELF -> "the library ended the process"
            else -> "reason ${exit.reason}"
        }
        return "$kind, status ${exit.status}" + (exit.description?.let { ", $it" } ?: "")
    }
}
