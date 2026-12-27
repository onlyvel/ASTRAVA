package dev.astrava.host

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Disposable process for one runtime diagnostic run. */
class GameHostService : Service() {
    private val started = AtomicBoolean(false)

    override fun onBind(intent: Intent): IBinder {
        val runId = intent.getStringExtra(EXTRA_RUN_ID)
        if (runId == null || !UUID_PATTERN.matches(runId)) return Binder()

        val file = reportFile(this, runId)
        if (started.compareAndSet(false, true)) {
            if (file.length() > 0L) {
                append(file, "FAIL Host process restarted; previous runtime test was interrupted.")
                append(file, END)
            } else {
                append(file, "INFO Isolated runtime process started.")
                thread(name = "astra-runtime-probe") {
                    try {
                        GameRuntimeProbe(applicationContext) { line -> append(file, line) }.run()
                    } catch (error: Throwable) {
                        append(
                            file,
                            "FAIL Runtime test: ${error.javaClass.simpleName}: " +
                                (error.message ?: "no error message")
                        )
                    } finally {
                        append(file, END)
                    }
                }
            }
        }
        return Binder()
    }

    override fun onUnbind(intent: Intent): Boolean {
        // Loaded native libraries cannot be reliably unloaded; each run gets a fresh process.
        android.os.Process.killProcess(android.os.Process.myPid())
        return false
    }

    private fun append(file: File, line: String) {
        runCatching {
            file.parentFile?.mkdirs()
            file.appendText("$line\n")
        }
    }

    companion object {
        const val END = "END"
        const val EXTRA_RUN_ID = "dev.astrava.host.EXTRA_RUN_ID"
        private val UUID_PATTERN = Regex(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"
        )

        fun reportFile(context: android.content.Context, runId: String): File =
            File(context.filesDir, "runtime-tests/host-probe-$runId.log")
    }
}
