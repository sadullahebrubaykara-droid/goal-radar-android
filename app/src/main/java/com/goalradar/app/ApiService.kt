
package com.goalradar.app

import com.google.gson.JsonObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

/**
 * Gol Pusula API bağlantı merkezi.
 *
 * Bilinen backend adresleri:
 * - GET /api/matches/today
 * - GET /api/analysis
 *
 * Diğer endpoint'ler backend tarafında doğrulanıp
 * oluşturulmalıdır. Henüz aktif oldukları varsayılmaz.
 */

interface ApiService {

    // 1. Bugünün maçları
    @GET("api/matches/today")
    suspend fun getTodayMatches(): Response<JsonObject>

    // 2. Canlı maçlar
    // Backend tarafında bu endpoint doğrulanmalıdır.
    @GET("api/matches/live")
    suspend fun getLiveMatches(): Response<JsonObject>

    // 3. Maç detayı
    @GET("api/matches/{matchId}")
    suspend fun getMatchDetail(
        @Path("matchId") matchId: String
    ): Response<JsonObject>

    // 4. Maç analizleri ve tahminler
    @GET("api/analysis")
    suspend fun getAnalyses(): Response<JsonObject>

    // 5. Belirli maçın tahmini
    @GET("api/analysis/{matchId}")
    suspend fun getMatchAnalysis(
        @Path("matchId") matchId: String
    ): Response<JsonObject>

    // 6. Maç istatistikleri
    @GET("api/matches/{matchId}/statistics")
    suspend fun getMatchStatistics(
        @Path("matchId") matchId: String
    ): Response<JsonObject>

    // 7. Tahmin geçmişi
    @GET("api/predictions/history")
    suspend fun getPredictionHistory(
        @Header("Authorization") token: String
    ): Response<JsonObject>

    // 8. Yapay zekâya soru gönderme
    @POST("api/ai/chat")
    suspend fun sendAiQuestion(
        @Header("Authorization") token: String,
        @Body request: JsonObject
    ): Response<JsonObject>

    // 9. Kullanıcı kayıt
    @POST("api/auth/register")
    suspend fun register(
        @Body request: JsonObject
    ): Response<JsonObject>

    // 10. Kullanıcı girişi
    @POST("api/auth/login")
    suspend fun login(
        @Body request: JsonObject
    ): Response<JsonObject>

    // 11. Profil bilgileri
    @GET("api/user/profile")
    suspend fun getProfile(
        @Header("Authorization") token: String
    ): Response<JsonObject>

    // 12. Üyelik bilgileri
    @GET("api/user/membership")
    suspend fun getMembership(
        @Header("Authorization") token: String
    ): Response<JsonObject>

    // 13. Bildirim tercihleri
    @GET("api/user/notifications")
    suspend fun getNotificationSettings(
        @Header("Authorization") token: String
    ): Response<JsonObject>

    @PUT("api/user/notifications")
    suspend fun updateNotificationSettings(
        @Header("Authorization") token: String,
        @Body settings: JsonObject
    ): Response<JsonObject>

    // Destek talebi
    @POST("api/support")
    suspend fun createSupportRequest(
        @Header("Authorization") token: String,
        @Body request: JsonObject
    ): Response<JsonObject>

    // Sunucu sağlık kontrolü
    @GET("health/sportmonks")
    suspend fun checkServerHealth(): Response<JsonObject>
}

/**
 * Retrofit bağlantı oluşturucu.
 */
object ApiClient {

    private const val BASE_URL =
        "https://goal-radar-backend.onrender.com/"

    val service: ApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(
                GsonConverterFactory.create()
            )
            .build()
            .create(ApiService::class.java)
    }
}
