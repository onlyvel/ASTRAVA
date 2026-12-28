package dev.astrava.host

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Launcher side of the host process: starts one isolated test run and follows its report. */
object GameHostClient {
    // The service is a single-run process. Prevent overlapping callers from
    // attaching different run IDs to the same process and waiting on empty logs.
    private val runMutex = Mutex()
    private const val TIMEOUT_MILLIS = 60_000L
    private const val POLL_MILLIS = 250L
    private const val CRASH_WAIT_MILLIS = 700L
    private const val CRASH_ATTEMPTS = 10

    /** Returns the finished report; [onProgress] receives it as it grows. */
    suspend fun runTest(context: Context, onProgress: (String) -> Unit): String = runMutex.withLock {
        val app = context.applicationContext
        val runId = UUID.randomUUID().toString()
        val file = GameHostService.reportFile(app, runId)
        withContext(Dispatchers.IO) {
            file.parentFile?.mkdirs()
            file.delete()
            file.createNewFile()
        }

        val died = AtomicBoolean(false)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) = Unit
            override fun onServiceDisconnected(name: ComponentName) { died.set(true) }
            override fun onBindingDied(name: ComponentName) { died.set(true) }
            override fun onNullBinding(name: ComponentName) { died.set(true) }
        }

        val startedAt = System.currentTimeMillis()
        val intent = Intent(app, GameHostService::class.java)
            .putExtra(GameHostService.EXTRA_RUN_ID, runId)
        if (!app.bindService(intent, connection, Context.BIND_AUTO_CREATE)) {
            file.delete()
            return "FAIL Android refused to bind the isolated game host service."
        }

        var lines = emptyList<String>()
        var finished = false
        var waited = 0L
        try {
            while (!finished && !died.get() && waited < TIMEOUT_MILLIS) {
                delay(POLL_MILLIS)
                waited += POLL_MILLIS
                lines = withContext(Dispatchers.IO) {
                    if (file.isFile) file.readLines() else emptyList()
                }
                finished = GameHostService.END in lines
                onProgress(present(lines))
            }
        } finally {
            runCatching { app.unbindService(connection) }
        }

        lines = withContext(Dispatchers.IO) {
            if (file.isFile) file.readLines() else lines
        }

        return buildString {
            appendLine(header(app))
            append(present(lines))
            if (GameHostService.END !in lines) {
                val during = lines.lastOrNull { it.startsWith("> ") }
                    ?.removePrefix("> ") ?: "starting"
                appendLine()
                appendLine(
                    if (died.get()) "RESULT The isolated host process stopped during: $during"
                    else "RESULT Runtime test timed out after ${TIMEOUT_MILLIS / 1000} s during: $during"
                )
            }
            if (GameHostService.END !in lines && died.get()) appendCrash(app, startedAt)
        }.trim()
    }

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
            appendLine("Android kept no native crash details for this exit.")
        }
    }

    private fun crashDetail(exit: ApplicationExitInfo?): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return ""
        return runCatching {
            exit?.traceInputStream?.use { TombstoneSummary.of(it.readBytes()) }
        }.getOrNull().orEmpty()
    }

    private fun present(lines: List<String>): String = lines
        .filterIndexed { index, line ->
            line != GameHostService.END &&
                !(line.startsWith("> ") && index < lines.lastIndex)
        }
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
        return manager.getHistoricalProcessExitReasons(context.packageName, 0, 12)
            .firstOrNull {
                it.processName == "${context.packageName}:gamehost" && it.timestamp >= since
            }
    }

    private fun describe(exit: ApplicationExitInfo): String {
        val kind = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
            ApplicationExitInfo.REASON_CRASH -> "Java crash"
            ApplicationExitInfo.REASON_SIGNALED -> "killed by signal"
            ApplicationExitInfo.REASON_EXIT_SELF -> "the process exited itself"
            ApplicationExitInfo.REASON_ANR -> "application not responding"
            else -> "reason ${exit.reason}"
        }
        return "$kind, status ${exit.status}" +
            (exit.description?.let { ", $it" } ?: "")
    }
}
