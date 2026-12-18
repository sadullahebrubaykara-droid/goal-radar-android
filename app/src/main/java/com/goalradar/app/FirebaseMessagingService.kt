
package com.goalradar.app

import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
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

        val enabled = getSharedPreferences("goal_pusula_settings", MODE_PRIVATE)
            .getBoolean("notifications_enabled", true)
        FcmTokenRegistrar.register(token, enabled)
        Log.d(TAG, "Yeni Firebase cihaz token'ı kaydedildi.")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val notificationsEnabled = getSharedPreferences("goal_pusula_settings", MODE_PRIVATE)
            .getBoolean("notifications_enabled", true)
        if (!notificationsEnabled) return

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
                notificationId = notificationId,
                matchId = matchId,
                notificationType = notificationType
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


object FcmTokenRegistrar {
    private const val SERVER_URL =
        "https://goal-radar-backend.onrender.com"

    fun fetchAndRegister(context: android.content.Context) {
        val enabled = context.getSharedPreferences(
            "goal_pusula_settings",
            android.content.Context.MODE_PRIVATE
        ).getBoolean("notifications_enabled", true)

        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token -> register(token, enabled) }
            .addOnFailureListener { error ->
                Log.w("GolPusulaFCM", "Firebase cihaz tokenı alınamadı.", error)
            }
    }

    fun register(token: String, enabled: Boolean = true) {
        if (token.isBlank()) return
        Thread {
            var connection: java.net.HttpURLConnection? = null
            try {
                connection = (java.net.URL(
                    "$SERVER_URL/api/notifications/register"
                ).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                }
                val payload = org.json.JSONObject()
                    .put("token", token)
                    .put("enabled", enabled)
                    .toString()
                connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                val code = connection.responseCode
                if (code in 200..299) {
                    Log.d("GolPusulaFCM", "Cihaz bildirimi backend'e kaydedildi.")
                } else {
                    Log.w("GolPusulaFCM", "Token kaydı başarısız. HTTP $code")
                }
            } catch (error: Exception) {
                Log.w("GolPusulaFCM", "Token backend'e gönderilemedi.", error)
            } finally {
                connection?.disconnect()
            }
        }.start()
    }
}
