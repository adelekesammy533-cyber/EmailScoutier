package com.example.worker

import android.Manifest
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
import com.example.MainActivity
import com.example.R

object NotificationHelper {
    const val CHANNEL_CAMPAIGNS = "emailscoutier_campaigns"
    const val CHANNEL_ALERTS = "emailscoutier_alerts"

    fun ensureChannels(context: Context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val campaignChannel = NotificationChannel(
                    CHANNEL_CAMPAIGNS,
                    "Campaign Execution",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Live campaign starts, completions, and progress updates."
                }
                val alertChannel = NotificationChannel(
                    CHANNEL_ALERTS,
                    "Account & Auth Alerts",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Gmail authorization expirations, sending limits, and failures."
                }
                manager.createNotificationChannel(campaignChannel)
                manager.createNotificationChannel(alertChannel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }.getOrDefault(false)
    }

    fun showNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        body: String
    ) {
        runCatching {
            if (!hasNotificationPermission(context)) return
            ensureChannels(context)

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }
}
