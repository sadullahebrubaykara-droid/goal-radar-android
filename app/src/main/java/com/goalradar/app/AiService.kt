
package com.goalradar.app

import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST

data class AiReply(
    val success: Boolean,
    val answer: String,
    val error: String? = null
)

private interface AiApi {

    @POST("api/ai/chat")
    suspend fun sendMessage(
        @Body request: JsonObject
    ): Response<JsonObject>
}

class AiService {

    companion object {
        private const val BASE_URL =
            "https://goal-radar-backend.onrender.com/"
    }

    private val api: AiApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AiApi::class.java)
    }

    suspend fun ask(
        question: String,
        matchId: String? = null,
        conversationId: String? = null
    ): AiReply = withContext(Dispatchers.IO) {

        if (question.isBlank()) {
            return@withContext AiReply(
                success = false,
                answer = "",
                error = "Lütfen bir soru yaz."
            )
        }

        try {
            val request = JsonObject().apply {
                addProperty("message", question.trim())

                matchId?.let {
                    addProperty("matchId", it)
                }

                conversationId?.let {
                    addProperty("conversationId", it)
                }
            }

            val response = api.sendMessage(request)

            if (!response.isSuccessful) {
                return@withContext AiReply(
                    success = false,
                    answer = "",
                    error = "Yapay zekâ sunucusu şu anda yanıt vermiyor. HTTP ${response.code()}"
                )
            }

            val body = response.body()

            if (body == null) {
                return@withContext AiReply(
                    success = false,
                    answer = "",
                    error = "Sunucudan boş yanıt geldi."
                )
            }

            val answer = listOf(
                "answer",
                "response",
                "message",
                "reply"
            ).firstNotNullOfOrNull { key ->
                body.get(key)
                    ?.takeIf { it.isJsonPrimitive }
                    ?.asString
                    ?.takeIf { it.isNotBlank() }
            }

            if (answer == null) {
                AiReply(
                    success = false,
                    answer = "",
                    error = "Yapay zekâ yanıtı bulunamadı."
                )
            } else {
                AiReply(
                    success = true,
                    answer = answer
                )
            }

        } catch (e: Exception) {
            AiReply(
                success = false,
                answer = "",
                error = e.localizedMessage
                    ?: "Bağlantı hatası oluştu."
            )
        }
    }
}
