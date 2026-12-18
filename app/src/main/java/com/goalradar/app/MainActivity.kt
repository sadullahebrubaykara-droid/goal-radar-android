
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
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt
import java.util.concurrent.Executors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SERVER_URL = "https://goal-radar-backend.onrender.com"

class MainActivity : ComponentActivity() {
    private val pendingNotificationMatchId = mutableStateOf<String?>(null)
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingNotificationMatchId.value =
            intent.getStringExtra(NotificationService.EXTRA_MATCH_ID)
        FcmTokenRegistrar.fetchAndRegister(this)
        setContent {
            MaterialTheme {
                GoalPusulaApp(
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
    val live: Boolean = false,
    val kickoff: String = "",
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

    // Premium ödeme doğrulaması sunucu tarafında yapılmalıdır.
    // Bu fonksiyon ödeme yapmaz ve kullanıcıya Premium yetkisi vermez.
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
                "Gol Pusula Tahminleri",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
}

private object Backend {
    private val executor = Executors.newFixedThreadPool(6)

    fun get(path: String, callback: (JSONObject?) -> Unit) {
        executor.execute {
            var result: JSONObject? = null
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(SERVER_URL + path)
                    .openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    // Render free service can need extra time to wake after inactivity.
                    connectTimeout = 20000
                    readTimeout = 60000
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

private fun JSONObject?.analysisPayload(): JSONObject? {
    if (this == null) return null
    val nested = opt("analysis")
    if (nested is JSONObject) return nested
    // A successful HTTP response can still contain analysis:null.
    // Do not mistake that wrapper for a real analysis payload.
    if (has("analysis")) return null
    return takeIf {
        it.optJSONObject("firstHalf") != null ||
            it.optJSONObject("first_half") != null ||
            it.optJSONObject("secondHalf") != null ||
            it.optJSONObject("second_half") != null
    }
}

private fun normalizedStatus(value: String): String =
    value.trim().lowercase(Locale.ROOT)
        .replace('-', '_')
        .replace(' ', '_')

private fun isFinishedStatus(value: String): Boolean =
    normalizedStatus(value) in setOf(
        "ft", "full_time", "finished", "ended", "aet",
        "after_extra_time", "pen", "after_penalties",
        "cancelled", "canceled", "canc", "abandoned", "abd",
        "walkover", "wo"
    )

private fun isLiveStatus(value: String): Boolean {
    val status = normalizedStatus(value)
    return status in setOf(
        "live", "started", "in_play", "inplay", "in_progress",
        "1h", "2h", "first_half", "second_half", "firsthalf",
        "secondhalf", "halftime", "half_time", "ht", "break",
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
                minute = item.stringAny("minute", "elapsed", "time"),
                live = forceLive || item.optBoolean("live", false) || isLiveStatus(item.stringAny("status", "state")),
                kickoff = item.stringAny("kickoff", "time_utc", "start_time", "date", "datetime"),
                country = countryName,
                countryCode = countryCode,
                homeLogo = homeObject?.stringAny("logo", "image", "crest", "badge", "team_logo")
                    ?: item.stringAny("homeLogo", "home_logo", "homeImage", "home_image"),
                awayLogo = awayObject?.stringAny("logo", "image", "crest", "badge", "team_logo")
                    ?: item.stringAny("awayLogo", "away_logo", "awayImage", "away_image")
            )
        )
    }
    return output.filterNot { isFinishedStatus(it.status) }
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

private fun countryFlag(code: String, country: String = ""): String {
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
        else aliases[country.trim().uppercase(Locale.ROOT)] ?: ""
    if (normalized.length != 2) return "🌍"
    return normalized.map { character ->
        String(Character.toChars(0x1F1E6 + character.code - 'A'.code))
    }.joinToString("")
}

private fun matchTimeLabel(match: MatchItem): String {
    if (isFinishedStatus(match.status)) return "BİTTİ"
    if (match.live || isLiveStatus(match.status)) {
        val minute = match.minute.takeIf { it.isNotBlank() } ?: "Canlı"
        return "CANLI • $minute"
    }
    if (isScheduledStatus(match.status)) {
        val time = formatKickoff(match.kickoff)
        return if (time.isBlank()) "Yaklaşan Maç" else "Yaklaşan Maç • $time"
    }
    return match.status.ifBlank { "Durum bekleniyor" }
}

private enum class Page(val label: String) {
    MATCHES("Maçlar"),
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
    notificationMatchId: String? = null,
    resumeTick: Int = 0,
    onNotificationHandled: () -> Unit = {}
) {
    val context = LocalContext.current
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
    var matches by remember { mutableStateOf<List<MatchItem>>(emptyList()) }
    var selectedMatch by remember { mutableStateOf<MatchItem?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var analysis by remember { mutableStateOf<JSONObject?>(null) }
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
    var darkMode by remember { mutableStateOf(true) }
    var showCalibrationDetails by remember {
        mutableStateOf(
            context.getSharedPreferences("goal_pusula_settings", Context.MODE_PRIVATE)
                .getBoolean("calibration_details_enabled", true)
        )
    }
    var showSplash by remember { mutableStateOf(true) }
    var legalAccepted by remember {
        mutableStateOf(context.getSharedPreferences("goal_pusula_legal", Context.MODE_PRIVATE)
            .getBoolean("disclaimer_accepted_v1", false))
    }

    fun loadMatches() {
        loading = true
        error = ""
        var allResponse: JSONObject? = null
        var liveResponse: JSONObject? = null
        var completedRequests = 0

        fun finishWhenReady() {
            if (completedRequests < 2) return
            val all = parseMatches(allResponse)
            val live = parseMatches(liveResponse, forceLive = true)
            val mergedByFixture = linkedMapOf<String, MatchItem>()
            (all + live).forEach { candidate ->
                val teamsKey = listOf(candidate.home, candidate.away)
                    .map { it.trim().lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "") }
                    .sorted().joinToString("|")
                val kickoffKey = candidate.kickoff.take(16)
                val key = if (teamsKey.isNotBlank() && kickoffKey.isNotBlank()) {
                    "$teamsKey|$kickoffKey"
                } else candidate.id
                val previous = mergedByFixture[key]
                if (previous == null) {
                    mergedByFixture[key] = candidate
                } else {
                    val candidateIsLive = candidate.live || isLiveStatus(candidate.status)
                    val previousIsLive = previous.live || isLiveStatus(previous.status)
                    val preferred = if (candidateIsLive && !previousIsLive) candidate else previous
                    val other = if (preferred === candidate) previous else candidate
                    mergedByFixture[key] = preferred.copy(
                        homeLogo = preferred.homeLogo.ifBlank { other.homeLogo },
                        awayLogo = preferred.awayLogo.ifBlank { other.awayLogo },
                        country = preferred.country.ifBlank { other.country },
                        countryCode = preferred.countryCode.ifBlank { other.countryCode }
                    )
                }
            }
            val merged = mergedByFixture.values.sortedWith(
                compareBy<MatchItem> { kickoffTimeMillis(it.kickoff) ?: Long.MAX_VALUE }
                    .thenByDescending { it.live || isLiveStatus(it.status) }
                    .thenBy { it.league }
                    .thenBy { it.home }
            )

            loading = false
            if (merged.isNotEmpty()) {
                matches = merged
                selectedMatch?.let { selected ->
                    merged.firstOrNull { it.id == selected.id }?.let { selectedMatch = it }
                }
                error = ""
            } else {
                error = when {
                    allResponse == null && liveResponse == null ->
                        "Sunucuya bağlanılamadı. Bağlantıyı kontrol edip tekrar deneyin."
                    else ->
                        "Sunucu cevap verdi ancak maç listesi boş. Biraz sonra tekrar deneyin."
                }
            }
        }

        // Genel liste ve canlı liste paralel çekilir; genel listenin yavaşlaması
        // canlı karşılaşmanın ekrana gelmesini engellemez.
        Backend.get("/api/matches") { response ->
            allResponse = response
            completedRequests++
            finishWhenReady()
        }
        Backend.get("/api/matches/live") { response ->
            liveResponse = response
            completedRequests++
            finishWhenReady()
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

    fun loadAnalysis(match: MatchItem) {
        analysis = null
        val id = URLEncoder.encode(match.id, "UTF-8")
        Backend.get("/api/analysis/$id") { analysis = it }
    }

    fun loadMatchDetails(match: MatchItem) {
        matchDetails = null
        val id = URLEncoder.encode(match.id, "UTF-8")
        Backend.get("/api/matches/$id/details") { matchDetails = it }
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
        PermissionManager.createChannel(context)
        loadMatches()
        loadHistory()
    }

    // Refresh automatically when returning from background.
    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) {
            loadMatches()
            loadHistory()
            if (page == Page.DETAIL) selectedMatch?.let { loadAnalysis(it) }
        }
    }

    LaunchedEffect(Unit) {
        delay(1800)
        showSplash = false
    }

    val hasLiveMatches = matches.any { match ->
        val status = match.status.lowercase().replace('-', '_').replace(' ', '_')
        match.live || status in listOf("live", "started", "in_play", "inplay", "in_progress", "1h", "2h", "first_half", "second_half", "firsthalf", "secondhalf", "halftime", "half_time", "ht", "break") ||
            status.contains("live") || status.contains("in_play")
    }

    LaunchedEffect(hasLiveMatches, page, selectedMatch?.id) {
        while (true) {
            delay(if (hasLiveMatches) 15_000L else 300_000L)
            loadMatches()
            if (page == Page.DETAIL) {
                selectedMatch?.let { loadAnalysis(it) }
            }
            if (page == Page.STATISTICS || page == Page.HISTORY) {
                loadHistory()
            }
        }
    }

    val goalColors = if (darkMode) {
        darkColorScheme(
            primary = Color(0xFF19D98B), onPrimary = Color(0xFF062318),
            secondary = Color(0xFF35C9B4), background = Color(0xFF08111F),
            surface = Color(0xFF111D2C), surfaceVariant = Color(0xFF1B2A3B),
            onBackground = Color(0xFFF2F7F5), onSurface = Color(0xFFF2F7F5),
            onSurfaceVariant = Color(0xFFB7C7C2), error = Color(0xFFFF6B6B)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF087F52), secondary = Color(0xFF168F83),
            background = Color(0xFFF3F8F5), surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE4EFE9)
        )
    }
    MaterialTheme(colorScheme = goalColors) {
      androidx.compose.runtime.CompositionLocalProvider(
        LocalDensity provides androidx.compose.ui.unit.Density(LocalDensity.current.density, 0.90f)
      ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Gol Pusula", fontWeight = FontWeight.Bold)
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
                NavigationBar {
                    NavigationBarItem(
                        selected = page == Page.MATCHES,
                        onClick = { navigateTo(Page.MATCHES) },
                        icon = { Text("⚽") },
                        label = { Text("Maçlar") }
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
                                onBack = { navigateTo(Page.MATCHES) },
                                onRefresh = {
                                    loadAnalysis(match)
                                    loadMatchDetails(match)
                                },
                                onRefreshDetails = { loadMatchDetails(match) },
                                onAi = { navigateTo(Page.AI) },
                                onPremiumRequired = { navigateTo(Page.PREMIUM) }
                            )
                        }
                    }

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
                        premium = MembershipService.isPremium(context),
                        onLogin = { navigateTo(Page.LOGIN) },
                        onPremium = { navigateTo(Page.PREMIUM) },
                        onHistory = { loadHistory(); navigateTo(Page.HISTORY) },
                        onSettings = { navigateTo(Page.SETTINGS) },
                        onLegal = { navigateTo(Page.LEGAL) },
                        onSignOut = {
                            FirebaseAccountService.signOut()
                            name = ""
                            email = ""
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
                        onDarkMode = { darkMode = it },
                        onPermission = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                // İzin isteği aşağıdaki izin ekranından yapılır.
                            }
                        },
                        onBack = { navigateTo(Page.PROFILE) }
                    )
                }
                if (showSplash) {
                    Box(
                        Modifier.fillMaxSize().background(Color(0xFF08111F)),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.file_0000000017fc8210836125e03078ab95),
                            contentDescription = "Gol Pusula açılış görseli",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 42.dp)
                        ) {
                            Text("GOL PUSULA", color = Color(0xFF19D98B), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                            Text("Canlı maç • Akıllı analiz • Gol tahmini", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (!showSplash && !legalAccepted) {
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
            }
        }
      }
    }
}

