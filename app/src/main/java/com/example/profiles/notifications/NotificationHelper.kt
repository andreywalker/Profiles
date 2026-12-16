package com.example.profiles.notifications

import android.Manifest
import android.annotation.SuppressLint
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
import com.example.profiles.MainActivity
import com.example.profiles.R

/** Notification channels and the app's three kinds of notifications. */
object NotificationHelper {
    const val CHANNEL_BIRTHDAYS = "birthdays"
    const val CHANNEL_SYNC = "sync"
    const val EXTRA_PERSON_ID = "person_id"
    private const val ID_SERVER_CHANGES = 1
    private const val ID_BACKUP_FAILED = 2

    /** [context] carries the app language, so channel names are localized too. */
    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_BIRTHDAYS, context.getString(R.string.channel_birthdays), NotificationManager.IMPORTANCE_DEFAULT)
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_SYNC, context.getString(R.string.channel_sync), NotificationManager.IMPORTANCE_LOW)
        )
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Tapping it opens the person's profile. */
    fun showBirthday(context: Context, personId: String, notificationId: Int, title: String, text: String) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra(EXTRA_PERSON_ID, personId)
        }
        val pending = PendingIntent.getActivity(
            context, notificationId, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        notify(
            context, notificationId,
            NotificationCompat.Builder(context, CHANNEL_BIRTHDAYS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text.lineSequence().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pending)
                .setAutoCancel(true)
        )
    }

    fun showServerChanges(context: Context) = showSync(
        context, ID_SERVER_CHANGES,
        context.getString(R.string.notif_server_changes_title), context.getString(R.string.notif_server_changes_text)
    )

    fun showBackupFailed(context: Context) = showSync(
        context, ID_BACKUP_FAILED,
        context.getString(R.string.notif_backup_failed_title), context.getString(R.string.notif_backup_failed_text)
    )

    private fun showSync(context: Context, id: Int, title: String, text: String) {
        val intent = Intent(context, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK }
        val pending = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE)
        notify(
            context, id,
            NotificationCompat.Builder(context, CHANNEL_SYNC)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pending)
                .setAutoCancel(true)
        )
    }

    @SuppressLint("MissingPermission")   // checked by hasPermission()
    private fun notify(context: Context, id: Int, builder: NotificationCompat.Builder) {
        if (!hasPermission(context)) return
        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (_: SecurityException) {
            // permission was revoked meanwhile
        }
    }
}
