package dev.astrava.app

import android.app.Application
import dev.astrava.diagnostics.AstraLog
import dev.astrava.runtime.AstravaRuntime

/**
 * Owns one process-wide runtime instance. The runtime keeps native storage
 * initialization stable across Activity recreation.
 */
class AstravaApplication : Application() {
    val runtime: AstravaRuntime by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        AstravaRuntime(applicationContext)
    }

    override fun onCreate() {
        super.onCreate()
        AstraLog.install(this)
    }
}
