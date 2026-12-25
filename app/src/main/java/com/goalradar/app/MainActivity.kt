
package com.goalradar.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.paint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SERVER_URL = "https://goal-radar-backend.onrender.com"

class MainActivity : ComponentActivity() {
    private val pendingNotificationMatchId = mutableStateOf<String?>(null)
    private val resumeTick = mutableIntStateOf(0)
    private val splashVisible = mutableStateOf(true)
    private val splashHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingNotificationMatchId.value =
            intent.getStringExtra(NotificationService.EXTRA_MATCH_ID)
        FcmTokenRegistrar.fetchAndRegister(this)
        // Keep splash timing owned by the Activity, not by the large app composition.
        splashHandler.postDelayed({ splashVisible.value = false }, 2200L)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = MaterialTheme.colorScheme.primary,
                    onPrimary = Color(0xFF06251B),
                    secondary = Color(0xFF6EE7B7),
                    onSecondary = Color(0xFF06251B),
                    background = MaterialTheme.colorScheme.background,
                    onBackground = MaterialTheme.colorScheme.onSurface,
                    surface = MaterialTheme.colorScheme.surface,
                    onSurface = MaterialTheme.colorScheme.onSurface,
                    surfaceVariant = Color(0xFF1A2922),
                    onSurfaceVariant = Color(0xFFB5C5BC),
                    outline = Color(0xFF40564A),
                    error = Color(0xFFEF5350)
                )
            ) {
                GoalPusulaApp(
                    splashVisible = splashVisible.value,
                    notificationMatchId = pendingNotificationMatchId.value,
                    resumeTick = resumeTick.intValue,
                    onNotificationHandled = { pendingNotificationMatchId.value = null }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue += 1
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingNotificationMatchId.value =
            intent.getStringExtra(NotificationService.EXTRA_MATCH_ID)
    }
}

data class MatchItem(
    val id: String,
    val home: String,
    val away: String,
    val league: String,
    val homeScore: String,
    val awayScore: String,
    val status: String,
    val minute: String,
    val addedMinute: String = "",
    val live: Boolean = false,
    val kickoff: String = "",
    val finishedAt: String = "",
    val country: String = "",
    val countryCode: String = "",
    val homeLogo: String = "",
    val awayLogo: String = ""
)

data class GoalPrediction(
    val yes: Double,
    val no: Double,
    val available: Boolean
)

object ProfileService {
    fun save(context: Context, name: String, email: String) {
        context.getSharedPreferences("goal_profile", Context.MODE_PRIVATE)
            .edit()
            .putString("name", name)
            .putString("email", email)
            .apply()
    }

    fun name(context: Context) =
        context.getSharedPreferences("goal_profile", Context.MODE_PRIVATE)
            .getString("name", "") ?: ""

    fun email(context: Context) =
        context.getSharedPreferences("goal_profile", Context.MODE_PRIVATE)
            .getString("email", "") ?: ""
}

object MembershipService {
    fun isPremium(context: Context): Boolean =
        context.getSharedPreferences("goal_membership", Context.MODE_PRIVATE)
            .getBoolean("premium", false)

    fun setVerifiedPremiumClaim(context: Context, enabled: Boolean) {
        context.getSharedPreferences("goal_membership", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("premium", enabled)
            .apply()
    }
}

object StatisticsService {
    fun percentage(correct: Int, total: Int): Int {
        if (total <= 0) return 0
        return ((correct.toDouble() / total.toDouble()) * 100).toInt()
    }
}

object PermissionManager {
    fun hasNotificationPermission(context: Context): Boolean {
        return Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "goal_predictions",
                "Gol Radarı Tahminleri",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
}

private object Backend {
    private val executor = Executors.newFixedThreadPool(3)

    fun get(path: String, callback: (JSONObject?) -> Unit) {
        executor.execute {
            var result: JSONObject? = null
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(SERVER_URL + path)
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    // Render free service can need extra time to wake after inactivity.
                    connectTimeout = 15000
                    // Keep a slow Render cold start from trapping the UI for a full minute.
                    // A successful response is cached for the next launch.
                    readTimeout = 30000
                    setRequestProperty("Accept", "application/json")
                }

                val statusCode = connection.responseCode
                val stream = if (statusCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }
                val body = stream?.bufferedReader()?.use { it.readText() }
                if (!body.isNullOrBlank()) {
                    result = try {
                        JSONObject(body)
                    } catch (_: Exception) {
                        JSONObject()
                            .put("success", false)
                            .put(
                                "error",
                                if (statusCode == 404) {
                                    "İstenen API endpoint bulunamadı (HTTP 404). Sunucu güncellemesi kontrol edilmeli."
                                } else {
                                    "Sunucu HTTP $statusCode döndürdü: " + body.take(240)
                                }
                            )
                    }
                }
            } catch (_: Exception) {
                result = null
            } finally {
                connection?.disconnect()
            }
            Handler(Looper.getMainLooper()).post { callback(result) }
        }
    }

    fun post(path: String, payload: JSONObject, callback: (JSONObject?) -> Unit) {
        executor.execute {
            var result: JSONObject? = null
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(SERVER_URL + path)
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 15000
                    doOutput = true
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                connection.outputStream.use {
                    it.write(payload.toString().toByteArray(Charsets.UTF_8))
                }
                val stream = if (connection.responseCode in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }
                val body = stream?.bufferedReader()?.use { it.readText() }
                if (!body.isNullOrBlank()) result = JSONObject(body)
            } catch (error: Exception) {
                result = JSONObject().put("success", false)
                    .put("error", error.localizedMessage ?: "Bağlantı hatası.")
            } finally {
                connection?.disconnect()
            }
            Handler(Looper.getMainLooper()).post { callback(result) }
        }
    }
}

private fun JSONObject.stringAny(vararg keys: String): String {
    for (key in keys) {
        val value = opt(key)
        if (value != null && value != JSONObject.NULL) {
            val text = value.toString()
            if (text.isNotBlank() && text != "null") return text
        }
    }
    return ""
}

 
private fun JSONObject.logoUrl(vararg keys: String): String {
    for (key in keys) {
        val value = opt(key) ?: continue
        if (value == JSONObject.NULL) continue
        if (value is JSONObject) {
            val nested = value.stringAny("url", "src", "href", "original", "imageUrl", "image_url")
            if (nested.startsWith("http", true)) return nested
        } else {
            val candidate = value.toString().trim()
            if (candidate.startsWith("http://", true) || candidate.startsWith("https://", true)) {
                return candidate
            }
        }
    }
    return ""
}

private fun teamLogo(item: JSONObject, team: JSONObject?, side: String): String {
    val nestedTeam = team?.optJSONObject("team")
    val keys = arrayOf("logo", "logoUrl", "logo_url", "image", "imageUrl", "image_url",
        "crest", "crestUrl", "crest_url", "badge", "team_logo", "teamLogo", "emblem")
    return team?.logoUrl(*keys).orEmpty().ifBlank {
        nestedTeam?.logoUrl(*keys).orEmpty()
    }.ifBlank {
        item.logoUrl("${side}Logo", "${side}_logo", "${side}LogoUrl",
            "${side}_logo_url", "${side}Image", "${side}_image",
            "${side}Crest", "${side}_crest")
    }
}

private fun JSONObject.matchArray(): JSONArray {
    val possible = listOf("matches", "data", "results", "fixtures")
    for (key in possible) {
        val value = opt(key)
        if (value is JSONArray) return value
        if (value is JSONObject) {
            val nested = value.optJSONArray("matches")
            if (nested != null) return nested
        }
    }
    return JSONArray()
}

private fun normalizedStatus(value: String): String =
    value.trim().lowercase(Locale.ROOT)
        .replace(Regex("[\\s-]+"), "_")
        .replace(Regex("_+"), "_")

private fun isHalfTimeStatus(value: String): Boolean {
    val status = normalizedStatus(value)
    return status in setOf(
        "ht", "half_time", "halftime", "half_time_break", "halftime_break",
        "half_time_ended", "first_half_ended", "end_of_first_half",
        "interval", "mid_game", "break", "break_time"
    ) || status.contains("half_time") && (
        status.contains("break") || status.contains("end") || status.contains("finished")
    ) || status.contains("halftime") && (
        status.contains("break") || status.contains("end") || status.contains("finished")
    )
}

private fun isFinishedStatus(value: String): Boolean =
    MatchStatusRules.isFinished(value)

private fun isLiveStatus(value: String): Boolean {
    val status = normalizedStatus(value)
    return status in setOf(
        "live", "started", "in_play", "inplay", "in_progress",
        "1h", "2h", "first_half", "second_half", "firsthalf",
        "secondhalf", "halftime", "half_time", "ht", "break", "interval", "mid_game",
        "et", "extra_time", "extra_time_first_half",
        "extra_time_second_half", "penalties", "penalty_shootout",
        "penalty"
    ) || status.contains("live") || status.contains("in_play")
}

private fun isScheduledStatus(value: String): Boolean =
    normalizedStatus(value) in setOf(
        "ns", "not_started", "scheduled", "fixture",
        "tbd", "to_be_determined", "upcoming"
    )

private fun activePredictionHalf(match: MatchItem, analysis: JSONObject?): Int {
    val status = normalizedStatus(match.status)
    if (isHalfTimeStatus(status)) return 0
    if (status in setOf("2h", "second_half", "secondhalf", "extra_time_second_half")) return 2
    if (status in setOf("1h", "first_half", "firsthalf", "extra_time_first_half")) return 1

    val backendHalf = analysis?.optInt("currentHalf", 0) ?: 0
    if (backendHalf == 1 || backendHalf == 2) return backendHalf

    val minute = Regex("\\d+").find(match.minute)?.value?.toIntOrNull() ?: 0
    return when {
        minute >= 46 -> 2
        match.live || isLiveStatus(match.status) -> 1
        else -> 0
    }
}

private fun hasAvailableGoalMarkets(analysis: JSONObject?, half: Int): Boolean {
    if (analysis == null || half !in 1..2) return false
    val nested = analysis.optJSONObject("analysis") ?: analysis
    val period = if (half == 1) {
        nested.optJSONObject("firstHalf") ?: nested.optJSONObject("first_half")
    } else {
        nested.optJSONObject("secondHalf") ?: nested.optJSONObject("second_half")
    } ?: return false

    // A match only enters a prediction tab when the core total-goal
    // OLUR/OLMAZ market is genuinely available with valid complementary values.
    val total = period.optJSONObject("total") ?: return false
    if (!total.optBoolean("available", false)) return false
    val olur = total.optDouble("olur", Double.NaN)
    val olmaz = total.optDouble("olmaz", Double.NaN)
    return olur.isFinite() && olmaz.isFinite() &&
        olur in 0.0..100.0 && olmaz in 0.0..100.0 &&
        kotlin.math.abs((olur + olmaz) - 100.0) <= 1.1
}

private fun matchStatusPriority(match: MatchItem): Int = when {
    isFinishedStatus(match.status) -> 3
    match.live || isLiveStatus(match.status) -> 2
    isUpcomingMatch(match) -> 1
    else -> 0
}

private fun kickoffTimeMillis(value: String): Long? {
    if (value.isBlank()) return null
    val normalized = value.replace(
        Regex("\\.\\d+(?=Z|[+-]\\d{2}:?\\d{2}$)"),
        ""
    )
    return try {
        SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            Locale.US
        ).parse(normalized)?.time
    } catch (_: Exception) {
        null
    }
}

private fun isUpcomingMatch(match: MatchItem): Boolean {
    if (match.live || isLiveStatus(match.status) || isFinishedStatus(match.status)) return false
    val kickoff = kickoffTimeMillis(match.kickoff)
    if (kickoff != null) return kickoff >= System.currentTimeMillis()
    return isScheduledStatus(match.status) ||
        normalizedStatus(match.status) in setOf("pending", "notstarted", "not_yet_started", "created")
}

private fun isFinishedToday(match: MatchItem): Boolean =
    MatchFeedRules.isFinishedToday(
        status = match.status,
        finishedAt = match.finishedAt,
        kickoff = match.kickoff
    )

private fun parseMatches(
    json: JSONObject?,
    forceLive: Boolean = false
): List<MatchItem> {
    if (json == null) return emptyList()
    val array = json.matchArray()
    val output = mutableListOf<MatchItem>()

    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        val homeObject = item.optJSONObject("homeTeam")
            ?: item.optJSONObject("home")
        val awayObject = item.optJSONObject("awayTeam")
            ?: item.optJSONObject("away")
        val score = item.optJSONObject("score")
        val leagueObject = item.optJSONObject("league")
        val competitionObject = item.optJSONObject("competition")
        val countryObject = item.optJSONObject("country")
            ?: leagueObject?.optJSONObject("country")
            ?: competitionObject?.optJSONObject("country")
        val countryName = countryObject?.stringAny("name", "title", "country_name")
            ?: item.stringAny("country_name", "countryName", "country")
            ?: leagueObject?.stringAny("country_name", "countryName")
            ?: competitionObject?.stringAny("country_name", "countryName")
            ?: ""
        val countryCode = countryObject?.stringAny(
            "code", "iso2", "iso", "alpha2", "countryCode", "country_code"
        )
            ?: item.stringAny(
                "country_code", "countryCode", "country_code_iso2",
                "country_iso2", "country_iso", "iso2"
            )
            ?: leagueObject?.stringAny(
                "country_code", "countryCode", "country_iso2", "code"
            )
            ?: competitionObject?.stringAny(
                "country_code", "countryCode", "country_iso2", "code"
            )
            ?: ""

        val home = homeObject?.stringAny("name", "team", "title")
            ?: item.stringAny("home", "homeTeamName", "home_name")
        val away = awayObject?.stringAny("name", "team", "title")
            ?: item.stringAny("away", "awayTeamName", "away_name")

        if (home.isBlank() || away.isBlank()) continue

        val homeScore = score?.stringAny("home", "homeScore")
            ?: item.stringAny("homeScore", "home_score")
        val awayScore = score?.stringAny("away", "awayScore")
            ?: item.stringAny("awayScore", "away_score")

        output.add(
            MatchItem(
                id = item.stringAny("id", "matchId", "fixtureId").ifBlank { "$i" },
                home = home,
                away = away,
                league = leagueObject?.stringAny("name", "title", "league_name")
                    ?: item.stringAny(
                        "league", "leagueName", "league_name",
                        "competition", "competition_name"
                    ),
                homeScore = homeScore,
                awayScore = awayScore,
                status = item.stringAny("status", "state"),
                minute = item.stringAny("minute", "elapsed", "time")
                    .ifBlank {
                        item.optJSONObject("clock")?.stringAny("minute", "elapsed", "time") ?: ""
                    },
                addedMinute = item.stringAny("addedMinute", "added_minute")
                    .ifBlank {
                        item.optJSONObject("clock")?.stringAny("added", "addedMinute", "added_minute") ?: ""
                    },
                live = forceLive || item.optBoolean("live", false) || isLiveStatus(item.stringAny("status", "state")),
                kickoff = item.stringAny("kickoff", "time_utc", "start_time", "date", "datetime"),
                finishedAt = item.stringAny("finishedAt", "finished_at"),
                country = countryName,
                countryCode = countryCode,
                homeLogo = teamLogo(item, homeObject, "home"),
                awayLogo = teamLogo(item, awayObject, "away")
            )
        )
    }
    return output
}

private fun matchDateKey(match: MatchItem): String {
    val millis = kickoffTimeMillis(match.kickoff) ?: return ""
    return SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(java.util.Date(millis))
}

private fun bulletinDateLabel(key: String): String {
    if (key == "__undated__") return "Tarih bekleniyor"
    if (key.isBlank()) return "Tarih yok"
    val date = try {
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(key)
    } catch (_: Exception) { null } ?: return key
    val today = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(java.util.Date())
    val tomorrow = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(
        java.util.Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L)
    )
    if (key == today) return "Bugün"
    if (key == tomorrow) return "Yarın"
    return SimpleDateFormat("EEE, d MMM", Locale.forLanguageTag("tr-TR"))
        .format(date).replaceFirstChar { it.uppercase(Locale.forLanguageTag("tr-TR")) }
}

private fun formatKickoff(value: String): String {
    if (value.isBlank()) return ""
    return try {
        val normalized = value.replace(
            Regex("\\.\\d+(?=Z|[+-]\\d{2}:?\\d{2}$)"),
            ""
        )
        val parser = SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            Locale.getDefault()
        )
        val date = parser.parse(normalized) ?: return value
        SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(date)
    } catch (_: Exception) {
        value
    }
}

private fun countryCodeFromLeague(league: String): String {
    val name = league.trim().lowercase(Locale.forLanguageTag("tr-TR"))
        .replace('ı', 'i').replace('ü', 'u').replace('ö', 'o')
        .replace('ş', 's').replace('ç', 'c').replace('ğ', 'g')
    return when {
        name.contains("super lig") || name.contains("1. lig") ||
            name.contains("2. lig") || name.contains("3. lig") ||
            name.contains("turkiye kupasi") || name.contains("tff") -> "TR"
        name.contains("premier league") || name.contains("championship") ||
            name.contains("league one") || name.contains("league two") ||
            name.contains("fa cup") || name.contains("efl cup") -> "GB"
        name.contains("bundesliga") || name.contains("3. liga") ||
            name.contains("dfb pokal") -> "DE"
        name.contains("la liga") || name.contains("segunda") ||
            name.contains("copa del rey") -> "ES"
        name.contains("serie a") || name.contains("serie b") ||
            name.contains("coppa italia") -> "IT"
        name.contains("ligue 1") || name.contains("ligue 2") ||
            name.contains("coupe de france") -> "FR"
        name.contains("eredivisie") || name.contains("eerste divisie") ||
            name.contains("knvb") -> "NL"
        name.contains("primeira liga") || name.contains("liga portugal") -> "PT"
        name.contains("pro league") || name.contains("jupiler") -> "BE"
        name.contains("brasileirao") || name.contains("serie a brazil") -> "BR"
        name.contains("primera division argentina") || name.contains("liga profesional") -> "AR"
        name.contains("saudi pro league") -> "SA"
        name.contains("major league soccer") || name == "mls" -> "US"
        name.contains("scottish premiership") -> "GB"
        name.contains("super league greece") || name.contains("super league 1") -> "GR"
        name.contains("super league switzerland") -> "CH"
        name.contains("austrian bundesliga") -> "AT"
        name.contains("ekstraklasa") -> "PL"
        name.contains("premier league ukraine") -> "UA"
        name.contains("j1 league") -> "JP"
        name.contains("k league") -> "KR"
        name.contains("a-league") -> "AU"
        name.contains("liga mx") -> "MX"
        name.contains("egyptian premier league") -> "EG"
        name.contains("botola") -> "MA"
        else -> ""
    }
}

