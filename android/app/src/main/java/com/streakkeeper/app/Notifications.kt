package com.streakkeeper.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** 通知渠道、常驻通知与结果通知。 */
object Notifications {
    const val CHANNEL_KEEP = "keeper"
    const val CHANNEL_RESULT = "result"
    const val ONGOING_ID = 4201
    private const val RESULT_ID_BASE = 4300

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_KEEP, context.getString(R.string.channel_keep_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.channel_keep_desc)
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RESULT, context.getString(R.string.channel_result_name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(R.string.channel_result_desc)
                enableVibration(true)
            }
        )
    }

    fun hasPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return NotificationManagerCompat.from(context).areNotificationsEnabled()
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context, 1, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun runNowIntent(context: Context): PendingIntent {
        val intent = Intent(context, KeepAliveService::class.java).apply { action = KeepAliveService.ACTION_RUN_NOW }
        return PendingIntent.getService(
            context, 2, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 常驻通知：前台服务运行时显示。 */
    fun buildOngoing(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_KEEP)
            .setSmallIcon(R.drawable.ic_stat_flame)
            .setContentTitle("续火常驻运行中")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(context))
            .addAction(0, "立即续火", runNowIntent(context))
            .build()

    fun updateOngoing(context: Context, text: String) {
        runCatching {
            val nm = NotificationManagerCompat.from(context)
            if (nm.areNotificationsEnabled()) nm.notify(ONGOING_ID, buildOngoing(context, text))
        }
    }

    /** 续火结果 / 需要用户处理的通知。 */
    fun notifyResult(context: Context, title: String, text: String) {
        if (!hasPermission(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_stat_flame)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(RESULT_ID_BASE + (System.currentTimeMillis() / 1000 % 50).toInt(), notification)
        }
    }
}
