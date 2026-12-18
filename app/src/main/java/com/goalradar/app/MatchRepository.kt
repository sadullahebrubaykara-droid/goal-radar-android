
package com.goalradar.app

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * Maç verilerini API'den alır ve Models.kt yapılarına dönüştürür.
 * Eksik veriler için tahmin veya istatistik uydurmaz.
 */

data class RepositoryResult<T>(
    val success: Boolean,
    val data: T? = null,
    val message: String? = null
)

class MatchRepository(
    private val api: ApiService = ApiClient.service
) {

    // --------------------------------------------------
    // 1. BUGÜNÜN MAÇLARI
    // --------------------------------------------------

    suspend fun loadTodayMatches(): RepositoryResult<List<Match>> {
        return try {
            val response = api.getTodayMatches()

            if (!response.isSuccessful) {
                return RepositoryResult(
                    success = false,
                    message = "Maç sunucusu HTTP ${response.code()} yanıtı verdi."
                )
            }

            val body = response.body()
                ?: return RepositoryResult(
                    false,
                    message = "Sunucudan boş yanıt geldi."
                )

            val array = findMatchArray(body)
            val matches = parseMatches(array)

            RepositoryResult(
                success = true,
                data = matches.sortedWith(
                    compareByDescending<Match> { it.isLive }
                        .thenBy { it.kickoff ?: "" }
                ),
                message = "${matches.size} maç alındı."
            )
        } catch (e: Exception) {
            RepositoryResult(
                success = false,
                message = e.message ?: "Maçlar yüklenemedi."
            )
        }
    }

    // --------------------------------------------------
    // 2. CANLI MAÇLAR
    // --------------------------------------------------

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
                success = true,
                data = matches,
                message = "${matches.size} canlı maç bulundu."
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
            success = true,
            data = live,
            message = "${live.size} canlı maç bulundu."
        )
    }

    // --------------------------------------------------
    // 3. MAÇ DETAYI
    // --------------------------------------------------

    suspend fun loadMatchDetail(
        matchId: String
    ): RepositoryResult<Match> {
        return try {
            val response = api.getMatchDetail(matchId)

            if (!response.isSuccessful) {
                return RepositoryResult(
                    false,
                    message = "Maç detayı alınamadı: HTTP ${response.code()}"
                )
            }

            val body = response.body()
                ?: return RepositoryResult(
                    false,
                    message = "Maç detayı boş."
                )

            val item = findMatchObject(body)
                ?: body

            RepositoryResult(
                success = true,
                data = parseMatch(item)
            )
        } catch (e: Exception) {
            RepositoryResult(
                false,
                message = e.message ?: "Maç detayı yüklenemedi."
            )
        }
    }

    // --------------------------------------------------
    // 4. ANALİZLER
    // --------------------------------------------------

    suspend fun loadAnalyses():
        RepositoryResult<List<AnalysisResponse>> {

        return try {
            val response = api.getAnalyses()

            if (!response.isSuccessful) {
                return RepositoryResult(
                    false,
                    message = "Analiz alınamadı: HTTP ${response.code()}"
                )
            }

            val body = response.body()
                ?: return RepositoryResult(
                    false,
                    message = "Analiz yanıtı boş."
                )

            val array = findMatchArray(body)
            val analyses = mutableListOf<AnalysisResponse>()

            for (i in 0 until array.size()) {
                val item = array.get(i).objectOrNull() ?: continue
                analyses.add(parseAnalysis(item))
            }

            RepositoryResult(
                success = true,
                data = analyses
            )
        } catch (e: Exception) {
            RepositoryResult(
                false,
                message = e.message ?: "Analizler yüklenemedi."
            )
        }
    }

    // --------------------------------------------------
    // 5. TEK MAÇ ANALİZİ
    // --------------------------------------------------

    suspend fun loadMatchAnalysis(
        matchId: String
    ): RepositoryResult<AnalysisResponse> {
        return try {
            val response = api.getMatchAnalysis(matchId)

            if (!response.isSuccessful) {
                return RepositoryResult(
                    false,
                    message = "Maç analizi alınamadı: HTTP ${response.code()}"
                )
            }

            val body = response.body()
                ?: return RepositoryResult(
                    false,
                    message = "Analiz yanıtı boş."
                )

            val item = body.objectValue(
                "analysis",
                "data"
            ) ?: body

            RepositoryResult(
                success = true,
                data = parseAnalysis(item, matchId)
            )
        } catch (e: Exception) {
            RepositoryResult(
                false,
                message = e.message ?: "Maç analizi yüklenemedi."
            )
        }
    }

    // --------------------------------------------------
    // 6. MAÇLARI MODELE DÖNÜŞTÜRME
    // --------------------------------------------------

    private fun parseMatches(array: JsonArray): List<Match> {
        val result = mutableListOf<Match>()

        for (i in 0 until array.size()) {
            val item = array.get(i).objectOrNull() ?: continue
            result.add(parseMatch(item))
        }

        // Finished fixtures must remain available for the daily Results tab.
        // Screens decide whether to show live, upcoming, or today's completed matches.
        return result
    }

    private fun parseMatch(item: JsonObject): Match {
        val homeObject = item.objectValue("home", "homeTeam")
        val awayObject = item.objectValue("away", "awayTeam")
        val leagueObject = item.objectValue("league")
        val countryObject = item.objectValue("country")

        val homeName = item.stringValue(
            "home",
            "home_name",
            "homeTeamName"
        ).ifBlank {
            homeObject?.stringValue("name") ?: ""
        }

        val awayName = item.stringValue(
            "away",
            "away_name",
            "awayTeamName"
        ).ifBlank {
            awayObject?.stringValue("name") ?: ""
        }

        val statusText = item.stringValue(
            "status",
            "short_status",
            "state"
        )

        val status = parseStatus(statusText)
        val live = item.booleanValue("live", "isLive") ||
            status in listOf(
                MatchStatus.LIVE,
                MatchStatus.FIRST_HALF,
                MatchStatus.HALF_TIME,
                MatchStatus.SECOND_HALF,
                MatchStatus.EXTRA_TIME,
                MatchStatus.PENALTIES
            )

        val finished = item.booleanValue("finished", "isFinished") ||
            status == MatchStatus.FINISHED

        val scoreObject = item.objectValue("score", "scores")

        val homeScore = item.intValue(
            "home_score",
            "homeScore"
        ) ?: scoreObject?.intValue("home", "home_score")

        val awayScore = item.intValue(
            "away_score",
            "awayScore"
        ) ?: scoreObject?.intValue("away", "away_score")

        val leagueName = item.stringValue(
            "league_name",
            "competition",
            "league"
        ).ifBlank {
            leagueObject?.stringValue("name") ?: ""
        }

        val countryName = item.stringValue(
            "country_name"
        ).ifBlank {
            countryObject?.stringValue("name") ?: ""
        }

        val minute = item.intValue(
            "minute",
            "elapsed"
        )

        val addedTime = item.intValue(
            "added_time",
            "addedTime",
            "addedMinute",
            "added_minute"
        )

        val statisticsObject = item.objectValue(
            "statistics",
            "stats"
        )

        val firstHalf = parseFirstHalf(item)
        val remaining = parseRemaining(item)

        return Match(
            id = item.stringValue("id", "fixture_id", "match_id"),
            homeTeam = Team(
                id = homeObject?.stringValue("id") ?: "",
                name = homeName.ifBlank { "Ev sahibi" },
                logo = homeObject?.stringValue("logo")
                ?: item.stringValue("homeImage", "home_image").ifBlank { null },
                country = countryName,
                countryCode = countryObject?.stringValue("code")
            ),
            awayTeam = Team(
                id = awayObject?.stringValue("id") ?: "",
                name = awayName.ifBlank { "Deplasman" },
                logo = awayObject?.stringValue("logo")
                ?: item.stringValue("awayImage", "away_image").ifBlank { null },
                country = countryName,
                countryCode = countryObject?.stringValue("code")
            ),
            league = League(
                id = leagueObject?.stringValue("id") ?: "",
                name = leagueName.ifBlank { "Lig bilgisi yok" },
                country = countryName,
                countryCode = countryObject?.stringValue("code"),
                season = leagueObject?.stringValue("season"),
                logo = leagueObject?.stringValue("logo")
            ),
            score = MatchScore(
                home = homeScore,
                away = awayScore
            ),
            status = status,
            minute = minute,
            addedTime = addedTime,
            kickoff = item.stringValue(
                "kickoff",
                "date",
                "starting_at",
                "match_date"
            ).ifBlank { null },
            isLive = live && !finished,
            isFinished = finished,
            statistics = statisticsObject?.let {
                parseStatistics(it)
            },
            firstHalfPrediction = firstHalf,
            remainingMatchPrediction = remaining,
            updatedAt = item.stringValue(
                "updated_at",
                "updatedAt"
            ).ifBlank { null }
        )
    }

    // --------------------------------------------------
    // 7. İLK YARI TAHMİNİ
    // --------------------------------------------------

    private fun parseFirstHalf(
        item: JsonObject
    ): FirstHalfPrediction? {
        val analysis = item.objectValue("analysis")
        val predictionObject =
            item.objectValue(
                "first_half",
                "firstHalf",
                "first_half_prediction",
                "first_half_goal",
                "firstHalfPrediction"
            ) ?: analysis?.objectValue(
                "first_half",
                "firstHalf",
                "first_half_prediction",
                "firstHalfPrediction"
            ) ?: return null

        return FirstHalfPrediction(
            prediction = parsePrediction(
                predictionObject,
                item.stringValue("id", "match_id", "matchId")
            ),
            period = "FIRST_HALF",
            remainingMinutes = predictionObject.intValue(
                "remaining_minutes",
                "remainingMinutes"
            ),
            goalOccurred = predictionObject.booleanOrNull(
                "goal_occurred",
                "goalOccurred"
            )
        )
    }

    // --------------------------------------------------
    // 8. KALAN MAÇ TAHMİNİ
    // --------------------------------------------------

    private fun parseRemaining(
        item: JsonObject
    ): RemainingMatchPrediction? {
        val analysis = item.objectValue("analysis")

        val predictionObject =
            item.objectValue(
                "remaining",
                "remaining_match",
                "remaining_prediction",
                "remaining_goal",
                "match_remaining",
                "remainingMatchPrediction"
            ) ?: analysis?.objectValue(
                "remaining",
                "remaining_match",
                "remaining_prediction",
                "remaining_goal",
                "remainingMatch",
                "remainingMatchPrediction"
            ) ?: return null

        return RemainingMatchPrediction(
            prediction = parsePrediction(
                predictionObject,
                item.stringValue("id", "match_id")
            ),
            period = "REMAINING_MATCH",
            remainingMinutes = predictionObject.intValue(
                "remaining_minutes",
                "remainingMinutes"
            ),
            goalOccurred = predictionObject.booleanOrNull(
                "goal_occurred",
                "goalOccurred"
            )
        )
    }

    // --------------------------------------------------
    // 9. TAHMİN YÜZDELERİ
    // --------------------------------------------------

    private fun parsePrediction(
        item: JsonObject,
        matchId: String
    ): Prediction {
        val rawYes = item.doubleValue(
            "yes",
            "olur",
            "yes_percentage",
            "yesPercentage",
            "probability",
            "percentage"
        )

        val rawNo = item.doubleValue(
            "no",
            "olmaz",
            "no_percentage",
            "noPercentage"
        )

        val yes = rawYes?.let { normalizePercentage(it) }
        val no = rawNo?.let { normalizePercentage(it) }

        return Prediction(
            id = item.stringValue("id", "prediction_id"),
            matchId = matchId,
            yesPercentage = yes,
            noPercentage = no,
            calculatedAt = item.stringValue(
                "calculated_at",
                "calculatedAt"
            ).ifBlank { null },
            modelVersion = item.stringValue(
                "model_version",
                "modelVersion"
            ).ifBlank { null },
            source = item.stringValue("source").ifBlank { null },
            isAvailable = yes != null && no != null
        )
    }

    private fun normalizePercentage(value: Double): Double? {
        if (!value.isFinite()) return null

        val normalized = if (value in 0.0..1.0) {
            value * 100.0
        } else {
            value
        }

        return normalized.takeIf { it in 0.0..100.0 }
    }

    // --------------------------------------------------
    // 10. İSTATİSTİKLER
    // --------------------------------------------------

    private fun parseStatistics(
        item: JsonObject
    ): MatchStatistics {
        return MatchStatistics(
            homePossession = item.doubleValue(
                "home_possession",
                "homePossession"
            ),
            awayPossession = item.doubleValue(
                "away_possession",
                "awayPossession"
            ),
            homeShots = item.intValue("home_shots", "homeShots"),
            awayShots = item.intValue("away_shots", "awayShots"),
            homeShotsOnTarget = item.intValue(
                "home_shots_on_target",
                "homeShotsOnTarget"
            ),
            awayShotsOnTarget = item.intValue(
                "away_shots_on_target",
                "awayShotsOnTarget"
            ),
            homeCorners = item.intValue("home_corners", "homeCorners"),
            awayCorners = item.intValue("away_corners", "awayCorners"),
            homeDangerousAttacks = item.intValue(
                "home_dangerous_attacks",
                "homeDangerousAttacks"
            ),
            awayDangerousAttacks = item.intValue(
                "away_dangerous_attacks",
                "awayDangerousAttacks"
            ),
            homeAttacks = item.intValue("home_attacks", "homeAttacks"),
            awayAttacks = item.intValue("away_attacks", "awayAttacks"),
            homeYellowCards = item.intValue(
                "home_yellow_cards",
                "homeYellowCards"
            ),
            awayYellowCards = item.intValue(
                "away_yellow_cards",
                "awayYellowCards"
            ),
            homeRedCards = item.intValue(
                "home_red_cards",
                "homeRedCards"
            ),
            awayRedCards = item.intValue(
                "away_red_cards",
                "awayRedCards"
            ),
            updatedAt = item.stringValue(
                "updated_at",
                "updatedAt"
            ).ifBlank { null }
        )
    }

    // --------------------------------------------------
    // 11. ANALİZ YANITI
    // --------------------------------------------------

    private fun parseAnalysis(
        item: JsonObject,
        fallbackMatchId: String = ""
    ): AnalysisResponse {
        // /api/analysis returns each match with its prediction fields
        // nested under "analysis"; /api/analysis/{id} also returns
        // an outer wrapper. Support both response shapes.
        val payload = item.objectValue("analysis") ?: item

        return AnalysisResponse(
            success = item.booleanValue("success") ||
                payload.booleanValue("success") ||
                payload.has("firstHalf") ||
                payload.has("remainingMatch"),
            matchId = item.stringValue(
                "match_id",
                "matchId",
                "id"
            ).ifBlank {
                payload.stringValue("match_id", "matchId", "id")
                    .ifBlank { fallbackMatchId }
            },
            firstHalfPrediction = parseFirstHalf(payload),
            remainingMatchPrediction = parseRemaining(payload),
            statistics = payload.objectValue(
                "statistics",
                "stats"
            )?.let { parseStatistics(it) },
            calculatedAt = payload.stringValue(
                "calculated_at",
                "calculatedAt",
                "updatedAt",
                "updated_at"
            ).ifBlank { null },
            modelVersion = payload.stringValue(
                "model_version",
                "modelVersion"
            ).ifBlank { null },
            error = payload.stringValue("error").ifBlank { null }
        )
    }

    // --------------------------------------------------
    // 12. DURUM DÖNÜŞÜMÜ
    // --------------------------------------------------

    private fun parseStatus(value: String): MatchStatus {
        return when (value.uppercase()) {
            "NS", "NOT_STARTED", "SCHEDULED" ->
                MatchStatus.NOT_STARTED

            "LIVE", "IN_PLAY", "INPLAY" ->
                MatchStatus.LIVE

            "1H", "FIRST_HALF" ->
                MatchStatus.FIRST_HALF

            "HT", "HALF_TIME" ->
                MatchStatus.HALF_TIME

            "2H", "SECOND_HALF" ->
                MatchStatus.SECOND_HALF

            "ET", "EXTRA_TIME" ->
                MatchStatus.EXTRA_TIME

            "PEN", "PENALTIES" ->
                MatchStatus.PENALTIES

            "FT", "AET", "FINISHED", "ENDED" ->
                MatchStatus.FINISHED

            "PST", "POSTPONED" ->
                MatchStatus.POSTPONED

            "CANC", "CANCELLED" ->
                MatchStatus.CANCELLED

            else -> MatchStatus.UNKNOWN
        }
    }

    // --------------------------------------------------
    // 13. JSON YARDIMCI FONKSİYONLARI
    // --------------------------------------------------

    private fun findMatchArray(
        obj: JsonObject,
        depth: Int = 0
    ): JsonArray {
        if (depth > 4) return JsonArray()

        val keys = listOf(
            "matches",
            "data",
            "fixtures",
            "results"
        )

        for (key in keys) {
            val element = obj.get(key) ?: continue

            if (element.isJsonArray) {
                return element.asJsonArray
            }

            if (element.isJsonObject) {
                val nested = findMatchArray(
                    element.asJsonObject,
                    depth + 1
                )

                if (nested.size() > 0) return nested
            }
        }

        return JsonArray()
    }

    private fun findMatchObject(
        obj: JsonObject
    ): JsonObject? {
        return obj.objectValue(
            "match",
            "data",
            "fixture"
        )
    }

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

            return try {
                value.asString.takeIf {
                    it.isNotBlank() && it != "null"
                } ?: ""
            } catch (_: Exception) {
                ""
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
                    value.asString
                        .replace("%", "")
                        .toDoubleOrNull()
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
                    val raw = value.asString.lowercase()

                    when (raw) {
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