private fun countryFlag(
    code: String,
    country: String = "",
    league: String = ""
): String {
    val aliases = mapOf(
        "TURKEY" to "TR", "TÜRKİYE" to "TR", "ENGLAND" to "GB",
        "SCOTLAND" to "GB", "WALES" to "GB", "GERMANY" to "DE",
        "SPAIN" to "ES", "ITALY" to "IT", "FRANCE" to "FR",
        "NETHERLANDS" to "NL", "HOLLAND" to "NL", "PORTUGAL" to "PT",
        "BELGIUM" to "BE", "BRAZIL" to "BR", "ARGENTINA" to "AR",
        "USA" to "US", "UNITED STATES" to "US", "MEXICO" to "MX",
        "JAPAN" to "JP", "SOUTH KOREA" to "KR", "SAUDI ARABIA" to "SA",
        "UAE" to "AE", "UNITED ARAB EMIRATES" to "AE", "GREECE" to "GR",
        "SWITZERLAND" to "CH", "AUSTRIA" to "AT", "POLAND" to "PL",
        "UKRAINE" to "UA", "RUSSIA" to "RU", "DENMARK" to "DK",
        "SWEDEN" to "SE", "NORWAY" to "NO", "CROATIA" to "HR",
        "SERBIA" to "RS", "CZECH REPUBLIC" to "CZ", "CZECHIA" to "CZ",
        "AUSTRALIA" to "AU", "CANADA" to "CA", "EGYPT" to "EG", "MOROCCO" to "MA"
    )
    val raw = code.trim().uppercase(Locale.ROOT)
    val normalized = if (raw.length == 2 && raw.all { it in 'A'..'Z' }) raw
        else aliases[country.trim().uppercase(Locale.ROOT)]
            ?: countryCodeFromLeague(league)
    if (normalized.length != 2) return "🌍"
    return normalized.map { character ->
        String(Character.toChars(0x1F1E6 + character.code - 'A'.code))
    }.joinToString("")
}

private fun matchTimeLabel(match: MatchItem): String {
    MatchStatusRules.nonFinishedTerminalLabel(match.status)?.let { return it }
    if (isFinishedStatus(match.status)) return "BİTTİ"
    if (isHalfTimeStatus(match.status)) {
        return "İLK YARI BİTTİ • DEVRE ARASI"
    }
    if (match.live || isLiveStatus(match.status)) {
        val minute = match.minute.takeIf { it.isNotBlank() } ?: "Dakika bekleniyor"
        val added = match.addedMinute.takeIf { it.isNotBlank() && it != "0" }
        return "CANLI • $minute" + (added?.let { "+$it" } ?: "")
    }
    if (isScheduledStatus(match.status)) {
        val time = formatKickoff(match.kickoff)
        return if (time.isBlank()) "Yaklaşan Maç" else "Yaklaşan Maç • $time"
    }
    return match.status.ifBlank { "Durum bekleniyor" }
}

private enum class Page(val label: String) {
    MATCHES("Maçlar"),
    FOLLOWED("Takip Ettiklerim"),
    STATISTICS("İstatistik"),
    HISTORY("Geçmiş"),
    HELP("Yardım"),
    PROFILE("Profil"),
    SETTINGS("Ayarlar"),
    DETAIL("Maç Detayı"),
    AI("Sohbet"),
    PREMIUM("Premium"),
    LOGIN("Giriş / Kayıt"),
    LEGAL("Yasal Bilgilendirme")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalPusulaApp(
    splashVisible: Boolean = false,
    notificationMatchId: String? = null,
    resumeTick: Int = 0,
    onNotificationHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val appScope = rememberCoroutineScope()
    var page by remember { mutableStateOf(Page.MATCHES) }
    var pageStack by remember { mutableStateOf(listOf(Page.MATCHES)) }
    var matchFilter by remember { mutableStateOf("Bülten") }

    fun navigateTo(next: Page) {
        if (page == next) return
        val existing = pageStack.indexOf(next)
        pageStack = if (existing >= 0) pageStack.take(existing + 1) else pageStack + next
        page = next
    }

    fun navigateBack() {
        if (pageStack.size > 1) {
            pageStack = pageStack.dropLast(1)
            page = pageStack.last()
        }
    }
    // Start with an empty in-memory list. Reading and parsing a potentially large
    // cached fixture payload here would run inside composition on the main thread.
    var matches by remember { mutableStateOf<List<MatchItem>>(emptyList()) }
    var followedMatchIds by remember {
        mutableStateOf(context.getSharedPreferences("goal_followed_matches", Context.MODE_PRIVATE)
            .getStringSet("ids", emptySet())?.toSet() ?: emptySet())
    }
    var followNotice by remember { mutableStateOf("") }
    LaunchedEffect(followNotice) {
        if (followNotice.isNotBlank()) {
            delay(4500)
            followNotice = ""
        }
    }
    var selectedMatch by remember { mutableStateOf<MatchItem?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var analysis by remember { mutableStateOf<JSONObject?>(null) }
    var liveAnalyses by remember { mutableStateOf<Map<String, JSONObject>>(emptyMap()) }
    // Keep the match list scroll position while opening and leaving match details.
    val matchListState = rememberLazyListState()
    var matchDetails by remember { mutableStateOf<JSONObject?>(null) }
    var history by remember { mutableStateOf<JSONObject?>(null) }

    // Android geri tuşu, önceki uygulama modülüne döner.
    BackHandler(enabled = pageStack.size > 1) { navigateBack() }

    var name by remember {
        mutableStateOf(FirebaseAccountService.currentName().ifBlank { ProfileService.name(context) })
    }
    var email by remember {
        mutableStateOf(FirebaseAccountService.currentEmail().orEmpty().ifBlank { ProfileService.email(context) })
    }

    var premiumAccess by remember { mutableStateOf(MembershipService.isPremium(context)) }
    LaunchedEffect(email) {
        val accountEmail = email.trim()
        premiumAccess = false
        MembershipService.setVerifiedPremiumClaim(context, false)
        if (accountEmail.isNotBlank() && FirebaseAccountService.isSignedIn()) {
            FirebaseAccountService.refreshPremiumClaim { granted ->
                if (FirebaseAccountService.currentEmail().equals(accountEmail, ignoreCase = true)) {
                    MembershipService.setVerifiedPremiumClaim(context, granted)
                    premiumAccess = granted
                }
            }
        }
    }
    var authMessage by remember { mutableStateOf("") }
    var authLoading by remember { mutableStateOf(false) }
    var supportSubmitting by remember { mutableStateOf(false) }
    var supportMessage by remember { mutableStateOf("") }
    var notificationEnabled by remember {
        mutableStateOf(
            context.getSharedPreferences("goal_pusula_settings", Context.MODE_PRIVATE)
                .getBoolean("notifications_enabled", true)
        )
    }
    val notificationPrefs = remember {
        context.getSharedPreferences("goal_pusula_settings", Context.MODE_PRIVATE)
    }
    var notificationGoals by remember { mutableStateOf(notificationPrefs.getBoolean("notifications_goals", true)) }
    var notificationMatchUpdates by remember { mutableStateOf(notificationPrefs.getBoolean("notifications_match_updates", true)) }
    var notificationMatchStart by remember { mutableStateOf(notificationPrefs.getBoolean("notifications_match_start", true)) }
    var notificationMatchFinished by remember { mutableStateOf(notificationPrefs.getBoolean("notifications_match_finished", true)) }
    var notificationRedCards by remember { mutableStateOf(notificationPrefs.getBoolean("notifications_red_cards", true)) }
    var darkMode by remember {
        mutableStateOf(
            context.getSharedPreferences("goal_pusula_settings", Context.MODE_PRIVATE)
                .getBoolean("dark_mode_enabled", true)
        )
    }
    var showCalibrationDetails by remember {
        mutableStateOf(
            context.getSharedPreferences("goal_pusula_settings", Context.MODE_PRIVATE)
                .getBoolean("calibration_details_enabled", true)
        )
    }
    var legalAccepted by remember {
        mutableStateOf(context.getSharedPreferences("goal_pusula_legal", Context.MODE_PRIVATE)
            .getBoolean("disclaimer_accepted_v1", false))
    }
    var olurOlmazGuideSeen by remember {
        mutableStateOf(
            context.getSharedPreferences("goal_pusula_legal", Context.MODE_PRIVATE)
                .getBoolean("olur_olmaz_guide_seen_v1", false)
        )
    }

    var matchesRequestInFlight by remember { mutableStateOf(false) }

    fun toggleFollow(match: MatchItem) {
        val updated = followedMatchIds.toMutableSet()
        val nowFollowing = if (match.id in updated) { updated.remove(match.id); false }
            else { updated.add(match.id); true }
        followedMatchIds = updated
        context.getSharedPreferences("goal_followed_matches", Context.MODE_PRIVATE)
            .edit().putStringSet("ids", updated.toSet()).apply()
        followNotice = if (nowFollowing) "🧭 ${match.home} - ${match.away} takibe alındı." else "Takip kaldırıldı: ${match.home} - ${match.away}"
        if (nowFollowing) {
            NotificationService(context).showPrediction(
                title = "Maç takibe alındı",
                message = "${match.home} - ${match.away} maçındaki gelişmeler bildirilecek.",
                notificationId = match.id.hashCode(), matchId = match.id,
                notificationType = "follow_started"
            )
        }
    }

    fun loadMatches() {
        // Avoid overlapping refreshes when resume, manual refresh and polling coincide.
        if (matchesRequestInFlight) return
        matchesRequestInFlight = true
        loading = matches.isEmpty()
        error = ""

        // The daily endpoint already contains live, scheduled and completed fixtures.
        // One request avoids two competing lists and reduces UI/network churn.
        Backend.get("/api/matches/today?tz=Europe%2FIstanbul") { response ->
            appScope.launch {
                val previousMatches = matches
                val merged = try {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val parsed = parseMatches(response)

            // Providers may change fixture IDs, shift kickoff timestamps by timezone,
            // or briefly label an already-live match as scheduled. Match identity is
            // therefore based primarily on the two teams, with kickoff used only as
            // a broad guard against confusing separate fixtures.
            fun teamKey(value: String): String = value.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("[^\\p{L}\\p{N}]"), "")

            fun sameFixture(a: MatchItem, b: MatchItem): Boolean {
                val aTeams = listOf(teamKey(a.home), teamKey(a.away)).sorted()
                val bTeams = listOf(teamKey(b.home), teamKey(b.away)).sorted()
                if (aTeams.any { it.isBlank() } || aTeams != bTeams) return false
                val aKickoff = kickoffTimeMillis(a.kickoff)
                val bKickoff = kickoffTimeMillis(b.kickoff)
                // A missing kickoff is common in partial live snapshots. Team pair
                // still identifies the already-known live fixture in that case.
                return aKickoff == null || bKickoff == null ||
                    kotlin.math.abs(aKickoff - bKickoff) <= 18 * 60 * 60 * 1000L
            }

            fun mergeFixture(previous: MatchItem, incoming: MatchItem): MatchItem {
                val previousLive = previous.live || isLiveStatus(previous.status)
                val incomingLive = incoming.live || isLiveStatus(incoming.status)
                val incomingFinished = isFinishedStatus(incoming.status)
                // A scheduled/unknown snapshot must never downgrade a fixture that
                // this device has already observed live. A fresh live snapshot still
                // wins so its score and minute continue advancing.
                val keepLiveState = previousLive && !incomingFinished && !incomingLive
                val preferred = if (keepLiveState ||
                    matchStatusPriority(previous) > matchStatusPriority(incoming)
                ) previous else incoming
                val other = if (preferred === previous) incoming else previous
                return preferred.copy(
                    id = previous.id, // stable LazyColumn key and follow-subscription ID
                    homeScore = incoming.homeScore.ifBlank { previous.homeScore.ifBlank { preferred.homeScore } },
                    awayScore = incoming.awayScore.ifBlank { previous.awayScore.ifBlank { preferred.awayScore } },
                    status = if (keepLiveState) previous.status else preferred.status.ifBlank { other.status },
                    minute = if (incomingLive && incoming.minute.isNotBlank()) incoming.minute
                        else if (keepLiveState) previous.minute else preferred.minute.ifBlank { other.minute },
                    addedMinute = incoming.addedMinute.ifBlank { previous.addedMinute.ifBlank { preferred.addedMinute } },
                    live = if (keepLiveState) true else preferred.live || isLiveStatus(preferred.status),
                    kickoff = preferred.kickoff.ifBlank { other.kickoff },
                    finishedAt = preferred.finishedAt.ifBlank { other.finishedAt },
                    homeLogo = preferred.homeLogo.ifBlank { other.homeLogo },
                    awayLogo = preferred.awayLogo.ifBlank { other.awayLogo },
                    country = preferred.country.ifBlank { other.country },
                    countryCode = preferred.countryCode.ifBlank { other.countryCode },
                    league = preferred.league.ifBlank { other.league }
                )
            }

            val mergedByFixture = mutableListOf<MatchItem>()
            for (candidate in parsed) {
                val existingIndex = mergedByFixture.indexOfFirst { existing ->
                    existing.id == candidate.id || sameFixture(existing, candidate)
                }
                if (existingIndex >= 0) {
                    mergedByFixture[existingIndex] =
                        mergeFixture(mergedByFixture[existingIndex], candidate)
                } else {
                    mergedByFixture.add(candidate)
                }
            }

            // Keep every previously visible live match if a refresh omits it.
            // Also collapse it into a newly returned record if its provider ID or
            // kickoff timestamp changed between refreshes.
            for (old in previousMatches.filter {
                (it.live || isLiveStatus(it.status)) && !isFinishedStatus(it.status)
            }) {
                val existingIndex = mergedByFixture.indexOfFirst { existing ->
                    existing.id == old.id || sameFixture(existing, old)
                }
                if (existingIndex >= 0) {
                    mergedByFixture[existingIndex] =
                        mergeFixture(old, mergedByFixture[existingIndex])
                } else {
                    mergedByFixture.add(old)
                }
            }

            mergedByFixture.sortedWith(
                compareBy<MatchItem> { kickoffTimeMillis(it.kickoff) ?: Long.MAX_VALUE }
                    .thenByDescending { it.live || isLiveStatus(it.status) }
                    .thenBy { it.league }
                    .thenBy { it.home }
            )
                    }
                } catch (processingError: Exception) {
                    matchesRequestInFlight = false
                    loading = false
                    error = "Maç verileri işlenemedi. Lütfen biraz sonra yeniden dene."
                    return@launch
                }

            // Compare only previously loaded fixtures to avoid false alerts on first load.
            if (notificationEnabled) {
                val previousById = previousMatches.associateBy { it.id }
                merged.filter { it.id in followedMatchIds }.forEach { updatedMatch ->
                    val previous = previousById[updatedMatch.id] ?: return@forEach
                    val oldScore = "${previous.homeScore}:${previous.awayScore}"
                    val newScore = "${updatedMatch.homeScore}:${updatedMatch.awayScore}"
                    if (oldScore != newScore && previous.homeScore.isNotBlank() &&
                        previous.awayScore.isNotBlank() && updatedMatch.homeScore.isNotBlank() &&
                        updatedMatch.awayScore.isNotBlank()) {
                        followNotice = "⚽ ${updatedMatch.home} - ${updatedMatch.away}: ${updatedMatch.homeScore}-${updatedMatch.awayScore}"
                        NotificationService(context).showPrediction(
                            title = "Takip ettiğin maçta gol!",
                            message = "${updatedMatch.home} ${updatedMatch.homeScore} - ${updatedMatch.awayScore} ${updatedMatch.away}",
                            notificationId = updatedMatch.id.hashCode(), matchId = updatedMatch.id,
                            notificationType = "follow_goal"
                        )
                    } else if (!isLiveStatus(previous.status) && isLiveStatus(updatedMatch.status)) {
                        NotificationService(context).showPrediction(
                            title = "Takip ettiğin maç başladı",
                            message = "${updatedMatch.home} - ${updatedMatch.away}",
                            notificationId = updatedMatch.id.hashCode() xor 0x51A7,
                            matchId = updatedMatch.id, notificationType = "follow_started_live"
                        )
                    } else if (!isFinishedStatus(previous.status) && isFinishedStatus(updatedMatch.status)) {
                        NotificationService(context).showPrediction(
                            title = "Takip ettiğin maç sona erdi",
                            message = "${updatedMatch.home} ${updatedMatch.homeScore} - ${updatedMatch.awayScore} ${updatedMatch.away}",
                            notificationId = updatedMatch.id.hashCode() xor 0x71A7,
                            matchId = updatedMatch.id, notificationType = "follow_finished"
                        )
                    }
                }
            }

            matchesRequestInFlight = false
            loading = false
            if (response != null && response.optBoolean("success", true) && merged.isNotEmpty()) {
                context.getSharedPreferences("goal_matches_cache", Context.MODE_PRIVATE)
                    .edit()
                    .putString("payload", response.toString())
                    .putLong("saved_at", System.currentTimeMillis())
                    .apply()
                matches = merged
                selectedMatch?.let { selected ->
                    merged.firstOrNull { it.id == selected.id }?.let { selectedMatch = it }
                }
                error = ""
            } else if (response == null) {
                error = "Sunucuya bağlanılamadı. Bağlantıyı kontrol edip tekrar deneyin."
            } else if (merged.isEmpty() && matches.isEmpty()) {
                error = "Sunucu cevap verdi ancak maç listesi boş. Biraz sonra tekrar deneyin."
            }
            }
        }
    }

