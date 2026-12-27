package dev.astrava.host

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import java.io.File
import kotlin.concurrent.thread

/**
 * Runs in the ":gamehost" process, so a game library that crashes takes down
 * only this process and never the launcher. It talks to the launcher through a
 * report file in ASTRA's private storage, written line by line.
 */
class GameHostService : Service() {
    override fun onBind(intent: Intent): IBinder {
        val file = reportFile(this)
        // A non-empty report means Android restarted this process after a crash.
        if (file.length() == 0L) {
            thread(name = "game-probe") {
                val report = { line: String -> file.appendText("$line\n") }
                try {
                    GameRuntimeProbe(applicationContext, report).run()
                } catch (error: Throwable) {
                    report("FAIL Runtime test: ${error.javaClass.simpleName}: ${error.message}")
                }
                report(END)
            }
        }
        return Binder()
    }

    override fun onUnbind(intent: Intent): Boolean {
        // Loaded libraries cannot be unloaded; end the process so each run starts clean.
        android.os.Process.killProcess(android.os.Process.myPid())
        return false
    }

    companion object {
        const val END = "END"
        fun reportFile(context: android.content.Context) = File(context.filesDir, "host-probe.log")
    }
}
