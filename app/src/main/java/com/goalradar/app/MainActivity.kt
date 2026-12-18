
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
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
import java.util.TimeZone
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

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
                "Gol Radar Tahminleri",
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

private fun isFinishedToday(match: MatchItem): Boolean {
    if (!isFinishedStatus(match.status)) return false
    // The backend assigns completed fixtures by the actual finish timestamp,
    // not kickoff date (a late match may finish after Türkiye midnight).
    val finished = kickoffTimeMillis(match.finishedAt)
        ?: kickoffTimeMillis(match.kickoff)
        ?: return false
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("Europe/Istanbul")
    }
    return dateFormat.format(finished) == dateFormat.format(System.currentTimeMillis())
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
                homeLogo = homeObject?.stringAny("logo", "image", "crest", "badge", "team_logo")
                    ?: item.stringAny("homeLogo", "home_logo", "homeImage", "home_image"),
                awayLogo = awayObject?.stringAny("logo", "image", "crest", "badge", "team_logo")
                    ?: item.stringAny("awayLogo", "away_logo", "awayImage", "away_image")
            )
        )
    }
    return output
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

private fun countryFlag(code: String, country: String = "", league: String = ""): String {
    fun key(value: String) = value.trim().uppercase(Locale.ROOT)
        .replace("&", "AND").replace(Regex("[^A-Z0-9]+"), " ").trim()

    val countries = mapOf(
        "TURKEY" to "TR", "TURKIYE" to "TR", "TÜRKİYE" to "TR",
        "ENGLAND" to "GB", "SCOTLAND" to "GB", "WALES" to "GB",
        "NORTHERN IRELAND" to "GB", "UNITED KINGDOM" to "GB", "UK" to "GB", "GREAT BRITAIN" to "GB",
        "GERMANY" to "DE", "DEUTSCHLAND" to "DE", "SPAIN" to "ES", "ESPANA" to "ES",
        "ITALY" to "IT", "FRANCE" to "FR", "NETHERLANDS" to "NL", "HOLLAND" to "NL",
        "PORTUGAL" to "PT", "BELGIUM" to "BE", "BRAZIL" to "BR", "ARGENTINA" to "AR",
        "USA" to "US", "UNITED STATES" to "US", "UNITED STATES OF AMERICA" to "US",
        "MEXICO" to "MX", "JAPAN" to "JP", "SOUTH KOREA" to "KR", "KOREA REPUBLIC" to "KR",
        "SAUDI ARABIA" to "SA", "UAE" to "AE", "UNITED ARAB EMIRATES" to "AE",
        "GREECE" to "GR", "SWITZERLAND" to "CH", "AUSTRIA" to "AT", "POLAND" to "PL",
        "UKRAINE" to "UA", "RUSSIA" to "RU", "DENMARK" to "DK", "SWEDEN" to "SE",
        "NORWAY" to "NO", "CROATIA" to "HR", "SERBIA" to "RS", "CZECH REPUBLIC" to "CZ",
        "CZECHIA" to "CZ", "AUSTRALIA" to "AU", "CANADA" to "CA", "EGYPT" to "EG",
        "MOROCCO" to "MA", "SCOTLAND" to "GB", "IRELAND" to "IE", "REPUBLIC OF IRELAND" to "IE",
        "NORTHERN MACEDONIA" to "MK", "MACEDONIA" to "MK", "BOSNIA AND HERZEGOVINA" to "BA",
        "BOSNIA HERZEGOVINA" to "BA", "MONTENEGRO" to "ME", "SLOVENIA" to "SI",
        "SLOVAKIA" to "SK", "HUNGARY" to "HU", "ROMANIA" to "RO", "BULGARIA" to "BG",
        "CYPRUS" to "CY", "ICELAND" to "IS", "FINLAND" to "FI", "LUXEMBOURG" to "LU",
        "ALBANIA" to "AL", "KOSOVO" to "XK", "TURKMENISTAN" to "TM", "UZBEKISTAN" to "UZ",
        "KAZAKHSTAN" to "KZ", "CHINA" to "CN", "CHINA PR" to "CN", "INDIA" to "IN",
        "INDONESIA" to "ID", "MALAYSIA" to "MY", "THAILAND" to "TH", "VIETNAM" to "VN",
        "IRAN" to "IR", "IRAN ISLAMIC REPUBLIC" to "IR", "IRAQ" to "IQ", "QATAR" to "QA",
        "BAHRAIN" to "BH", "KUWAIT" to "KW", "OMAN" to "OM", "JORDAN" to "JO",
        "ISRAEL" to "IL", "LEBANON" to "LB", "SYRIA" to "SY", "SOUTH AFRICA" to "ZA",
        "NIGERIA" to "NG", "GHANA" to "GH", "CAMEROON" to "CM", "SENEGAL" to "SN",
        "IVORY COAST" to "CI", "COTE D IVOIRE" to "CI", "TUNISIA" to "TN", "ALGERIA" to "DZ",
        "KENYA" to "KE", "AUSTRIA" to "AT", "NEW ZEALAND" to "NZ", "CHILE" to "CL",
        "COLOMBIA" to "CO", "URUGUAY" to "UY", "PARAGUAY" to "PY", "PERU" to "PE",
        "ECUADOR" to "EC", "VENEZUELA" to "VE", "BOLIVIA" to "BO", "COSTA RICA" to "CR",
        "PANAMA" to "PA", "JAMAICA" to "JM", "HONDURAS" to "HN", "GUATEMALA" to "GT",
        "EL SALVADOR" to "SV", "DOMINICAN REPUBLIC" to "DO", "PUERTO RICO" to "PR"
    )
    val leagueCountries = mapOf(
        "SUPER LIG" to "TR", "TFF 1 LIG" to "TR", "TFF 2 LIG" to "TR", "TFF 3 LIG" to "TR",
        "PREMIER LEAGUE" to "GB", "CHAMPIONSHIP" to "GB", "FA CUP" to "GB", "EFL CUP" to "GB",
        "LA LIGA" to "ES", "LALIGA" to "ES", "COPA DEL REY" to "ES",
        "BUNDESLIGA" to "DE", "2 BUNDESLIGA" to "DE", "DFB POKAL" to "DE",
        "SERIE A" to "IT", "SERIE B" to "IT", "COPPA ITALIA" to "IT",
        "LIGUE 1" to "FR", "LIGUE 2" to "FR", "COUPE DE FRANCE" to "FR",
        "EREDIVISIE" to "NL", "KNVB BEKER" to "NL", "PRIMEIRA LIGA" to "PT",
        "LIGA PORTUGAL" to "PT", "JUPILER PRO LEAGUE" to "BE", "PRO LEAGUE" to "BE",
        "MLS" to "US", "MAJOR LEAGUE SOCCER" to "US", "LIGA MX" to "MX",
        "BRASILEIRAO" to "BR", "BRASILEIRAO SERIE A" to "BR", "ARGENTINA PRIMERA" to "AR",
        "J LEAGUE" to "JP", "K LEAGUE 1" to "KR", "SAUDI PRO LEAGUE" to "SA",
        "SCOTTISH PREMIERSHIP" to "GB", "SUPER LEAGUE GREECE" to "GR",
        "SWISS SUPER LEAGUE" to "CH", "A LEAGUE" to "AU", "INDIAN SUPER LEAGUE" to "IN"
    )
    val rawCode = key(code).replace(" ", "")
    val codeAliases = mapOf(
        "TUR" to "TR", "ENG" to "GB", "SCO" to "GB", "WAL" to "GB",
        "GER" to "DE", "ESP" to "ES", "ITA" to "IT", "FRA" to "FR",
        "NED" to "NL", "POR" to "PT", "BRA" to "BR", "ARG" to "AR",
        "USA" to "US", "KSA" to "SA", "UAE" to "AE", "GRE" to "GR",
        "SUI" to "CH", "CRO" to "HR", "CZE" to "CZ", "RSA" to "ZA"
    )
    val normalized = when {
        rawCode.length == 2 && rawCode.all { it in 'A'..'Z' } -> rawCode
        codeAliases.containsKey(rawCode) -> codeAliases[rawCode]!!
        countries.containsKey(key(country)) -> countries[key(country)]!!
        leagueCountries.containsKey(key(league)) -> leagueCountries[key(league)]!!
        else -> ""
    }
    if (normalized.length != 2) return "🏳️"
    return normalized.map { character ->
        String(Character.toChars(0x1F1E6 + character.code - 'A'.code))
    }.joinToString("")
}

