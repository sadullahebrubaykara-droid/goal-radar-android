
package com.goalradar.app

import com.google.gson.JsonObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path

/**
 * Gol Pusula API bağlantı merkezi.
 *
 * Backend:
 * https://goal-radar-backend.onrender.com/
 *
 * Bu dosyada kullanılan adresler mevcut backend
 * sürümünde tanımlanmış endpoint'lerdir.
 */

interface ApiService {

    // Sunucu tarafından doğrulanan hesap üyeliği
    @GET("api/membership/me")
    suspend fun getMembership(
        @Header("Authorization") authorization: String
    ): Response<JsonObject>

    // Bugünün maçları
    @GET("api/matches/today")
    suspend fun getTodayMatches(): Response<JsonObject>

    // Canlı maçlar
    @GET("api/matches/live")
    suspend fun getLiveMatches(): Response<JsonObject>

    // Tek maçın detayları
    @GET("api/matches/{matchId}")
    suspend fun getMatchDetail(
        @Path("matchId") matchId: String
    ): Response<JsonObject>

    // Bütün maçların analizleri
    @GET("api/analysis")
    suspend fun getAnalyses(): Response<JsonObject>

    // Belirli maçın analizi
    @GET("api/analysis/{matchId}")
    suspend fun getMatchAnalysis(
        @Path("matchId") matchId: String
    ): Response<JsonObject>

    // Maç istatistikleri
    @GET("api/matches/{matchId}/statistics")
    suspend fun getMatchStatistics(
        @Path("matchId") matchId: String
    ): Response<JsonObject>

    // Tahmin geçmişi
    @GET("api/predictions/history")
    suspend fun getPredictionHistory(): Response<JsonObject>

    // Sunucu sağlık kontrolü
    @GET("health/sportmonks")
    suspend fun checkServerHealth(): Response<JsonObject>
}

/**
 * Retrofit bağlantı yöneticisi.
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
