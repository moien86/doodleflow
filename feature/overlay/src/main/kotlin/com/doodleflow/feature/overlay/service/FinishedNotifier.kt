package com.doodleflow.feature.overlay.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import com.doodleflow.core.common.permission.PermissionEntryPoints
import com.doodleflow.feature.overlay.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Tells the user that a drawing on a canvas is done; a long one is often left alone. */
class FinishedNotifier @Inject constructor(@ApplicationContext private val context: Context) {
    fun notifyFinished() {
        if (!PermissionEntryPoints.areNotificationsEnabled(context)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Finished drawings", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val openApp = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        manager.notify(
            NOTIFICATION_ID,
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("Your drawing is finished")
                .setContentText("Every stroke is on the canvas.")
                .setContentIntent(openApp)
                .setAutoCancel(true)
                .build(),
        )
    }

    private companion object {
        const val CHANNEL = "canvas"
        const val NOTIFICATION_ID = 1
    }
}
