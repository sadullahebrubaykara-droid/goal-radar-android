
package com.goalradar.app

import android.util.Log
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class FirebaseMessagingService : FirebaseMessagingService() {

    companion object {
        private const val PREFS_NAME = "gol_pusula_firebase"
        private const val TOKEN_KEY = "fcm_device_token"
        private const val TAG = "GolPusulaFCM"
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)

        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .edit()
            .putString(TOKEN_KEY, token)
            .apply()

        Log.d(TAG, "Yeni Firebase cihaz token'ı kaydedildi.")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val data = message.data

        val title = message.notification?.title
            ?: data["title"]
            ?: "Gol Pusula"

        val body = message.notification?.body
            ?: data["body"]
            ?: data["message"]
            ?: return

        val notificationId = data["notificationId"]
            ?.toIntOrNull()
            ?: message.messageId?.hashCode()
            ?: System.currentTimeMillis().toInt()

        val matchId = data["matchId"]
        val notificationType = data["type"] ?: "general"

        try {
            NotificationService(applicationContext).showPrediction(
                title = title,
                message = body,
                notificationId = notificationId
            )

            Log.d(
                TAG,
                "Bildirim işlendi. Tür: $notificationType, Maç: $matchId"
            )

        } catch (e: Exception) {
            Log.e(TAG, "Bildirim gösterilemedi.", e)
        }
    }

    fun getSavedFcmToken(): String? {
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
            .getString(TOKEN_KEY, null)
    }
}
