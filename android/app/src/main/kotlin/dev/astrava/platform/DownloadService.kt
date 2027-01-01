package dev.astrava.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import dev.astrava.app.AstravaApplication
import dev.astrava.app.MainActivity
import dev.astrava.diagnostics.AstraLog
import dev.astrava.download.DownloadItem
import dev.astrava.download.DownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps ASTRA running while downloads are under way and shows their progress.
 * The downloads themselves live in the app-wide coordinator.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastStart = 0

    private val downloads get() = (application as AstravaApplication).runtime.downloads

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        if (intent?.action == ACTION_PAUSE) downloads.pauseAll()
        // Android requires the notification straight away.
        ServiceCompat.startForeground(
            this, NOTIFICATION, notification(downloads.items.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "astra:download")
                .apply { setReferenceCounted(false) }
        }
        wakeLock?.acquire(WAKE_LIMIT)
        watcher?.cancel()
        watcher = scope.launch {
            downloads.items.collect { items ->
                if (items.none { it.isActive }) {
                    ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf(lastStart)
                } else {
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(items))
                    // Progress changes many times a second; the notification does not need to.
                    delay(750)
                }
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 limits how long this kind of service may run each day. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        AstraLog.info("Android ended the download service; downloads are paused.")
        downloads.pauseAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun notification(items: List<DownloadItem>): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
        )
        val active = items.filter { it.isActive }
        val current = active.firstOrNull { it.state !is DownloadState.Queued } ?: active.firstOrNull()
        val bytes = (current?.state as? DownloadState.Running)?.bytes
        val percent = if (bytes != null && current.spec.size > 0) (bytes * 100 / current.spec.size).toInt() else 0
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val pause = PendingIntent.getService(
            this, 1, Intent(this, DownloadService::class.java).setAction(ACTION_PAUSE), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(current?.spec?.title ?: "Downloading")
            .setContentText(
                when {
                    current?.state is DownloadState.Importing -> "Adding to your library"
                    active.size > 1 -> "$percent%, ${active.size - 1} more waiting"
                    else -> "$percent%"
                }
            )
            .setProgress(100, percent, bytes == null)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "Pause", pause)
            .build()
    }

    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION = 7
        private const val ACTION_PAUSE = "dev.astrava.launcher.PAUSE_DOWNLOADS"
        private const val WAKE_LIMIT = 60L * 60 * 1000

        /** Call while ASTRA is on screen; Android refuses the start otherwise. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
                .onFailure { AstraLog.error("The download service could not start", it) }
        }
    }
}