    fun loadHistory() {
        Backend.get("/api/predictions/history?limit=500") { response ->
            val payload = response?.optJSONObject("data")
                ?: response?.optJSONObject("history")
                ?: response
            val prefs = context.getSharedPreferences("goal_history_cache", Context.MODE_PRIVATE)
            val cached = prefs.getString("history", null)
            val incomingRows = payload?.optJSONArray("matches")
                ?: payload?.optJSONArray("predictions")
            val cachedRows = try {
                cached?.let { JSONObject(it).optJSONArray("matches") }
            } catch (_: Exception) { null }

            if (payload != null && payload.optBoolean("success", true) &&
                incomingRows != null &&
                (incomingRows.length() > 0 || cachedRows == null || cachedRows.length() == 0)
            ) {
                history = payload
                prefs.edit().putString("history", payload.toString()).apply()
            } else if (cached != null) {
                history = try { JSONObject(cached) } catch (_: Exception) { payload }
            } else {
                history = payload
            }
        }
    }

    var analysisRequestMatchId by remember { mutableStateOf("") }
    var detailsRequestMatchId by remember { mutableStateOf("") }

    fun loadAnalysis(match: MatchItem) {
        if (selectedMatch?.id != match.id) return
        if (analysisRequestMatchId != match.id) analysis = null
        analysisRequestMatchId = match.id
        val id = URLEncoder.encode(match.id, "UTF-8")
        Backend.get("/api/analysis/$id") { response ->
            // Ignore late responses from a match the user has already left.
            if (selectedMatch?.id == match.id && analysisRequestMatchId == match.id) {
                analysis = response
            }
        }
    }

    // Fetch every live match analysis in one request instead of polling from each card.
    fun loadLiveAnalyses() {
        Backend.get("/api/analysis") { response ->
            appScope.launch {
                val updated = try {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        val rows = response?.optJSONArray("matches")
                        if (response?.optBoolean("success", false) != true || rows == null) {
                            null
                        } else {
                            buildMap<String, JSONObject> {
                                for (index in 0 until rows.length()) {
                                    val item = rows.optJSONObject(index) ?: continue
                                    val id = item.optString("id")
                                    if (id.isBlank()) continue
                                    val itemAnalysis = item.optJSONObject("analysis")
                                        ?: item.optJSONObject("data")
                                        ?: continue
                                    put(id, itemAnalysis)
                                }
                            }
                        }
                    }
                } catch (_: Exception) {
                    null
                }
                if (updated != null) liveAnalyses = updated
            }
        }
    }

    fun loadMatchDetails(match: MatchItem) {
        if (selectedMatch?.id != match.id) return
        // Keep the previous detail snapshot visible during a refresh. Clear it
        // only when switching fixtures, avoiding a blank/flickering detail page.
        if (detailsRequestMatchId != match.id) matchDetails = null
        detailsRequestMatchId = match.id
        val id = URLEncoder.encode(match.id, "UTF-8")
        Backend.get("/api/matches/$id/details") { response ->
            // A slower response for the previous fixture must not overwrite
            // the details of the currently selected match.
            if (selectedMatch?.id == match.id && detailsRequestMatchId == match.id) {
                matchDetails = response
            }
        }
    }

    LaunchedEffect(matches, notificationMatchId) {
        val requestedId = notificationMatchId
        if (!requestedId.isNullOrBlank()) {
            val target = matches.firstOrNull { it.id == requestedId }
            if (target != null) {
                selectedMatch = target
                navigateTo(Page.DETAIL)
                loadAnalysis(target)
                loadMatchDetails(target)
                onNotificationHandled()
            }
        }
    }

    LaunchedEffect(Unit) {
        // Restore cached fixtures on IO/Default so app startup and first navigation
        // remain responsive even when the saved JSON contains hundreds of matches.
        val cachedMatches = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val cache = context.getSharedPreferences("goal_matches_cache", Context.MODE_PRIVATE)
                val savedAt = cache.getLong("saved_at", 0L)
                val payload = cache.getString("payload", null)
                if (payload.isNullOrBlank() ||
                    System.currentTimeMillis() - savedAt > 12L * 60L * 60L * 1000L
                ) emptyList()
                else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    parseMatches(JSONObject(payload)).filterNot {
                        it.live || isLiveStatus(it.status)
                    }
                }
            }.getOrDefault(emptyList())
        }
        if (matches.isEmpty() && cachedMatches.isNotEmpty()) matches = cachedMatches
        PermissionManager.createChannel(context)
        loadMatches()
        loadHistory()
    }

    // Refresh automatically when returning from background.
    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) {
            loadMatches()
            loadHistory()
            if (page == Page.DETAIL) selectedMatch?.let {
                loadAnalysis(it)
                loadMatchDetails(it)
            }
        }
    }

    val hasLiveMatches = matches.any { match ->
        val status = match.status.lowercase().replace('-', '_').replace(' ', '_')
        match.live || status in listOf("live", "started", "in_play", "inplay", "in_progress", "1h", "2h", "first_half", "second_half", "firsthalf", "secondhalf", "halftime", "half_time", "ht", "break") ||
            status.contains("live") || status.contains("in_play")
    }

    LaunchedEffect(hasLiveMatches, page, selectedMatch?.id) {
        if (hasLiveMatches) loadLiveAnalyses() else liveAnalyses = emptyMap()
        while (true) {
            delay(if (hasLiveMatches) 30_000L else 300_000L)
            loadMatches()
            if (hasLiveMatches) loadLiveAnalyses()
            if (page == Page.DETAIL) {
                selectedMatch?.let {
                    loadAnalysis(it)
                    loadMatchDetails(it)
                }
            }
            if (page == Page.STATISTICS || page == Page.HISTORY) {
                loadHistory()
            }
        }
    }

    val goalColors = if (darkMode) {
        // Keep dark surfaces and text independent from the outer/default theme.
        // The previous inherited colors came from the light fallback scheme.
        darkColorScheme(
            primary = Color(0xFFE8A16A),
            onPrimary = Color(0xFF06251B),
            secondary = Color(0xFFD99A6A),
            onSecondary = Color(0xFF071A2B),
            background = Color(0xFF101820),
            onBackground = Color(0xFFE8A16A),
            surface = Color(0xFF1B2933),
            onSurface = Color(0xFFE8A16A),
            surfaceVariant = Color(0xFF263640),
            onSurfaceVariant = Color(0xFFC58F6A),
            outline = Color(0xFF52636D),
            error = Color(0xFFF05252),
            onError = Color(0xFFFFFFFF)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF087F52), onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF168F83), onSecondary = Color(0xFFFFFFFF),
            background = Color(0xFFF3F8F5), onBackground = Color(0xFF17231D),
            surface = Color(0xFFFFFFFF), onSurface = Color(0xFF17231D),
            surfaceVariant = Color(0xFFE4EFE9), onSurfaceVariant = Color(0xFF52645A),
            outline = Color(0xFFB7C9BE), error = Color(0xFFB3261E)
        )
    }
    MaterialTheme(
        colorScheme = goalColors,
        shapes = Shapes(
            extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
            small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
            extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(30.dp)
        )
    ) {
      androidx.compose.runtime.CompositionLocalProvider(
        LocalDensity provides androidx.compose.ui.unit.Density(LocalDensity.current.density, 0.90f)
      ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = if (darkMode) Color(0xFF060B09) else MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        actionIconContentColor = MaterialTheme.colorScheme.primary,
                        scrolledContainerColor = if (darkMode) Color(0xFF060B09) else MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Column {
                            Text("Gol Radarı", fontWeight = FontWeight.Bold)
                            Text(
                                page.label,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    },
                    actions = {
                        TextButton(onClick = { loadMatches() }) {
                            Text("Yenile")
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = Color(0xFF0A130F),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    windowInsets = NavigationBarDefaults.windowInsets,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = page == Page.MATCHES,
                        onClick = { navigateTo(Page.MATCHES) },
                        icon = { Text("⚽") },
                        label = { Text("Maçlar") }
                    )
                    NavigationBarItem(
                        selected = page == Page.FOLLOWED,
                        onClick = { navigateTo(Page.FOLLOWED) },
                        icon = { Text("🧭") },
                        label = { Text("Takip") }
                    )
                    NavigationBarItem(
                        selected = page == Page.STATISTICS,
                        onClick = { loadHistory(); navigateTo(Page.STATISTICS) },
                        icon = { Text("📊") },
                        label = { Text("İstatistik") }
                    )
                    NavigationBarItem(
                        selected = page == Page.AI,
                        onClick = { navigateTo(Page.AI) },
                        icon = { Text("✦") },
                        label = { Text("Sohbet") }
                    )
                    NavigationBarItem(
                        selected = page == Page.HELP,
                        onClick = { navigateTo(Page.HELP) },
                        icon = { Text("❔") },
                        label = { Text("Yardım") }
                    )
                    NavigationBarItem(
                        selected = page == Page.PROFILE,
                        onClick = { navigateTo(Page.PROFILE) },
                        icon = { Text("👤") },
                        label = { Text("Profil") }
                    )
                }
            }
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
            ) {
                when (page) {
                    Page.MATCHES -> MatchListScreen(
                        matches = matches,
                        loading = loading,
                        error = error,
                        filter = matchFilter,
                        onFilterChange = { matchFilter = it },
                        onRefresh = { loadMatches() },
                        liveAnalyses = liveAnalyses,
                        listState = matchListState,
                        followedMatchIds = followedMatchIds,
                        followNotice = followNotice,
                        onToggleFollow = { toggleFollow(it) },
                        onSelect = {
                            selectedMatch = it
                            navigateTo(Page.DETAIL)
                            loadAnalysis(it)
                            loadMatchDetails(it)
                        }
                    )

                    Page.DETAIL -> {
                        val match = selectedMatch
                        if (match == null) {
                            EmptyScreen("Maç seçilmedi.")
                        } else {
                            MatchDetailScreen(
                                match = match,
                                analysis = analysis,
                                details = matchDetails,
                                onBack = { navigateBack() },
                                onRefresh = {
                                    loadAnalysis(match)
                                    loadMatchDetails(match)
                                },
                                onAi = { navigateTo(Page.AI) },
                                onPremiumRequired = { navigateTo(Page.PREMIUM) }
                            )
                        }
                    }

                    Page.FOLLOWED -> MatchListScreen(
                        matches = matches,
                        loading = loading,
                        error = error,
                        filter = "Takip",
                        onFilterChange = {},
                        onRefresh = { loadMatches() },
                        liveAnalyses = liveAnalyses,
                        listState = matchListState,
                        followedMatchIds = followedMatchIds,
                        followNotice = followNotice,
                        onToggleFollow = { toggleFollow(it) },
                        showFilters = false,
                        onSelect = {
                            selectedMatch = it
                            navigateTo(Page.DETAIL)
                            loadAnalysis(it)
                            loadMatchDetails(it)
                        }
                    )

                    Page.STATISTICS -> StatisticsScreen(
                        history = history,
                        onRefresh = { loadHistory() }
                    )

                    Page.HISTORY -> HistoryScreen(history)

                    Page.AI -> AiScreen(selectedMatch, analysis) { navigateTo(Page.PREMIUM) }

                    Page.HELP -> HelpScreen(
                        initialName = name,
                        initialEmail = email,
                        onAi = { navigateTo(Page.AI) },
                        onSubmit = { ticketName, ticketEmail, subject, message ->
                            Backend.post(
                                "/api/support",
                                JSONObject()
                                    .put("name", ticketName)
                                    .put("email", ticketEmail)
                                    .put("subject", subject)
                                    .put("message", message)
                            ) { response ->
                                supportSubmitting = false
                                supportMessage = if (response?.optBoolean("success") == true) {
                                    "Destek talebin alındı. Takip numarası: " +
                                        response.optString("ticketId")
                                } else {
                                    response?.stringAny("error", "message")
                                        ?: "Talep gönderilemedi. Sunucu bağlantısını kontrol et."
                                }
                            }
                            supportSubmitting = true
                            supportMessage = "Destek talebin gönderiliyor..."
                        },
                        submitting = supportSubmitting,
                        resultMessage = supportMessage
                    )

                    Page.LOGIN -> LoginScreen(
                        name = name,
                        email = email,
                        message = authMessage,
                        loading = authLoading,
                        onLogin = { loginEmail, password ->
                            authLoading = true
                            authMessage = ""
                            FirebaseAccountService.login(loginEmail, password) { ok, message ->
                                authLoading = false
                                authMessage = message
                                if (ok) {
                                    name = FirebaseAccountService.currentName()
                                    email = FirebaseAccountService.currentEmail().orEmpty()
                                    ProfileService.save(context, name, email)
                                    navigateTo(Page.PROFILE)
                                }
                            }
                        },
                        onRegister = { registerName, registerEmail, password ->
                            authLoading = true
                            authMessage = ""
                            FirebaseAccountService.register(registerName, registerEmail, password) { ok, message ->
                                authLoading = false
                                authMessage = message
                                if (ok) {
                                    name = FirebaseAccountService.currentName()
                                    email = FirebaseAccountService.currentEmail().orEmpty()
                                    ProfileService.save(context, name, email)
                                    navigateTo(Page.PROFILE)
                                }
                            }
                        }
                    )

                    Page.LEGAL -> LegalNoticeScreen(
                        acceptanceMode = false,
                        onBack = { navigateTo(Page.PROFILE) },
                        onAccept = {}
                    )

                    Page.PROFILE -> ProfileScreen(
                        name = name,
                        email = email,
                        premium = premiumAccess,
                        onLogin = { navigateTo(Page.LOGIN) },
                        onPremium = { navigateTo(Page.PREMIUM) },
                        onHistory = { loadHistory(); navigateTo(Page.HISTORY) },
                        onSettings = { navigateTo(Page.SETTINGS) },
                        onLegal = { navigateTo(Page.LEGAL) },
                        onSignOut = {
                            FirebaseAccountService.signOut()
                            name = ""
                            email = ""
                            premiumAccess = false
                            MembershipService.setVerifiedPremiumClaim(context, false)
                            ProfileService.save(context, "", "")
                            pageStack = listOf(Page.MATCHES)
                            page = Page.MATCHES
                        }
                    )

                    Page.PREMIUM -> PremiumScreen(
                        onBack = { navigateTo(Page.PROFILE) }
                    )

                    Page.SETTINGS -> SettingsScreen(
                        notifications = notificationEnabled,
                        notificationGoals = notificationGoals,
                        notificationMatchUpdates = notificationMatchUpdates,
                        notificationMatchStart = notificationMatchStart,
                        notificationMatchFinished = notificationMatchFinished,
                        notificationRedCards = notificationRedCards,
                        onNotificationPreference = { key, value ->
                            when (key) {
                                "goals" -> notificationGoals = value
                                "matchUpdates" -> notificationMatchUpdates = value
                                "matchStart" -> notificationMatchStart = value
                                "matchFinished" -> notificationMatchFinished = value
                                "redCards" -> notificationRedCards = value
                            }
                            val prefKey = when (key) {
                                "goals" -> "notifications_goals"
                                "matchUpdates" -> "notifications_match_updates"
                                "matchStart" -> "notifications_match_start"
                                "matchFinished" -> "notifications_match_finished"
                                else -> "notifications_red_cards"
                            }
                            notificationPrefs.edit().putBoolean(prefKey, value).apply()
                            FcmTokenRegistrar.fetchAndRegister(context)
                        },
                        darkMode = darkMode,
                        showCalibrationDetails = showCalibrationDetails,
                        onCalibrationDetails = {
                            showCalibrationDetails = it
                            context.getSharedPreferences(
                                "goal_pusula_settings",
                                Context.MODE_PRIVATE
                            ).edit().putBoolean("calibration_details_enabled", it).apply()
                        },
                        onNotifications = {
                            notificationEnabled = it
                            context.getSharedPreferences(
                                "goal_pusula_settings",
                                Context.MODE_PRIVATE
                            ).edit().putBoolean("notifications_enabled", it).apply()
                            FcmTokenRegistrar.fetchAndRegister(context)
                        },
                        onDarkMode = {
                            darkMode = it
                            context.getSharedPreferences(
                                "goal_pusula_settings",
                                Context.MODE_PRIVATE
                            ).edit().putBoolean("dark_mode_enabled", it).apply()
                        },
                        onPermission = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                // İzin isteği aşağıdaki izin ekranından yapılır.
                            }
                        },
                        onBack = { navigateTo(Page.PROFILE) }
                    )
                }
                if (splashVisible) {
                    // Clean, full-screen opening: keep the approved artwork unobstructed.
                    // Brand/legal copy lives in the app screens, not over the splash image.
                    Box(Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(id = R.drawable.gol_radari_splash),
                            contentDescription = "Gol Radarı açılış görseli",
                            modifier = Modifier.fillMaxSize().background(Color(0xFF050A08)),
                            contentScale = ContentScale.Crop
                        )
                        // The source artwork still has the old "Gol Pusula" wordmark
                        // baked into its lower band. Cover that lower band completely and
                        // render the single current brand name there.
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(bottom = 34.dp)
                                .height(132.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0xD9081712),
                                            Color(0xF2050A08)
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Gol Radarı",
                                    color = Color(0xFFEAF5EF),
                                    fontSize = 36.sp,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 1.sp
                                )
                                Box(
                                    Modifier
                                        .width(54.dp)
                                        .height(3.dp)
                                        .background(
                                            Color(0xFF16C784),
                                            RoundedCornerShape(50)
                                        )
                                )
                            }
                        }
                    }
                }
                if (!splashVisible && !legalAccepted) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF08111F)), contentAlignment = Alignment.Center) {
                        LegalNoticeScreen(
                            acceptanceMode = true,
                            onBack = {},
                            onAccept = {
                                context.getSharedPreferences("goal_pusula_legal", Context.MODE_PRIVATE)
                                    .edit().putBoolean("disclaimer_accepted_v1", true).apply()
                                legalAccepted = true
                            }
                        )
                    }
                }
                if (!splashVisible && legalAccepted && !olurOlmazGuideSeen) {
                    Box(
                        Modifier.fillMaxSize().background(Color(0xE608111F)),
                        contentAlignment = Alignment.Center
                    ) {
                        Card(
                            Modifier.fillMaxWidth().padding(20.dp),
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Column(
                                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                                    .padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    "Gol Radarı nasıl çalışır?",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    "OLUR / OLMAZ göstergeleri, maçın o anki durumuna göre gol olasılıklarını anlaşılır biçimde sunar. Yeşil çizgi GOL OLUR, kırmızı çizgi GOL OLMAZ seçeneğini temsil eder. Çizgi uzadıkça gösterilen olasılık yükselir."
                                )
                                Text(
                                    "İlk yarı ve ikinci yarı ayrı değerlendirilir. İlk yarı göstergeleri devre sonuna kadar, ikinci yarı göstergeleri maçın normal süresinin sonuna kadar ilgili dönemi anlatır."
                                )
                                Text(
                                    "Ev sahibi ve deplasman takımlarının gol olasılıkları da ayrı gösterilebilir. Bu oranlar birbirinin tersi olmak zorunda değildir; iki takım da gol atabilir veya ikisi de gol atamayabilir."
                                )
                                Text(
                                    "Örnek: İkinci yarı için GOL OLUR %70 ve GOL OLMAZ %30 gösterilmesi, mevcut verilerle ikinci yarıda en az bir gol olasılığının daha yüksek hesaplandığını anlatır. Ev sahibi %45 ve deplasman %35 değerleri ise takımların gol atma olasılıklarını ayrı ayrı ifade eder. Bu sayılar yalnızca açıklama amaçlı örnektir."
                                )
                                Text(
                                    "Veri yetersiz olduğunda tahmin gösterilmeyebilir. Yeni maç bilgileri geldikçe olasılıklar değişebilir. Hiçbir tahmin kesin sonuç veya kazanç garantisi vermez.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Button(
                                    onClick = {
                                        context.getSharedPreferences(
                                            "goal_pusula_legal",
                                            Context.MODE_PRIVATE
                                        ).edit().putBoolean("olur_olmaz_guide_seen_v1", true).apply()
                                        olurOlmazGuideSeen = true
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Anladım, devam et")
                                }
                            }
                        }
                    }
                }
            }
        }
      }
    }
}


