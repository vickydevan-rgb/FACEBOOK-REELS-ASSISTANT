package com.vickydevan.fbreelsassistant.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.vickydevan.fbreelsassistant.MainActivity
import com.vickydevan.fbreelsassistant.R
import com.vickydevan.fbreelsassistant.automation.CommentConfirmationReceiver

/** Notification channel + confirmation notification used by the comment assistant. */
object NotificationHelper {

    const val CHANNEL_COMMENTS = "comment_confirmation"
    const val NOTIFICATION_ID_CONFIRM = 1001

    fun createChannels(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_COMMENTS,
            context.getString(R.string.notification_channel_comments),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notification_channel_comments_description)
        }
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    fun canPostNotifications(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun showCommentConfirmation(context: Context, commentText: String) {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val confirmIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CONFIRM,
            Intent(context, CommentConfirmationReceiver::class.java)
                .setAction(CommentConfirmationReceiver.ACTION_CONFIRM),
            flags,
        )
        val cancelIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CANCEL,
            Intent(context, CommentConfirmationReceiver::class.java)
                .setAction(CommentConfirmationReceiver.ACTION_CANCEL),
            flags,
        )
        val openIntent = PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            Intent(context, MainActivity::class.java),
            flags,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_COMMENTS)
            .setSmallIcon(R.drawable.ic_stat_reels)
            .setContentTitle(context.getString(R.string.notification_confirm_title))
            .setContentText(commentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(commentText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .addAction(0, context.getString(R.string.notification_action_send), confirmIntent)
            .addAction(0, context.getString(R.string.notification_action_cancel), cancelIntent)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_ID_CONFIRM, notification)
        } catch (_: SecurityException) {
            // Permission was revoked between the check and notify(); nothing to do.
        }
    }

    fun cancelCommentConfirmation(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID_CONFIRM)
    }

    private const val REQUEST_CONFIRM = 11
    private const val REQUEST_CANCEL = 12
    private const val REQUEST_OPEN = 13
}
