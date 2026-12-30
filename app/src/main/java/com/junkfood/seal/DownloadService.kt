package com.junkfood.seal

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import com.junkfood.seal.download.SequentialDownloadEngine
import com.junkfood.seal.util.NotificationUtil
import com.junkfood.seal.util.NotificationUtil.SERVICE_NOTIFICATION_ID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val TAG = "DownloadService"
private const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L

class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Con la pantalla apagada y sin cargador, Android duerme el procesador y la cola se
    // detiene hasta que se prende la pantalla. Esto lo mantiene despierto mientras descarga.
    private val wakeLock: PowerManager.WakeLock by lazy {
        (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Taolu:descargas")
            .apply { setReferenceCounted(false) }
    }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationUtil.createNotificationChannel()
        }
        scope.launch {
            // En pausa se suelta, para no gastar batería
            SequentialDownloadEngine.activeJob
                .map { it?.status == SequentialDownloadEngine.Status.PAUSED }
                .distinctUntilChanged()
                .collect { paused -> if (paused) releaseWakeLock() else acquireWakeLock() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        return START_NOT_STICKY
    }

    /**
     * Android 15 y posteriores solo dejan descargar en segundo plano unas 6 horas al día. Si no
     * se detiene al recibir este aviso, cierran la app. La cuenta vuelve a cero al abrirla.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        SequentialDownloadEngine.pauseQueue(this)
        NotificationUtil.notifyTimeLimit(this)
        stopSelf()
    }

    override fun onBind(intent: Intent): IBinder {
        startForegroundCompat()
        return DownloadServiceBinder()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.d(TAG, "onUnbind: ")
        stopForegroundCompat()
        stopSelf()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        releaseWakeLock()
        stopForegroundCompat()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        wakeLock.acquire(WAKE_LOCK_TIMEOUT_MS)
    }

    private fun releaseWakeLock() {
        if (wakeLock.isHeld) wakeLock.release()
    }

    private fun startForegroundCompat() {
        val pendingIntent: PendingIntent =
            Intent(this, MainActivity::class.java).let { notificationIntent ->
                PendingIntent.getActivity(
                    this,
                    0,
                    notificationIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            }
        val notification = NotificationUtil.makeServiceNotification(pendingIntent)
        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
        ServiceCompat.startForeground(this, SERVICE_NOTIFICATION_ID, notification, type)
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    inner class DownloadServiceBinder : Binder() {
        fun getService(): DownloadService = this@DownloadService
    }
}