private data class RadarSignal(
    val match: MatchItem,
    val label: String,
    val probability: Double,
    val calibrated: Boolean,
    val calibrationSamples: Int
)

private fun collectRadarSignals(
    matches: List<MatchItem>,
    analyses: Map<String, JSONObject>
): List<RadarSignal> {
    val signals = mutableListOf<RadarSignal>()
    for (match in matches) {
        if (!(match.live || isLiveStatus(match.status))) continue
        val raw = analyses[match.id] ?: continue
        val analysis = raw.optJSONObject("analysis") ?: raw
        val half = activePredictionHalf(match, analysis)
        if (half !in 1..2) continue
        val period = if (half == 1)
            analysis.optJSONObject("firstHalf") ?: analysis.optJSONObject("first_half")
        else
            analysis.optJSONObject("secondHalf") ?: analysis.optJSONObject("second_half")
        if (period == null) continue
        val periodLabel = if (half == 1) "İlk yarı" else "İkinci yarı"
        val markets = listOf(
            Triple("total", "$periodLabel gol olur", true),
            Triple("home", "Ev sahibi gol atar", false),
            Triple("away", "Deplasman gol atar", false)
        )
        for ((key, label, requireComplement) in markets) {
            val market = period.optJSONObject(key) ?: continue
            if (!market.optBoolean("available", false)) continue
            val yes = market.optDouble("olur", Double.NaN)
            val no = market.optDouble("olmaz", Double.NaN)
            if (!yes.isFinite() || !no.isFinite() ||
                yes !in 0.0..100.0 || no !in 0.0..100.0) continue
            if (requireComplement && kotlin.math.abs(yes + no - 100.0) > 1.1) continue
            if (yes >= 65.0) {
                val calibrated = market.optBoolean("calibrated", false)
                val samples = market.optInt("calibrationSamples", 0)
                // Team-side markets have not yet passed a separate confidence-band
                // validation. They remain visible as watch signals, never as verified.
                val isCalibrated = key == "total" && calibrated && samples >= 50 &&
                    analysis.optString("dataFreshness", "current") == "current"
                val signalLabel = if (isCalibrated) "$label • kalibrasyonlu" else "$label • kalibrasyon bekliyor"
                signals.add(RadarSignal(match, signalLabel, yes, isCalibrated, samples))
            }
        }
    }
    return signals.sortedByDescending { it.probability }.take(5)
}

private data class MatchListRow(
    val key: String,
    val header: MatchItem? = null,
    val match: MatchItem? = null,
    val count: Int = 0
)

