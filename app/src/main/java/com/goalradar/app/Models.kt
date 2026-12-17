
package com.goalradar.app

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

data class RepositoryResult<T>(
    val success: Boolean,
    val data: T? = null,
    val message: String? = null
)

class MatchRepository(
    private val api: ApiService = ApiClient.service
) {

    // 1. BUGÜNÜN MAÇLARI

    suspend fun loadTodayMatches(): RepositoryResult<List<Match>> {
        return try {
            val response = api.getTodayMatches()

            if (!response.isSuccessful) {
                return RepositoryResult(
                    false,
                    message = "Maç sunucusu HTTP ${response.code()} yanıtı verdi."
                )
            }

            val body = response.body()
                ?: return RepositoryResult(false, message = "Boş sunucu yanıtı.")

            val matches = parseMatches(findMatchArray(body))

            RepositoryResult(
                true,
                matches.sortedWith(
                    compareByDescending<Match> { it.isLive }
                        .thenBy { it.kickoff ?: "" }
                ),
                "${matches.size} maç alındı."
            )
        } catch (e: Exception) {
            RepositoryResult(false, message = e.message ?: "Maçlar yüklenemedi.")
        }
    }

    // 2. CANLI MAÇLAR

    suspend fun loadLiveMatches(): RepositoryResult<List<Match>> {
        return try {
            val response = api.getLiveMatches()

            if (!response.isSuccessful) {
                return loadLiveMatchesFromToday()
            }

            val body = response.body()
                ?: return loadLiveMatchesFromToday()

            val matches = parseMatches(findMatchArray(body))
                .filter { it.isLive && !it.isFinished }

            RepositoryResult(
                true,
                matches,
                "${matches.size} canlı maç bulundu."
            )
        } catch (_: Exception) {
            loadLiveMatchesFromToday()
        }
    }

    private suspend fun loadLiveMatchesFromToday():
        RepositoryResult<List<Match>> {
        val result = loadTodayMatches()

        if (!result.success) return result

        val live = result.data.orEmpty()
            .filter { it.isLive && !it.isFinished }

        return RepositoryResult(
            true,
            live,
            "${live.size} canlı maç bulundu."
        )
    }

    // 3. MAÇ DETAYI

    suspend fun loadMatchDetail(matchId: String): RepositoryResult<Match> {
        return try {
            val response = api.getMatchDetail(matchId)

            if (!response.isSuccessful) {
                return RepositoryResult(
                    false,
                    message = "Maç detayı HTTP ${response.code()} hatası verdi."
                )
            }

            val body = response.body()
                ?: return RepositoryResult(false, message = "Maç detayı boş.")

            val item = findMatchObject(body) ?: body

            RepositoryResult(true, parseMatch(item))
        } catch (e: Exception) {
            RepositoryResult(false, message = e.message ?: "Maç detayı alınamadı.")
        }
    }

    // 4. TÜM ANALİZLER

    suspend fun loadAnalyses(): RepositoryResult<List<AnalysisResponse>> {
        return try {
            val response = api.getAnalyses()

            if (!response.isSuccessful) {
                return RepositoryResult(
                    false,
                    message = "Analiz HTTP ${response.code()} hatası verdi."
                )
            }

            val body = response.body()
                ?: return RepositoryResult(false, message = "Analiz yanıtı boş.")

            val array = findAnalysisArray(body)
            val analyses = mutableListOf<AnalysisResponse>()

            for (i in 0 until array.size()) {
                val item = array.get(i).objectOrNull() ?: continue
                analyses.add(parseAnalysis(item))
            }

            RepositoryResult(
                true,
                analyses,
                "${analyses.size} analiz alındı."
            )
        } catch (e: Exception) {
            RepositoryResult(false, message = e.message ?: "Analizler alınamadı.")
        }
    }

    // 5. TEK MAÇ ANALİZİ

    suspend fun loadMatchAnalysis(
        matchId: String
    ): RepositoryResult<AnalysisResponse> {
        return try {
            val response = api.getMatchAnalysis(matchId)

            if (!response.isSuccessful) {
                return RepositoryResult(
                    false,
                    message = "Analiz HTTP ${response.code()} hatası verdi."
                )
            }

            val body = response.body()
                ?: return RepositoryResult(false, message = "Analiz yanıtı boş.")

            val item = findAnalysisObject(body) ?: body

            RepositoryResult(true, parseAnalysis(item, matchId))
        } catch (e: Exception) {
            RepositoryResult(false, message = e.message ?: "Maç analizi alınamadı.")
        }
    }

    // 6. TAHMİN GEÇMİŞİ

    suspend fun loadPredictionHistory():
        RepositoryResult<List<PredictionHistory>> {
        return try {
            val response = api.getPredictionHistory()

            if (!response.isSuccessful) {
                return RepositoryResult(
                    false,
                    message = "Tahmin geçmişi HTTP ${response.code()} hatası verdi."
                )
            }

            val body = response.body()
                ?: return RepositoryResult(false, message = "Geçmiş yanıtı boş.")

            val array = findHistoryArray(body)
            val history = mutableListOf<PredictionHistory>()

            for (i in 0 until array.size()) {
                val item = array.get(i).objectOrNull() ?: continue
                history.add(parseHistory(item))
            }

            RepositoryResult(true, history, "${history.size} kayıt alındı.")
        } catch (e: Exception) {
            RepositoryResult(
                false,
                message = e.message ?: "Tahmin geçmişi alınamadı."
            )
        }
    }

    // 7. MAÇ LİSTESİNİ AYRIŞTIR

    private fun parseMatches(array: JsonArray): List<Match> {
        val result = mutableListOf<Match>()

        for (i in 0 until array.size()) {
            val item = array.get(i).objectOrNull() ?: continue
            val matchObject = findMatchObject(item) ?: item
            result.add(parseMatch(matchObject))
        }

        return result.distinctBy { it.id }
    }

    // 8. MAÇ NESNESİ

    private fun parseMatch(item: JsonObject): Match {
        val home = item.objectValue("homeTeam", "home", "localTeam")
            ?: JsonObject()

        val away = item.objectValue("awayTeam", "away", "visitorTeam")
            ?: JsonObject()

        val leagueObject = item.objectValue("league", "competition")
            ?: JsonObject()

        val scoreObject = item.objectValue("score", "scores")
            ?: JsonObject()

        val homeScore = item.intValue(
            "homeScore", "home_score", "localScore"
        ) ?: scoreObject.intValue("home", "homeScore")

        val awayScore = item.intValue(
            "awayScore", "away_score", "visitorScore"
        ) ?: scoreObject.intValue("away", "awayScore")

        val statusText = item.stringValue(
            "status", "state", "matchStatus"
        )

        val status = parseStatus(statusText, item.booleanValue("live", "isLive"))

        val finished = item.booleanValue("isFinished", "finished") ||
            status == MatchStatus.FINISHED

        val live = !finished && (
            item.booleanValue("live", "isLive") ||
                status == MatchStatus.LIVE ||
                status == MatchStatus.FIRST_HALF ||
                status == MatchStatus.HALF_TIME ||
                status == MatchStatus.SECOND_HALF ||
                status == MatchStatus.EXTRA_TIME ||
                status == MatchStatus.PENALTIES
            )

        val minute = item.intValue(
            "minute", "elapsed", "currentMinute"
        )

        val addedTime = item.intValue(
            "addedMinute", "addedTime", "added_time"
        )

        val firstHalf = parseFirstHalf(
            item.objectValue(
                "firstHalfPrediction", "first_half", "firstHalf"
            )
        )

        val remaining = parseRemaining(
            item.objectValue(
                "remainingMatchPrediction",
                "secondHalf",
                "remainingMatch",
                "remaining_match"
            )
        )

        return Match(
            id = item.stringValue("id", "matchId", "fixtureId"),
            homeTeam = Team(
                id = home.stringValue("id", "teamId"),
                name = home.stringValue("name", "title")
                    .ifBlank { item.stringValue("home", "homeName") },
                logo = home.stringValue("logo", "image", "imageUrl")
                    .ifBlank { item.stringValue("homeImage", "homeLogo") }
                    .ifBlank { null },
                country = home.stringValue("country").ifBlank { null },
                countryCode = home.stringValue("countryCode", "country_code")
                    .ifBlank { null }
            ),
            awayTeam = Team(
                id = away.stringValue("id", "teamId"),
                name = away.stringValue("name", "title")
                    .ifBlank { item.stringValue("away", "awayName") },
                logo = away.stringValue("logo", "image", "imageUrl")
                    .ifBlank { item.stringValue("awayImage", "awayLogo") }
                    .ifBlank { null },
                country = away.stringValue("country").ifBlank { null },
                countryCode = away.stringValue("countryCode", "country_code")
                    .ifBlank { null }
            ),
            league = League(
                id = leagueObject.stringValue("id", "leagueId"),
                name = leagueObject.stringValue("name", "title")
                    .ifBlank { item.stringValue("league", "leagueName") },
                country = leagueObject.stringValue("country").ifBlank { null },
                countryCode = leagueObject.stringValue("countryCode")
                    .ifBlank { null },
                season = leagueObject.stringValue("season").ifBlank { null },
                logo = leagueObject.stringValue("logo", "image")
                    .ifBlank { null }
            ),
            score = MatchScore(
                home = homeScore,
                away = awayScore,
                halftimeHome = scoreObject.intValue(
                    "halftimeHome", "htHome", "halfTimeHome"
                ),
                halftimeAway = scoreObject.intValue(
                    "halftimeAway", "htAway", "halfTimeAway"
                )
            ),
            status = status,
            minute = minute,
            addedTime = addedTime,
            kickoff = item.stringValue(
                "kickoff", "starting_at", "startTime", "date"
            ).ifBlank { null },
            isLive = live,
            isFinished = finished,
            statistics = item.objectValue("statistics", "stats")
                ?.let { parseStatistics(it) },
            firstHalfPrediction = firstHalf,
            remainingMatchPrediction = remaining,
            updatedAt = item.stringValue("updatedAt", "updated_at")
                .ifBlank { null }
        )
    }

    // 9. ANALİZ NESNESİ

    private fun parseAnalysis(
        item: JsonObject,
        fallbackMatchId: String = ""
    ): AnalysisResponse {
        val nested = item.objectValue("analysis", "predictions")
            ?: item

        val first = nested.objectValue(
            "firstHalf", "firstHalfPrediction", "first_half"
        ) ?: item.objectValue("firstHalf", "firstHalfPrediction")

        val second = nested.objectValue(
            "secondHalf", "remainingMatchPrediction",
            "remainingMatch", "remaining_match"
        ) ?: item.objectValue(
            "secondHalf", "remainingMatchPrediction"
        )

        val statistics = nested.objectValue("statistics", "stats")
            ?: item.objectValue("statistics", "stats")

        return AnalysisResponse(
            success = item.booleanValue("success") ||
                nested.has("firstHalf") || nested.has("secondHalf") ||
                nested.has("firstHalfPrediction") ||
                nested.has("remainingMatchPrediction"),
            matchId = item.stringValue("matchId", "match_id", "id")
                .ifBlank { fallbackMatchId },
            firstHalfPrediction = first?.let { parseFirstHalf(it) },
            remainingMatchPrediction = second?.let { parseRemaining(it) },
            statistics = statistics?.let { parseStatistics(it) },
            calculatedAt = nested.stringValue(
                "updatedAt", "updated_at", "calculatedAt"
            ).ifBlank { null },
            modelVersion = nested.stringValue(
                "modelVersion", "model_version"
            ).ifBlank { null },
            error = item.stringValue("error").ifBlank { null }
        )
    }

    // 10. İLK YARI TAHMİNİ

    private fun parseFirstHalf(item: JsonObject?): FirstHalfPrediction? {
        item ?: return null

        val predictionObject = item.objectValue(
            "prediction", "probability", "result"
        ) ?: item

        return FirstHalfPrediction(
            prediction = parsePrediction(predictionObject, ""),
            period = item.stringValue("period")
                .ifBlank { "FIRST_HALF" },
            remainingMinutes = item.intValue(
                "remainingMinutes", "remaining_minutes", "minutesRemaining"
            ),
            goalOccurred = item.booleanOrNull(
                "goalOccurred", "goal_occurred"
            )
        )
    }

    // 11. KALAN MAÇ TAHMİNİ

    private fun parseRemaining(item: JsonObject?): RemainingMatchPrediction? {
        item ?: return null

        val predictionObject = item.objectValue(
            "prediction", "probability", "result"
        ) ?: item

        return RemainingMatchPrediction(
            prediction = parsePrediction(predictionObject, ""),
            period = item.stringValue("period")
                .ifBlank { "REMAINING_MATCH" },
            remainingMinutes = item.intValue(
                "remainingMinutes", "remaining_minutes", "minutesRemaining"
            ),
            goalOccurred = item.booleanOrNull(
                "goalOccurred", "goal_occurred"
            )
        )
    }

    // 12. OLUR / OLMAZ YÜZDELERİ

    private fun parsePrediction(
        item: JsonObject,
        matchId: String
    ): Prediction {
        val yes = item.doubleValue(
            "yes", "olur", "yes_percentage",
            "yesPercentage", "probability", "percentage"
        )?.let { normalizePercentage(it) }

        val no = item.doubleValue(
            "no", "olmaz", "no_percentage", "noPercentage"
        )?.let { normalizePercentage(it) }

        return Prediction(
            id = item.stringValue("id", "prediction_id"),
            matchId = item.stringValue("matchId", "match_id")
                .ifBlank { matchId },
            yesPercentage = yes,
            noPercentage = no,
            calculatedAt = item.stringValue(
                "calculated_at", "calculatedAt", "updatedAt"
            ).ifBlank { null },
            modelVersion = item.stringValue(
                "model_version", "modelVersion"
            ).ifBlank { null },
            source = item.stringValue("source").ifBlank { null },
            isAvailable = yes != null && no != null
        )
    }

    private fun normalizePercentage(value: Double): Double? {
        if (!value.isFinite()) return null
        return value.coerceIn(0.0, 100.0)
    }

    // 13. İSTATİSTİKLER

    private fun parseStatistics(item: JsonObject): MatchStatistics {
        val home = item.objectValue("home", "local") ?: item
        val away = item.objectValue("away", "visitor") ?: item

        return MatchStatistics(
            homePossession = item.doubleValue(
                "homePossession", "home_possession"
            ) ?: home.doubleValue("possession", "ballPossession"),
            awayPossession = item.doubleValue(
                "awayPossession", "away_possession"
            ) ?: away.doubleValue("possession", "ballPossession"),
            homeShots = item.intValue("homeShots", "home_shots")
                ?: home.intValue("shots"),
            awayShots = item.intValue("awayShots", "away_shots")
                ?: away.intValue("shots"),
            homeShotsOnTarget = item.intValue(
                "homeShotsOnTarget", "home_shots_on_target"
            ) ?: home.intValue("shotsOnTarget", "shots_on_target"),
            awayShotsOnTarget = item.intValue(
                "awayShotsOnTarget", "away_shots_on_target"
            ) ?: away.intValue("shotsOnTarget", "shots_on_target"),
            homeCorners = item.intValue("homeCorners", "home_corners")
                ?: home.intValue("corners"),
            awayCorners = item.intValue("awayCorners", "away_corners")
                ?: away.intValue("corners"),
            homeDangerousAttacks = item.intValue(
                "homeDangerousAttacks", "home_dangerous_attacks"
            ) ?: home.intValue("dangerousAttacks", "dangerous_attacks"),
            awayDangerousAttacks = item.intValue(
                "awayDangerousAttacks", "away_dangerous_attacks"
            ) ?: away.intValue("dangerousAttacks", "dangerous_attacks"),
            homeAttacks = item.intValue("homeAttacks", "home_attacks")
                ?: home.intValue("attacks"),
            awayAttacks = item.intValue("awayAttacks", "away_attacks")
                ?: away.intValue("attacks"),
            homeYellowCards = item.intValue(
                "homeYellowCards", "home_yellow_cards"
            ) ?: home.intValue("yellowCards", "yellow_cards"),
            awayYellowCards = item.intValue(
                "awayYellowCards", "away_yellow_cards"
            ) ?: away.intValue("yellowCards", "yellow_cards"),
            homeRedCards = item.intValue(
                "homeRedCards", "home_red_cards"
            ) ?: home.intValue("redCards", "red_cards"),
            awayRedCards = item.intValue(
                "awayRedCards", "away_red_cards"
            ) ?: away.intValue("redCards", "red_cards"),
            updatedAt = item.stringValue("updatedAt", "updated_at")
                .ifBlank { null }
        )
    }

    // 14. TAHMİN GEÇMİŞİ KAYDI

    private fun parseHistory(item: JsonObject): PredictionHistory {
        val resultText = item.stringValue("result", "status").uppercase()

        val result = when (resultText) {
            "CORRECT", "SUCCESS", "WON" -> PredictionResult.CORRECT
            "INCORRECT", "FAILED", "LOST" -> PredictionResult.INCORRECT
            "VOID", "CANCELLED" -> PredictionResult.VOID
            "PENDING" -> PredictionResult.PENDING
            else -> PredictionResult.UNKNOWN
        }

        return PredictionHistory(
            id = item.stringValue("id", "predictionId"),
            matchId = item.stringValue("matchId", "match_id"),
            homeTeam = item.stringValue("homeTeam", "home"),
            awayTeam = item.stringValue("awayTeam", "away"),
            predictionType = item.stringValue("predictionType", "type"),
            predictedYesPercentage = item.doubleValue(
                "predictedYesPercentage", "yesPercentage", "yes"
            ),
            predictedNoPercentage = item.doubleValue(
                "predictedNoPercentage", "noPercentage", "no"
            ),
            predictedAt = item.stringValue("predictedAt", "createdAt")
                .ifBlank { null },
            actualGoalOccurred = item.booleanOrNull(
                "actualGoalOccurred", "goalOccurred"
            ),
            finalHomeScore = item.intValue("finalHomeScore", "homeScore"),
            finalAwayScore = item.intValue("finalAwayScore", "awayScore"),
            result = result,
            evaluatedAt = item.stringValue("evaluatedAt", "evaluated_at")
                .ifBlank { null }
        )
    }

    // 15. DURUM DÖNÜŞÜMÜ

    private fun parseStatus(
        raw: String,
        liveFlag: Boolean
    ): MatchStatus {
        return when (raw.uppercase().replace(" ", "_")) {
            "NS", "NOT_STARTED", "SCHEDULED", "TIMED" ->
                MatchStatus.NOT_STARTED
            "LIVE", "IN_PLAY", "INPLAY" -> MatchStatus.LIVE
            "1H", "FIRST_HALF" -> MatchStatus.FIRST_HALF
            "HT", "HALF_TIME", "HALFTIME" -> MatchStatus.HALF_TIME
            "2H", "SECOND_HALF" -> MatchStatus.SECOND_HALF
            "ET", "EXTRA_TIME" -> MatchStatus.EXTRA_TIME
            "PEN", "PENALTIES" -> MatchStatus.PENALTIES
            "FT", "AET", "FINISHED", "FULL_TIME" -> MatchStatus.FINISHED
            "PST", "POSTPONED" -> MatchStatus.POSTPONED
            "CANC", "CANCELLED", "CANCELED" -> MatchStatus.CANCELLED
            else -> if (liveFlag) MatchStatus.LIVE else MatchStatus.UNKNOWN
        }
    }

    // 16. JSON DİZİLERİNİ BUL

    private fun findMatchArray(root: JsonObject): JsonArray {
        return findArrayRecursive(
            root,
            listOf("matches", "data", "fixtures", "results")
        ) ?: JsonArray()
    }

    private fun findAnalysisArray(root: JsonObject): JsonArray {
        return findArrayRecursive(
            root,
            listOf("matches", "analyses", "analysis", "data", "results")
        ) ?: JsonArray()
    }

    private fun findHistoryArray(root: JsonObject): JsonArray {
        return findArrayRecursive(
            root,
            listOf("predictions", "history", "data", "results")
        ) ?: JsonArray()
    }

    private fun findArrayRecursive(
        obj: JsonObject,
        keys: List<String>,
        depth: Int = 0
    ): JsonArray? {
        if (depth > 5) return null

        for (key in keys) {
            val value = obj.get(key)
            if (value != null && value.isJsonArray) {
                return value.asJsonArray
            }
        }

        for ((_, value) in obj.entrySet()) {
            val child = value.objectOrNull() ?: continue
            val found = findArrayRecursive(child, keys, depth + 1)
            if (found != null) return found
        }

        return null
    }

    // 17. JSON NESNELERİNİ BUL

    private fun findMatchObject(root: JsonObject): JsonObject? {
        return findObjectRecursive(
            root,
            listOf("match", "data", "fixture")
        )
    }

    private fun findAnalysisObject(root: JsonObject): JsonObject? {
        return findObjectRecursive(
            root,
            listOf("analysis", "data", "result")
        )
    }

    private fun findObjectRecursive(
        obj: JsonObject,
        keys: List<String>,
        depth: Int = 0
    ): JsonObject? {
        if (depth > 5) return null

        for (key in keys) {
            val value = obj.get(key)
            if (value != null && value.isJsonObject) {
                return value.asJsonObject
            }
        }

        for ((_, value) in obj.entrySet()) {
            val child = value.objectOrNull() ?: continue
            val found = findObjectRecursive(child, keys, depth + 1)
            if (found != null) return found
        }

        return null
    }

    // 18. JSON YARDIMCI FONKSİYONLARI

    private fun JsonElement?.objectOrNull(): JsonObject? {
        return try {
            if (this != null && this.isJsonObject) {
                this.asJsonObject
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun JsonObject.objectValue(
        vararg keys: String
    ): JsonObject? {
        for (key in keys) {
            val value = get(key)
            if (value != null && value.isJsonObject) {
                return value.asJsonObject
            }
        }
        return null
    }

    private fun JsonObject.stringValue(
        vararg keys: String
    ): String {
        for (key in keys) {
            val value = get(key) ?: continue

            if (value.isJsonNull || value.isJsonObject ||
                value.isJsonArray
            ) continue

            try {
                val result = value.asString
                if (result.isNotBlank() && result != "null") {
                    return result
                }
            } catch (_: Exception) {
            }
        }
        return ""
    }

    private fun JsonObject.doubleValue(
        vararg keys: String
    ): Double? {
        for (key in keys) {
            val value = get(key) ?: continue

            val number = try {
                if (value.isJsonPrimitive) {
                    value.asString.replace("%", "").toDoubleOrNull()
                } else null
            } catch (_: Exception) {
                null
            }

            if (number != null && number.isFinite()) {
                return number
            }
        }
        return null
    }

    private fun JsonObject.intValue(
        vararg keys: String
    ): Int? {
        return doubleValue(*keys)?.toInt()
    }

    private fun JsonObject.booleanValue(
        vararg keys: String
    ): Boolean {
        return booleanOrNull(*keys) ?: false
    }

    private fun JsonObject.booleanOrNull(
        vararg keys: String
    ): Boolean? {
        for (key in keys) {
            val value = get(key) ?: continue

            try {
                if (value.isJsonNull) continue

                if (value.isJsonPrimitive) {
                    when (value.asString.lowercase()) {
                        "true", "1", "yes" -> return true
                        "false", "0", "no" -> return false
                    }
                }
            } catch (_: Exception) {
            }
        }
        return null
    }
}
// ============================================
// GOL PUSULA - EKSİK MODEL SINIFLARI
// ============================================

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

data class UserAccount(
    val id: String = "",
    val email: String = "",
    val name: String = "",
    val profile: UserProfile? = null,
    val membership: Membership? = null
)