@Composable
private fun MatchListScreen(
    matches: List<MatchItem>, loading: Boolean, error: String, filter: String,
    onFilterChange: (String) -> Unit, onRefresh: () -> Unit, onSelect: (MatchItem) -> Unit
) {
    val visible = matches.filter { m ->
        when (filter) {
            "Canlı" -> m.live || isLiveStatus(m.status)
            else -> isUpcomingMatch(m) || (!m.live && !isLiveStatus(m.status) &&
                !isFinishedStatus(m.status) && !isScheduledStatus(m.status))
        }
    }.distinctBy { m ->
        val teams = listOf(m.home, m.away).map {
            it.trim().lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
        }.sorted().joinToString("|")
        val kickoff = m.kickoff.take(16)
        if (teams.isNotBlank() && kickoff.isNotBlank()) "$teams|$kickoff" else m.id
    }
    val analyses = remember { mutableStateMapOf<String, JSONObject>() }
    var timedOutIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    val liveMatches = remember(visible) { visible.filter { it.live || isLiveStatus(it.status) } }

    LaunchedEffect(liveMatches.map { it.id }.sorted()) {
        liveMatches.forEach { match ->
            timedOutIds = timedOutIds + match.id
            val encodedId = URLEncoder.encode(match.id, "UTF-8")
            Backend.get("/api/analysis/$encodedId") { response ->
                val parsed = response.analysisPayload() ?: response?.optJSONObject("data")?.analysisPayload()
                if (parsed != null) analyses[match.id] = parsed
                timedOutIds = timedOutIds - match.id
            }
            launch {
                delay(15_000L)
                if (match.id !in analyses) timedOutIds = timedOutIds - match.id
            }
        }
        while (liveMatches.isNotEmpty()) {
            delay(30_000L)
            liveMatches.forEach { match ->
                val encodedId = URLEncoder.encode(match.id, "UTF-8")
                Backend.get("/api/analysis/$encodedId") { response ->
                    val parsed = response.analysisPayload() ?: response?.optJSONObject("data")?.analysisPayload()
                    if (parsed != null) analyses[match.id] = parsed
                }
            }
        }
    }

    fun hasReadyLiveOdds(m: MatchItem): Boolean {
        val analysis = analyses[m.id]
        val first = analysis?.optJSONObject("firstHalf") ?: analysis?.optJSONObject("first_half")
        val second = analysis?.optJSONObject("secondHalf") ?: analysis?.optJSONObject("second_half")
        val minute = Regex("\\d+").find(m.minute)?.value?.toIntOrNull() ?: 0
        val total = (if (minute >= 46) second else first)?.optJSONObject("total")
        return total?.optBoolean("available", false) == true &&
            total.optDouble("olur", Double.NaN).let { it.isFinite() && it in 0.0..100.0 } &&
            total.optDouble("olmaz", Double.NaN).let { it.isFinite() && it in 0.0..100.0 }
    }

    val grouped = visible.groupBy { m ->
        val country = m.country.trim().lowercase(Locale.ROOT).ifBlank { m.countryCode.trim().lowercase(Locale.ROOT) }
        val league = m.league.trim().lowercase(Locale.ROOT).ifBlank { "lig bilgisi yok" }
        "$country|$league"
    }.entries.sortedWith(
        compareByDescending<Map.Entry<String, List<MatchItem>>> { entry ->
            filter == "Canlı" && entry.value.any { hasReadyLiveOdds(it) }
        }.thenBy { entry ->
            entry.value.mapNotNull { kickoffTimeMillis(it.kickoff) }.minOrNull() ?: Long.MAX_VALUE
        }
    )

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Bülten", "Canlı").forEach {
                FilterChip(selected = filter == it, onClick = { onFilterChange(it) },
                    modifier = Modifier.weight(1f), label = { Text(it) })
            }
        }
        if (loading) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Maçlar yükleniyor…", Modifier.padding(8.dp))
        }
        if (error.isNotBlank()) {
            Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp))
            Button(onClick = onRefresh) { Text("Tekrar dene") }
        }
        if (!loading && visible.isEmpty() && error.isBlank()) EmptyScreen("Bu kategoride maç bulunamadı.")

        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            grouped.forEach { entry ->
                val group = entry.value
                val header = group.first()
                item(key = "league:${entry.key}") {
                    Surface(Modifier.fillMaxWidth().padding(top = 6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(countryFlag(header.countryCode, header.country), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(7.dp))
                            Text(header.league.ifBlank { "Lig bilgisi yok" }, style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.weight(1f))
                            Text("${group.size} maç", style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                val ordered = if (filter == "Canlı") group.sortedWith(
                    compareByDescending<MatchItem> { hasReadyLiveOdds(it) }
                        .thenBy { kickoffTimeMillis(it.kickoff) ?: Long.MAX_VALUE }
                ) else group.sortedWith(compareBy<MatchItem> { kickoffTimeMillis(it.kickoff) ?: Long.MAX_VALUE }
                    .thenBy { it.home.lowercase(Locale.ROOT) })
                items(items = ordered, key = { m -> "match:${entry.key}:${m.id}:${m.home}:${m.away}" }, contentType = { "match" }) { match ->
                    Card(onClick = { onSelect(match) }, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (match.homeLogo.isNotBlank()) {
                                            AsyncImage(model = match.homeLogo, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(5.dp))
                                        }
                                        Text(match.home, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (match.awayLogo.isNotBlank()) {
                                            AsyncImage(model = match.awayLogo, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(5.dp))
                                        }
                                        Text(match.away, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("${match.homeScore.ifBlank { "-" }} : ${match.awayScore.ifBlank { "-" }}",
                                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(matchTimeLabel(match), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            CompactGoalPrediction(match, analyses[match.id], match.id in timedOutIds)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactGoalPrediction(match: MatchItem, analysis: JSONObject?, timedOut: Boolean) {
    val live = match.live || isLiveStatus(match.status)
    val status = normalizedStatus(match.status)
    val minute = Regex("\\d+").find(match.minute)?.value?.toIntOrNull() ?: 0
    val backendHalf = analysis?.optInt("currentHalf", -99) ?: -99
    val activeHalf = when {
        status in setOf("ht", "half_time", "halftime", "break") -> 0
        status in setOf("2h", "second_half", "secondhalf") -> 2
        status in setOf("1h", "first_half", "firsthalf") -> 1
        backendHalf == 2 -> 2
        backendHalf == 1 -> 1
        live && minute >= 46 -> 2
        live -> 1
        else -> 0
    }
    Column(Modifier.fillMaxWidth().padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when {
            !live -> Text("Tahminler maç başlayınca gösterilir.", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            analysis == null && timedOut -> Text("Analiz verisi henüz alınamadı.", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            analysis == null -> Text("Oranlar yükleniyor…", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            activeHalf == 1 -> CompactHalfPrediction("İLK YARI • GOL OLASILIKLARI",
                analysis.optJSONObject("firstHalf") ?: analysis.optJSONObject("first_half"))
            activeHalf == 2 -> CompactHalfPrediction("İKİNCİ YARI • GOL OLASILIKLARI",
                analysis.optJSONObject("secondHalf") ?: analysis.optJSONObject("second_half"))
            else -> Text("Devre arası", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CompactHalfPrediction(title: String, data: JSONObject?) {
    val period = if (title.contains("İKİNCİ")) "İkinci yarı" else "İlk yarı"
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        CompactPredictionPairLine("$period gol olur / olmaz", data?.optJSONObject("total"))
        CompactSingleMarketLine("$period ev sahibi gol atar", data?.optJSONObject("home"), true, true)
        CompactSingleMarketLine("$period deplasman gol atar", data?.optJSONObject("away"), true, true)
    }
}

@Composable
private fun CompactPredictionPairLine(label: String, data: JSONObject?) {
    val available = data?.optBoolean("available", false) == true
    if (!available) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text("Veri bekleniyor", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val yes = data?.optDouble("olur", Double.NaN) ?: Double.NaN
    val no = data?.optDouble("olmaz", Double.NaN) ?: Double.NaN
    if (!yes.isFinite() || !no.isFinite() || yes !in 0.0..100.0 || no !in 0.0..100.0) return
    val shownYes = yes.roundToInt().coerceIn(0, 100)
    val shownNo = 100 - shownYes
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("OLUR %$shownYes", style = MaterialTheme.typography.labelSmall, color = Color(0xFF16A34A), fontWeight = FontWeight.Bold)
            Text("OLMAZ %$shownNo", style = MaterialTheme.typography.labelSmall, color = Color(0xFFDC2626), fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CompactSingleMarketLine(label: String, data: JSONObject?, useYes: Boolean, fixedGreen: Boolean? = null) {
    val available = data?.optBoolean("available", false) == true
    if (!available) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text("Veri bekleniyor", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val yes = data?.optDouble("olur", Double.NaN) ?: Double.NaN
    val no = data?.optDouble("olmaz", Double.NaN) ?: Double.NaN
    if (!yes.isFinite() || !no.isFinite() || yes !in 0.0..100.0 || no !in 0.0..100.0) return
    val shownYes = yes.roundToInt().coerceIn(0, 100)
    val shownNo = 100 - shownYes
    val probability = if (useYes) shownYes else shownNo
    val green = fixedGreen ?: (probability >= 50)
    val tint = if (green) Color(0xFF16A34A) else Color(0xFFDC2626)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
            Text("%$probability", style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(5.dp).background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)) {
            Box(Modifier.fillMaxWidth(probability / 100f).fillMaxHeight().background(tint, MaterialTheme.shapes.small))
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
    onRefreshDetails: () -> Unit,
    onAi: () -> Unit,
    onPremiumRequired: () -> Unit
) {
    var selectedModule by remember(match.id) { mutableIntStateOf(0) }

    LaunchedEffect(match.id, match.live, match.status) {
        if (match.live || isLiveStatus(match.status)) {
            while (true) {
                delay(30_000L)
                onRefreshDetails()
            }
        }
    }
    val moduleNames = listOf("İstatistik", "Puan durumu", "Kadrolar", "Son 5 maç", "Sohbet")
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(onClick = onBack) { Text("← Maçlara dön") }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(match.league.ifBlank { "Lig bilgisi yok" }, style = MaterialTheme.typography.labelLarge)
                Text("${countryFlag(match.countryCode, match.country)} ${match.country.ifBlank { "Ülke bilgisi yok" }}",
                    style = MaterialTheme.typography.labelMedium)
                Text("${match.home}  -  ${match.away}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${match.homeScore.ifBlank { "-" }} : ${match.awayScore.ifBlank { "-" }}",
                    style = MaterialTheme.typography.headlineLarge)
                Text(matchTimeLabel(match))
            }
        }
        MatchEventsPanel(match, details, analysis?.optJSONObject("analysis") ?: analysis)
        ScrollableTabRow(
            selectedTabIndex = selectedModule,
            edgePadding = 0.dp,
            modifier = Modifier.fillMaxWidth()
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
            0 -> StatisticsDataCard(nestedAnalysis, match)
            1 -> MatchStandingsModule(match, details)
            2 -> MatchSquadsModule(match, details)
            3 -> MatchRecentMatchesModule(match, details)
            4 -> {
                Text("MAÇ SOHBETİ", fontWeight = FontWeight.Bold)
                MatchChatScreen(match, onPremiumRequired)
            }
        }
        if (analysis == null) Text("Analiz yükleniyor veya sunucuda henüz analiz bulunmuyor.")
        Button(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) { Text("Analizi yenile") }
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
                PredictionMarketLine("$period gol olur / olmaz", data?.optJSONObject("total"),
                    "GOL OLUR", "GOL OLMAZ")
                HorizontalDivider()
                PredictionMarketLine("$period ev sahibi gol atar / atamaz", data?.optJSONObject("home"),
                    "EV SAHİBİ GOL ATAR", "EV SAHİBİ GOL ATAMAZ")
                HorizontalDivider()
                PredictionMarketLine("$period deplasman gol atar / atamaz", data?.optJSONObject("away"),
                    "DEPLASMAN GOL ATAR", "DEPLASMAN GOL ATAMAZ")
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
                val yes = (rawYes / total * 100.0).roundToInt().coerceIn(0, 100)
                val no = 100 - yes
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("$yesLabel %$yes", color = Color(0xFF16A34A), fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium)
                    Text("$noLabel %$no", color = Color(0xFFDC2626), fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (yes > 0) {
                        Box(Modifier.weight(yes.toFloat()).fillMaxHeight()
                            .background(Color(0xFF16A34A), MaterialTheme.shapes.small))
                    }
                    if (no > 0) {
                        Box(Modifier.weight(no.toFloat()).fillMaxHeight()
                            .background(Color(0xFFDC2626), MaterialTheme.shapes.small))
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
                        Color(0xFF16803C)
                    else Color(0xFFDC2626),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("OLUR  ${yes.toInt()}%", color = Color(0xFF22C55E), fontWeight = FontWeight.Bold)
                    Text("OLMAZ  ${no.toInt()}%", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().height(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(Modifier.weight(yes.toFloat().coerceAtLeast(0.1f)).fillMaxHeight().background(Color(0xFF22C55E)))
                    Box(Modifier.weight(no.toFloat().coerceAtLeast(0.1f)).fillMaxHeight().background(Color(0xFFEF4444)))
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
private fun StatisticsDataCard(analysis: JSONObject?, match: MatchItem) {
    val stats = analysis?.optJSONObject("statistics")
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
            colors = CardDefaults.cardColors(containerColor = tint.copy(alpha = 0.09f))
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(title, color = tint, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                rows.forEach { (label, key) ->
                    val value = stats.opt(key + keySuffix)
                    if (valid(value)) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, style = MaterialTheme.typography.labelSmall)
                                Text(value.toString(), color = tint, fontWeight = FontWeight.Bold,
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
        Box(Modifier.weight(1f)) { teamPanel(match.home, "Home", Color(0xFF16A34A)) }
        Box(Modifier.weight(1f)) { teamPanel(match.away, "Away", Color(0xFF2563EB)) }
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
private fun MatchEventsPanel(match: MatchItem, details: JSONObject?, analysis: JSONObject?) {
    val events = details?.optJSONArray("events")
    val stats = analysis?.optJSONObject("statistics")
    fun normalizedTeam(value: String) = value.lowercase(Locale.ROOT)
        .replace(Regex("[^\\p{L}\\p{N}]"), "")
    val providerIds = details?.optJSONObject("providerTeamIds")
    val pitchIds = providerIds?.optJSONObject("pitchapi")
    val goalIds = providerIds?.optJSONObject("goal")
    fun eventSide(item: JSONObject): String {
        val team = item.optJSONObject("team") ?: item.optJSONObject("participant") ?: item.optJSONObject("club")
        val side = item.stringAny("side", "teamSide", "team_side", "participant_side", "participantSide")
        if (side.equals("home", true) || side == "1") return "home"
        if (side.equals("away", true) || side == "2") return "away"
        val eventTeamId = item.stringAny("team_id", "teamId", "participant_id", "participantId")
            .ifBlank { team?.stringAny("id", "team_id").orEmpty() }
        val homeIds = listOf(pitchIds?.stringAny("home"), goalIds?.stringAny("home")).filterNotNull()
        val awayIds = listOf(pitchIds?.stringAny("away"), goalIds?.stringAny("away")).filterNotNull()
        if (eventTeamId.isNotBlank() && eventTeamId in homeIds) return "home"
        if (eventTeamId.isNotBlank() && eventTeamId in awayIds) return "away"
        val teamName = team?.stringAny("name", "title").orEmpty().ifBlank {
            item.stringAny("teamName", "team_name", "participant_name", "participantName", "team")
        }
        return when (normalizedTeam(teamName)) {
            normalizedTeam(match.home) -> "home"
            normalizedTeam(match.away) -> "away"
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
                        val timeObject = item.optJSONObject("time") ?: item.optJSONObject("clock")
                        val minute = item.stringAny("minute", "elapsed", "elapsed_time", "timeElapsed")
                            .ifBlank { timeObject?.stringAny("minute", "elapsed", "elapsed_time", "elapsedMinute").orEmpty() }
                        val extra = item.stringAny("minute_added", "minuteAdded", "extra", "added", "added_time", "injury_time")
                            .ifBlank { timeObject?.stringAny("minute_added", "minuteAdded", "extra", "added", "added_time").orEmpty() }
                        val playerObject = item.optJSONObject("player")
                        val player = playerObject?.stringAny("name", "display_name", "displayName")
                            ?: item.stringAny("playerName", "player_name", "player", "name")
                        val assist = item.optJSONObject("assist")?.stringAny("name", "display_name")
                            ?: item.stringAny("assistName", "assist_name")
                        val typeObject = item.optJSONObject("type")
                        val detailObject = item.optJSONObject("detail")
                        val type = typeObject?.stringAny("name", "type", "description", "label").orEmpty()
                            .ifBlank { detailObject?.stringAny("name", "type", "description", "label").orEmpty() }
                            .ifBlank { item.stringAny("type", "kind", "incident", "eventType", "event_type", "detail", "description") }
                            .lowercase(Locale.ROOT)
                        val symbol = when {
                            type.contains("goal") || type.contains("gol") -> "⚽"
                            type.contains("red") || type.contains("kırmızı") -> "🟥"
                            type.contains("yellow") || type.contains("sarı") -> "🟨"
                            type.contains("corner") || type.contains("korner") -> "🚩"
                            type.contains("sub") || type.contains("change") || type.contains("değiş") -> "🔁"
                            else -> "•"
                        }
                        Text(buildString {
                            append(symbol).append(" ").append(minute.ifBlank { "—" })
                            if (extra.isNotBlank()) append("+").append(extra)
                            append("'")
                            if (player.isNotBlank()) append("  ").append(player)
                            if (assist.isNotBlank() && (type.contains("goal") || type.contains("gol"))) append(" (").append(assist).append(")")
                            if (type.isNotBlank()) append("\n").append(type.replaceFirstChar { it.uppercase() })
                        }, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (count == 0) Text("Bu takım için olay verisi henüz yok.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    val homeCorners = stats?.optDouble("cornersHome", Double.NaN) ?: Double.NaN
    val awayCorners = stats?.optDouble("cornersAway", Double.NaN) ?: Double.NaN
    val homeYellow = stats?.optDouble("yellowCardsHome", Double.NaN) ?: Double.NaN
    val awayYellow = stats?.optDouble("yellowCardsAway", Double.NaN) ?: Double.NaN
    val homeRed = stats?.optDouble("redCardsHome", Double.NaN) ?: Double.NaN
    val awayRed = stats?.optDouble("redCardsAway", Double.NaN) ?: Double.NaN
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("MAÇ OLAYLARI", fontWeight = FontWeight.Bold)
        if (homeCorners.isFinite() || awayCorners.isFinite() ||
            homeYellow.isFinite() || awayYellow.isFinite() ||
            homeRed.isFinite() || awayRed.isFinite()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (homeCorners.isFinite() || awayCorners.isFinite())
                        Text("Korner: ${match.home} ${if (homeCorners.isFinite()) homeCorners.toInt() else "—"}  •  ${match.away} ${if (awayCorners.isFinite()) awayCorners.toInt() else "—"}")
                    if (homeYellow.isFinite() || awayYellow.isFinite())
                        Text("Sarı kart: ${match.home} ${if (homeYellow.isFinite()) homeYellow.toInt() else "—"}  •  ${match.away} ${if (awayYellow.isFinite()) awayYellow.toInt() else "—"}")
                    if (homeRed.isFinite() || awayRed.isFinite())
                        Text("Kırmızı kart: ${match.home} ${if (homeRed.isFinite()) homeRed.toInt() else "—"}  •  ${match.away} ${if (awayRed.isFinite()) awayRed.toInt() else "—"}")
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.weight(1f)) { sidePanel(match.home, "home", Color(0xFF16A34A)) }
            Box(Modifier.weight(1f)) { sidePanel(match.away, "away", Color(0xFF2563EB)) }
        }
        val unassignedCount = if (events == null) 0 else
            (0 until events.length()).count { index ->
                events.optJSONObject(index)?.let { eventSide(it).isBlank() } == true
            }
        if (unassignedCount > 0) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("DİĞER OLAYLAR", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                    for (index in 0 until (events?.length() ?: 0)) {
                        val item = events?.optJSONObject(index) ?: continue
                        if (eventSide(item).isNotBlank()) continue
                        val time = item.optJSONObject("time") ?: item.optJSONObject("clock")
                        val minute = item.stringAny("minute", "elapsed", "elapsed_time")
                            .ifBlank { time?.stringAny("minute", "elapsed", "elapsed_time").orEmpty() }
                        val type = item.optJSONObject("type")?.stringAny("name", "description").orEmpty()
                            .ifBlank { item.optJSONObject("detail")?.stringAny("name", "description").orEmpty() }
                            .ifBlank { item.stringAny("type", "kind", "event_type", "detail", "description") }
                        val player = item.optJSONObject("player")?.stringAny("name", "display_name").orEmpty()
                            .ifBlank { item.stringAny("player_name", "playerName") }
                        val symbol = when {
                            type.contains("goal", true) || type.contains("gol", true) -> "⚽"
                            type.contains("red", true) || type.contains("kırmızı", true) -> "🟥"
                            type.contains("yellow", true) || type.contains("sarı", true) -> "🟨"
                            type.contains("corner", true) || type.contains("korner", true) -> "🚩"
                            else -> "•"
                        }
                        Text("$symbol ${minute.ifBlank { "—" }}'  ${player.ifBlank { type }}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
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
    // Başarı oranında yalnızca sonucu belli ve geçerli olasılığı bulunan
    // tahminleri değerlendir. Eksik/bozuk olasılık yanlış tahmin sayılmaz.
    val resolved = (0 until predictions.length()).count { index ->
        val item = predictions.optJSONObject(index) ?: return@count false
        if (!item.has("outcome") || item.isNull("outcome")) return@count false
        val raw = item.optDouble("probability", Double.NaN)
        val percent = if (raw in 0.0..1.0) raw * 100.0 else raw
        !percent.isNaN() && percent in 0.0..100.0
    }
    val correct = (0 until predictions.length()).count { index ->
        val item = predictions.optJSONObject(index) ?: return@count false
        if (!item.has("outcome") || item.isNull("outcome")) return@count false
        val raw = item.optDouble("probability", Double.NaN)
        val percent = if (raw in 0.0..1.0) raw * 100.0 else raw
        if (percent.isNaN() || percent !in 0.0..100.0) return@count false
        val predictedGoal = percent >= 50.0
        predictedGoal == item.optBoolean("outcome")
    }
    val rate = StatisticsService.percentage(correct, resolved)
    val failed = (resolved - correct).coerceAtLeast(0)
    val classifiedPredictions = (0 until predictions.length()).count { index ->
        val item = predictions.optJSONObject(index) ?: return@count false
        val raw = item.optDouble("probability", Double.NaN)
        val percent = if (raw in 0.0..1.0) raw * 100.0 else raw
        !percent.isNaN() && percent in 0.0..100.0
    }
    val goalYes = (0 until predictions.length()).count { index ->
        val item = predictions.optJSONObject(index) ?: return@count false
        val raw = item.optDouble("probability", Double.NaN)
        val percent = if (raw in 0.0..1.0) raw * 100.0 else raw
        !percent.isNaN() && percent in 50.0..100.0
    }
    val goalNo = (classifiedPredictions - goalYes).coerceAtLeast(0)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Tahmin başarı oranı", style = MaterialTheme.typography.titleLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp)) {
                    Text("$correct", style = MaterialTheme.typography.headlineMedium, color = Color(0xFF16803C))
                    Text("Başarılı")
                }
            }
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp)) {
                    Text("$failed", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFDC2626))
                    Text("Başarısız")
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
                    Text("Başarılı tahmin: $correct")
                    Text("Başarısız tahmin: $failed")
                    Text("Sonuçlanmış tahmin: $resolved")
                    Text("Gol olur tahmini: $goalYes • Gol olmaz tahmini: $goalNo")
                } else {
                    Text(
                        "Henüz sonuçlanmış tahmin yok.",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text("Kaydedilmiş tahmin: $total")
                Text(
                    "Doğruluk, tahmin olasılığının %50 eşiğine göre gerçek sonuçla karşılaştırılmasıyla hesaplanır."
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
    val array = history?.optJSONArray("matches")
        ?: history?.optJSONArray("predictions")
        ?: history?.optJSONArray("history")
        ?: JSONArray()

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Tahmin geçmişi", style = MaterialTheme.typography.titleLarge)
        Text("Her maç tek kartta; ilk ve ikinci yarı pazarları birlikte gösterilir.",
            style = MaterialTheme.typography.bodySmall)
        if (array.length() == 0) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyScreen("Henüz kayıtlı tahmin geçmişi bulunmuyor.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(array.length()) { index ->
                    val match = array.optJSONObject(index)
                    if (match != null) {
                        val predictions = match.optJSONArray("predictions") ?: JSONArray()
                        val mainMarkets = (0 until predictions.length()).mapNotNull {
                            predictions.optJSONObject(it)
                        }.filter {
                            it.stringAny("predictionType") in listOf("first_half_total", "second_half_total")
                        }
                        val resolvedMain = mainMarkets.filter { !it.isNull("outcome") }
                        val allResolved = mainMarkets.isNotEmpty() && resolvedMain.size == mainMarkets.size
                        val allCorrect = allResolved && resolvedMain.all {
                            (it.optDouble("probability", 0.0) >= 50.0) == it.optBoolean("outcome")
                        }
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text(match.stringAny("home", "homeTeam") + " - " +
                                    match.stringAny("away", "awayTeam"), fontWeight = FontWeight.Bold)
                                Text(match.stringAny("league"), style = MaterialTheme.typography.labelSmall)
                                Text(
                                    when {
                                        !allResolved -> "Maç sonucu: Ana gol tahmini bekliyor"
                                        allCorrect -> "Maç sonucu: Ana gol tahmini doğru"
                                        else -> "Maç sonucu: Ana gol tahmini tutmadı"
                                    },
                                    color = when {
                                        !allResolved -> MaterialTheme.colorScheme.onSurfaceVariant
                                        allCorrect -> Color(0xFF22C55E)
                                        else -> Color(0xFFEF4444)
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                                for (pIndex in 0 until predictions.length()) {
                                    val item = predictions.optJSONObject(pIndex) ?: continue
                                    val market = when (item.stringAny("predictionType")) {
                                        "first_half_total" -> "İlk yarı • Gol olur"
                                        "first_half_home" -> "İlk yarı • Ev sahibi gol atar"
                                        "first_half_away" -> "İlk yarı • Deplasman gol atar"
                                        "second_half_total" -> "İkinci yarı • Gol olur"
                                        "second_half_home" -> "İkinci yarı • Ev sahibi gol atar"
                                        "second_half_away" -> "İkinci yarı • Deplasman gol atar"
                                        else -> item.stringAny("predictionType")
                                    }
                                    val happened = item.optBoolean("outcome")
                                    val correct = !item.isNull("outcome") &&
                                        ((item.optDouble("probability", 0.0) >= 50.0) == happened)
                                    val result = if (item.isNull("outcome")) "Bekliyor"
                                        else if (correct) "Doğru" else "Yanlış"
                                    Text(
                                        "$market • OLUR %${item.optDouble("probability", 0.0).toInt()} • $result",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = when (result) {
                                            "Doğru" -> Color(0xFF22C55E)
                                            "Yanlış" -> Color(0xFFEF4444)
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                Text(match.stringAny("createdAt"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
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
    val homeGoal = market?.optJSONObject("home")
    val awayGoal = market?.optJSONObject("away")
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
    if (homeGoal?.optBoolean("available", false) == true) {
        lines.add(period + " ev sahibi gol atar: %" +
            homeGoal.optDouble("olur") + " / ev sahibi gol atamaz: %" +
            homeGoal.optDouble("olmaz") + ".")
    }
    if (awayGoal?.optBoolean("available", false) == true) {
        lines.add(period + " deplasman gol atar: %" +
            awayGoal.optDouble("olur") + " / deplasman gol atamaz: %" +
            awayGoal.optDouble("olmaz") + ".")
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
            color = if (serviceStatus.contains("hazır") || serviceStatus.contains("aktif")) Color(0xFF19D98B)
                else MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.labelMedium
        )
        Text(
            "Gol Pusula ve futbol hakkında sorularını sorabilirsin. " +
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
                            if (isUser) "Sen" else "Gol Pusula AI",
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
            Text(resultMessage, color = if (resultMessage.contains("alındı")) Color(0xFF16803C) else MaterialTheme.colorScheme.error)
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
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            if (registerMode) "Yeni hesap oluştur" else "Hesabına giriş yap",
            style = MaterialTheme.typography.titleLarge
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
            Text(message, color = if (message.contains("başar") || message.contains("oluşturuldu")) Color(0xFF16834A) else MaterialTheme.colorScheme.error)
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
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Profil", style = MaterialTheme.typography.titleLarge)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(name.ifBlank { "Misafir kullanıcı" })
                Text(email.ifBlank { "Hesap bilgisi eklenmedi" })
                Text(if (premium) "Premium" else "Ücretsiz üyelik")
            }
        }
        Button(onClick = onLogin, modifier = Modifier.fillMaxWidth()) {
            Text("Giriş / Kayıt")
        }
        OutlinedButton(onClick = onPremium, modifier = Modifier.fillMaxWidth()) {
            Text("Premium üyelik")
        }
        OutlinedButton(onClick = onHistory, modifier = Modifier.fillMaxWidth()) {
            Text("Tahmin geçmişim")
        }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Uygulama ayarları")
        }
        OutlinedButton(onClick = onLegal, modifier = Modifier.fillMaxWidth()) {
            Text("Yasal Bilgilendirme")
        }
        if (email.isNotBlank()) {
            OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                Text("Oturumu kapat")
            }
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
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Önemli: Lütfen uygulamayı kullanmadan önce bu metni dikkatlice okuyun.")
        Text("1. Uygulamanın amacı", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Gol Pusula; futbol karşılaşmalarına ilişkin istatistikleri, geçmiş verileri ve algoritmik olasılık tahminlerini bilgilendirme ve analiz amacıyla sunar. Gösterilen OLUR / OLMAZ ifadeleri ve yüzdeler kesin sonuç değil, model tahminidir.")
        Text("2. Bahis ve kazanç garantisi yoktur", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Uygulama bir bahis sitesi veya bahis aracısı değildir. Uygulama üzerinden bahis kabul edilmez; para yatırma, para çekme, kupon oluşturma ya da bahis işlemi gerçekleştirilmez. Herhangi bir tahmin; kazanç, gelir, başarı veya belirli bir maç sonucunu garanti etmez. Geçmiş performans gelecekteki sonuçların göstergesi değildir.")
        Text("3. Verilerin ve tahminlerin sınırları", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Canlı skorlar, maç dakikaları ve istatistikler üçüncü taraf veri sağlayıcılarından gelebilir. Veriler gecikebilir, eksik veya hatalı olabilir. İnternet bağlantısı, sağlayıcı kesintisi, veri güncelleme aralığı ve teknik sorunlar nedeniyle tahminler anlık değişmeyebilir. Gol Pusula tüm verilerin kesintisiz, eksiksiz veya hatasız olacağını taahhüt etmez.")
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
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Premium üyelik", style = MaterialTheme.typography.titleLarge)
        Text("Premium paketler ileride etkinleştirilecektir.")
        Text("Şu anda bu ekrandan ödeme alınmaz ve üyelik satılmaz.")
        Text("Ödeme sistemi, sunucu doğrulaması ve Google Play Billing entegrasyonu gerekir.")
        Button(onClick = onBack) { Text("Geri dön") }
    }
}

@Composable
private fun SettingsScreen(
    notifications: Boolean,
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
    LaunchedEffect(showCalibrationDetails) {
        if (showCalibrationDetails) {
            Backend.get("/api/calibration") { response ->
                val calibration = response?.optJSONObject("calibration")
                val count = calibration?.optInt("evaluatedMatches", 0) ?: 0
                val accuracy = if (calibration?.isNull("measuredAccuracy") == false)
                    calibration.optDouble("measuredAccuracy").toString() + "%"
                else "Henüz ölçülemiyor"
                calibrationText = "Tekil maç sayısı: $count • Ölçülen doğruluk: $accuracy"
            }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Uygulama ayarları", style = MaterialTheme.typography.titleLarge)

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

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Text("Hedef: %100 doğruluk. Bu bir hedef değeridir; gerçek maç sonuçlarıyla ölçülür, garanti değildir.",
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
private fun EmptyScreen(message: String) {
    Box(
        Modifier.fillMaxWidth().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(message)
    }
}