@Composable
private fun LivePitchAnimation() {
    val transition = rememberInfiniteTransition()
    val ballX by transition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.84f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600),
            repeatMode = RepeatMode.Reverse
        )
    )
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 3.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "CANLI SAHA ANİMASYONU",
                color = Color(0xFF35E6A0),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            Text(
                "ŞEMATİK GÖRSEL",
                color = Color(0xFFB5C5BC),
                style = MaterialTheme.typography.labelSmall
            )
        }
        Canvas(
            Modifier.fillMaxWidth().height(66.dp)
        ) {
            val line = Color(0xFF75D9A7).copy(alpha = 0.72f)
            val inset = 3.dp.toPx()
            drawRoundRect(
                color = Color(0xFF123D2D),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx())
            )
            drawRoundRect(
                color = line,
                topLeft = Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx()),
                style = Stroke(width = 1.4.dp.toPx())
            )
            drawLine(line, Offset(size.width / 2f, inset), Offset(size.width / 2f, size.height - inset), 1.2.dp.toPx())
            drawCircle(line, radius = 15.dp.toPx(), center = Offset(size.width / 2f, size.height / 2f), style = Stroke(width = 1.2.dp.toPx()))
            drawRect(line, topLeft = Offset(inset, size.height * 0.27f), size = androidx.compose.ui.geometry.Size(size.width * 0.12f, size.height * 0.46f), style = Stroke(width = 1.2.dp.toPx()))
            drawRect(line, topLeft = Offset(size.width - inset - size.width * 0.12f, size.height * 0.27f), size = androidx.compose.ui.geometry.Size(size.width * 0.12f, size.height * 0.46f), style = Stroke(width = 1.2.dp.toPx()))
            drawCircle(Color.White, radius = 5.dp.toPx(), center = Offset(size.width * ballX, size.height * 0.52f))
            drawCircle(Color(0xFF35E6A0).copy(alpha = 0.28f), radius = 10.dp.toPx(), center = Offset(size.width * ballX, size.height * 0.52f))
        }
        Text(
            "Top hareketi temsili animasyondur; gerçek oyuncu konumu veya yayın görüntüsü değildir.",
            color = Color(0xFFB5C5BC),
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun MatchListScreen(
    matches: List<MatchItem>,
    loading: Boolean,
    error: String,
    filter: String,
    onFilterChange: (String) -> Unit,
    onRefresh: () -> Unit,
    liveAnalyses: Map<String, JSONObject>,
    listState: LazyListState,
    followedMatchIds: Set<String>,
    followNotice: String,
    onToggleFollow: (MatchItem) -> Unit,
    showFilters: Boolean = true,
    onSelect: (MatchItem) -> Unit
) {
    val bulletinDates = remember(matches) {
        matches.filter(::isUpcomingMatch)
            .map(::matchDateKey)
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
            .let { dated ->
                if (matches.any { isUpcomingMatch(it) && matchDateKey(it).isBlank() }) dated + "__undated__"
                else dated
            }
    }
    var selectedBulletinDate by remember { mutableStateOf("") }
    LaunchedEffect(bulletinDates) {
        if (selectedBulletinDate !in bulletinDates) {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
                .format(java.util.Date())
            selectedBulletinDate = if (today in bulletinDates) today else bulletinDates.firstOrNull().orEmpty()
        }
    }
    val visible = matches.filter { match ->
        val live = match.live || isLiveStatus(match.status)
        val rawAnalysis = liveAnalyses[match.id]
        val analysis = rawAnalysis?.optJSONObject("analysis") ?: rawAnalysis
        val half = activePredictionHalf(match, analysis)

        when (filter) {
            "Canlı" -> live
            "İlk Yarı" -> live && half == 1
            "İkinci Yarı" -> live && half == 2
            "Sonuçlanan" -> isFinishedToday(match)
            "Takip" -> match.id in followedMatchIds
            else -> isUpcomingMatch(match) && (
                selectedBulletinDate.isBlank() ||
                    (selectedBulletinDate == "__undated__" && matchDateKey(match).isBlank()) ||
                    matchDateKey(match) == selectedBulletinDate
                )
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        val radarSignals = remember(matches, liveAnalyses) {
            collectRadarSignals(matches, liveAnalyses)
        }
        if (radarSignals.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF102D25))
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (radarSignals.any { it.calibrated }) "📡 KALİBRASYONLU RADAR SİNYALLERİ" else "📡 RADAR İZLEME SİNYALLERİ",
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF35E6A0), style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.weight(1f))
                        Text("≥ %65", color = Color(0xFF35E6A0),
                            style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    radarSignals.forEach { signal ->
                        Surface(
                            onClick = { onSelect(signal.match) },
                            color = if (signal.calibrated) Color(0xFF1A4034) else Color(0xFF34301D),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("${signal.match.home} - ${signal.match.away}",
                                        color = Color.White, fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                    Text(signal.label, color = if (signal.calibrated) Color(0xFFB7DCCB) else Color(0xFFE7D39A),
                                        style = MaterialTheme.typography.labelSmall)
                                }
                                Text("%" + String.format(Locale("tr", "TR"), "%.1f", signal.probability),
                                    color = if (signal.calibrated) Color(0xFF35E6A0) else Color(0xFFE7D39A), fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    Text("Doğrulama bekleyen sinyaller tahmin göstergesidir; doğrulanmış başarı veya garanti değildir.",
                        color = Color(0xFFB7DCCB), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (followNotice.isNotBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.medium
            ) {
                Text(
                    followNotice,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        if (showFilters) {
            val matchTabs = listOf("Bülten", "Canlı", "İlk Yarı", "İkinci Yarı", "Sonuçlanan")
            ScrollableTabRow(
                selectedTabIndex = matchTabs
                    .indexOf(filter).coerceAtLeast(0),
                containerColor = Color(0xFF0C1511),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                edgePadding = 4.dp,
                indicator = { positions ->
                    val selectedIndex = matchTabs
                        .indexOf(filter).coerceAtLeast(0)
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(positions[selectedIndex]),
                        color = MaterialTheme.colorScheme.primary,
                        height = 3.dp
                    )
                },
                divider = { HorizontalDivider(color = Color(0xFF20352B), thickness = 1.dp) },
                modifier = Modifier.fillMaxWidth()
            ) {
                matchTabs.forEach { tab ->
                    Tab(
                        selected = filter == tab,
                        onClick = { onFilterChange(tab) },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = {
                            Text(
                                tab,
                                maxLines = 1,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (filter == tab) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
            }
    
        }

        if (showFilters && filter == "Bülten" && bulletinDates.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 9.dp, bottom = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                bulletinDates.forEach { dateKey ->
                    val count = matches.count {
                        isUpcomingMatch(it) && (
                            if (dateKey == "__undated__") matchDateKey(it).isBlank()
                            else matchDateKey(it) == dateKey
                        )
                    }
                    val selected = selectedBulletinDate == dateKey
                    Surface(
                        onClick = { selectedBulletinDate = dateKey },
                        color = if (selected) Color(0xFF145B40) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (selected) Color(0xFF35E6A0) else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Column(
                            Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                bulletinDateLabel(dateKey),
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                "$count maç",
                                color = if (selected) Color(0xFFB7EBD1) else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Maçlar yükleniyor…", Modifier.padding(8.dp))
        }

        if (error.isNotBlank()) {
            Text(
                error,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(8.dp)
            )
            Button(onClick = onRefresh) { Text("Tekrar dene") }
        }

        if (!loading && visible.isEmpty() && error.isBlank()) {
            EmptyScreen(if (filter == "Takip") "Henüz takip ettiğin maç yok. Maç kartındaki 🧭 simgesine dokunarak takip etmeye başlayabilirsin." else "Bu kategoride maç bulunamadı.")
        }

        // Keep each league header and match in its own LazyColumn row.
    // The old nested group.forEach composed every match in a league at once,
    // which increased recompositions and made scrolling feel stuck on busy days.
    val groupedMatches = visible
        .groupBy { match ->
            val countryKey = match.country.trim().lowercase(Locale.ROOT)
                .ifBlank { match.countryCode.trim().lowercase(Locale.ROOT) }
            val leagueKey = match.league.trim().lowercase(Locale.ROOT)
                .ifBlank { "lig bilgisi yok" }
            "$countryKey|$leagueKey"
        }
        .values
        .map { group ->
            group.sortedWith(
                compareBy<MatchItem> { if (isFinishedToday(it)) 0 else 1 }
                    .thenBy { kickoffTimeMillis(it.kickoff) ?: Long.MAX_VALUE }
                    .thenBy { it.home.lowercase(Locale.ROOT) }
            )
        }
        .sortedWith(
            compareBy<List<MatchItem>> { group -> if (group.any { isFinishedToday(it) }) 0 else 1 }
                .thenBy { group ->
                    group.mapNotNull { kickoffTimeMillis(it.kickoff) }.minOrNull() ?: Long.MAX_VALUE
                }
        )

    // Providers can briefly return duplicate fixture rows or reuse an ID
    // across a rescheduled fixture. LazyColumn requires every visible key to
    // be unique; include the league/kickoff and a deterministic occurrence suffix.
    val matchKeyOccurrences = mutableMapOf<String, Int>()
    val listRows = buildList {
        groupedMatches.forEach { group ->
            val header = group.first()
            val countryKey = header.country.trim().lowercase(Locale.ROOT)
                .ifBlank { header.countryCode.trim().lowercase(Locale.ROOT) }
            val leagueKey = header.league.trim().lowercase(Locale.ROOT)
                .ifBlank { "lig bilgisi yok" }
            val groupKey = "$countryKey|$leagueKey"
            add(MatchListRow(key = "header:$groupKey", header = header, count = group.size))
            group.forEach { match ->
                val baseKey = "match:$groupKey:${match.id}:${match.home}:${match.away}:${kickoffTimeMillis(match.kickoff) ?: "unknown"}"
                val occurrence = matchKeyOccurrences[baseKey] ?: 0
                matchKeyOccurrences[baseKey] = occurrence + 1
                add(
                    MatchListRow(
                        key = "$baseKey:$occurrence",
                        match = match
                    )
                )
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(items = listRows, key = { it.key }) { row ->
            val header = row.header
            val match = row.match
            if (header != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            countryFlag(header.countryCode, header.country, header.league),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            header.league.ifBlank { "Lig bilgisi yok" },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${row.count} maç",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (match != null) {
                Card(
                    onClick = { onSelect(match) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 1.dp),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    // Premium night-stadium treatment while keeping every live statistic readable.
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .paint(
                                painter = painterResource(id = R.drawable.gol_radari_match_bg),
                                contentScale = ContentScale.Crop
                            )
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        Color(0xEB050A0D),
                                        Color(0xE6101B19),
                                        Color(0xEB050A0D)
                                    )
                                ),
                                RoundedCornerShape(18.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (match.homeLogo.isNotBlank()) {
                                        AsyncImage(
                                            model = match.homeLogo,
                                            contentDescription = null,
                                            modifier = Modifier.size(30.dp),
                                            contentScale = ContentScale.Fit
                                        )
                                        Spacer(Modifier.width(5.dp))
                                    }
                                    Text(
                                        match.home,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFFE8A16A),
                                        maxLines = 1
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (match.awayLogo.isNotBlank()) {
                                        AsyncImage(
                                            model = match.awayLogo,
                                            contentDescription = null,
                                            modifier = Modifier.size(30.dp),
                                            contentScale = ContentScale.Fit
                                        )
                                        Spacer(Modifier.width(5.dp))
                                    }
                                    Text(
                                        match.away,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color(0xFFE8A16A),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                IconButton(onClick = { onToggleFollow(match) }, modifier = Modifier.size(34.dp)) {
                                    Text(
                                        if (match.id in followedMatchIds) "🧭" else "◎",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (match.id in followedMatchIds) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    "${match.homeScore.ifBlank { "-" }} : ${match.awayScore.ifBlank { "-" }}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFFE8A16A)
                                )
                                Text(
                                    matchTimeLabel(match),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (match.live || isLiveStatus(match.status)) {
                                        Color(0xFFFFB74D)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    fontWeight = if (match.live || isLiveStatus(match.status)) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.Normal
                                    }
                                )
                            }
                        }
                        if (match.live || isLiveStatus(match.status)) {
                            LivePitchAnimation()
                        }
                        CompactGoalPrediction(match, liveAnalyses[match.id])
                    }
                }
            }
        }
    }
}
}

@Composable
private fun CompactGoalPrediction(match: MatchItem, analysis: JSONObject?) {
    val live = match.live || isLiveStatus(match.status)
    val status = normalizedStatus(match.status)
    val minute = Regex("\\d+").find(match.minute)?.value?.toIntOrNull() ?: 0
    val backendHalf = analysis?.optInt("currentHalf", -99) ?: -99
    // Match status takes priority so a stale backend analysis cannot keep 1H
    // predictions visible after halftime or after the second half has started.
    val activeHalf = when {
        isHalfTimeStatus(status) -> 0
        status in setOf("2h", "second_half", "secondhalf") -> 2
        status in setOf("1h", "first_half", "firsthalf") -> 1
        backendHalf == 2 -> 2
        backendHalf == 1 -> 1
        live && minute >= 46 -> 2
        live -> 1
        else -> 0
    }

    Column(
        Modifier.fillMaxWidth().padding(top = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        when {
            !live -> Text("Tahminler maç başlayınca gösterilir.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            analysis == null -> Text("Oranlar yükleniyor…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            activeHalf == 1 -> CompactHalfPrediction(
                "İLK YARI • GOL OLASILIKLARI",
                analysis?.optJSONObject("firstHalf") ?: analysis?.optJSONObject("first_half"),
                analysis?.optJSONObject("predictionDiagnostics")?.optJSONObject("firstHalf")
            )
            activeHalf == 2 -> CompactHalfPrediction(
                "İKİNCİ YARI • GOL OLASILIKLARI",
                analysis?.optJSONObject("secondHalf") ?: analysis?.optJSONObject("second_half"),
                analysis?.optJSONObject("predictionDiagnostics")?.optJSONObject("secondHalf")
            )
            else -> Text("Devre arası",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HistoricalNextGoalLines(analysis)
        CompactMatchStatistics(analysis)
    }
}

@Composable
private fun HistoricalNextGoalLines(analysis: JSONObject?) {
    val baseline = analysis?.optJSONObject("historicalBaseline") ?: return
    val intervals = baseline.optJSONArray("nextGoalIntervals") ?: return
    val available = (0 until intervals.length()).mapNotNull { index ->
        val item = intervals.optJSONObject(index) ?: return@mapNotNull null
        if (!item.optBoolean("available", false)) return@mapNotNull null
        val probability = item.optDouble("probability", Double.NaN)
        val minutes = item.optInt("intervalMinutes", 0)
        if (!probability.isFinite() || probability !in 0.0..100.0 || minutes <= 0) {
            return@mapNotNull null
        }
        minutes to probability
    }
    if (available.isEmpty()) return

    Column(
        Modifier.fillMaxWidth().padding(top = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            "GEÇMİŞ MAÇLAR • NEXTGOAL",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold
        )
        available.forEach { (minutes, probability) ->
            val yes = probability.coerceIn(0.0, 100.0)
            val no = 100.0 - yes
            Text(
                "$minutes dk içinde gol  •  OLUR %${String.format(Locale("tr", "TR"), "%.1f", yes)}  /  OLMAZ %${String.format(Locale("tr", "TR"), "%.1f", no)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
            Row(
                Modifier.fillMaxWidth().height(5.dp)
                    .background(Color(0xFF26352F), RoundedCornerShape(50)),
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                if (yes > 0.0) {
                    Box(Modifier.weight(yes.toFloat()).fillMaxHeight()
                        .background(Color(0xFF22C55E), RoundedCornerShape(50)))
                }
                if (no > 0.0) {
                    Box(Modifier.weight(no.toFloat()).fillMaxHeight()
                        .background(Color(0xFFF87171), RoundedCornerShape(50)))
                }
            }
        }
    }
}

@Composable
private fun CompactMatchStatistics(analysis: JSONObject?) {
    val stats = analysis?.optJSONObject("statistics")
    val rows = listOf(
        Triple("Şut", "shotsHome", "shotsAway"),
        Triple("İsabetli", "shotsOnTargetHome", "shotsOnTargetAway"),
        Triple("xG", "xgHome", "xgAway"),
        Triple("Tehlikeli atak", "dangerousAttacksHome", "dangerousAttacksAway"),
        Triple("Korner", "cornersHome", "cornersAway"),
        Triple("Topa sahip olma", "possessionHome", "possessionAway")
    )
    fun value(key: String, label: String): String? {
        if (stats == null || !stats.has(key) || stats.isNull(key)) return null
        val raw = stats.opt(key) ?: return null
        if (raw == JSONObject.NULL) return null
        val number = raw.toString().replace("%", "").replace(",", ".").toDoubleOrNull()
        if (number != null && label == "xG") {
            return String.format(Locale("tr", "TR"), "%.2f", number)
        }
        return raw.toString().let { if (label == "Topa sahip olma" && !it.endsWith("%")) "$it%" else it }
    }
    val available = rows.mapNotNull { (label, homeKey, awayKey) ->
        val home = value(homeKey, label)
        val away = value(awayKey, label)
        if (home == null && away == null) null
        else Triple(label, home ?: "—", away ?: "—")
    }
    Column(
        Modifier.fillMaxWidth().padding(top = 7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "MAÇ İSTATİSTİKLERİ",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFE8A16A),
                fontWeight = FontWeight.Bold
            )
            if (analysis?.optBoolean("statisticsStale", false) == true ||
                analysis?.optString("dataFreshness") == "backup_statistics_stale") {
                Text(
                    "GÜNCEL DEĞİL",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFE8A16A),
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (available.isEmpty()) {
            Text(
                "İstatistik verisi bekleniyor",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                available.forEach { (label, home, away) ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(9.dp)
                    ) {
                        Column(
                            Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(label, style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("$home  •  $away", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactHalfPrediction(
    title: String,
    data: JSONObject?,
    diagnostics: JSONObject? = null
) {
    val period = if (title.contains("İKİNCİ")) "İkinci yarı" else "İlk yarı"
    val diagnosticReason = when (diagnostics?.optString("reasonCode")) {
        "missing_xg" -> "Gerçek xG verisi bekleniyor."
        "low_coverage" -> {
            val coverage = diagnostics.optInt("metricCoveragePercent", 0)
            "İstatistik kapsamı yetersiz (%$coverage; gereken en az %75)."
        }
        "insufficient_data" -> "Mevcut veriler tahmin üretmek için yeterli değil."
        "period_complete" -> "Bu yarının süresi tamamlandı."
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFE8A16A))
        // Put the main total-goal markets first in every compact match card.
        CompactSingleMarketLine("$period gol olur", data?.optJSONObject("total"), useYes = true,
            fixedGreen = true, diagnosticReason = diagnosticReason)
        CompactSingleMarketLine("$period gol olmaz", data?.optJSONObject("total"), useYes = false,
            fixedGreen = false, diagnosticReason = diagnosticReason)
        Text(
            "Ev sahibi ve deplasmanın gol olasılıkları ayrı hesaplanır; bu yüzdelerin toplamı %100 olmak zorunda değildir.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFC58F6A)
        )
        CompactSingleMarketLine("Ev sahibi gol atar", data?.optJSONObject("home"), useYes = true,
            diagnosticReason = diagnosticReason)
        CompactSingleMarketLine("Deplasman gol atar", data?.optJSONObject("away"), useYes = true,
            diagnosticReason = diagnosticReason)
    }
}

@Composable
private fun CompactSingleMarketLine(
    label: String,
    data: JSONObject?,
    useYes: Boolean,
    fixedGreen: Boolean? = null,
    diagnosticReason: String? = null
) {
    val available = data?.optBoolean("available", false) == true
    if (!available) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFD6A27C), fontWeight = FontWeight.SemiBold)
                Text("Veri bekleniyor", style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFC58F6A))
            }
            val reason = data?.optString("reason")?.takeIf { it.isNotBlank() }
                ?: diagnosticReason
            if (!reason.isNullOrBlank()) {
                Text(reason, style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFC58F6A))
            }
        }
        return
    }
    val yes = data?.optDouble("olur", Double.NaN) ?: Double.NaN
    val no = data?.optDouble("olmaz", Double.NaN) ?: Double.NaN
    if (!yes.isFinite() || !no.isFinite() || yes !in 0.0..100.0 || no !in 0.0..100.0) return
    // Keep one decimal place: converting toInt() truncated both sides
    // (e.g. 6.9% and 93.1% appeared as 6% and 93%).
    val probability = (if (useYes) yes else no).coerceIn(0.0, 100.0)
    val probabilityLabel = String.format(Locale("tr", "TR"), "%.1f", probability)
    val green = fixedGreen ?: (probability >= 50.0)
    val tint = if (green) Color(0xFF16A34A) else Color(0xFFDC2626)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold, color = Color(0xFFD6A27C))
            Text("%$probabilityLabel", style = MaterialTheme.typography.labelMedium,
                color = Color(0xFFE8A16A), fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(7.dp)
            .background(Color(0xFF26352F), RoundedCornerShape(50))) {
            Box(Modifier.fillMaxWidth((probability / 100.0).toFloat()).fillMaxHeight()
                .background(tint, RoundedCornerShape(50)))
        }
    }
}

@Composable
private fun MatchDetailScreen(
    match: MatchItem,
    analysis: JSONObject?,
    details: JSONObject?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAi: () -> Unit,
    onPremiumRequired: () -> Unit
) {
    var selectedModule by remember(match.id) { mutableIntStateOf(0) }
    val moduleNames = listOf("İstatistik", "Puan durumu", "Kadrolar", "Son 5 maç", "Sohbet")
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(
            onClick = onBack,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
            border = BorderStroke(1.dp, Color(0xFF2C6B53))
        ) { Text("← Maçlara dön", fontWeight = FontWeight.SemiBold) }
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(match.league.ifBlank { "Lig bilgisi yok" }, style = MaterialTheme.typography.labelLarge)
                Text("${countryFlag(match.countryCode, match.country)} ${match.country.ifBlank { "Ülke bilgisi yok" }}",
                    style = MaterialTheme.typography.labelMedium)
                Text("${match.home}  -  ${match.away}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${match.homeScore.ifBlank { "-" }} : ${match.awayScore.ifBlank { "-" }}",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.ExtraBold)
                Text(
                    matchTimeLabel(match),
                    color = if (match.live || isLiveStatus(match.status)) {
                        Color(0xFFFFB74D)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (match.live || isLiveStatus(match.status)) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Normal
                    }
                )
            }
        }
        MatchEventsPanel(match, details)
        ScrollableTabRow(
            selectedTabIndex = selectedModule,
            edgePadding = 0.dp,
            modifier = Modifier.fillMaxWidth(),
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            indicator = { positions ->
                if (selectedModule in positions.indices) {
                    androidx.compose.material3.TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(positions[selectedModule]),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        ) {
            moduleNames.forEachIndexed { index, label ->
                Tab(
                    selected = selectedModule == index,
                    onClick = { selectedModule = index },
                    text = { Text(label, maxLines = 1, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        val nestedAnalysis = analysis?.optJSONObject("analysis") ?: analysis
        when (selectedModule) {
            0 -> StatisticsDataCard(nestedAnalysis, match, details)
            1 -> MatchStandingsModule(match, details)
            2 -> MatchSquadsModule(match, details)
            3 -> MatchRecentMatchesModule(match, details)
            4 -> {
                Text("MAÇ SOHBETİ", fontWeight = FontWeight.Bold)
                MatchChatScreen(match, onPremiumRequired)
            }
        }
        if (analysis == null && !isFinishedStatus(match.status)) {
            Text("Analiz yükleniyor veya sunucuda henüz analiz bulunmuyor.")
        }
        Button(
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color(0xFF087F5B),
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Analizi yenile", fontWeight = FontWeight.Bold) }
        Text("Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. Kesin sonuç garantisi vermez.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun HalfPredictionTable(title: String, data: JSONObject?) {
    val firstHalf = title.startsWith("İLK")
    val period = if (firstHalf) "İlk yarı" else "İkinci yarı"
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PredictionMarketLine("$period toplam gol olur / olmaz", data?.optJSONObject("total"),
                    "GOL OLUR", "GOL OLMAZ")
                HorizontalDivider()
                PredictionMarketLine("$period ev sahibi gol atar / atamaz", data?.optJSONObject("home"),
                    "EV SAHİBİ ATAR", "EV SAHİBİ ATAMAZ")
                HorizontalDivider()
                PredictionMarketLine("$period deplasman gol atar / atamaz", data?.optJSONObject("away"),
                    "DEPLASMAN ATAR", "DEPLASMAN ATAMAZ")
            }
        }
    }
}

@Composable
private fun PredictionMarketLine(
    label: String,
    data: JSONObject?,
    yesLabel: String,
    noLabel: String
) {
    val available = data?.optBoolean("available", false) == true
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontWeight = FontWeight.SemiBold)
        if (!available) {
            Text(data?.stringAny("reason") ?: "Bu yarı için güvenilir tahmin verisi bekleniyor.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val rawYes = data.optDouble("olur", Double.NaN)
            val rawNo = data.optDouble("olmaz", Double.NaN)
            if (!rawYes.isFinite() || !rawNo.isFinite() ||
                rawYes !in 0.0..100.0 || rawNo !in 0.0..100.0) {
                Text("Tahmin yüzdeleri geçersiz; veri bekleniyor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val total = (rawYes + rawNo).takeIf { it > 0.0 } ?: 100.0
                val yes = (rawYes / total * 100.0).toInt().coerceIn(0, 100)
                val no = 100 - yes
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("$yesLabel %$yes", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.ExtraBold,
                        style = MaterialTheme.typography.labelMedium)
                    Text("$noLabel %$no", color = Color(0xFFF87171), fontWeight = FontWeight.ExtraBold,
                        style = MaterialTheme.typography.labelMedium)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(9.dp)
                        .background(Color(0xFF26352F), RoundedCornerShape(50)),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (yes > 0) {
                        Box(Modifier.weight(yes.toFloat()).fillMaxHeight()
                            .background(Color(0xFF22C55E), RoundedCornerShape(50)))
                    }
                    if (no > 0) {
                        Box(Modifier.weight(no.toFloat()).fillMaxHeight()
                            .background(Color(0xFFF87171), RoundedCornerShape(50)))
                    }
                }
            }
        }
    }
}

@Composable
private fun PredictionCard(data: JSONObject?) {
    if (data == null) {
        Card(Modifier.fillMaxWidth()) {
            Text(
                "Bu tahmin için henüz sunucudan veri gelmedi.",
                Modifier.padding(16.dp)
            )
        }
        return
    }

    val prediction = data.optJSONObject("prediction") ?: data
    val available = prediction.optBoolean("available", true)
    val yes = prediction.optDouble(
        "yesPercentage",
        prediction.optDouble("yes", prediction.optDouble("olur", Double.NaN))
    )
    val no = prediction.optDouble(
        "noPercentage",
        prediction.optDouble("no", prediction.optDouble("olmaz", Double.NaN))
    )

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            if (!available) {
                Text(
                    prediction.stringAny("reason").ifBlank {
                        "Bu dönem için henüz kullanılabilir tahmin yok."
                    }
                )
            } else if (yes.isNaN() || no.isNaN()) {
                Text("Tahmin yüzdeleri sunucu yanıtında bulunamadı.")
            } else {
                Text(
                    if (yes >= 50) "OLUR" else "OLMAZ",
                    color = if (yes >= 50)
                        MaterialTheme.colorScheme.primary
                    else Color(0xFFDC2626),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("OLUR  ${yes.toInt()}%", color = Color(0xFF22C55E), fontWeight = FontWeight.Bold)
                    Text("OLMAZ  ${no.toInt()}%", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().height(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(Modifier.weight(yes.toFloat().coerceAtLeast(0.1f)).fillMaxHeight().background(Color(0xFF22C55E)))
                    Box(Modifier.weight(no.toFloat().coerceAtLeast(0.1f)).fillMaxHeight().background(MaterialTheme.colorScheme.error))
                }
            }
            Text(
                "Güncelleme: ${data.stringAny("updatedAt", "calculatedAt")}",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun PreMatchDataCard(data: JSONObject?) {
    if (data == null) {
        Text("Geçmiş karşılaşma analizi hazırlanıyor.")
        return
    }

    if (!data.optBoolean("available", false)) {
        Text(data.stringAny("reason").ifBlank {
            "Bu eşleşme için yeterli geçmiş karşılaşma verisi yok."
        })
        return
    }

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("İncelenen maç: ${data.optInt("sampleSize")}")
            Text(
                "Galibiyet / beraberlik / mağlubiyet: " +
                    "${data.optInt("homeWins")} / ${data.optInt("draws")} / " +
                    "${data.optInt("awayWins")}"
            )
            Text("Ortalama toplam gol: ${data.optDouble("averageGoals", 0.0)}")
            Text("1,5 üst görülen maç: %${data.optDouble("over15Percent", 0.0).toInt()}")
            Text("2,5 üst görülen maç: %${data.optDouble("over25Percent", 0.0).toInt()}")
            Text("Karşılıklı gol görülen maç: %${data.optDouble("bothTeamsScoredPercent", 0.0).toInt()}")
            Text(
                "Bu bölüm geçmiş eşleşmelerin özetidir; kesin sonuç veya kalibre edilmiş tahmin değildir.",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun StatisticsDataCard(
    analysis: JSONObject?,
    match: MatchItem,
    details: JSONObject?
) {
    // Finished fixtures have no live analysis response; show the saved final
    // statistics from the completed-match details endpoint instead.
    val stats = analysis?.optJSONObject("statistics")
        ?: details?.optJSONObject("statistics")
    if (stats == null) {
        Text("İstatistik verisi henüz mevcut değil.")
        return
    }
    val rows = listOf(
        "Şut" to "shots", "İsabetli şut" to "shotsOnTarget",
        "Topa sahip olma" to "possession", "Korner" to "corners",
        "Toplam atak" to "attacks", "Tehlikeli atak" to "dangerousAttacks",
        "Sarı kart" to "yellowCards", "Kırmızı kart" to "redCards",
        "Faul" to "fouls", "Kaleci kurtarışı" to "saves", "Beklenen gol (xG)" to "xg"
    )
    fun valid(v: Any?) = v != null && v != JSONObject.NULL && v.toString().isNotBlank()
    @Composable
    fun teamPanel(title: String, keySuffix: String, tint: Color) {
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(title, color = Color(0xFFE8A16A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                rows.forEach { (label, key) ->
                    val value = stats.opt(key + keySuffix)
                    if (valid(value)) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, style = MaterialTheme.typography.labelSmall)
                                Text(value.toString(), color = Color(0xFFE8A16A), fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            val number = value.toString().replace("%", "").replace(",", ".")
                                .toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                            val max = when (key) {
                                "possession" -> 100.0
                                "shots", "shotsOnTarget", "corners", "yellowCards", "redCards", "fouls", "saves" -> 25.0
                                "xg" -> 5.0
                                else -> maxOf(number, 1.0)
                            }
                            LinearProgressIndicator(
                                progress = { (number / max).coerceIn(0.0, 1.0).toFloat() },
                                modifier = Modifier.fillMaxWidth().height(5.dp),
                                color = tint,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top) {
        Box(Modifier.weight(1f)) { teamPanel(match.home, "Home", Color(0xFF22C55E)) }
        Box(Modifier.weight(1f)) { teamPanel(match.away, "Away", Color(0xFFF87171)) }
    }
    val hasHome = rows.any { valid(stats.opt(it.second + "Home")) }
    val hasAway = rows.any { valid(stats.opt(it.second + "Away")) }
    if (!hasHome && !hasAway) {
        Text("Sağlayıcı ev/deplasman ayrıntısını sunmadığı için karşılaştırmalı değerler henüz yok.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MatchContextDetailsCard(match: MatchItem, details: JSONObject?) {
    val lineups = details?.optJSONObject("lineups")
    val homeLineup = lineups?.optJSONObject("home")
        ?: lineups?.optJSONObject("homeTeam")
    val awayLineup = lineups?.optJSONObject("away")
        ?: lineups?.optJSONObject("awayTeam")

    fun players(side: JSONObject?): JSONArray? =
        side?.optJSONArray("starters")
            ?: side?.optJSONArray("startingXI")
            ?: side?.optJSONArray("starting_xi")
            ?: side?.optJSONArray("players")

    fun playerName(item: JSONObject): String {
        val player = item.optJSONObject("player") ?: item
        return player.stringAny("name", "playerName", "player_name", "title")
    }

    fun playerLine(item: JSONObject): String {
        val player = item.optJSONObject("player") ?: item
        val number = item.stringAny("shirt_number", "shirtNumber", "number", "shirt")
            .ifBlank { player.stringAny("shirt_number", "shirtNumber", "number", "shirt") }
        val position = item.stringAny("position", "positionName", "position_name")
            .ifBlank { player.stringAny("position", "positionName", "position_name") }
        val name = playerName(item).ifBlank { "Futbolcu" }
        return listOf(number, name, position).filter { it.isNotBlank() }.joinToString(" • ")
    }

    fun arrayFrom(value: Any?, vararg keys: String): JSONArray? {
        if (value is JSONArray) return value
        if (value is JSONObject) {
            keys.forEach { key ->
                value.optJSONArray(key)?.let { return it }
            }
            value.optJSONArray("data")?.let { return it }
        }
        return null
    }

    fun normalized(value: String): String =
        value.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]"), "")

    fun findTeamRow(rows: JSONArray?, teamName: String, teamId: String): JSONObject? {
        if (rows == null) return null
        val target = normalized(teamName)
        for (index in 0 until rows.length()) {
            val row = rows.optJSONObject(index) ?: continue
            val team = row.optJSONObject("team")
            val rowTeamId = team?.stringAny("id")
                ?: row.stringAny("team_id", "teamId")
            if (teamId.isNotBlank() && rowTeamId == teamId) return row
            val name = team?.stringAny("name", "title")
                ?: row.stringAny("teamName", "team_name", "name")
            if (normalized(name) == target && target.isNotBlank()) return row
        }
        return null
    }

    fun tableText(row: JSONObject?): String {
        if (row == null) return "Sıralama verisi yok"
        val position = row.stringAny("overallLeaguePosition", "position", "rank")
        val points = row.stringAny("overallLeaguePTS", "points", "pts")
        val played = row.stringAny("overallLeaguePlayed", "played", "matches")
        val formValue = row.opt("formGuide") ?: row.opt("form")
        val formText = when (formValue) {
            is JSONObject -> formValue.stringAny("form", "guide", "results")
            is JSONArray -> (0 until formValue.length()).joinToString("") { formValue.optString(it) }
            else -> formValue?.toString().orEmpty()
        }
        return buildString {
            if (position.isNotBlank()) append(position).append(". sıra")
            if (points.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(points).append(" puan")
            }
            if (played.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append(played).append(" maç")
            }
            if (formText.isNotBlank()) {
                if (isNotEmpty()) append(" • ")
                append("Form ").append(formText)
            }
            if (isEmpty()) append("Sıralama verisi yok")
        }
    }

    val standingsRows = arrayFrom(details?.opt("standings"), "standings", "table", "rows")
    val formRows = arrayFrom(details?.opt("form"), "form", "standings", "rows")
    val goalTeamIds = details?.optJSONObject("providerTeamIds")?.optJSONObject("goal")
    val homeGoalId = goalTeamIds?.stringAny("home").orEmpty()
    val awayGoalId = goalTeamIds?.stringAny("away").orEmpty()
    val homeStanding = findTeamRow(standingsRows, match.home, homeGoalId)
        ?: findTeamRow(formRows, match.home, homeGoalId)
    val awayStanding = findTeamRow(standingsRows, match.away, awayGoalId)
        ?: findTeamRow(formRows, match.away, awayGoalId)
    val homePlayers = players(homeLineup)
    val awayPlayers = players(awayLineup)

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("TAKIM SIRALAMASI VE FORM", fontWeight = FontWeight.Bold)
            if (details == null) {
                Text("Takım sıralaması ve form bilgileri yükleniyor…",
                    style = MaterialTheme.typography.bodySmall)
            } else if (standingsRows == null && formRows == null) {
                Text("Bu maçın lig sırası ve form verisi sağlayıcıda henüz bulunamadı.",
                    style = MaterialTheme.typography.bodySmall)
            } else {
                Text("${match.home}: ${tableText(homeStanding)}",
                    style = MaterialTheme.typography.bodySmall)
                Text("${match.away}: ${tableText(awayStanding)}",
                    style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
            Text("İLK 11 VE FUTBOLCULAR", fontWeight = FontWeight.Bold)
            if (homePlayers == null && awayPlayers == null) {
                Text("İlk 11 henüz yayımlanmadı veya sağlayıcı bu maç için kadro sunmuyor. Kadro verisi geldiğinde burada görünecek.",
                    style = MaterialTheme.typography.bodySmall)
            } else {
                listOf(
                    Triple(match.home, homeLineup, homePlayers),
                    Triple(match.away, awayLineup, awayPlayers)
                ).forEach { (teamName, lineup, squad) ->
                    if (squad != null) {
                        val formation = lineup?.stringAny("formation").orEmpty()
                        val confirmed = lineup?.opt("confirmed")
                        val lineupLabel = when (confirmed) {
                            true -> " • Resmi 11"
                            false -> " • Tahmini 11"
                            else -> ""
                        }
                        Text(
                            teamName + (if (formation.isNotBlank()) " • $formation" else "") +
                                lineupLabel,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodySmall
                        )
                        for (index in 0 until minOf(squad.length(), 11)) {
                            val player = squad.optJSONObject(index) ?: continue
                            val playerObject = player.optJSONObject("player") ?: player
                            val photo = playerObject.stringAny(
                                "image_url", "image", "photo", "photoUrl", "picture"
                            ).ifBlank {
                                player.stringAny("image_url", "image", "photo", "photoUrl", "picture")
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (photo.startsWith("http")) {
                                    AsyncImage(
                                        model = photo,
                                        contentDescription = playerName(player),
                                        modifier = Modifier.size(32.dp),
                                        contentScale = ContentScale.Crop
                                    )
                                }
                                Text(playerLine(player), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            val source = details?.stringAny("lineupSource", "standingsSource").orEmpty()
            if (source.isNotBlank()) {
                Text("Veri kaynağı: $source",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun MatchEventsPanel(match: MatchItem, details: JSONObject?) {
    val events = details?.optJSONArray("events")
    fun eventSide(item: JSONObject): String {
        val team = item.optJSONObject("team")
        val side = item.stringAny("side", "teamSide", "team_side", "participant")
        if (side.equals("home", true) || side.equals("1", true)) return "home"
        if (side.equals("away", true) || side.equals("2", true)) return "away"
        val teamName = team?.stringAny("name") ?: item.stringAny("teamName", "team_name")
        return when {
            teamName.equals(match.home, true) -> "home"
            teamName.equals(match.away, true) -> "away"
            else -> ""
        }
    }
    @Composable
    fun sidePanel(team: String, side: String, tint: Color) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.08f))) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(team, color = tint, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                var count = 0
                if (events != null) {
                    for (i in 0 until events.length()) {
                        val item = events.optJSONObject(i) ?: continue
                        if (eventSide(item) != side) continue
                        count++
                        val minute = item.stringAny("minute", "time", "elapsed", "elapsed_time")
                        val addedMinute = item.stringAny("addedMinute", "added_minute", "added")
                        val player = item.optJSONObject("player")?.stringAny("name")
                            ?: item.stringAny("playerName", "player_name", "player", "name")
                        val incomingPlayer = item.optJSONObject("subInPlayer")?.stringAny("name")
                            ?: item.optJSONObject("sub_in_player")?.stringAny("name")
                            ?: item.stringAny("subInPlayerName", "sub_in_player_name")
                        val assist = item.optJSONObject("assist")?.stringAny("name")
                            ?: item.stringAny("assistName", "assist_name")
                        val type = item.stringAny(
                            "type", "kind", "incident", "event_type", "eventType", "category"
                        )
                        val detail = item.stringAny("detail", "comments", "description")
                        val isOwnGoal = MatchEventRules.isOwnGoal(item)
                        val isPenalty = MatchEventRules.isPenalty(item)
                        val eventLabel = "$type $detail".trim().lowercase(Locale.ROOT)
                        val isGoalEvent = eventLabel.contains("goal") || eventLabel.contains("gol")
                        val isSubstitution = eventLabel.contains("sub") ||
                            eventLabel.contains("change") || eventLabel.contains("değiş")
                        val symbol = when {
                            eventLabel.contains("red") || eventLabel.contains("kırmızı") -> "🟥"
                            eventLabel.contains("yellow") || eventLabel.contains("sarı") -> "🟨"
                            isGoalEvent -> "⚽"
                            isPenalty || eventLabel.contains("penalty") || eventLabel.contains("penaltı") -> "🎯"
                            eventLabel.contains("corner") || eventLabel.contains("korner") -> "🚩"
                            isSubstitution -> "🔁"
                            else -> "•"
                        }
                        Text(buildString {
                            append(symbol).append(" ").append(minute.ifBlank { "—" })
                            if (addedMinute.isNotBlank()) append("+").append(addedMinute)
                            append("'")
                            if (isSubstitution) {
                                if (player.isNotBlank()) append("  Çıkan: ").append(player)
                                if (incomingPlayer.isNotBlank()) append(" · Giren: ").append(incomingPlayer)
                            } else if (player.isNotBlank()) {
                                append("  ").append(player)
                            }
                            if (isOwnGoal) append(" · Kendi kalesine")
                            if (isPenalty || eventLabel.contains("penalty") || eventLabel.contains("penaltı")) append(" · Penaltı")
                            if (assist.isNotBlank() && isGoalEvent) append(" (").append(assist).append(")")
                            if (type.isNotBlank() || detail.isNotBlank()) {
                                append("\n").append(listOf(type, detail).filter { it.isNotBlank() }.joinToString(" · "))
                            }
                        }, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (count == 0) Text("Bu takım için olay verisi henüz yok.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("MAÇ OLAYLARI", fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f)) { sidePanel(match.home, "home", Color(0xFF16A34A)) }
            Box(Modifier.weight(1f)) { sidePanel(match.away, "away", Color(0xFF2563EB)) }
        }
    }
}

@Composable
private fun MatchStandingsModule(match: MatchItem, details: JSONObject?) {
    val rows = details?.optJSONObject("standings")?.optJSONArray("standings")
        ?: details?.optJSONObject("standings")?.optJSONArray("table")
        ?: details?.optJSONArray("standings")
        ?: details?.optJSONObject("standings")?.optJSONArray("rows")
    val ids = details?.optJSONObject("providerTeamIds")?.optJSONObject("goal")
    fun norm(s: String) = s.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
    fun find(name: String, id: String): JSONObject? {
        if (rows == null) return null
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val team = row.optJSONObject("team")
            val rowId = team?.stringAny("id") ?: row.stringAny("team_id", "teamId")
            val rowName = team?.stringAny("name") ?: row.stringAny("teamName", "team_name", "name")
            if ((id.isNotBlank() && rowId == id) || norm(rowName) == norm(name)) return row
        }
        return null
    }
    @Composable
    fun team(name: String, row: JSONObject?, tint: Color) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.08f))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(name, color = tint, fontWeight = FontWeight.Bold)
                if (row == null) Text("Puan durumu verisi bulunamadı.", style = MaterialTheme.typography.bodySmall)
                else {
                    Text("Sıra: " + row.stringAny("overallLeaguePosition", "position", "rank").ifBlank { "—" })
                    Text("Puan: " + row.stringAny("overallLeaguePTS", "points", "pts").ifBlank { "—" })
                    Text("Oynanan: " + row.stringAny("overallLeaguePlayed", "played", "matches").ifBlank { "—" })
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("LİG PUAN DURUMU", fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { team(match.home, find(match.home, ids?.stringAny("home").orEmpty()), Color(0xFF16A34A)) }
            Box(Modifier.weight(1f)) { team(match.away, find(match.away, ids?.stringAny("away").orEmpty()), Color(0xFF2563EB)) }
        }
    }
}

@Composable
private fun MatchSquadsModule(match: MatchItem, details: JSONObject?) {
    val lineups = details?.optJSONObject("lineups")
    val home = lineups?.optJSONObject("home") ?: lineups?.optJSONObject("homeTeam")
    val away = lineups?.optJSONObject("away") ?: lineups?.optJSONObject("awayTeam")
    fun squad(side: JSONObject?): JSONArray? = side?.optJSONArray("starters")
        ?: side?.optJSONArray("startingXI") ?: side?.optJSONArray("starting_xi")
        ?: side?.optJSONArray("players")
    @Composable
    fun team(name: String, data: JSONObject?, tint: Color) {
        val players = squad(data)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.07f))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(name, color = tint, fontWeight = FontWeight.Bold)
                Text("İlk 11 / açıklanan futbolcular", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                if (players == null || players.length() == 0) Text("Kadro henüz yayımlanmadı.", style = MaterialTheme.typography.bodySmall)
                else for (i in 0 until players.length()) {
                    val p = players.optJSONObject(i) ?: continue
                    val player = p.optJSONObject("player") ?: p
                    val number = p.stringAny("shirt_number", "shirtNumber", "number")
                    val nameText = player.stringAny("name", "playerName").ifBlank { "Futbolcu" }
                    Text((if (number.isNotBlank()) "$number • " else "") + nameText, style = MaterialTheme.typography.bodySmall)
                }
                val bench = data?.optJSONArray("substitutes") ?: data?.optJSONArray("bench")
                if (bench != null && bench.length() > 0) {
                    HorizontalDivider()
                    Text("Yedekler", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                    for (i in 0 until bench.length()) {
                        val p = bench.optJSONObject(i) ?: continue
                        val player = p.optJSONObject("player") ?: p
                        Text(player.stringAny("name", "playerName").ifBlank { "Futbolcu" }, style = MaterialTheme.typography.bodySmall)
                    }
                } else Text("Yedek kadro sağlayıcıdan gelmedi.", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("TAKIM KADROLARI", fontWeight = FontWeight.Bold)
        team(match.home, home, Color(0xFF16A34A))
        team(match.away, away, Color(0xFF2563EB))
    }
}

@Composable
private fun MatchRecentMatchesModule(match: MatchItem, details: JSONObject?) {
    val form = details?.optJSONObject("form")
    @Composable
    fun team(name: String, color: Color, keys: List<String>) {
        val row = form?.optJSONArray("standings")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .firstOrNull { (it.optJSONObject("team")?.stringAny("name") ?: it.stringAny("teamName", "team_name", "name")).equals(name, true) }
        } ?: form?.optJSONArray("rows")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
                .firstOrNull { (it.optJSONObject("team")?.stringAny("name") ?: it.stringAny("teamName", "team_name", "name")).equals(name, true) }
        }
        val raw = row?.let { r -> keys.firstNotNullOfOrNull { k -> r.opt(k)?.takeIf { it != JSONObject.NULL } } }
        val text = when (raw) {
            is JSONArray -> (0 until raw.length()).joinToString("  ") { raw.optString(it) }
            is JSONObject -> raw.stringAny("form", "guide", "results")
            else -> raw?.toString().orEmpty()
        }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.08f))) {
            Column(Modifier.padding(12.dp)) {
                Text(name, color = color, fontWeight = FontWeight.Bold)
                Text(if (text.isNotBlank()) "Son maç formu: $text" else "Son 5 maçın skor ve rakip bilgileri sağlayıcıdan gelmedi.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("SON 5 KARŞILAŞMA", fontWeight = FontWeight.Bold)
        team(match.home, Color(0xFF16A34A), listOf("formGuide", "form", "recentForm", "recent_form"))
        team(match.away, Color(0xFF2563EB), listOf("formGuide", "form", "recentForm", "recent_form"))
    }
}

@Composable
private fun StatisticsScreen(
    history: JSONObject?,
    onRefresh: () -> Unit
) {
    val groups = history?.optJSONArray("matches")
        ?: history?.optJSONArray("predictions") ?: JSONArray()
    val predictions = JSONArray()
    for (groupIndex in 0 until groups.length()) {
        val group = groups.optJSONObject(groupIndex) ?: continue
        val nested = group.optJSONArray("predictions")
        if (nested != null) {
            for (predictionIndex in 0 until nested.length()) {
                nested.optJSONObject(predictionIndex)?.let { predictions.put(it) }
            }
        } else if (group.has("probability")) predictions.put(group)
    }
    val total = predictions.length()
    // İstatistik kanalında aynı maç yalnızca bir kez puanlanır.
    // Öncelik maçın kalanına ait ana OLUR/OLMAZ tahminindedir; bu yoksa
    // en son sonuçlanmış devre toplam-gol tahmini kullanılır.
    val accuracyRecords = buildList {
        for (index in 0 until predictions.length()) {
            val item = predictions.optJSONObject(index) ?: continue
            val raw = item.optDouble("probability", Double.NaN)
            if (!raw.isFinite() || raw < 0.0) continue
            val probability = if (raw in 0.0..1.0) raw * 100.0 else raw
            if (probability !in 0.0..100.0) continue
            val matchId = item.optString("matchId")
            val predictionType = item.optString("predictionType")
            if (matchId.isBlank() || predictionType.isBlank()) continue
            val outcome = if (item.has("outcome") && !item.isNull("outcome")) {
                item.optBoolean("outcome")
            } else null
            add(
                PredictionAccuracyRecord(
                    matchId = matchId,
                    predictionType = predictionType,
                    probabilityPercent = probability,
                    outcome = outcome,
                    resolved = item.optBoolean("resolved", outcome != null),
                    minute = item.optDouble("minute", 0.0),
                    addedMinute = item.optDouble("addedMinute", 0.0),
                    createdAt = item.optString("createdAt")
                )
            )
        }
    }
    val latestPredictions = PredictionAccuracyRules.onePerMatch(accuracyRecords)
    val resolvedPredictions = latestPredictions.filter { it.resolved && it.outcome != null }
    val resolved = resolvedPredictions.size
    val correct = resolvedPredictions.count { PredictionAccuracyRules.isCorrect(it) }
    val rate = StatisticsService.percentage(correct, resolved)
    val failed = (resolved - correct).coerceAtLeast(0)
    val goalYes = resolvedPredictions.count { it.probabilityPercent >= 50.0 }
    val goalNo = (resolved - goalYes).coerceAtLeast(0)

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Tahmin başarı oranı", style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp)) {
                    Text("$correct", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    Text("Doğru")
                }
            }
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp)) {
                    Text("$failed", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFDC2626))
                    Text("Yanlış")
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp)) {
                    Text("$goalYes", style = MaterialTheme.typography.headlineMedium)
                    Text("Gol olur")
                }
            }
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp)) {
                    Text("$goalNo", style = MaterialTheme.typography.headlineMedium)
                    Text("Gol olmaz")
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                if (resolved > 0) {
                    Text("$rate%", style = MaterialTheme.typography.displayMedium)
                    Text("Doğru maç: $correct")
                    Text("Yanlış maç: $failed")
                    Text("Puanlanan maç: $resolved")
                    Text("Gol olur tahmini: $goalYes • Gol olmaz tahmini: $goalNo")
                } else {
                    Text(
                        "Henüz sonuçlanmış tahmin yok.",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text("Tahmin kayıt sayısı: $total")
                Text(
                    "Her tamamlanan maç yalnızca bir kez puanlanır. Aynı maçın tekrar tahminleri ayrı doğru/yanlış olarak sayılmaz."
                )
            }
        }
        Button(onClick = onRefresh) { Text("Verileri yenile") }
        Text(
            "Henüz yeterli sonuç kaydı yoksa başarı oranı %0 görünür. " +
                "Bu, modelin başarısız olduğu anlamına gelmez."
        )
    }
}

@Composable
private fun HistoryScreen(history: JSONObject?) {
    val sourceRows = history?.optJSONArray("matches")
        ?: history?.optJSONArray("predictions")
        ?: history?.optJSONArray("history")
        ?: JSONArray()
    var selectedFilter by remember { mutableStateOf("Tümü") }

    fun percent(item: JSONObject): Double? {
        val raw = item.optDouble("probability", Double.NaN)
        if (!raw.isFinite() || raw < 0.0) return null
        val value = if (raw in 0.0..1.0) raw * 100.0 else raw
        return value.takeIf { it in 0.0..100.0 }
    }

    val rows = (0 until sourceRows.length()).mapNotNull { sourceRows.optJSONObject(it) }
    fun predictions(match: JSONObject): List<JSONObject> {
        val array = match.optJSONArray("predictions") ?: JSONArray()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }
    fun status(match: JSONObject): String {
        val markets = predictions(match).filter { percent(it) != null }
        if (markets.isEmpty()) return "Bekliyor"
        val resolved = markets.filter { !it.isNull("outcome") }
        if (resolved.isEmpty()) return "Bekliyor"
        val allResolved = resolved.size == markets.size
        val allCorrect = allResolved && resolved.all { item ->
            val p = percent(item) ?: return@all false
            (p >= 50.0) == item.optBoolean("outcome")
        }
        return when {
            allCorrect -> "Doğru"
            resolved.any { item ->
                val p = percent(item) ?: return@any false
                (p >= 50.0) != item.optBoolean("outcome")
            } -> "Yanlış"
            else -> "Bekliyor"
        }
    }

    val correctCount = rows.count { status(it) == "Doğru" }
    val failedCount = rows.count { status(it) == "Yanlış" }
    val pendingCount = rows.count { status(it) == "Bekliyor" }
    val filteredRows = rows.filter { selectedFilter == "Tümü" || status(it) == selectedFilter }

    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("TAHMİN MERKEZİ", color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text("Geçmişim", color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                Text("Kaydedilen OLUR / OLMAZ tahminlerinin maç maç takibi",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
            ) {
                Text("CANLI TAKİP", Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold)
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("TEST DÖNEMİ", color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Text(if (rows.isEmpty()) "Yeni ölçüm dönemi başladı" else "${rows.size} maçlık kayıt alanı",
                    color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                Text(
                    if (rows.isEmpty()) "Yeni tahminler burada birikmeye başlayacak. Sonuçlanmayan maçlar beklemede kalır."
                    else "Yalnızca sonucu gelen tahminler başarı hesabına katılır. Bekleyen kayıtlar başarı veya başarısızlık sayılmaz.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HistoryMetric("DOĞRU", correctCount.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    HistoryMetric("YANLIŞ", failedCount.toString(), MaterialTheme.colorScheme.error, Modifier.weight(1f))
                    HistoryMetric("BEKLİYOR", pendingCount.toString(), MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Tümü", "Bekliyor", "Doğru", "Yanlış").forEach { filter ->
                val active = selectedFilter == filter
                Surface(
                    onClick = { selectedFilter = filter },
                    shape = RoundedCornerShape(50),
                    color = if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(filter, Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        color = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (filteredRows.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("◷", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.displaySmall)
                    Text(
                        if (rows.isEmpty()) "Henüz yeni dönem tahmini yok"
                        else "Bu filtrede kayıt bulunmuyor",
                        color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (rows.isEmpty()) "Canlı maçlarda üretilen yeni tahminler otomatik olarak burada görünecek."
                        else "Yeni sonuçlar geldikçe bu alan güncellenecek.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                items(filteredRows, key = { it.stringAny("matchId", "match_id", "id").ifBlank { it.toString() } }) { match ->
                    val markets = predictions(match)
                    val state = status(match)
                    val stateColor = when (state) {
                        "Doğru" -> MaterialTheme.colorScheme.primary
                        "Yanlış" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(match.stringAny("league").ifBlank { "Lig bilgisi yok" },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        match.stringAny("home", "homeTeam") + "  •  " +
                                            match.stringAny("away", "awayTeam"),
                                        color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                                }
                                Surface(color = stateColor.copy(alpha = 0.13f),
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, stateColor.copy(alpha = 0.45f))) {
                                    Text(state.uppercase(), Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        color = stateColor, style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold)
                                }
                            }
                            Divider(color = MaterialTheme.colorScheme.outlineVariant)
                            markets.forEach { item ->
                                val type = item.stringAny("predictionType", "prediction_type")
                                val marketName = when (type) {
                                    "first_half_total" -> "İlk yarı • Gol olur"
                                    "first_half_home" -> "İlk yarı • Ev sahibi gol atar"
                                    "first_half_away" -> "İlk yarı • Deplasman gol atar"
                                    "second_half_total" -> "İkinci yarı • Gol olur"
                                    "second_half_home" -> "İkinci yarı • Ev sahibi gol atar"
                                    "second_half_away" -> "İkinci yarı • Deplasman gol atar"
                                    else -> type.replace('_', ' ').replaceFirstChar { it.uppercase() }
                                }
                                val p = percent(item)
                                val isResolved = !item.isNull("outcome")
                                val correct = isResolved && p != null &&
                                    ((p >= 50.0) == item.optBoolean("outcome"))
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(marketName, color = MaterialTheme.colorScheme.onSurface,
                                            style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                        Text(
                                            if (isResolved) if (correct) "Sonuç doğru" else "Sonuç yanlış"
                                            else "Sonuç bekleniyor",
                                            color = if (!isResolved) MaterialTheme.colorScheme.tertiary
                                                else if (correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text(p?.let { "%${"%.1f".format(Locale.US, it)}" } ?: "—",
                                        color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(match.stringAny("createdAt", "created_at"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryMetric(label: String, value: String, tint: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.22f))
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(value, color = tint, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold)
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
    }
}




@Composable
private fun AiScreen(match: MatchItem? = null, currentAnalysis: JSONObject? = null, onPremiumRequired: () -> Unit = {}) {
    val context = LocalContext.current
    val messages = remember { mutableStateListOf<Pair<String, String>>() }
    var message by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var serviceStatus by remember { mutableStateOf("Yapay zekâ bağlantısı kontrol ediliyor...") }

    LaunchedEffect(Unit) {
        Backend.get("/api/ai/health") { response ->
            serviceStatus = when {
                response != null && response.optBoolean("success") &&
                    response.optBoolean("configured") && response.optString("mode") == "openai" ->
                    "Yapay zekâ servisi hazır."
                response?.optBoolean("success") == true && response.optBoolean("fallback") ->
                    "Yerel yardımcı hazır; OpenAI bağlantısı kapalıysa maç verisiyle yanıt verecek."
                response?.optBoolean("success") == true ->
                    "AI endpoint bulundu; çevrimiçi AI anahtarı yapılandırılmamış."
                else -> "Yerel yardımcı hazır; çevrimiçi AI sunucusu bulunamadı."
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Sohbet asistanı", style = MaterialTheme.typography.titleLarge)
        if (match != null) {
            Text(
                "Seçili maç: ${match.home} - ${match.away}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            serviceStatus,
            color = if (serviceStatus.contains("hazır") || serviceStatus.contains("aktif")) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.labelMedium
        )
        Text(
            "Gol Radarı ve futbol hakkında sorularını sorabilirsin. " +
                "Asistan gerçek zamanlı maç verisi paylaşılmadıysa skor uydurmaz."
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(messages) { item ->
                val isUser = item.first == "user"
                Surface(
                    color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            if (isUser) "Sen" else "Gol Radarı AI",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(item.second)
                    }
                }
            }
        }
        OutlinedTextField(
            value = message,
            onValueChange = { if (it.length <= 4000) message = it },
            label = { Text("Mesajını yaz") },
            modifier = Modifier.fillMaxWidth(),
            enabled = !sending,
            maxLines = 4
        )
        Button(
            onClick = {
                if (!MembershipService.isPremium(context)) {
                    serviceStatus = "Mesaj göndermek için Premium üyelik gerekiyor."
                    onPremiumRequired()
                } else {
                    val question = message.trim()
                    if (question.isNotEmpty() && !sending) {
                    val history = JSONArray()
                    messages.takeLast(12).forEach { item ->
                        if (item.first == "user" || item.first == "assistant") {
                            history.put(
                                JSONObject()
                                    .put("role", item.first)
                                    .put("content", item.second)
                            )
                        }
                    }
                    messages.add("user" to question)
                    messages.add("assistant" to "Yanıt hazırlanıyor...")
                    message = ""
                    sending = true
                    Backend.post(
                        "/api/ai/chat",
                        JSONObject()
                            .put("message", question)
                            .put("history", history)
                            .put("matchId", match?.id)
                    ) { response ->
                        sending = false
                        if (messages.lastOrNull()?.second == "Yanıt hazırlanıyor...") {
                            messages.removeAt(messages.lastIndex)
                        }
                        val answer = if (response?.optBoolean("success") == true) {
                            if (response.optString("mode") == "local_fallback") {
                                serviceStatus = "Yerel yardımcı mod aktif; OpenAI bağlantısı kullanılamıyor."
                            }
                            response.optString("answer")
                        } else {
                            serviceStatus = "Yerel yardımcı mod aktif; çevrimiçi AI yanıt veremedi."
                            localAssistantReply(question, match, currentAnalysis)
                        }
                        messages.add("assistant" to answer)
                    }
                    }
                }
            },
            enabled = message.isNotBlank() && !sending,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (sending) "Yanıt hazırlanıyor..." else "Gönder")
        }
    }
}
@Composable
private fun HelpScreen(
    initialName: String,
    initialEmail: String,
    onAi: () -> Unit,
    onSubmit: (String, String, String, String) -> Unit,
    submitting: Boolean,
    resultMessage: String
) {
    var name by remember { mutableStateOf(initialName) }
    var email by remember { mutableStateOf(initialEmail) }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Yardım ve destek", style = MaterialTheme.typography.titleLarge)
        Text("Maçlar ekranından bir karşılaşma seçerek analiz detaylarına ulaşabilirsin.")
        Text("OLUR / OLMAZ göstergeleri modelin hesapladığı olasılığı ifade eder.")
        Text("Tahminler kesin sonuç veya kazanç garantisi vermez.")
        Button(onClick = onAi, modifier = Modifier.fillMaxWidth()) {
            Text("Yapay zekâ yardım ekranı")
        }
        HorizontalDivider()
        Text("Destek talebi oluştur", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = name, onValueChange = { name = it },
            label = { Text("Ad soyad") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = email, onValueChange = { email = it },
            label = { Text("E-posta") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = subject, onValueChange = { subject = it },
            label = { Text("Konu") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = message, onValueChange = { message = it },
            label = { Text("Mesajın") }, modifier = Modifier.fillMaxWidth(),
            minLines = 4
        )
        if (resultMessage.isNotBlank()) {
            Text(resultMessage, color = if (resultMessage.contains("alındı")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
        Button(
            enabled = !submitting && name.isNotBlank() && email.contains("@") &&
                subject.isNotBlank() && message.isNotBlank(),
            onClick = { onSubmit(name.trim(), email.trim(), subject.trim(), message.trim()) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (submitting) "Gönderiliyor..." else "Destek talebini gönder")
        }
    }
}

@Composable
private fun LoginScreen(
    name: String,
    email: String,
    message: String,
    loading: Boolean,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String) -> Unit
) {
    var registerMode by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf(name) }
    var newEmail by remember { mutableStateOf(email) }
    var password by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .padding(18.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            if (registerMode) "Yeni hesap oluştur" else "Hesabına giriş yap",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )
        if (registerMode) {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("Ad soyad") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        OutlinedTextField(
            value = newEmail,
            onValueChange = { newEmail = it },
            label = { Text("E-posta") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Şifre (en az 8 karakter)") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation()
        )
        if (message.isNotBlank()) {
            Text(message, color = if (message.contains("başar") || message.contains("oluşturuldu")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
        Button(
            enabled = !loading && newEmail.contains("@") && password.isNotBlank() &&
                (!registerMode || newName.isNotBlank()),
            onClick = {
                if (registerMode) onRegister(newName.trim(), newEmail.trim(), password)
                else onLogin(newEmail.trim(), password)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (loading) "İşlem yapılıyor..." else if (registerMode) "Ücretsiz hesap oluştur" else "Giriş yap")
        }
        TextButton(
            enabled = !loading,
            onClick = { registerMode = !registerMode }
        ) {
            Text(if (registerMode) "Zaten hesabım var • Giriş yap" else "Hesabın yok mu? Kayıt ol")
        }
        Text(
            "Hesap işlemleri Firebase Authentication ile güvenli şekilde yürütülür. " +
                "Şifren uygulamada veya kendi sunucumuzda saklanmaz."
        )
    }
}

@Composable
private fun ProfileScreen(
    name: String,
    email: String,
    premium: Boolean,
    onLogin: () -> Unit,
    onPremium: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
    onLegal: () -> Unit,
    onSignOut: () -> Unit
) {
    val green = MaterialTheme.colorScheme.primary
    val text = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val panel = MaterialTheme.colorScheme.surface
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("GOL RADARI", color = muted, style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold)
            Text("Profil", style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold, color = text)
        }
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = CardDefaults.cardColors(containerColor = panel),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        (name.ifBlank { "G" }.firstOrNull()?.uppercase() ?: "G"),
                        Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                        color = green, style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(name.ifBlank { "Misafir kullanıcı" }, color = text,
                        fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(email.ifBlank { "Hesap bilgisi eklenmedi" }, color = muted,
                        style = MaterialTheme.typography.bodySmall)
                    Surface(
                        color = if (premium) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            if (premium) "✦ PREMIUM ÜYE" else "ÜCRETSİZ HESAP",
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            color = if (premium) green else muted,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
        Card(
            onClick = onPremium,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("✦ GOL RADARI PREMIUM", color = green,
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.ExtraBold)
                    Text("Daha derin maç deneyimi", color = text,
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Premium alanını keşfet", color = muted,
                        style = MaterialTheme.typography.bodySmall)
                }
                Text("›", color = green, style = MaterialTheme.typography.headlineLarge)
            }
        }
        Text("HESAP VE UYGULAMA", color = green,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        val menu = listOf(
            Triple("↗", "Giriş / Kayıt", onLogin),
            Triple("◷", "Tahmin geçmişim", onHistory),
            Triple("⚙", "Uygulama ayarları", onSettings),
            Triple("§", "Yasal bilgilendirme", onLegal)
        )
        menu.forEach { item ->
            Card(
                onClick = item.third,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = panel),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(item.first, color = green, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.width(13.dp))
                    Text(item.second, Modifier.weight(1f), color = text,
                        fontWeight = FontWeight.SemiBold)
                    Text("›", color = muted, style = MaterialTheme.typography.titleLarge)
                }
            }
        }
        if (email.isNotBlank()) {
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.errorContainer),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer)
            ) { Text("Oturumu kapat", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun LegalNoticeScreen(
    acceptanceMode: Boolean,
    onBack: () -> Unit,
    onAccept: () -> Unit
) {
    var checked by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("YASAL BİLGİLENDİRME VE SORUMLULUK REDDİ",
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary)
        Text("Önemli: Lütfen uygulamayı kullanmadan önce bu metni dikkatlice okuyun.")
        Text("1. Uygulamanın amacı", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Gol Radarı; futbol karşılaşmalarına ilişkin istatistikleri, geçmiş verileri ve algoritmik olasılık tahminlerini bilgilendirme ve analiz amacıyla sunar. Gösterilen OLUR / OLMAZ ifadeleri ve yüzdeler kesin sonuç değil, model tahminidir.")
        Text("2. Bahis ve kazanç garantisi yoktur", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Uygulama bir bahis sitesi veya bahis aracısı değildir. Uygulama üzerinden bahis kabul edilmez; para yatırma, para çekme, kupon oluşturma ya da bahis işlemi gerçekleştirilmez. Herhangi bir tahmin; kazanç, gelir, başarı veya belirli bir maç sonucunu garanti etmez. Geçmiş performans gelecekteki sonuçların göstergesi değildir.")
        Text("3. Verilerin ve tahminlerin sınırları", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Canlı skorlar, maç dakikaları ve istatistikler üçüncü taraf veri sağlayıcılarından gelebilir. Veriler gecikebilir, eksik veya hatalı olabilir. İnternet bağlantısı, sağlayıcı kesintisi, veri güncelleme aralığı ve teknik sorunlar nedeniyle tahminler anlık değişmeyebilir. Gol Radarı tüm verilerin kesintisiz, eksiksiz veya hatasız olacağını taahhüt etmez.")
        Text("4. Kullanıcı sorumluluğu", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Uygulamadaki içerikler profesyonel finansal, yatırım, hukuki veya bahis tavsiyesi değildir. Kullanıcı, uygulamadaki bilgileri tek başına karar verme veya bahis oynama gerekçesi olarak kullanmamalıdır. Her türlü kararın ve bu kararların sonuçlarının sorumluluğu kullanıcıya aittir. Bahis veya şans oyunlarına katılmayı seçen kişiler, bulundukları yerdeki mevzuata uymakla kendileri yükümlüdür.")
        Text("5. Yaş ve sorumlu davranış", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("18 yaşından küçüklere yönelik değildir. Reşit olmayan kişiler uygulamayı bahis veya şans oyunu amacıyla kullanmamalıdır. Bahis ve şans oyunları maddi kayıp ve bağımlılık riski taşır. Kayıpları telafi etmek amacıyla hareket etmeyin; kontrol kaybı yaşadığınızı düşünüyorsanız destek alın.")
        Text("6. Sorumluluğun kapsamı", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Mevzuatın izin verdiği ölçüde, uygulamada sunulan verilerin veya tahminlerin kullanımından doğabilecek doğrudan ya da dolaylı kayıplar bakımından uygulama geliştiricisi sonuç garantisi vermez. Bu metin, yürürlükteki mevzuattan doğan ve hukuken sınırlandırılamayan tüketici veya kullanıcı haklarını ortadan kaldırmaz.")
        Text("7. Güncellemeler ve iletişim", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Bu bilgilendirme metni uygulama özellikleri veya mevzuat değişikliklerine göre güncellenebilir. Güncel metin Profil > Yasal Bilgilendirme bölümünde yayımlanır.")
        if (acceptanceMode) {
            HorizontalDivider()
            Text("Devam ederek bu bilgilendirmeyi okuduğunuzu, anladığınızı ve uygulamanın tahminlerinin kesin sonuç veya bahis tavsiyesi olmadığını kabul etmiş olursunuz.", fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checked, onCheckedChange = { checked = it })
                Text("Yasal bilgilendirmeyi okudum ve kabul ediyorum.")
            }
            Button(onClick = onAccept, enabled = checked, modifier = Modifier.fillMaxWidth()) {
                Text("Kabul et ve devam et")
            }
        } else {
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Profile dön")
            }
        }
    }
}

@Composable
private fun PremiumScreen(onBack: () -> Unit) {
    val premiumGreen = MaterialTheme.colorScheme.primary
    val premiumText = MaterialTheme.colorScheme.onSurface
    val premiumMuted = MaterialTheme.colorScheme.onSurfaceVariant
    val panel = MaterialTheme.colorScheme.surface
    Column(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "GOL RADARI",
                    color = premiumMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "PREMIUM",
                    color = premiumGreen,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Text("✦ ELITE DENEYİM", Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = premiumGreen, style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold)
            }
        }
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                Modifier.fillMaxWidth().padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("✦", color = premiumGreen, style = MaterialTheme.typography.headlineLarge)
                Text(
                    "Oyunun verisini daha derin keşfet.",
                    color = premiumText,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    "Gol Radarı'nın gelişmiş analiz deneyimi için tasarlanan premium alan.",
                    color = premiumMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        "ÜYELİK SATIŞI HENÜZ AÇIK DEĞİL",
                        Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        color = premiumGreen,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
        Text(
            "PREMIUM DENEYİM",
            color = premiumGreen,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold
        )
        val features = listOf(
            Triple("01", "Gelişmiş maç görünümü", "Maç verilerini ve karşılaşma detaylarını tek yerde takip et."),
            Triple("02", "Radar ve takip deneyimi", "Takip ettiğin karşılaşmalara daha hızlı ulaş."),
            Triple("03", "Performans şeffaflığı", "Tahmin geçmişi ve ölçülen kalibrasyon verilerini incele.")
        )
        features.forEach { feature ->
            Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = panel),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(feature.first, Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            color = premiumGreen, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(feature.second, color = premiumText, fontWeight = FontWeight.Bold)
                        Text(feature.third, color = premiumMuted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Text(
            "Şeffaf bilgilendirme",
            color = premiumText,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            "Bu ekran şu anda premium tasarım önizlemesidir. Henüz ücret alınmaz veya ücretli özellik açılmaz. Gerçek üyelik için Google Play Billing, sunucu tarafı satın alma doğrulaması ve hesap yetkilendirmesi tamamlanmalıdır.",
            color = premiumMuted,
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = premiumGreen)
        ) {
            Text("Profile dön", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SettingsScreen(
    notifications: Boolean,
    notificationGoals: Boolean,
    notificationMatchUpdates: Boolean,
    notificationMatchStart: Boolean,
    notificationMatchFinished: Boolean,
    notificationRedCards: Boolean,
    onNotificationPreference: (String, Boolean) -> Unit,
    darkMode: Boolean,
    showCalibrationDetails: Boolean,
    onCalibrationDetails: (Boolean) -> Unit,
    onNotifications: (Boolean) -> Unit,
    onDarkMode: (Boolean) -> Unit,
    onPermission: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var calibrationText by remember { mutableStateOf("Geçmiş tahmin sonuçları yükleniyor…") }
    var testNotificationStatus by remember { mutableStateOf("") }
    LaunchedEffect(showCalibrationDetails) {
        if (showCalibrationDetails) {
            Backend.get("/api/calibration") { response ->
                val calibration = response?.optJSONObject("calibration")
                val count = calibration?.optInt("evaluatedMatches", 0) ?: 0
                val marketCount = calibration?.optInt("resolvedMarkets", 0) ?: 0
                val accuracy = if (calibration?.isNull("measuredAccuracy") == false)
                    "%%%s".format(calibration.optDouble("measuredAccuracy"))
                else "Henüz ölçülemiyor"
                val matchAccuracy = if (calibration?.isNull("measuredMatchAccuracy") == false)
                    "%%%s".format(calibration.optDouble("measuredMatchAccuracy"))
                else "Henüz ölçülemiyor"
                val sampleNote = if (marketCount < 100)
                    " • Örneklem henüz küçük; sonuç kesin performans göstergesi değildir."
                else ""
                calibrationText = "Çözümlenen maç/pazar: $marketCount • Ölçülen doğruluk: $accuracy • Tüm pazarları doğru bilinen maç: $matchAccuracy ($count maç)$sampleNote"
            }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Uygulama ayarları", style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "OLUR / OLMAZ nasıl okunur?",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Gol Radarı, maçın mevcut durumuna göre gol olur ve gol olmaz olasılıklarını ayrı ayrı gösterir. " +
                        "Yeşil çizgi OLUR, kırmızı çizgi OLMAZ seçeneğini temsil eder. Çizginin uzunluğu, " +
                        "gösterilen olasılığın seviyesini görmeyi kolaylaştırır."
                )
                Text(
                    "İlk yarı ve ikinci yarı ayrı dönemler olarak değerlendirilir. İlk yarı göstergeleri devre bitene, " +
                        "ikinci yarı göstergeleri ise maçın normal süresi tamamlanana kadar ilgili dönemi anlatır."
                )
                Text(
                    "Ev sahibi ve deplasman takımının gol olasılıkları da ayrı gösterilebilir. " +
                        "Bu yüzdeler birbirinin tamamlayıcısı olmak zorunda değildir; iki takım da gol atabilir " +
                        "veya ikisi de gol atamayabilir."
                )
                Text(
                    "Örnek anlatım: Bir maçta ikinci yarı için “Gol olur” %70 ve “Gol olmaz” %30 görünüyorsa, " +
                        "bu mevcut veriler ışığında ikinci yarıda en az bir gol olasılığının daha yüksek " +
                        "hesaplandığını anlatır. Ev sahibi %45 ve deplasman %35 değerleri ise her takımın " +
                        "gol atma ihtimalini ayrı ayrı ifade eder. Bunlar örnek değerlerdir; canlı maç tahmini değildir."
                )
                Text(
                    "Veri yetersizse tahmin gösterilmeyebilir. Maç içindeki yeni bilgilerle olasılıklar değişebilir. " +
                        "Hiçbir gösterge kesin sonuç, kazanç veya başarı garantisi vermez.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                Text(
                    "Gol Radarı'nın hesaplama yöntemi ve teknik model ayrıntıları uygulama içinde paylaşılmaz.",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Bildirim tercihleri")
            Switch(
                checked = notifications,
                onCheckedChange = onNotifications
            )
        }

        if (notifications) {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Hangi bildirimleri almak istiyorsun?", fontWeight = FontWeight.Bold)
                    NotificationPreferenceRow("Gol bildirimleri", notificationGoals) {
                        onNotificationPreference("goals", it)
                    }
                    NotificationPreferenceRow("Maç ve tahmin güncellemeleri", notificationMatchUpdates) {
                        onNotificationPreference("matchUpdates", it)
                    }
                    NotificationPreferenceRow("Maç başlangıcı", notificationMatchStart) {
                        onNotificationPreference("matchStart", it)
                    }
                    NotificationPreferenceRow("Maç sonucu", notificationMatchFinished) {
                        onNotificationPreference("matchFinished", it)
                    }
                    NotificationPreferenceRow("Kırmızı kart", notificationRedCards) {
                        onNotificationPreference("redCards", it)
                    }
                    Text(
                        "Tercihler cihazına kaydedilir ve bildirim sunucusuna iletilir. Bir olay türü için sunucu bildirimi etkin değilse o bildirim gönderilmez.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Kalibrasyon performansını göster")
                    Switch(
                        checked = showCalibrationDetails,
                        onCheckedChange = onCalibrationDetails
                    )
                }
                Text("Sunucudaki otomatik kalibrasyon, geçmiş sonuçları benzer olasılıklarla karşılaştırır. Bu anahtar yalnızca performans bilgisini gösterir veya gizler.")
                if (showCalibrationDetails) {
                    Text(calibrationText, style = MaterialTheme.typography.bodySmall)
                    Text("Ölçüm geçmiş sonuçlara dayanır; küçük örneklemde dalgalanabilir ve gelecekteki başarıyı garanti etmez.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary)
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Koyu tema")
            Switch(
                checked = darkMode,
                onCheckedChange = onDarkMode
            )
        }

        Button(
            onClick = {
                testNotificationStatus = "Test bildirimi gönderiliyor…"
                FcmTokenRegistrar.sendTest(context) { result ->
                    testNotificationStatus = result
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Test bildirimi gönder")
        }
        if (testNotificationStatus.isNotBlank()) {
            Text(
                testNotificationStatus,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )
        }

        Button(
            onClick = {
                if (Build.VERSION.SDK_INT >= 33 &&
                    !PermissionManager.hasNotificationPermission(context)
                ) {
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                onPermission()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Bildirim iznini etkinleştir")
        }

        Text(
            if (PermissionManager.hasNotificationPermission(context))
                "Bildirim izni verilmiş."
            else
                "Bildirim izni verilmemiş veya Android sürümünde ayrıca istenmesi gerekiyor."
        )

        OutlinedButton(onClick = onBack) { Text("Geri dön") }
    }
}

@Composable
private fun NotificationPreferenceRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun EmptyScreen(message: String) {
    Box(
        Modifier.fillMaxWidth().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Text(
                message,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}


private fun localAssistantReply(
    question: String,
    match: MatchItem?,
    currentAnalysis: JSONObject?
): String {
    if (match == null) {
        return "Çevrimiçi yapay zekâ şu anda yanıt veremiyor. Yerel yardımcı moddayım; güncel maç verisini yorumlayabilmem için önce bir maç seç."
    }
    val analysis = currentAnalysis?.optJSONObject("analysis") ?: currentAnalysis
    val stats = analysis?.optJSONObject("statistics")
        ?: currentAnalysis?.optJSONObject("statistics")
    val half = analysis?.optInt("currentHalf", 0) ?: 0
    val period = if (half == 1) "İlk yarı" else if (half == 2) "İkinci yarı" else "Devre arası / maç öncesi"
    val market = when (half) {
        1 -> analysis?.optJSONObject("firstHalf")
        2 -> analysis?.optJSONObject("secondHalf")
        else -> null
    }
    val total = market?.optJSONObject("total")
    val homeShare = market?.optJSONObject("home")
    val awayShare = market?.optJSONObject("away")
    val score = match.homeScore.ifBlank { "-" } + "-" + match.awayScore.ifBlank { "-" }
    val lines = mutableListOf(
        "Çevrimiçi AI bağlantısı şu anda kullanılamıyor; bu yerel yanıt yalnızca uygulamaya ulaşmış gerçek maç verilerini gösterir.",
        match.home + " - " + match.away + " | " + score + " | " +
            match.minute.ifBlank { match.status },
        "Aktif dönem: " + period + "."
    )
    if (total?.optBoolean("available", false) == true) {
        lines.add(period + " gol olur: %" + total.optDouble("olur") +
            " / gol olmaz: %" + total.optDouble("olmaz") + ".")
    }
    if (homeShare?.optBoolean("available", false) == true &&
        awayShare?.optBoolean("available", false) == true) {
        lines.add("Bir gol olursa takım payı: ev sahibi %" +
            homeShare.optDouble("olur") + ", deplasman %" +
            awayShare.optDouble("olur") + ".")
    }
    val statLabels = listOf(
        Triple("Şut", "shotsHome", "shotsAway"),
        Triple("İsabetli şut", "shotsOnTargetHome", "shotsOnTargetAway"),
        Triple("Topa sahip olma", "possessionHome", "possessionAway"),
        Triple("xG", "xgHome", "xgAway"),
        Triple("Tehlikeli atak", "dangerousAttacksHome", "dangerousAttacksAway")
    )
    val availableStats = statLabels.filter { (_, homeKey, awayKey) ->
        stats?.has(homeKey) == true || stats?.has(awayKey) == true
    }.map { (label, homeKey, awayKey) ->
        label + ": ev " + (stats?.opt(homeKey)?.toString() ?: "—") +
            " / dep " + (stats?.opt(awayKey)?.toString() ?: "—")
    }
    if (availableStats.isNotEmpty()) {
        lines.add("İstatistikler: " + availableStats.joinToString("; ") + ".")
    } else {
        lines.add("Bu maç için ev/deplasman istatistik verisi henüz gelmedi; tahmin üretmiyorum.")
    }
    if (question.contains("tahmin") || question.contains("gol") ||
        question.contains("istatistik") || question.contains("yüzde")) {
        lines.add("Yüzdeler kesin sonuç değildir; yeni dakika ve gol bilgisi geldikçe sunucu tahminleri tekrar hesaplar.")
    }
    return lines.joinToString("\n")
}
