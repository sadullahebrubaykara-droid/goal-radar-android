
package com.goalradar.app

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

class NotificationService(
    private val context: Context
) {

    companion object {
        private const val CHANNEL_ID = "gol_pusula_predictions"
        private const val CHANNEL_NAME = "Gol Pusula Tahminleri"
        const val EXTRA_MATCH_ID = "gol_pusula_match_id"
        const val EXTRA_NOTIFICATION_TYPE = "gol_pusula_notification_type"
    }

    init {
        createChannel()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Gol, maç analizi ve tahmin bildirimleri"
            }

            val manager = context.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            manager.createNotificationChannel(channel)
        }
    }

    fun showPrediction(
        title: String,
        message: String,
        notificationId: Int = System.currentTimeMillis().toInt(),
        matchId: String? = null,
        notificationType: String = "prediction"
    ): Boolean {

        if (title.isBlank() || message.isBlank()) {
            return false
        }

        if (
            Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        return try {
            val intent = Intent(
                context,
                MainActivity::class.java
            ).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP

                matchId?.let {
                    putExtra(EXTRA_MATCH_ID, it)
                }

                putExtra(
                    EXTRA_NOTIFICATION_TYPE,
                    notificationType
                )
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(
                context,
                CHANNEL_ID
            )
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(message)
                )
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context)
                .notify(notificationId, notification)

            true

        } catch (e: SecurityException) {
            false
        } catch (e: Exception) {
            false
        }
    }
}
