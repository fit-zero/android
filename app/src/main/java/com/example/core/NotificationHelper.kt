package com.example.core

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
import java.util.Calendar

object NotificationChannels {
    const val TASKS = "khukit_tasks"
    const val NEWS = "khukit_news"
    const val COMMS = "khukit_comms"
    const val BACKUP = "khukit_backup"
}

class NotificationHelper(private val context: Context) {

    init {
        createChannels()
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channels = listOf(
                NotificationChannel(
                    NotificationChannels.TASKS,
                    "แจ้งเตือนงานรายวัน",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "แจ้งเตือนกำหนดส่งงานและสรุปความคืบหน้า" },
                NotificationChannel(
                    NotificationChannels.NEWS,
                    "อัปเดตข่าวล่าสุด",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "ข่าวด่วนและสรุปข่าวประจำวันจากเอไอ" },
                NotificationChannel(
                    NotificationChannels.COMMS,
                    "ข้อความและอีเมล",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "แจ้งเตือนสรุปแชท ไลน์ เมสเซนเจอร์ เฟซบุ๊ก และอีเมล" },
                NotificationChannel(
                    NotificationChannels.BACKUP,
                    "สำรองข้อมูลคลาวด์",
                    NotificationManager.IMPORTANCE_LOW
                ).apply { description = "สถานะการสำรองข้อมูลอัตโนมัติบนคลาวด์" }
            )
            channels.forEach { manager.createNotificationChannel(it) }
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun isInQuietHours(startHour: Int, endHour: Int): Boolean {
        if (startHour == endHour) return false
        val currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (startHour < endHour) {
            currentHour in startHour until endHour
        } else {
            currentHour >= startHour || currentHour < endHour
        }
    }

    fun sendNotification(
        channelId: String,
        title: String,
        body: String,
        notificationId: Int = (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
        respectQuietHours: Boolean = true,
        quietStartHour: Int = 22,
        quietEndHour: Int = 7
    ): Boolean {
        if (!hasNotificationPermission()) return false
        if (respectQuietHours && isInQuietHours(quietStartHour, quietEndHour)) return false

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
