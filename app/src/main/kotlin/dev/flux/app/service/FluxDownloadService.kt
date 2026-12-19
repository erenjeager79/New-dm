package dev.flux.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.flux.app.FluxApplication
import dev.flux.app.R
import dev.flux.app.ui.MainActivity
import dev.flux.engine.model.DownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground download service with pause/resume/cancel actions (Section 14).
 */
class FluxDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        observeDownloads()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as FluxApplication
        when (intent?.action) {
            ACTION_PAUSE_ALL -> serviceScope.launch { app.controller.pauseAll() }
            ACTION_RESUME_ALL -> serviceScope.launch { app.controller.resumeAll() }
            ACTION_CANCEL_ALL -> serviceScope.launch {
                app.controller.pauseAll()
                stopSelf()
            }
        }
        startForegroundSafe(buildNotification("Flux Engine active", "Monitoring transfer queue", 0))
        return START_NOT_STICKY
    }

    private fun observeDownloads() {
        val app = application as FluxApplication
        serviceScope.launch {
            app.controller.observeAll().collectLatest { tasks ->
                val active = tasks.filter { it.state.isActive || it.state == DownloadState.QUEUED }
                if (active.isEmpty()) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    val primary = active.first()
                    val speedText = formatBps(active.sumOf { it.currentSpeedBps })
                    val text = "${active.size} active · $speedText · ${primary.fileName}"
                    val progress = ((primary.progressFraction ?: 0f) * 100f).toInt()
                    val nm = getSystemService(NotificationManager::class.java)
                    nm.notify(NOTIFICATION_ID, buildNotification("Flux Engine", text, progress))
                }
            }
        }
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(title: String, text: String, progress: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pauseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FluxDownloadService::class.java).setAction(ACTION_PAUSE_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val resumeIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, FluxDownloadService::class.java).setAction(ACTION_RESUME_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, progress == 0)
            .addAction(0, "Pause all", pauseIntent)
            .addAction(0, "Resume all", resumeIntent)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun formatBps(bps: Long): String = when {
        bps >= 1_048_576L -> String.format("%.1f MB/s", bps / 1_048_576.0)
        bps >= 1024L -> String.format("%.0f KB/s", bps / 1024.0)
        else -> "$bps B/s"
    }

    companion object {
        const val CHANNEL_ID = "flux_downloads"
        const val NOTIFICATION_ID = 5001
        const val ACTION_PAUSE_ALL = "dev.flux.app.action.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "dev.flux.app.action.RESUME_ALL"
        const val ACTION_CANCEL_ALL = "dev.flux.app.action.CANCEL_ALL"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_downloads),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.notification_channel_desc)
                    setShowBadge(false)
                }
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, FluxDownloadService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