private fun matchTimeLabel(match: MatchItem): String {
    if (isFinishedStatus(match.status)) return "BİTTİ"
    if (normalizedStatus(match.status) in setOf("ht", "half_time", "halftime", "break", "half_time_break")) {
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
    STATISTICS("İstatistik"),
    HISTORY("Geçmiş"),
    HELP("Yardım"),
    PROFILE("Profil"),
    SETTINGS("Ayarlar"),
    DETAIL("Maç Detayı"),
    COMMUNITY_CHAT("Sohbet"),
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
    val followedPrefs = remember {
        context.getSharedPreferences("goal_match_following", Context.MODE_PRIVATE)
    }
    var followedMatchIds by remember {
        mutableStateOf(followedPrefs.getStringSet("match_ids", emptySet())?.toSet() ?: emptySet())
    }
    fun toggleFollowMatch(match: MatchItem) {
        val updated = if (match.id in followedMatchIds) followedMatchIds - match.id
            else followedMatchIds + match.id
        followedMatchIds = updated
        followedPrefs.edit().putStringSet("match_ids", updated).apply()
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
    var sortLiveByGoalProbability by remember {
        mutableStateOf(
            context.getSharedPreferences("goal_pusula_settings", Context.MODE_PRIVATE)
                .getBoolean("sort_live_by_goal_probability", true)
        )
    }
    var showSplash by remember { mutableStateOf(true) }
    var legalAccepted by remember {
        mutableStateOf(context.getSharedPreferences("goal_pusula_legal", Context.MODE_PRIVATE)
            .getBoolean("disclaimer_accepted_v1", false))
    }

    var matchesRequestInFlight by remember { mutableStateOf(false) }
    var liveAnalysisRequestInFlight by remember { mutableStateOf(false) }

    fun loadMatches() {
        // Avoid overlapping refreshes when resume, manual refresh and polling coincide.
        if (matchesRequestInFlight) return
        matchesRequestInFlight = true
        loading = matches.isEmpty()
        error = ""

        // The daily endpoint already contains live, scheduled and completed fixtures.
        // One request avoids two competing lists and reduces UI/network churn.
        Backend.get("/api/matches/today?tz=Europe%2FIstanbul") { response ->
            try {
                val parsed = parseMatches(response)
                val mergedByFixture = linkedMapOf<String, MatchItem>()
            parsed.forEach { candidate ->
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
                    // Provider feeds can briefly return the same fixture as both
                    // live/scheduled and completed. A finished record must win,
                    // otherwise today's Results tab can silently lose the final score.
                    val preferred = if (
                        matchStatusPriority(candidate) > matchStatusPriority(previous)
                    ) candidate else previous
                    val other = if (preferred === candidate) previous else candidate
                    mergedByFixture[key] = preferred.copy(
                        homeScore = preferred.homeScore.ifBlank { other.homeScore },
                        awayScore = preferred.awayScore.ifBlank { other.awayScore },
                        status = preferred.status.ifBlank { other.status },
                        finishedAt = preferred.finishedAt.ifBlank { other.finishedAt },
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

                if (response != null && response.optBoolean("success", true) && merged.isNotEmpty()) {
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
            } catch (_: Exception) {
                error = "Maç verisi işlenirken sorun oluştu. Otomatik yenileme devam edecek."
            } finally {
                // Always release the lock, even if an unexpected payload cannot be parsed.
                matchesRequestInFlight = false
                loading = false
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

            // A successful empty server response is authoritative: after a ledger
            // reset, never resurrect old win/loss rows from the local cache.
            if (payload != null && payload.optBoolean("success", true) &&
                incomingRows != null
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
        if (liveAnalysisRequestInFlight) return
        liveAnalysisRequestInFlight = true
        Backend.get("/api/analysis") { response ->
            try {
                val rows = response?.optJSONArray("matches")
                if (response?.optBoolean("success", false) == true && rows != null) {
                    val updated = mutableMapOf<String, JSONObject>()
                    for (index in 0 until rows.length()) {
                        val item = rows.optJSONObject(index) ?: continue
                        val id = item.optString("id")
                        if (id.isBlank()) continue
                        val itemAnalysis = item.optJSONObject("analysis")
                            ?: item.optJSONObject("data")
                            ?: continue
                        updated[id] = itemAnalysis
                    }
                    liveAnalyses = updated
                }
            } finally {
                // A failed/odd response must not permanently stop future live updates.
                liveAnalysisRequestInFlight = false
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
        if (hasLiveMatches) loadLiveAnalyses() else liveAnalyses = emptyMap()
        var refreshCycle = 0
        while (true) {
            // PitchAPI SSE snapshots update on roughly a 10-second cadence;\n            // keep discovering newly started matches every minute when idle.
            // Poll only our backend at that cadence; never query PitchAPI from Android.
            delay(if (hasLiveMatches) 10_000L else 60_000L)
            refreshCycle += 1
            loadMatches()
            if (hasLiveMatches) loadLiveAnalyses()
            // Less-frequent detail/history refreshes remain cached on the backend.
            if (refreshCycle % 3 == 0 && page == Page.DETAIL) {
                selectedMatch?.let {
                    loadAnalysis(it)
                    loadMatchDetails(it)
                }
            }
            if (refreshCycle % 3 == 0 &&
                (page == Page.STATISTICS || page == Page.HISTORY)) {
                loadHistory()
            }
        }
    }

    val goalColors = if (darkMode) {
        darkColorScheme(
            primary = Color(0xFF19D98B), onPrimary = Color(0xFF062318),
            secondary = Color(0xFFD6B46A), background = Color(0xFF080D16),
            surface = Color(0xFF121A27), surfaceVariant = Color(0xFF202B3A),
            onBackground = Color(0xFFF2F7F5), onSurface = Color(0xFFF2F7F5),
            onSurfaceVariant = Color(0xFFB7C7C2), error = Color(0xFFFF6B6B)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF087F52), secondary = Color(0xFF9A7838),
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
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color(0xFF0E1521),
                        titleContentColor = Color(0xFFF2F5F8),
                        actionIconContentColor = Color(0xFFD6B46A)
                    ),
                    title = {
                        Column {
                            Text("GOAL RADAR", fontWeight = FontWeight.ExtraBold, color = Color(0xFFD6B46A))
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
                    containerColor = Color(0xFF0E1521),
                    contentColor = Color(0xFFB7C2D0),
                    tonalElevation = 8.dp
                ) {
                    NavigationBarItem(
                        selected = page == Page.MATCHES,
                        onClick = { navigateTo(Page.MATCHES) },
                        icon = { Text("⚽") },
                        label = { Text("Maçlar") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Color(0xFFD6B46A), selectedTextColor = Color(0xFFD6B46A), indicatorColor = Color(0xFF293322), unselectedIconColor = Color(0xFF9AA8B8), unselectedTextColor = Color(0xFF9AA8B8))
                    )
                    NavigationBarItem(
                        selected = page == Page.STATISTICS,
                        onClick = { loadHistory(); navigateTo(Page.STATISTICS) },
                        icon = { Text("📊") },
                        label = { Text("İstatistik") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Color(0xFFD6B46A), selectedTextColor = Color(0xFFD6B46A), indicatorColor = Color(0xFF293322), unselectedIconColor = Color(0xFF9AA8B8), unselectedTextColor = Color(0xFF9AA8B8))
                    )
                    NavigationBarItem(
                        selected = page == Page.COMMUNITY_CHAT,
                        onClick = { navigateTo(Page.COMMUNITY_CHAT) },
                        icon = { Text("💬") },
                        label = { Text("Sohbet") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Color(0xFFD6B46A), selectedTextColor = Color(0xFFD6B46A), indicatorColor = Color(0xFF293322), unselectedIconColor = Color(0xFF9AA8B8), unselectedTextColor = Color(0xFF9AA8B8))
                    )
                    NavigationBarItem(
                        selected = page == Page.HELP,
                        onClick = { navigateTo(Page.HELP) },
                        icon = { Text("❔") },
                        label = { Text("Yardım") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Color(0xFFD6B46A), selectedTextColor = Color(0xFFD6B46A), indicatorColor = Color(0xFF293322), unselectedIconColor = Color(0xFF9AA8B8), unselectedTextColor = Color(0xFF9AA8B8))
                    )
                    NavigationBarItem(
                        selected = page == Page.PROFILE,
                        onClick = { navigateTo(Page.PROFILE) },
                        icon = { Text("👤") },
                        label = { Text("Profil") },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Color(0xFFD6B46A), selectedTextColor = Color(0xFFD6B46A), indicatorColor = Color(0xFF293322), unselectedIconColor = Color(0xFF9AA8B8), unselectedTextColor = Color(0xFF9AA8B8))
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
                        sortLiveByGoalProbability = sortLiveByGoalProbability,
                        onToggleFollow = { toggleFollowMatch(it) },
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
                                onAi = { navigateTo(Page.COMMUNITY_CHAT) },
                                onPremiumRequired = { navigateTo(Page.PREMIUM) }
                            )
                        }
                    }

                    Page.STATISTICS -> StatisticsScreen(
                        history = history,
                        onRefresh = { loadHistory() }
                    )

                    Page.HISTORY -> HistoryScreen(history)

                    Page.COMMUNITY_CHAT -> CommunityChatScreen(onLoginRequired = { navigateTo(Page.LOGIN) })

                    Page.HELP -> HelpScreen(
                        initialName = name,
                        initialEmail = email,
                        onAi = { navigateTo(Page.COMMUNITY_CHAT) },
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
                        sortLiveByGoalProbability = sortLiveByGoalProbability,
                        onSortLiveByGoalProbability = {
                            sortLiveByGoalProbability = it
                            context.getSharedPreferences("goal_pusula_settings", Context.MODE_PRIVATE)
                                .edit().putBoolean("sort_live_by_goal_probability", it).apply()
                        },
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
                            context.getSharedPreferences("goal_pusula_settings", Context.MODE_PRIVATE)
                                .edit().putBoolean("dark_mode_enabled", it).apply()
                        },
                        onPermission = {
                            PermissionManager.createChannel(context)
                            FcmTokenRegistrar.fetchAndRegister(context)
                        },
                        onBack = { navigateTo(Page.PROFILE) }
                    )
                }
                if (showSplash) {
                    Box(
                        Modifier.fillMaxSize().background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color(0xFF050810), Color(0xFF111B2A), Color(0xFF050810))
                            )
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.goal_radar_emblem),
                                contentDescription = "Gol Radar premium açılış logosu",
                                modifier = Modifier.size(286.dp),
                                contentScale = ContentScale.Fit
                            )
                            Text(
                                "GOAL RADAR",
                                color = Color(0xFFD6B46A),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Box(
                                Modifier.width(176.dp).height(2.dp)
                                    .background(Color(0xFFD6B46A))
                            )
                            Text(
                                "Canlı futbol • Akıllı analiz • Gol tahmini",
                                color = Color(0xFFE5EAF1),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                "MAÇLARI KAÇIRMAYIN",
                                color = Color(0xFF16C784),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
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

private data class MatchListRow(
    val key: String,
    val header: MatchItem? = null,
    val match: MatchItem? = null,
    val count: Int = 0
)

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
    sortLiveByGoalProbability: Boolean,
    onToggleFollow: (MatchItem) -> Unit,
    onSelect: (MatchItem) -> Unit
) {
    // Keep live probability sorting stable while the user is actively scrolling.
    // The backend refreshes analyses periodically; applying a new global ranking
    // mid-gesture causes LazyColumn rows to move under the user's finger.
    var displayedLiveAnalyses by remember { mutableStateOf(liveAnalyses) }
    LaunchedEffect(liveAnalyses, listState.isScrollInProgress) {
        if (!listState.isScrollInProgress) {
            displayedLiveAnalyses = liveAnalyses
        }
    }

    val visible = remember(matches, filter, followedMatchIds, sortLiveByGoalProbability, displayedLiveAnalyses) {
        matches.filter { match ->
            when (filter) {
                "Canlı" -> match.live || isLiveStatus(match.status)
                "Sonuçlanan" -> isFinishedToday(match)
                "Takip" -> match.id in followedMatchIds
                else -> isUpcomingMatch(match)
            }
        }.let { filtered ->
            if (filter == "Canlı" && sortLiveByGoalProbability) {
                filtered.sortedWith(
                    compareByDescending<MatchItem> { liveGoalProbability(displayedLiveAnalyses[it.id]) ?: -1.0 }
                        .thenBy { kickoffTimeMillis(it.kickoff) ?: Long.MAX_VALUE }
                )
            } else filtered
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF080D16)).padding(12.dp)) {
        // Reuse the selected stadium/radar artwork as a clean cropped hero.
        // Top crop intentionally excludes the old embedded "Gol Pusula" lettering.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(116.dp)
                .clip(RoundedCornerShape(18.dp))
        ) {
            Image(
                painter = painterResource(id = R.drawable.file_0000000017fc8210836125e03078ab95),
                contentDescription = "Gol Radar stadyum ve radar kapak görseli",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 10.dp)
            ) {
                Text(
                    "GOL RADAR",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black
                )
                Text(
                    "CANLI FUTBOL ANALİZİ",
                    color = Color(0xFF9AF5B5),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Bülten", "Canlı", "Sonuçlanan", "Takip").forEach {
                FilterChip(
                    selected = filter == it,
                    onClick = { onFilterChange(it) },
                    modifier = Modifier.weight(1f),
                    label = { Text(it, maxLines = 1) }
                )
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
            EmptyScreen("Bu kategoride maç bulunamadı.")
        }

        // Keep each league header and match in its own LazyColumn row.
    // The old nested group.forEach composed every match in a league at once,
    // which increased recompositions and made scrolling feel stuck on busy days.
    val groupedMatches = remember(visible, filter, sortLiveByGoalProbability, displayedLiveAnalyses) {
      if (filter == "Canlı" && sortLiveByGoalProbability) emptyList()
      else {

      visible.groupBy { match ->
            val countryKey = match.country.trim().lowercase(Locale.ROOT)
                .ifBlank { match.countryCode.trim().lowercase(Locale.ROOT) }
            val leagueKey = match.league.trim().lowercase(Locale.ROOT)
                .ifBlank { "lig bilgisi yok" }
            "$countryKey|$leagueKey"
        }
        .values
        .map { group ->
            group.sortedWith(
                if (filter == "Canlı" && sortLiveByGoalProbability) {
                    compareByDescending<MatchItem> { liveGoalProbability(displayedLiveAnalyses[it.id]) ?: -1.0 }
                        .thenBy { kickoffTimeMillis(it.kickoff) ?: Long.MAX_VALUE }
                } else {
                    compareBy<MatchItem> { kickoffTimeMillis(it.kickoff) ?: Long.MAX_VALUE }
                        .thenBy { it.home.lowercase(Locale.ROOT) }
                }
            )
        }
        .let { groups ->
            if (filter == "Canlı" && sortLiveByGoalProbability) {
                groups.sortedWith(
                    compareByDescending<List<MatchItem>> {
                        it.mapNotNull { match -> liveGoalProbability(displayedLiveAnalyses[match.id]) }.maxOrNull() ?: -1.0
                    }.thenBy { group ->
                        group.mapNotNull { kickoffTimeMillis(it.kickoff) }.minOrNull() ?: Long.MAX_VALUE
                    }
                )
            } else {
                groups.sortedBy { group ->
                    group.mapNotNull { kickoffTimeMillis(it.kickoff) }.minOrNull() ?: Long.MAX_VALUE
                }
            }
        }
          }
}

    val listRows = remember(groupedMatches, visible, filter, sortLiveByGoalProbability, displayedLiveAnalyses) {
      buildList {
        if (filter == "Canlı" && sortLiveByGoalProbability) {
            // In probability-sort mode keep one global ranking across leagues.
            // League grouping here would let a low-probability match in one league
            // appear above a higher-probability match in another league.
            visible.forEachIndexed { matchIndex, match ->
                add(
                    MatchListRow(
                        key = "live-ranked:${match.id}:${match.home}:${match.away}:${match.kickoff}:${matchIndex}",
                        match = match
                    )
                )
            }
        } else {
            groupedMatches.forEach { group ->
                val header = group.first()
                val countryKey = header.country.trim().lowercase(Locale.ROOT)
                    .ifBlank { header.countryCode.trim().lowercase(Locale.ROOT) }
                val leagueKey = header.league.trim().lowercase(Locale.ROOT)
                    .ifBlank { "lig bilgisi yok" }
                val groupKey = "$countryKey|$leagueKey"
                add(MatchListRow(key = "header:$groupKey", header = header, count = group.size))
                group.forEachIndexed { matchIndex, match ->
                    // LazyColumn requires every item key to be unique. Some providers
                    // reuse fixture IDs, so include the league and occurrence index
                    // to prevent Compose from reusing one card's layout for another.
                    add(
                        MatchListRow(
                            key = "match:${groupKey}:${match.id}:${match.home}:${match.away}:${match.kickoff}:${matchIndex}",
                            match = match
                        )
                    )
                }
            }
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
                    color = Color(0xFF1B2635),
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
                            color = Color(0xFFD6B46A)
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
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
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
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                    }
                                    Text(
                                        match.home,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (match.awayLogo.isNotBlank()) {
                                        AsyncImage(
                                            model = match.awayLogo,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                    }
                                    Text(
                                        match.away,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${match.homeScore.ifBlank { "-" }} : ${match.awayScore.ifBlank { "-" }}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFF60A5FA)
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
                            IconButton(
                                onClick = { onToggleFollow(match) },
                                modifier = Modifier.size(38.dp)
                            ) {
                                val isFollowed = match.id in followedMatchIds
                                Icon(
                                    imageVector = if (isFollowed) {
                                        Icons.Filled.NotificationsActive
                                    } else {
                                        Icons.Outlined.NotificationsNone
                                    },
                                    contentDescription = if (isFollowed) {
                                        "Maç takibini bırak"
                                    } else {
                                        "Maçı takip et"
                                    },
                                    tint = if (isFollowed) Color(0xFFD6B46A)
                                        else Color(0xFF8290A3)
                                )
                            }
                        }
                        CompactGoalPrediction(match, displayedLiveAnalyses[match.id])
                    }
                }
            }
        }
    }
}
}

private fun liveGoalProbability(analysis: JSONObject?): Double? {
    if (analysis == null) return null
    fun probability(market: JSONObject?): Double? {
        if (market?.optBoolean("available", false) != true) return null
        val prediction = market.optJSONObject("prediction") ?: market
        val value = prediction.optDouble("olur",
            prediction.optDouble("yesPercentage", prediction.optDouble("yes", Double.NaN)))
        return value.takeIf { it.isFinite() && it in 0.0..100.0 }
    }
    probability(analysis.optJSONObject("remainingMatch"))?.let { return it }
    val half = analysis.optInt("currentHalf", 0)
    val active = if (half == 2) {
        analysis.optJSONObject("secondHalf") ?: analysis.optJSONObject("second_half")
    } else {
        analysis.optJSONObject("firstHalf") ?: analysis.optJSONObject("first_half")
    }
    return probability(active?.optJSONObject("total"))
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
        status in setOf("ht", "half_time", "halftime", "break") -> 0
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
                analysis?.optJSONObject("firstHalf") ?: analysis?.optJSONObject("first_half")
            )
            activeHalf == 2 -> CompactHalfPrediction(
                "İKİNCİ YARI • GOL OLASILIKLARI",
                analysis?.optJSONObject("secondHalf") ?: analysis?.optJSONObject("second_half")
            )
            else -> Text("Devre arası",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CompactHalfPrediction(title: String, data: JSONObject?) {
    val period = if (title.contains("İKİNCİ")) "İkinci yarı" else "İlk yarı"
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary)
        // Put the main total-goal markets first in every compact match card.
        CompactSingleMarketLine("$period gol olur", data?.optJSONObject("total"), useYes = true, fixedGreen = true)
        CompactSingleMarketLine("$period gol olmaz", data?.optJSONObject("total"), useYes = false, fixedGreen = false)
        Text(
            "Ev sahibi ve deplasmanın gol olasılıkları ayrı hesaplanır; bu yüzdelerin toplamı %100 olmak zorunda değildir.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        CompactSingleMarketLine("Ev sahibi gol atar", data?.optJSONObject("home"), useYes = true)
        CompactSingleMarketLine("Deplasman gol atar", data?.optJSONObject("away"), useYes = true)
    }
}

@Composable
private fun CompactSingleMarketLine(
    label: String,
    data: JSONObject?,
    useYes: Boolean,
    fixedGreen: Boolean? = null
) {
    val available = data?.optBoolean("available", false) == true
    if (!available) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text("Veri bekleniyor", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
            Text("%$probabilityLabel", style = MaterialTheme.typography.labelSmall,
                color = tint, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(5.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)) {
            Box(Modifier.fillMaxWidth((probability / 100.0).toFloat()).fillMaxHeight()
                .background(tint, MaterialTheme.shapes.small))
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
        Modifier.fillMaxSize().background(Color(0xFF080D16)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedButton(onClick = onBack) { Text("← Maçlara dön") }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27)), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(match.league.ifBlank { "Lig bilgisi yok" }, color = Color(0xFFD6B46A), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("${countryFlag(match.countryCode, match.country, match.league)} ${match.country.ifBlank { "Ülke bilgisi yok" }}",
                    style = MaterialTheme.typography.labelMedium)
                Text("${match.home}  -  ${match.away}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("${match.homeScore.ifBlank { "-" }} : ${match.awayScore.ifBlank { "-" }}",
                    style = MaterialTheme.typography.headlineLarge,
                    color = Color(0xFFD6B46A),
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
    val panel = Color(0xFF121A27)
    val gold = Color(0xFFD6B46A)
    val green = Color(0xFF22C55E)
    val red = Color(0xFFEF4444)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = panel),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("GOL RADARI  •  TAHMİN", color = gold,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("ANALİZ", color = Color(0xFF9CA3AF),
                    style = MaterialTheme.typography.labelSmall)
            }

            if (data == null) {
                Text("Bu tahmin için henüz sunucudan veri gelmedi.",
                    color = Color(0xFFE5E7EB), style = MaterialTheme.typography.bodyMedium)
            } else {
                val prediction = data.optJSONObject("prediction") ?: data
                val available = prediction.optBoolean("available", true)
                val yes = prediction.optDouble("yesPercentage",
                    prediction.optDouble("yes", prediction.optDouble("olur", Double.NaN)))
                val no = prediction.optDouble("noPercentage",
                    prediction.optDouble("no", prediction.optDouble("olmaz", Double.NaN)))
                val valid = yes.isFinite() && no.isFinite() &&
                    yes in 0.0..100.0 && no in 0.0..100.0

                if (!available) {
                    Text(prediction.stringAny("reason").ifBlank {
                        "Bu dönem için henüz kullanılabilir tahmin yok."
                    }, color = Color(0xFFE5E7EB), style = MaterialTheme.typography.bodyMedium)
                } else if (!valid) {
                    Text("Tahmin yüzdeleri geçersiz veya eksik. Güvenilir veri bekleniyor.",
                        color = Color(0xFFE5E7EB), style = MaterialTheme.typography.bodyMedium)
                } else {
                    val likely = yes >= 50.0
                    Surface(color = (if (likely) green else red).copy(alpha = 0.13f),
                        shape = RoundedCornerShape(10.dp)) {
                        Text(if (likely) "GOL OLUR" else "GOL OLMAZ",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            color = if (likely) green else red,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("OLUR  ${yes.toInt()}%", color = green, fontWeight = FontWeight.Bold)
                        Text("OLMAZ  ${no.toInt()}%", color = red, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth().height(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(Modifier.weight(yes.toFloat().coerceAtLeast(0.1f))
                            .fillMaxHeight().background(green, RoundedCornerShape(6.dp)))
                        Box(Modifier.weight(no.toFloat().coerceAtLeast(0.1f))
                            .fillMaxHeight().background(red, RoundedCornerShape(6.dp)))
                    }
                }
                Text("Güncelleme: ${data.stringAny("updatedAt", "calculatedAt").ifBlank { "bilgi yok" }}",
                    color = Color(0xFF9CA3AF), style = MaterialTheme.typography.labelSmall)
            }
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
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27))) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(team, color = Color(0xFFD6B46A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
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
                        val assist = item.optJSONObject("assist")?.stringAny("name")
                            ?: item.stringAny("assistName", "assist_name")
                        val type = item.stringAny("type", "kind", "incident")
                        val detail = item.stringAny("detail", "comments", "description")
                        val eventLabel = "$type $detail".trim().lowercase(Locale.ROOT)
                        val symbol = when {
                            eventLabel.contains("red") || eventLabel.contains("kırmızı") -> "🟥"
                            eventLabel.contains("yellow") || eventLabel.contains("sarı") -> "🟨"
                            eventLabel.contains("goal") || eventLabel.contains("gol") -> "⚽"
                            eventLabel.contains("corner") || eventLabel.contains("korner") -> "🚩"
                            eventLabel.contains("sub") || eventLabel.contains("change") || eventLabel.contains("değiş") -> "🔁"
                            else -> "•"
                        }
                        Text(buildString {
                            append(symbol).append(" ").append(minute.ifBlank { "—" })
                            if (addedMinute.isNotBlank()) append("+").append(addedMinute)
                            append("'")
                            if (player.isNotBlank()) append("  ").append(player)
                            if (assist.isNotBlank() && eventLabel.contains("goal")) append(" (").append(assist).append(")")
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
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(name, color = Color(0xFFD6B46A), fontWeight = FontWeight.Bold)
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
        Text("LİG PUAN DURUMU", color = Color(0xFFD6B46A), fontWeight = FontWeight.Bold)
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
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27))) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(name, color = Color(0xFFD6B46A), fontWeight = FontWeight.Bold)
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
        Text("TAKIM KADROLARI", color = Color(0xFFD6B46A), fontWeight = FontWeight.Bold)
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
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27))) {
            Column(Modifier.padding(12.dp)) {
                Text(name, color = Color(0xFFD6B46A), fontWeight = FontWeight.Bold)
                Text(if (text.isNotBlank()) "Son maç formu: $text" else "Son 5 maçın skor ve rakip bilgileri sağlayıcıdan gelmedi.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("SON 5 KARŞILAŞMA", color = Color(0xFFD6B46A), fontWeight = FontWeight.Bold)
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
                nested.optJSONObject(predictionIndex)?.let { item ->
                    if (item.stringAny("predictionType") != "halftime_state") predictions.put(item)
                }
            }
        } else if (group.has("probability") &&
            group.stringAny("predictionType") != "halftime_state") predictions.put(group)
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
        Modifier.fillMaxSize().background(Color(0xFF080D16)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("TAHMİN PERFORMANSI", color = Color(0xFFD6B46A), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27)), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("$correct", style = MaterialTheme.typography.headlineMedium, color = Color(0xFF8BE0B4))
                    Text("Başarılı")
                }
            }
            Card(Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp)) {
                    Text("$failed", style = MaterialTheme.typography.headlineMedium, color = Color(0xFFFF8A8A))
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
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27)), shape = RoundedCornerShape(18.dp)) {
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
        Button(onClick = onRefresh, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B46A), contentColor = Color(0xFF17130A))) { Text("Verileri yenile", fontWeight = FontWeight.Bold) }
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
    var selectedFilter by remember { mutableStateOf("Tümü") }
    var expandedMatches by remember { mutableStateOf(setOf<String>()) }

    fun predictionsFor(match: JSONObject): List<JSONObject> {
        val source = match.optJSONArray("predictions") ?: JSONArray()
        return (0 until source.length()).mapNotNull { source.optJSONObject(it) }
            .filter { it.stringAny("predictionType") != "halftime_state" }
    }

    fun marketLabel(type: String): String = when (type) {
        "first_half_total" -> "İlk yarı • Maçta gol"
        "first_half_home" -> "İlk yarı • Ev sahibi golü"
        "first_half_away" -> "İlk yarı • Deplasman golü"
        "second_half_total" -> "İkinci yarı • Maçta gol"
        "second_half_home" -> "İkinci yarı • Ev sahibi golü"
        "second_half_away" -> "İkinci yarı • Deplasman golü"
        else -> type.replace('_', ' ').ifBlank { "Gol tahmini" }
    }

    fun predictionResult(item: JSONObject): String {
        if (!item.has("outcome") || item.isNull("outcome")) return "Bekliyor"
        val raw = item.optDouble("probability", Double.NaN)
        val probability = if (raw in 0.0..1.0) raw * 100.0 else raw
        if (probability.isNaN() || probability !in 0.0..100.0) return "Değerlendirilemedi"
        return if ((probability >= 50.0) == item.optBoolean("outcome")) "Doğru" else "Yanlış"
    }

    val rows = remember(history) {
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let { index to it }
        }.sortedByDescending { (_, match) ->
            match.stringAny("createdAt", "updatedAt", "date", "kickoff")
        }
    }
    val filteredRows = rows.filter { (_, match) ->
        val outcomes = predictionsFor(match).map { predictionResult(it) }
        when (selectedFilter) {
            "Bekleyen" -> outcomes.any { it == "Bekliyor" }
            "Doğru" -> outcomes.any { it == "Doğru" }
            "Yanlış" -> outcomes.any { it == "Yanlış" }
            else -> true
        }
    }

    val allPredictions = rows.flatMap { (_, match) -> predictionsFor(match) }
    val results = allPredictions.map { predictionResult(it) }
    val settled = results.filter { it == "Doğru" || it == "Yanlış" }
    val wins = settled.count { it == "Doğru" }
    val losses = settled.count { it == "Yanlış" }
    val pending = results.count { it == "Bekliyor" }
    val unscored = results.count { it == "Değerlendirilemedi" }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF080D16)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("TAHMİN GEÇMİŞİ", color = Color(0xFFD6B46A),
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        Text("Tahminleri maç bazında incele; sonuçlanan ve bekleyen kayıtları ayrı filtrele.",
            color = Color(0xFFB7C2D0), style = MaterialTheme.typography.bodySmall)

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Tümü", "Bekleyen", "Doğru", "Yanlış").forEach { filter ->
                val active = selectedFilter == filter
                Surface(
                    onClick = { selectedFilter = filter },
                    color = if (active) Color(0xFFD6B46A) else Color(0xFF172232),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(filter, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        color = if (active) Color(0xFF17130A) else Color(0xFFE4EAF2),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF142A25))) {
                Column(Modifier.padding(12.dp)) {
                    Text("$wins", color = Color(0xFF8BE0B4),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Doğru", color = Color(0xFFB7C2D0), style = MaterialTheme.typography.labelSmall)
                }
            }
            Card(Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF301D24))) {
                Column(Modifier.padding(12.dp)) {
                    Text("$losses", color = Color(0xFFFF9B9B),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Yanlış", color = Color(0xFFB7C2D0), style = MaterialTheme.typography.labelSmall)
                }
            }
            Card(Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF172232))) {
                Column(Modifier.padding(12.dp)) {
                    Text("$pending", color = Color(0xFFE4EAF2),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Bekleyen", color = Color(0xFFB7C2D0), style = MaterialTheme.typography.labelSmall)
                }
            }
            Card(Modifier.weight(1f),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF242536))) {
                Column(Modifier.padding(12.dp)) {
                    Text("$unscored", color = Color(0xFFC5B7F0),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Değerlendirilemedi", color = Color(0xFFB7C2D0),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        if (filteredRows.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyScreen(if (rows.isEmpty()) "Yeni tahminler burada görünecek."
                    else "Bu filtrede gösterilecek tahmin yok.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredRows.size, key = { position ->
                    val match = filteredRows[position].second
                    match.stringAny("id", "matchId").ifBlank { "history-$position" }
                }) { position ->
                    val match = filteredRows[position].second
                    val matchId = match.stringAny("id", "matchId")
                        .ifBlank { "history-$position" }
                    val predictions = predictionsFor(match)
                    val outcomes = predictions.map { predictionResult(it) }
                    val resolvedCount = outcomes.count { it == "Doğru" || it == "Yanlış" }
                    val correctCount = outcomes.count { it == "Doğru" }
                    val incorrectCount = outcomes.count { it == "Yanlış" }
                    val pendingCount = outcomes.count { it == "Bekliyor" }
                    val expanded = matchId in expandedMatches
                    val statusText = when {
                        outcomes.isEmpty() -> "Tahmin detayı bulunmuyor"
                        resolvedCount == 0 -> "Sonuç bekleniyor"
                        pendingCount > 0 -> "Kısmen sonuçlandı"
                        incorrectCount == 0 -> "Tüm tahminler doğru"
                        correctCount == 0 -> "Tahminler başarısız"
                        else -> "Karışık sonuç"
                    }
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF121A27)),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Column(Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        match.stringAny("home", "homeTeam").ifBlank { "Ev sahibi" } +
                                            "  -  " +
                                            match.stringAny("away", "awayTeam").ifBlank { "Deplasman" },
                                        color = Color.White, fontWeight = FontWeight.Bold)
                                    Text(match.stringAny("league").ifBlank { "Lig bilgisi yok" },
                                        color = Color(0xFFB7C2D0),
                                        style = MaterialTheme.typography.labelSmall)
                                }
                                Text(statusText, color = when {
                                    resolvedCount == 0 -> Color(0xFFE5C77B)
                                    incorrectCount == 0 && pendingCount == 0 -> Color(0xFF8BE0B4)
                                    correctCount == 0 && pendingCount == 0 -> Color(0xFFFF9B9B)
                                    else -> Color(0xFFE5C77B)
                                }, style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("✓ $correctCount", color = Color(0xFF8BE0B4),
                                    style = MaterialTheme.typography.labelMedium)
                                Text("✕ $incorrectCount", color = Color(0xFFFF9B9B),
                                    style = MaterialTheme.typography.labelMedium)
                                Text("◷ $pendingCount", color = Color(0xFFE5C77B),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            TextButton(
                                onClick = {
                                    expandedMatches = if (expanded) expandedMatches - matchId
                                    else expandedMatches + matchId
                                },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(if (expanded) "Detayları gizle" else "Tahmin detaylarını göster",
                                    color = Color(0xFFD6B46A))
                            }
                            if (expanded) {
                                HorizontalDivider(color = Color(0xFF293648))
                                for (item in predictions) {
                                    val result = predictionResult(item)
                                    val raw = item.optDouble("probability", Double.NaN)
                                    val probability = if (raw in 0.0..1.0) raw * 100.0 else raw
                                    Row(Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(marketLabel(item.stringAny("predictionType")),
                                                color = Color(0xFFE4EAF2),
                                                style = MaterialTheme.typography.bodySmall)
                                            Text(if (probability.isNaN() || probability !in 0.0..100.0)
                                                "Olasılık verisi yok"
                                            else "Gol olur olasılığı: %${String.format(Locale.getDefault(), "%.1f", probability)}",
                                                color = Color(0xFFB7C2D0),
                                                style = MaterialTheme.typography.labelSmall)
                                        }
                                        Text(result, color = when (result) {
                                            "Doğru" -> Color(0xFF8BE0B4)
                                            "Yanlış" -> Color(0xFFFF9B9B)
                                            else -> Color(0xFFE5C77B)
                                        }, style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            val createdAt = match.stringAny("createdAt", "updatedAt", "date")
                            if (createdAt.isNotBlank()) {
                                Text(createdAt, color = Color(0xFF7F8DA0),
                                    style = MaterialTheme.typography.labelSmall)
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
            "Gol Radar ve futbol hakkında sorularını sorabilirsin. " +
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
                            if (isUser) "Sen" else "Gol Radar AI",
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
        Modifier.fillMaxSize().background(Color(0xFF080D16)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("YARDIM VE DESTEK", color = Color(0xFFD6B46A), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        Text("Maçlar ekranından bir karşılaşma seçerek analiz detaylarına ulaşabilirsin.")
        Text("OLUR / OLMAZ göstergeleri modelin hesapladığı olasılığı ifade eder.")
        Text("Tahminler kesin sonuç veya kazanç garantisi vermez.")
        Button(onClick = onAi, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B46A), contentColor = Color(0xFF17130A))) {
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
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B46A), contentColor = Color(0xFF17130A)),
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
    val gold = Color(0xFFD6B46A)
    val panel = Color(0xFF121A27)
    val signedIn = email.isNotBlank()
    Column(
        Modifier.fillMaxSize().background(Color(0xFF080D16))
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("HESABIM", color = gold, style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = panel),
            shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = Color(0xFF263326), shape = RoundedCornerShape(50)) {
                    Text(if (premium) "✦ ULTRA PREMIUM" else "GOL RADAR ÜYESİ",
                        color = gold, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
                }
                Text(name.ifBlank { "Hoş geldin!" }, color = Color.White,
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                Text(email.ifBlank { "Misafir olarak kullanıyorsun" },
                    color = Color(0xFFB7C2D0), style = MaterialTheme.typography.bodyMedium)
                Text(if (premium) "Üyelik durumun: Premium" else "Üyelik durumun: Ücretsiz",
                    color = if (premium) Color(0xFF8BE0B4) else Color(0xFFD6B46A),
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        Card(Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1B2635)),
            shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Daha fazlasını keşfet", color = gold,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text("Canlı analizler ve gelişmiş tahmin araçları için Ultra Premium dünyasına göz at.",
                    color = Color(0xFFE8EDF3), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onPremium, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = Color(0xFF17130A))) {
                    Text("Ultra Premium'u keşfet", fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("HESAP VE UYGULAMA", color = gold,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        OutlinedButton(onClick = onLogin, modifier = Modifier.fillMaxWidth()) {
            Text(if (signedIn) "Hesap bilgileri" else "Giriş yap / Ücretsiz hesap oluştur")
        }
        OutlinedButton(onClick = onHistory, modifier = Modifier.fillMaxWidth()) {
            Text("Tahmin geçmişim")
        }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Uygulama ayarları")
        }
        OutlinedButton(onClick = onLegal, modifier = Modifier.fillMaxWidth()) {
            Text("Yasal bilgilendirme")
        }
        if (signedIn) {
            TextButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                Text("Oturumu kapat", color = Color(0xFFFF8A8A))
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
        Modifier.fillMaxSize().background(Color(0xFF080D16))
            .verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("YASAL BİLGİLENDİRME VE SORUMLULUK REDDİ",
            color = Color(0xFFD6B46A), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Önemli: Lütfen uygulamayı kullanmadan önce bu metni dikkatlice okuyun.")
        Text("1. Uygulamanın amacı", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Gol Radar; futbol karşılaşmalarına ilişkin istatistikleri, geçmiş verileri ve algoritmik olasılık tahminlerini bilgilendirme ve analiz amacıyla sunar. Gösterilen OLUR / OLMAZ ifadeleri ve yüzdeler kesin sonuç değil, model tahminidir.")
        Text("2. Bahis ve kazanç garantisi yoktur", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Uygulama bir bahis sitesi veya bahis aracısı değildir. Uygulama üzerinden bahis kabul edilmez; para yatırma, para çekme, kupon oluşturma ya da bahis işlemi gerçekleştirilmez. Herhangi bir tahmin; kazanç, gelir, başarı veya belirli bir maç sonucunu garanti etmez. Geçmiş performans gelecekteki sonuçların göstergesi değildir.")
        Text("3. Verilerin ve tahminlerin sınırları", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Canlı skorlar, maç dakikaları ve istatistikler üçüncü taraf veri sağlayıcılarından gelebilir. Veriler gecikebilir, eksik veya hatalı olabilir. İnternet bağlantısı, sağlayıcı kesintisi, veri güncelleme aralığı ve teknik sorunlar nedeniyle tahminler anlık değişmeyebilir. Gol Radar tüm verilerin kesintisiz, eksiksiz veya hatasız olacağını taahhüt etmez.")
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
            Button(onClick = onAccept, enabled = checked, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B46A), contentColor = Color(0xFF17130A))) {
                Text("Kabul et ve devam et")
            }
        } else {
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD6B46A))) {
                Text("Profile dön")
            }
        }
    }
}

@Composable
private fun PremiumScreen(onBack: () -> Unit) {
    val gold = Color(0xFFD6B46A)
    val panel = Color(0xFF121A27)
    val muted = Color(0xFFB7C2D0)
    val features = listOf(
        "Gelişmiş canlı maç analiz merkezi",
        "İlk yarı ve kalan maç için ayrı gol olasılıkları",
        "Ev sahibi ve deplasman takımına özel gol tahminleri",
        "Korner, kart ve maç temposu değerlendirmesi",
        "Tahmin geçmişi ve ölçülen performans raporları",
        "Kişiselleştirilebilir canlı tahmin bildirimleri",
        "Reklamsız, sade ve premium arayüz"
    )
    Column(
        Modifier.fillMaxSize()
            .background(Color(0xFF080D16))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("GOAL RADAR  /  MEMBERSHIP", color = gold,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = panel)
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("ULTRA PREMIUM", color = gold,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold)
                Text("Oyunun her anını daha derin analiz et.",
                    color = Color.White, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold)
                Text("Canlı karşılaşmalar, gelişmiş tahminler ve performans takibi tek merkezde.",
                    color = muted, style = MaterialTheme.typography.bodyMedium)
                Surface(color = Color(0xFF243326), shape = RoundedCornerShape(50)) {
                    Text("YENİ ÜYELİK DENEYİMİ", color = Color(0xFF9BE0B8),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("ULTRA PREMIUM AVANTAJLARI", color = gold,
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = panel)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                features.forEach { feature ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top) {
                        Text("✦", color = gold, fontWeight = FontWeight.Bold)
                        Text(feature, color = Color(0xFFF2F5F8),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Card(Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF182333)),
            shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Üyelik paketleri hazırlanıyor", color = Color.White,
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Aylık ve yıllık seçenekler, fiyatlar ve satın alma adımı Google Play ödeme altyapısı tamamlandığında burada yayınlanacak.",
                    color = muted, style = MaterialTheme.typography.bodySmall)
                Text("Şu anda ödeme alınmaz. Bu ekranda paket satın alma veya otomatik Premium yetkisi verme işlemi yoktur.",
                    color = gold, style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        Button(onClick = onBack, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = Color(0xFF17130A))) {
            Text("Uygulamaya dön", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SettingsScreen(
    notifications: Boolean,
    darkMode: Boolean,
    showCalibrationDetails: Boolean,
    sortLiveByGoalProbability: Boolean,
    onSortLiveByGoalProbability: (Boolean) -> Unit,
    onCalibrationDetails: (Boolean) -> Unit,
    onNotifications: (Boolean) -> Unit,
    onDarkMode: (Boolean) -> Unit,
    onPermission: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val gold = Color(0xFFD6B46A)
    val panel = Color(0xFF121A27)
    val muted = Color(0xFFB7C2D0)
    var calibrationText by remember { mutableStateOf("Performans verisi yükleniyor…") }
    var calibrationError by remember { mutableStateOf(false) }

    LaunchedEffect(showCalibrationDetails) {
        if (showCalibrationDetails) {
            calibrationError = false
            calibrationText = "Performans verisi yükleniyor…"
            Backend.get("/api/calibration") { response ->
                val calibration = response?.optJSONObject("calibration")
                if (calibration == null) {
                    calibrationText = "Kalibrasyon verisine şu anda ulaşılamıyor."
                    calibrationError = true
                } else {
                    val count = calibration.optInt("evaluatedMatches", 0).coerceAtLeast(0)
                    val hasAccuracy = calibration.has("measuredAccuracy") &&
                        !calibration.isNull("measuredAccuracy")
                    val rawAccuracy = if (hasAccuracy)
                        calibration.optDouble("measuredAccuracy", Double.NaN)
                    else Double.NaN
                    val accuracy = if (!rawAccuracy.isNaN() && rawAccuracy in 0.0..100.0)
                        String.format(Locale.getDefault(), "%.1f%%", rawAccuracy)
                    else "Henüz ölçülemiyor"
                    calibrationText = "Değerlendirilen maç: $count • Ölçülen doğruluk: $accuracy"
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onPermission()
    }
    val permissionGranted = PermissionManager.hasNotificationPermission(context)

    Column(
        Modifier.fillMaxSize()
            .background(Color(0xFF080D16))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("GOAL RADAR  /  PREFERENCES", color = gold,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        Text("Uygulama ayarları", color = Color.White,
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
        Text("Bildirimlerini, görünümünü ve analiz performansı bilgilerini buradan yönet.",
            color = muted, style = MaterialTheme.typography.bodyMedium)

        Card(Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = panel),
            shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("BİLDİRİMLER", color = gold,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Tahmin bildirimleri", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Gol olur/olmaz tahminlerindeki güncellemeleri al.",
                            color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = notifications, onCheckedChange = onNotifications)
                }
                HorizontalDivider(color = Color(0xFF293648))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Android bildirim izni", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(if (permissionGranted) "Sistem izni verilmiş."
                            else "Bildirimlerin gösterilmesi için sistem izni gerekli.",
                            color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(if (permissionGranted) "AÇIK" else "KAPALI",
                        color = if (permissionGranted) Color(0xFF8BE0B4) else Color(0xFFFF9B9B),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && !permissionGranted) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                        )
                    }
                }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = Color(0xFF17130A))) {
                    Text(if (permissionGranted) "Bildirim ayarlarını güncelle" else "Bildirim iznini etkinleştir",
                        fontWeight = FontWeight.Bold)
                }
            }
        }

        Card(Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = panel),
            shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("CANLI MAÇ SIRALAMASI", color = gold,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Gol olur olasılığına göre sırala", color = Color.White,
                            fontWeight = FontWeight.SemiBold)
                        Text("Verisi güncel ve tahmini kullanılabilir maçlar üstte; verisi olmayan veya eski kalan maçlar en altta görünür.",
                            color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = sortLiveByGoalProbability,
                        onCheckedChange = onSortLiveByGoalProbability)
                }
            }
        }

        Card(Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = panel),
            shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("GÖRÜNÜM", color = gold,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Koyu tema", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text("Gol Radar'ın koyu premium görünümünü kullan.",
                            color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = darkMode, onCheckedChange = onDarkMode)
                }
            }
        }

        Card(Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = panel),
            shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("MODEL PERFORMANSI", color = gold,
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Kalibrasyon raporunu göster", color = Color.White,
                            fontWeight = FontWeight.SemiBold)
                        Text("Yalnızca sunucuda gerçek sonuçlarla ölçülen performansı gösterir.",
                            color = muted, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = showCalibrationDetails, onCheckedChange = onCalibrationDetails)
                }
                if (showCalibrationDetails) {
                    Surface(color = Color(0xFF1B2635), shape = RoundedCornerShape(14.dp)) {
                        Text(calibrationText, modifier = Modifier.fillMaxWidth().padding(12.dp),
                            color = if (calibrationError) Color(0xFFFFB0B0) else Color(0xFFE8EDF3),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Performans yalnızca sonuçlanmış ve doğrulanabilir maç kayıtlarından hesaplanır. Henüz ölçülemeyen veriler başarı olarak gösterilmez.",
                        color = muted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = gold)) {
            Text("Geri dön")
        }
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
