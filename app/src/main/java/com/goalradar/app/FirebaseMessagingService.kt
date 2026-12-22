
package com.goalradar.app

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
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
        FcmTokenRegistrar.register(this, token, enabled)
        Log.d(TAG, "Yeni Firebase cihaz token'ı kaydedildi.")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)

        val data = message.data

        val title = message.notification?.title
            ?: data["title"]
            ?: "Gol Radarı"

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
            .addOnSuccessListener { token ->
                if (!enabled) {
                    unregister(context, token)
                    return@addOnSuccessListener
                }

                val user = FirebaseAuth.getInstance().currentUser
                if (user == null) {
                    register(context, token, true)
                } else {
                    user.getIdToken(true)
                        .addOnSuccessListener { result ->
                            register(context, token, true, user.uid, result.token)
                        }
                        .addOnFailureListener { error ->
                            Log.w("GolPusulaFCM", "Hesap cihazla eşleştirilemedi; mevcut kayıt korunuyor.", error)
                            register(context, token, true)
                        }
                }
            }
            .addOnFailureListener { error ->
                Log.w("GolPusulaFCM", "Firebase cihaz tokenı alınamadı.", error)
            }
    }

    fun sendTest(context: android.content.Context, onResult: (String) -> Unit) {
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                Thread {
                    var connection: java.net.HttpURLConnection? = null
                    var message = "Test bildirimi gönderilemedi."
                    try {
                        connection = (java.net.URL(
                            "$SERVER_URL/api/notifications/test-device"
                        ).openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "POST"
                            connectTimeout = 15000
                            readTimeout = 15000
                            doOutput = true
                            setRequestProperty("Content-Type", "application/json")
                            setRequestProperty("Accept", "application/json")
                        }
                        val payload = org.json.JSONObject().put("token", token).toString()
                        connection.outputStream.use {
                            it.write(payload.toByteArray(Charsets.UTF_8))
                        }
                        val code = connection.responseCode
                        val stream = if (code in 200..299) connection.inputStream
                            else connection.errorStream
                        val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                        val json = org.json.JSONObject(response.ifBlank { "{}" })
                        message = json.optString(
                            "message",
                            json.optString("error", "Test bildirimi yanıtı alınamadı.")
                        )
                    } catch (error: Exception) {
                        message = "Bağlantı hatası: ${error.localizedMessage ?: "bilinmiyor"}"
                    } finally {
                        connection?.disconnect()
                    }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        onResult(message)
                    }
                }.start()
            }
            .addOnFailureListener { error ->
                onResult("Firebase cihaz anahtarı alınamadı: ${error.localizedMessage ?: "bilinmiyor"}")
            }
    }

    fun unregister(context: android.content.Context, token: String) {
        if (token.isBlank()) return
        Thread {
            var connection: java.net.HttpURLConnection? = null
            try {
                connection = (java.net.URL(
                    "$SERVER_URL/api/notifications/unregister"
                ).openConnection() as java.net.HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                }
                val payload = org.json.JSONObject().put("token", token).toString()
                connection.outputStream.use {
                    it.write(payload.toByteArray(Charsets.UTF_8))
                }
                if (connection.responseCode in 200..299) {
                    Log.d("GolPusulaFCM", "Cihaz bildirim kaydı kaldırıldı.")
                } else {
                    Log.w("GolPusulaFCM", "Cihaz bildirimi kaldırılamadı. HTTP ${connection.responseCode}")
                }
            } catch (error: Exception) {
                Log.w("GolPusulaFCM", "Cihaz bildirimi kaldırılamadı.", error)
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    fun register(
        context: android.content.Context,
        token: String,
        enabled: Boolean = true,
        userUid: String? = null,
        idToken: String? = null
    ) {
        if (token.isBlank()) return
        if (!enabled) {
            unregister(context, token)
            return
        }
        val settings = context.getSharedPreferences("goal_pusula_settings", android.content.Context.MODE_PRIVATE)
        val preferences = org.json.JSONObject()
            .put("goals", settings.getBoolean("notifications_goals", true))
            .put("matchUpdates", settings.getBoolean("notifications_match_updates", true))
            .put("matchStart", settings.getBoolean("notifications_match_start", true))
            .put("matchFinished", settings.getBoolean("notifications_match_finished", true))
            .put("redCards", settings.getBoolean("notifications_red_cards", true))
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
                    .put("enabled", true)
                    .put("preferences", preferences)
                if (!userUid.isNullOrBlank()) payload.put("userUid", userUid)
                if (!idToken.isNullOrBlank()) {
                    connection.setRequestProperty("Authorization", "Bearer $idToken")
                }
                connection.outputStream.use {
                    it.write(payload.toString().toByteArray(Charsets.UTF_8))
                }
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
