
package com.goalradar.app

// --------------------------------------------------
// 1. TEAM
// --------------------------------------------------

data class Team(
    val id: String = "",
    val name: String = "",
    val logo: String? = null,
    val country: String? = null,
    val countryCode: String? = null
)

// --------------------------------------------------
// 2. LEAGUE
// --------------------------------------------------

data class League(
    val id: String = "",
    val name: String = "",
    val country: String? = null,
    val countryCode: String? = null,
    val season: String? = null,
    val logo: String? = null
)

// --------------------------------------------------
// 3. MATCH SCORE
// --------------------------------------------------

data class MatchScore(
    val home: Int? = null,
    val away: Int? = null,
    val halftimeHome: Int? = null,
    val halftimeAway: Int? = null
)

// --------------------------------------------------
// 4. MATCH STATUS
// --------------------------------------------------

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

// --------------------------------------------------
// 5. MATCH STATISTICS
// --------------------------------------------------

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

// --------------------------------------------------
// 6. PREDICTION
// --------------------------------------------------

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

// --------------------------------------------------
// 7. FIRST HALF PREDICTION
// --------------------------------------------------

data class FirstHalfPrediction(
    val prediction: Prediction? = null,
    val period: String = "FIRST_HALF",
    val remainingMinutes: Int? = null,
    val goalOccurred: Boolean? = null
)

// --------------------------------------------------
// 8. REMAINING MATCH PREDICTION
// --------------------------------------------------

data class RemainingMatchPrediction(
    val prediction: Prediction? = null,
    val period: String = "REMAINING_MATCH",
    val remainingMinutes: Int? = null,
    val goalOccurred: Boolean? = null
)

// --------------------------------------------------
// 9. PREDICTION RESULT
// --------------------------------------------------

enum class PredictionResult {
    CORRECT,
    INCORRECT,
    PENDING,
    VOID,
    UNKNOWN
}

// --------------------------------------------------
// 10. PREDICTION HISTORY
// --------------------------------------------------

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
    val finalHomeScore: Int? = null,
    val finalAwayScore: Int? = null,
    val result: PredictionResult = PredictionResult.PENDING,
    val evaluatedAt: String? = null
)

// --------------------------------------------------
// 11. MEMBERSHIP
// --------------------------------------------------

enum class MembershipType {
    FREE,
    PREMIUM
}

data class Membership(
    val type: MembershipType = MembershipType.FREE,
    val isActive: Boolean = false,
    val startDate: String? = null,
    val expiryDate: String? = null,
    val productId: String? = null,
    val purchaseToken: String? = null,
    val autoRenew: Boolean = false
)

// --------------------------------------------------
// 12. NOTIFICATION SETTINGS
// --------------------------------------------------

data class NotificationSettings(
    val enabled: Boolean = false,
    val liveMatchNotifications: Boolean = false,
    val firstHalfPredictionNotifications: Boolean = false,
    val remainingMatchPredictionNotifications: Boolean = false,
    val goalNotifications: Boolean = false,
    val predictionChangeNotifications: Boolean = false,
    val matchStartNotifications: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true
)

// --------------------------------------------------
// 13. APP NOTIFICATION
// --------------------------------------------------

data class AppNotification(
    val id: String = "",
    val title: String = "",
    val message: String = "",
    val type: String = "",
    val matchId: String? = null,
    val createdAt: String? = null,
    val isRead: Boolean = false
)

// --------------------------------------------------
// 14. AI MESSAGE
// --------------------------------------------------

enum class AiMessageRole {
    USER,
    ASSISTANT,
    SYSTEM
}

data class AiMessage(
    val id: String = "",
    val conversationId: String = "",
    val role: AiMessageRole = AiMessageRole.USER,
    val message: String = "",
    val matchId: String? = null,
    val createdAt: String? = null
)

// --------------------------------------------------
// 15. AI REQUEST
// --------------------------------------------------

data class AiRequest(
    val question: String = "",
    val matchId: String? = null,
    val conversationId: String? = null,
    val language: String = "tr",
    val includeMatchStatistics: Boolean = true,
    val includePredictions: Boolean = true
)

// --------------------------------------------------
// 16. AI RESPONSE
// --------------------------------------------------

data class AiResponse(
    val success: Boolean = false,
    val answer: String? = null,
    val conversationId: String? = null,
    val matchId: String? = null,
    val error: String? = null,
    val createdAt: String? = null
)

// --------------------------------------------------
// 17. SUPPORT REQUEST
// --------------------------------------------------

enum class SupportStatus {
    OPEN,
    IN_PROGRESS,
    ANSWERED,
    CLOSED
}

data class SupportRequest(
    val id: String = "",
    val userId: String? = null,
    val subject: String = "",
    val message: String = "",
    val status: SupportStatus = SupportStatus.OPEN,
    val createdAt: String? = null,
    val response: String? = null
)

// --------------------------------------------------
// 18. USER PROFILE
// --------------------------------------------------

data class UserProfile(
    val id: String = "",
    val displayName: String? = null,
    val email: String? = null,
    val photoUrl: String? = null,
    val country: String? = null,
    val createdAt: String? = null
)

// --------------------------------------------------
// 19. USER ACCOUNT
// --------------------------------------------------

data class UserAccount(
    val userId: String = "",
    val email: String = "",
    val isLoggedIn: Boolean = false,
    val emailVerified: Boolean = false,
    val profile: UserProfile? = null,
    val membership: Membership = Membership()
)

// --------------------------------------------------
// 20. APP SETTINGS
// --------------------------------------------------

data class AppSettings(
    val language: String = "tr",
    val refreshIntervalSeconds: Int = 120,
    val notifications: NotificationSettings = NotificationSettings(),
    val darkMode: Boolean = true,
    val disclaimerAccepted: Boolean = false
)

// --------------------------------------------------
// 21. API RESPONSE
// --------------------------------------------------

data class ApiResponse<T>(
    val success: Boolean = false,
    val message: String? = null,
    val data: T? = null,
    val error: String? = null,
    val timestamp: String? = null
)

// --------------------------------------------------
// 22. MATCHES RESPONSE
// --------------------------------------------------

data class MatchesResponse(
    val success: Boolean = false,
    val matches: List<Match> = emptyList(),
    val total: Int = 0,
    val liveTotal: Int = 0,
    val updatedAt: String? = null,
    val error: String? = null
)

// --------------------------------------------------
// 23. ANALYSIS RESPONSE
// --------------------------------------------------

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

// --------------------------------------------------
// 24. MATCH
// --------------------------------------------------

data class Match(
    val id: String = "",
    val homeTeam: Team = Team(),
    val awayTeam: Team = Team(),
    val league: League = League(),
    val score: MatchScore = MatchScore(),
    val status: MatchStatus = MatchStatus.UNKNOWN,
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
