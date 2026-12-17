
package com.goalradar.app.data

import com.google.gson.annotations.SerializedName

// Sunucudan gelen maç bilgileri
data class ApiMatch(
    val id: String = "",
    val league: String = "",
    val country: String = "",
    val home: String = "",
    val away: String = "",
    val homeImage: String? = null,
    val awayImage: String? = null,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val status: String = "",
    val live: Boolean = false,
    val minute: Int? = null,
    val addedMinute: Int? = null,
    val kickoff: String? = null,
    val updatedAt: String? = null
)

// Maç listesi cevabı
data class MatchesApiResponse(
    val success: Boolean = false,
    val total: Int = 0,
    val live: Int = 0,
    val scheduled: Int = 0,
    val completed: Int = 0,
    val matches: List<ApiMatch> = emptyList(),
    val data: List<ApiMatch> = emptyList(),
    val message: String? = null
)

// Tahmin bilgileri
data class ApiPrediction(
    val probability: Double = 0.0,
    val percentage: Double = 0.0,
    val decision: String = "",
    val label: String = "",
    val confidence: String? = null
)

// İlk yarı ve kalan maç analizi
data class ApiAnalysis(
    val matchId: String = "",
    val currentHalf: String? = null,
    val firstHalf: ApiPrediction? = null,
    val secondHalf: ApiPrediction? = null,
    val remainingMatch: ApiPrediction? = null,
    val updatedAt: String? = null,
    val dataFreshness: String? = null,
    val scoreChanged: Boolean = false,
    val periodChanged: Boolean = false,
    val modelNotice: String? = null
)

// Analiz listesi cevabı
data class AnalysisApiResponse(
    val success: Boolean = false,
    val total: Int = 0,
    val liveTotal: Int = 0,
    val analyzedTotal: Int = 0,
    val analyses: List<ApiAnalysis> = emptyList(),
    val data: List<ApiAnalysis> = emptyList(),
    val message: String? = null
)

// Maç istatistikleri
data class ApiStatistics(
    val homePossession: Double? = null,
    val awayPossession: Double? = null,
    val homeShots: Int? = null,
    val awayShots: Int? = null,
    val homeShotsOnTarget: Int? = null,
    val awayShotsOnTarget: Int? = null,
    val homeCorners: Int? = null,
    val awayCorners: Int? = null,
    val homeAttacks: Int? = null,
    val awayAttacks: Int? = null,
    val homeDangerousAttacks: Int? = null,
    val awayDangerousAttacks: Int? = null
)

// Tahmin geçmişi
data class ApiPredictionHistory(
    val id: String = "",
    val matchId: String = "",
    val home: String = "",
    val away: String = "",
    val prediction: String = "",
    val probability: Double = 0.0,
    val result: String? = null,
    val createdAt: String? = null
)

// Sunucu sağlık kontrolü
data class ApiHealthResponse(
    val success: Boolean = false,
    val status: String? = null,
    val provider: String? = null,
    val pitchapi_configured: Boolean = false,
    val match_count: Int = 0,
    val live_count: Int = 0,
    val analyzed_count: Int = 0,
    val completed_count: Int = 0,
    val prediction_history_count: Int = 0,
    val message: String? = null
)

// Genel API cevabı
data class ApiErrorResponse(
    val success: Boolean = false,
    val message: String? = null,
    val error: String? = null
)
