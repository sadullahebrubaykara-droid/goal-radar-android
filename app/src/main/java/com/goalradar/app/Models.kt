
package com.goalradar.app

// ============================================
// GOL PUSULA - UYGULAMA VERİ MODELLERİ
// ============================================

data class Team(
    val id: String = "",
    val name: String = "",
    val logo: String? = null,
    val country: String? = null,
    val countryCode: String? = null
)

data class League(
    val id: String = "",
    val name: String = "",
    val country: String? = null,
    val countryCode: String? = null,
    val season: String? = null,
    val logo: String? = null
)

data class MatchScore(
    val home: Int? = null,
    val away: Int? = null,
    val halftimeHome: Int? = null,
    val halftimeAway: Int? = null
)

enum class MatchStatus {
    NOT_STARTED,
    LIVE,
    FIRST_HALF,
    HALF_TIME,
    SECOND_HALF,
    EXTRA_TIME,
    PENALTIES,
    FINISHED,
    POSTPONED,
    CANCELLED,
    UNKNOWN
}

data class MatchStatistics(
    val homePossession: Double? = null,
    val awayPossession: Double? = null,
    val homeShots: Int? = null,
    val awayShots: Int? = null,
    val homeShotsOnTarget: Int? = null,
    val awayShotsOnTarget: Int? = null,
    val homeCorners: Int? = null,
    val awayCorners: Int? = null,
    val homeDangerousAttacks: Int? = null,
    val awayDangerousAttacks: Int? = null,
    val homeAttacks: Int? = null,
    val awayAttacks: Int? = null,
    val homeYellowCards: Int? = null,
    val awayYellowCards: Int? = null,
    val homeRedCards: Int? = null,
    val awayRedCards: Int? = null,
    val updatedAt: String? = null
)

data class Prediction(
    val id: String = "",
    val matchId: String = "",
    val yesPercentage: Double? = null,
    val noPercentage: Double? = null,
    val calculatedAt: String? = null,
    val modelVersion: String? = null,
    val source: String? = null,
    val isAvailable: Boolean = false
)

data class FirstHalfPrediction(
    val prediction: Prediction = Prediction(),
    val period: String = "FIRST_HALF",
    val remainingMinutes: Int? = null,
    val goalOccurred: Boolean? = null
)

data class RemainingMatchPrediction(
    val prediction: Prediction = Prediction(),
    val period: String = "REMAINING_MATCH",
    val remainingMinutes: Int? = null,
    val goalOccurred: Boolean? = null
)

data class Match(
    val id: String = "",
    val homeTeam: Team = Team(),
    val awayTeam: Team = Team(),
    val league: League = League(),
    val score: MatchScore = MatchScore(),
    val status: MatchStatus = MatchStatus.NOT_STARTED,
    val minute: Int? = null,
    val addedTime: Int? = null,
    val kickoff: String? = null,
    val isLive: Boolean = false,
    val isFinished: Boolean = false,
    val statistics: MatchStatistics? = null,
    val firstHalfPrediction: FirstHalfPrediction? = null,
    val remainingMatchPrediction: RemainingMatchPrediction? = null,
    val updatedAt: String? = null
)

data class AnalysisResponse(
    val success: Boolean = false,
    val matchId: String = "",
    val firstHalfPrediction: FirstHalfPrediction? = null,
    val remainingMatchPrediction: RemainingMatchPrediction? = null,
    val statistics: MatchStatistics? = null,
    val calculatedAt: String? = null,
    val modelVersion: String? = null,
    val error: String? = null
)

enum class PredictionResult {
    CORRECT,
    INCORRECT,
    VOID,
    PENDING,
    UNKNOWN
}

data class PredictionHistory(
    val id: String = "",
    val matchId: String = "",
    val homeTeam: String = "",
    val awayTeam: String = "",
    val predictionType: String = "",
    val predictedYesPercentage: Double? = null,
    val predictedNoPercentage: Double? = null,
    val predictedAt: String? = null,
    val actualGoalOccurred: Boolean? = null,
    val result: PredictionResult = PredictionResult.UNKNOWN
)

enum class MembershipType {
    FREE,
    PREMIUM
}

data class Membership(
    val type: MembershipType = MembershipType.FREE,
    val active: Boolean = false,
    val expiresAt: String? = null
)

data class NotificationSettings(
    val allPredictions: Boolean = true,
    val liveMatches: Boolean = true,
    val goalUpdates: Boolean = true,
    val soundEnabled: Boolean = true
)

data class AppNotification(
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val createdAt: String? = null,
    val read: Boolean = false
)

enum class AiMessageRole {
    USER,
    ASSISTANT,
    SYSTEM
}

data class AiMessage(
    val role: AiMessageRole = AiMessageRole.USER,
    val content: String = ""
)

data class AiRequest(
    val message: String = "",
    val matchId: String? = null,
    val conversation: List<AiMessage> = emptyList()
)

data class AiResponse(
    val success: Boolean = false,
    val answer: String = "",
    val error: String? = null
)

enum class SupportStatus {
    OPEN,
    IN_PROGRESS,
    RESOLVED,
    CLOSED
}

data class SupportRequest(
    val id: String = "",
    val subject: String = "",
    val message: String = "",
    val status: SupportStatus = SupportStatus.OPEN,
    val createdAt: String? = null
)

data class UserProfile(
    val name: String = "",
    val email: String = "",
    val photoUrl: String? = null
)

data class UserAccount(
    val id: String = "",
    val email: String = "",
    val name: String = "",
    val profile: UserProfile? = null,
    val membership: Membership? = null
)

data class AppSettings(
    val notificationsEnabled: Boolean = true,
    val language: String = "tr",
    val darkMode: Boolean = false
)

data class ApiResponse<T>(
    val success: Boolean = false,
    val data: T? = null,
    val message: String? = null,
    val error: String? = null
)

data class MatchesResponse(
    val success: Boolean = false,
    val total: Int = 0,
    val matches: List<Match> = emptyList()
)
