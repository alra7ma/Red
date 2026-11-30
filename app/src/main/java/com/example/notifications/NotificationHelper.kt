package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.service.RedMonitorService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NotificationHelper(private val context: Context) {

    companion object {
        const val CHANNEL_STATUS_ID = "red_monitor_status"
        const val CHANNEL_ALERT_ID = "red_counter_increase_alert"
        const val CHANNEL_ALERT_SILENT_ID = "red_counter_increase_silent"

        const val STATUS_NOTIFICATION_ID = 1001
        private const val ALERT_NOTIFICATION_BASE_ID = 2000
    }

    private val manager: NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val statusChannel = NotificationChannel(
                CHANNEL_STATUS_ID,
                context.getString(R.string.notif_channel_status_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.notif_channel_status_desc)
                setShowBadge(false)
            }

            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val alertChannel = NotificationChannel(
                CHANNEL_ALERT_ID,
                context.getString(R.string.notif_channel_alert_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.notif_channel_alert_desc)
                enableLights(true)
                lightColor = 0xFFE60000.toInt()
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 350, 150, 450, 150, 450)
                setSound(alarmSound, audioAttrs)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }

            val silentAlertChannel = NotificationChannel(
                CHANNEL_ALERT_SILENT_ID,
                "تنبيهات صامتة للعداد",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "إشعار فوري بدون صوت"
                enableVibration(true)
                setSound(null, null)
            }

            manager.createNotificationChannels(
                listOf(statusChannel, alertChannel, silentAlertChannel)
            )
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun buildServiceStatusNotification(
        currentCount: Int?,
        lastCheckMs: Long?,
        intervalSeconds: Int,
        isCheckingNow: Boolean,
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            context,
            10,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val checkNowIntent = PendingIntent.getService(
            context,
            11,
            Intent(context, RedMonitorService::class.java).apply {
                action = RedMonitorService.ACTION_CHECK_NOW
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = PendingIntent.getService(
            context,
            12,
            Intent(context, RedMonitorService::class.java).apply {
                action = RedMonitorService.ACTION_STOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = when {
            isCheckingNow -> "جاري فحص عداد أرقام فودافون RED…"
            currentCount != null -> "راصد RED نشط • الإجمالي: $currentCount"
            else -> "راصد RED نشط • بانتظار أول قراءة"
        }

        val timeText = lastCheckMs?.let {
            SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
        } ?: "—"
        val intervalLabel = if (intervalSeconds >= 60) {
            "${intervalSeconds / 60} د"
        } else {
            "$intervalSeconds ث"
        }

        val body = "آخر فحص: $timeText • التحديث كل $intervalLabel"

        return NotificationCompat.Builder(context, CHANNEL_STATUS_ID)
            .setSmallIcon(android.R.drawable.ic_popup_sync)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setColor(0xFFE60000.toInt())
            .addAction(0, context.getString(R.string.notif_action_check), checkNowIntent)
            .addAction(0, context.getString(R.string.notif_action_stop), stopIntent)
            .build()
    }

    fun updateServiceStatusNotification(
        currentCount: Int?,
        lastCheckMs: Long?,
        intervalSeconds: Int,
        isCheckingNow: Boolean,
    ) {
        if (!hasNotificationPermission()) return
        val notif = buildServiceStatusNotification(
            currentCount = currentCount,
            lastCheckMs = lastCheckMs,
            intervalSeconds = intervalSeconds,
            isCheckingNow = isCheckingNow,
        )
        NotificationManagerCompat.from(context).notify(STATUS_NOTIFICATION_ID, notif)
    }

    fun showIncreaseAlert(
        previousCount: Int,
        newCount: Int,
        rawText: String,
        targetUrl: String,
        soundEnabled: Boolean,
        vibrationEnabled: Boolean,
        isTest: Boolean = false,
    ) {
        if (!hasNotificationPermission()) return

        val delta = newCount - previousCount
        val title = if (isTest) {
            "اختبار التنبيه: ارتفع عداد فودافون RED!"
        } else {
            context.getString(R.string.notif_alert_title)
        }
        val body =
            "ارتفع العداد الإجمالي من $previousCount إلى $newCount (+$delta). النص: \"$rawText\""

        val openAppIntent = PendingIntent.getActivity(
            context,
            20,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val openBrowserIntent = PendingIntent.getActivity(
            context,
            21,
            Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val channelId = if (soundEnabled) CHANNEL_ALERT_ID else CHANNEL_ALERT_SILENT_ID

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(title)
            .setContentText("من $previousCount إلى $newCount (+$delta أرقام)")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setColor(0xFFE60000.toInt())
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .addAction(0, context.getString(R.string.notif_action_open_site), openBrowserIntent)

        if (vibrationEnabled) {
            builder.setVibrate(longArrayOf(0, 350, 150, 450, 150, 450))
        }
        if (soundEnabled) {
            builder.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        }

        val notifId = ALERT_NOTIFICATION_BASE_ID + ((System.currentTimeMillis() % 1000).toInt())
        NotificationManagerCompat.from(context).notify(notifId, builder.build())
    }

    fun showDecreaseNotice(
        previousCount: Int,
        newCount: Int,
        rawText: String,
    ) {
        if (!hasNotificationPermission()) return

        val delta = previousCount - newCount
        val openAppIntent = PendingIntent.getActivity(
            context,
            30,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ALERT_SILENT_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("تناقص عداد أرقام فودافون RED (-$delta)")
            .setContentText("انخفض الإجمالي من $previousCount إلى $newCount ($rawText)")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setColor(0xFFFF7A00.toInt())
            .setAutoCancel(true)
            .setContentIntent(openAppIntent)
            .build()

        val notifId = ALERT_NOTIFICATION_BASE_ID + 500 + ((System.currentTimeMillis() % 400).toInt())
        NotificationManagerCompat.from(context).notify(notifId, notification)
    }
}
