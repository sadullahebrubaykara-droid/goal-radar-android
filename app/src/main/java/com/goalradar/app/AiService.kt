package com.goalradar.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Gol Pusula AI sohbet servisi.
 *
 * Backend AI uç noktası henüz doğrulanmadığı için
 * sahte cevap üretmez. Kullanıcıya bağlantı durumunu
 * açıkça bildirir.
 */
class AiService {

    suspend fun sendMessage(
        message: String,
        matchId: String? = null,
        conversation: List<AiMessage> = emptyList()
    ): AiResponse = withContext(Dispatchers.IO) {

        val cleanMessage = message.trim()

        if (cleanMessage.isEmpty()) {
            return@withContext AiResponse(
                success = false,
                answer = "",
                error = "Lütfen bir mesaj yaz."
            )
        }

        AiResponse(
            success = false,
            answer = "",
            error = "Yapay zekâ sunucu bağlantısı henüz etkinleştirilmedi. Maç analizleri için uygulamadaki mevcut analiz verilerini kullanabilirsin."
        )
    }
}
