package com.junkfood.seal.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.junkfood.seal.MainActivity
import com.junkfood.seal.R

object NotificationUtil {

    const val SERVICE_NOTIFICATION_ID = 1001
    private const val PROGRESS_CHANNEL_ID = "taolu_download_progress"
    private const val STATUS_CHANNEL_ID = "taolu_download_status"

    fun createNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return

        val progressChannel = NotificationChannel(
            PROGRESS_CHANNEL_ID,
            "Descargas en curso",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Notificaciones silenciosas de progreso de descarga"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
        }

        val statusChannel = NotificationChannel(
            STATUS_CHANNEL_ID,
            "Estado de descargas",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Avisos discretos de descargas completadas o fallidas"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
        }

        manager.createNotificationChannel(progressChannel)
        manager.createNotificationChannel(statusChannel)
    }

    // Compatibilidad con llamadas antiguas de Seal
    fun createNotificationChannel(context: Context = App.context) {
        createNotificationChannels(context)
    }

    fun buildForegroundServiceNotification(
        context: Context,
        title: String = "Taolu está descargando...",
        text: String = "Procesando cola secuencial",
    ): Notification {
        createNotificationChannels(context)
        return NotificationCompat.Builder(context, PROGRESS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(createContentIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    fun updateProgress(
        context: Context,
        notificationId: Int,
        title: String,
        progress: Int,
        indeterminate: Boolean,
        paused: Boolean,
    ) {
        createNotificationChannels(context)
        if (!canPostNotifications(context)) return

        val safeProgress = progress.coerceIn(0, 100)
        val statusText = when {
            paused -> "En pausa ($safeProgress%)"
            indeterminate -> "Preparando..."
            else -> "Descargando... $safeProgress%"
        }

        val notification = NotificationCompat.Builder(context, PROGRESS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(statusText)
            .setContentIntent(createContentIntent(context))
            .setProgress(100, safeProgress, indeterminate && !paused)
            .setOngoing(!paused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    // Compatibilidad con llamadas antiguas de Seal
    fun notifyProgress(
        notificationId: Int,
        progress: Int,
        text: String? = null,
        title: String = "Taolu",
        taskId: String = "",
    ) {
        val context = App.context
        val label = if (!text.isNullOrBlank()) "$title — $text" else title
        updateProgress(
            context = context,
            notificationId = notificationId,
            title = label,
            progress = progress,
            indeterminate = progress < 0,
            paused = false,
        )
    }

    fun notifyCompletedSilently(
        context: Context,
        notificationId: Int,
        title: String,
    ) {
        createNotificationChannels(context)
        if (!canPostNotifications(context)) return

        val notification = NotificationCompat.Builder(context, STATUS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Descarga completada")
            .setContentText(title)
            .setContentIntent(createContentIntent(context))
            .setAutoCancel(true)
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    fun notifyFailedSilently(
        context: Context,
        notificationId: Int,
        title: String,
        reason: String,
    ) {
        createNotificationChannels(context)
        if (!canPostNotifications(context)) return

        val cleanReason = reason.trim().take(160).ifEmpty { "Error desconocido" }
        val notification = NotificationCompat.Builder(context, STATUS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Error al descargar")
            .setContentText("$title — $cleanReason")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$title\n$cleanReason"))
            .setContentIntent(createContentIntent(context))
            .setAutoCancel(true)
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .build()

        NotificationManagerCompat.from(context).notify(notificationId, notification)
    }

    // Compatibilidad con llamadas antiguas de Seal
    fun finishNotification(
        notificationId: Int,
        title: String = "Descarga completada",
        text: String? = null,
        intent: Intent? = null,
        taskId: String = "",
    ) {
        val label = if (!text.isNullOrBlank()) "$title — $text" else title
        notifyCompletedSilently(
            context = App.context,
            notificationId = notificationId,
            title = label,
        )
    }

    // Compatibilidad con llamadas antiguas de Seal
    fun notifyError(
        title: String = "Error al descargar",
        text: String = "Error desconocido",
        notificationId: Int = SERVICE_NOTIFICATION_ID + 1,
        report: String? = null,
    ) {
        val reason = if (!report.isNullOrBlank()) "$text ($report)" else text
        notifyFailedSilently(
            context = App.context,
            notificationId = notificationId,
            title = title,
            reason = reason,
        )
    }

    // Compatibilidad con llamadas antiguas de Seal
    fun updateServiceNotificationForPlaylist(
        index: Int,
        total: Int,
        title: String = "Descargando playlist",
    ) {
        val progress = if (total > 0) ((index.coerceAtLeast(0) * 100) / total) else 0
        updateProgress(
            context = App.context,
            notificationId = SERVICE_NOTIFICATION_ID,
            title = "$title ($index/$total)",
            progress = progress,
            indeterminate = total <= 0,
            paused = false,
        )
    }

    fun cancel(context: Context, notificationId: Int) {
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    // Compatibilidad con llamadas antiguas de Seal
    fun cancelNotification(notificationId: Int) {
        cancel(App.context, notificationId)
    }

    private fun createContentIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getActivity(context, 0, intent, flags)
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
