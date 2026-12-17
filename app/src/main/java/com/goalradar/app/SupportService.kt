
package com.goalradar.app

import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class SupportResult(
    val success: Boolean,
    val ticketId: String? = null,
    val message: String
)

private interface SupportApi {

    @POST("api/support")
    suspend fun createRequest(
        @Header("Authorization") token: String?,
        @Body request: JsonObject
    ): Response<JsonObject>
}

class SupportService {

    companion object {
        private const val BASE_URL =
            "https://goal-radar-backend-ont2.onrender.com/"
    }

    private val api: SupportApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SupportApi::class.java)
    }

    suspend fun sendRequest(
        name: String,
        email: String,
        subject: String,
        message: String,
        token: String? = null,
        matchId: String? = null
    ): SupportResult = withContext(Dispatchers.IO) {

        if (
            name.isBlank() ||
            email.isBlank() ||
            subject.isBlank() ||
            message.isBlank()
        ) {
            return@withContext SupportResult(
                success = false,
                message = "Lütfen tüm zorunlu alanları doldur."
            )
        }

        if (!email.trim().matches(
                Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
            )
        ) {
            return@withContext SupportResult(
                success = false,
                message = "Geçerli bir e-posta adresi gir."
            )
        }

        try {
            val request = JsonObject().apply {
                addProperty("name", name.trim())
                addProperty("email", email.trim())
                addProperty("subject", subject.trim())
                addProperty("message", message.trim())
                matchId?.takeIf { it.isNotBlank() }?.let {
                    addProperty("matchId", it)
                }
            }

            val authorization = token
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let {
                    if (it.startsWith("Bearer ", ignoreCase = true)) {
                        it
                    } else {
                        "Bearer $it"
                    }
                }

            val response = api.createRequest(
                authorization,
                request
            )

            if (!response.isSuccessful) {
                return@withContext SupportResult(
                    success = false,
                    message = "Destek sunucusu isteği kabul etmedi. HTTP ${response.code()}"
                )
            }

            val body = response.body()
                ?: return@withContext SupportResult(
                    success = false,
                    message = "Sunucudan geçerli yanıt alınamadı."
                )

            val success = body.get("success")
                ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }
                ?.asBoolean ?: false

            val ticketId = listOf(
                "ticketId",
                "ticket_id",
                "id"
            ).firstNotNullOfOrNull { key ->
                body.get(key)
                    ?.takeIf { it.isJsonPrimitive }
                    ?.asString
                    ?.takeIf { it.isNotBlank() }
            }

            val serverMessage = listOf(
                "message",
                "error"
            ).firstNotNullOfOrNull { key ->
                body.get(key)
                    ?.takeIf { it.isJsonPrimitive }
                    ?.asString
                    ?.takeIf { it.isNotBlank() }
            }

            SupportResult(
                success = success,
                ticketId = ticketId,
                message = serverMessage ?: if (success) {
                    "Destek talebin sunucu tarafından kabul edildi."
                } else {
                    "Destek talebi oluşturulamadı."
                }
            )

        } catch (e: Exception) {
            SupportResult(
                success = false,
                message = e.localizedMessage
                    ?: "Bağlantı hatası oluştu."
            )
        }
    }
}
