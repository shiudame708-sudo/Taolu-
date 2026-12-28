package com.junkfood.seal

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.junkfood.seal.util.NotificationUtil

class DownloadService : Service() {

    private val binder = LocalBinder()

    inner class LocalBinder : Binder() {
        fun getService(): DownloadService = this@DownloadService
    }

    override fun onCreate() {
        super.onCreate()
        NotificationUtil.createNotificationChannels(applicationContext)
        promoteToForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        promoteToForeground()

        when (intent?.action) {
            ACTION_PAUSE -> Downloader.pauseActiveTask(applicationContext)
            ACTION_CANCEL_ALL -> Downloader.cancelAll(applicationContext)
            ACTION_RESUME_INTERRUPTED -> Downloader.resumeInterruptedDownloads(applicationContext)
            else -> {
                if (Downloader.activeTask.value == null && Downloader.queue.value.isEmpty()) {
                    Downloader.resumeInterruptedDownloads(applicationContext)
                }
            }
        }

        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Mantener el servicio vivo si hay tarea activa o cola pendiente;
        // si no hay nada, detenerlo limpiamente.
        val hasWork = Downloader.activeTask.value != null || Downloader.queue.value.isNotEmpty()
        if (!hasWork) {
            stopSelf()
        } else {
            promoteToForeground()
        }
    }

    override fun onDestroy() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun promoteToForeground() {
        val notification = NotificationUtil.buildForegroundServiceNotification(
            context = applicationContext,
            title = "Taolu está descargando...",
            text = Downloader.activeTask.value?.title ?: "Procesando cola secuencial",
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NotificationUtil.SERVICE_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NotificationUtil.SERVICE_NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.taolu.app.action.PAUSE_DOWNLOAD"
        const val ACTION_CANCEL_ALL = "com.taolu.app.action.CANCEL_ALL_DOWNLOADS"
        const val ACTION_RESUME_INTERRUPTED = "com.taolu.app.action.RESUME_INTERRUPTED"
    }
}
