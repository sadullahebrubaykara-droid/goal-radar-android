
package com.goalradar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val Background = Color(0xFF080D0B)
private val SurfaceDark = Color(0xFF111B16)
private val Emerald = Color(0xFF10B981)
private val Muted = Color(0xFF91A49A)
private val WhiteText = Color(0xFFF2F7F4)
private val Red = Color(0xFFEF5350)

data class LiveMatch(
    val id: String,
    val home: String,
    val away: String,
    val score: String,
    val minute: String,
    val status: String,
    val league: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GoalRadarApp()
        }
    }
}

@Composable
fun GoalRadarApp() {
    var matches by remember { mutableStateOf<List<LiveMatch>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var selectedMatch by remember { mutableStateOf<LiveMatch?>(null) }
    var selectedTab by remember { mutableStateOf("CANLI") }
    var showSplash by remember { mutableStateOf(true) }

    suspend fun refreshMatches() {
        try {
            val result = withContext(Dispatchers.IO) {
                val connection = URL(
                    "https://goal-radar-backend-ont2.onrender.com/api/matches/today"
                ).openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.connectTimeout = 20000
                connection.readTimeout = 20000

                try {
                    val response = connection.inputStream.bufferedReader().use {
                        it.readText()
                    }
                    parseMatches(JSONObject(response))
                } finally {
                    connection.disconnect()
                }
            }

            matches = result
            error = ""
        } catch (e: Exception) {
            error = "Maçlar alınamadı. İnternet bağlantısını kontrol edin."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            refreshMatches()
            delay(120000)
        }
    }

    LaunchedEffect(Unit) {
        delay(3000)
        showSplash = false
    }

    val visibleMatches = when (selectedTab) {
        "CANLI" -> matches.filter { it.status == "CANLI" }
        "YAKLAŞAN" -> matches.filter { it.status == "BAŞLAMADI" }
        else -> emptyList()
    }

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Background
        ) {
            if (showSplash) {
                Image(
                    painter = painterResource(
                        id = R.drawable.file_0000000017fc8210836125e03078ab95
                    ),
                    contentDescription = "Gol Pusula açılış ekranı",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                ) {
                    Spacer(modifier = Modifier.height(22.dp))

                    Text(
                        text = "GOL PUSULA",
                        color = Emerald,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold
                    )

                    Text(
                        text = "CANLI FUTBOL ANALİZİ",
                        color = Muted,
                        fontSize = 11.sp,
                        letterSpacing = 2.sp
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf("CANLI", "YAKLAŞAN", "DOĞRU", "YANLIŞ").forEach { tab ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedTab = tab }
                                    .background(
                                        if (selectedTab == tab) SurfaceDark else Background,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = tab,
                                    color = when {
                                        selectedTab != tab -> Muted
                                        tab == "YANLIŞ" -> Red
                                        else -> Emerald
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    when (selectedTab) {
                        "CANLI", "YAKLAŞAN" -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (selectedTab == "CANLI")
                                        "CANLI MAÇLAR" else "YAKLAŞAN MAÇLAR",
                                    color = WhiteText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                Text(
                                    text = "${visibleMatches.size} MAÇ",
                                    color = Emerald,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            when {
                                loading && matches.isEmpty() -> {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(color = Emerald)
                                    }
                                }

                                error.isNotEmpty() && matches.isEmpty() -> {
                                    Text(
                                        text = error,
                                        color = Red,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }

                                visibleMatches.isEmpty() -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 40.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (selectedTab == "CANLI")
                                                "Şu anda canlı maç bulunmuyor."
                                            else
                                                "Gösterilecek yaklaşan maç bulunmuyor.",
                                            color = Muted
                                        )
                                    }
                                }

                                else -> {
                                    LazyColumn(
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                        contentPadding = PaddingValues(bottom = 24.dp)
                                    ) {
                                        items(
                                            visibleMatches,
                                            key = { it.id }
                                        ) { match ->
                                            MatchCard(
                                                match = match,
                                                onClick = { selectedMatch = match }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        "DOĞRU" -> {
                            PredictionHistoryMessage(
                                title = "DOĞRU TAHMİNLER",
                                message = "Tamamlanmış ve doğru sonucu doğrulanmış tahminler burada gösterilecek.",
                                color = Emerald
                            )
                        }

                        "YANLIŞ" -> {
                            PredictionHistoryMessage(
                                title = "YANLIŞ TAHMİNLER",
                                message = "Tamamlanmış ve yanlış olduğu doğrulanmış tahminler burada gösterilecek.",
                                color = Red
                            )
                        }
                    }
                }
            }

            selectedMatch?.let { match ->
                MatchDetailDialog(
                    match = match,
                    onClose = { selectedMatch = null }
                )
            }
        }
    }
}

@Composable
fun PredictionHistoryMessage(
    title: String,
    message: String,
    color: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(18.dp))
            .padding(20.dp)
    ) {
        Text(
            text = title,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = message,
            color = Muted,
            fontSize = 13.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Tahmin geçmişi henüz oluşturulmadı.",
            color = WhiteText,
            fontSize = 12.sp
        )
    }
}

private fun parseMatches(root: JSONObject): List<LiveMatch> {
    val array = when {
        root.opt("data") is JSONArray -> root.optJSONArray("data")
        root.opt("veri") is JSONArray -> root.optJSONArray("veri")
        root.opt("matches") is JSONArray -> root.optJSONArray("matches")
        root.opt("maçlar") is JSONArray -> root.optJSONArray("maçlar")
        else -> null
    } ?: return emptyList()

    val result = mutableListOf<LiveMatch>()

    for (i in 0 until array.length()) {
        val m = array.optJSONObject(i) ?: continue

        fun value(vararg keys: String): String {
            for (key in keys) {
                val v = m.opt(key)
                if (v != null && v != JSONObject.NULL) {
                    val s = v.toString().trim()
                    if (s.isNotEmpty() && s != "null") return s
                }
            }
            return ""
        }

        val rawStatus = value(
            "status", "match_status", "durum", "state"
        ).lowercase()

        val liveFlag =
            m.optBoolean("is_live", false) ||
            m.optBoolean("isLive", false) ||
            m.optBoolean("canli", false)

        val liveStatuses = listOf(
            "live", "1h", "2h", "ht", "et",
            "inplay", "in_play", "first_half",
            "second_half", "canlı", "canli"
        )

        val isLive = liveFlag ||
            liveStatuses.any {
                rawStatus == it || rawStatus.contains(it)
            }

        val finishedStatuses = listOf(
            "ft", "finished", "full_time", "ended",
            "aet", "pens", "bitti", "tamamlandı",
            "tamamlandi", "sona erdi"
        )

        val excludedStatuses = listOf(
            "postponed", "cancelled", "canceled",
            "suspended", "abandoned", "ertelendi",
            "iptal", "askıya alındı", "askiya alindi"
        )

        if (finishedStatuses.any {
            rawStatus == it || rawStatus.contains(it)
        }) continue

        if (excludedStatuses.any { rawStatus.contains(it) }) continue

        val home = value(
            "home_name", "home_team", "home",
            "ev_takımı", "ev_takimi"
        )

        val away = value(
            "away_name", "away_team", "away",
            "deplasman_takımı", "deplasman_takimi"
        )

        if (home.isBlank() || away.isBlank()) continue

        val homeScore = value("home_score", "home_goals", "ev_skor")
        val awayScore = value("away_score", "away_goals", "deplasman_skor")

        val score = if (
            homeScore.isNotBlank() && awayScore.isNotBlank()
        ) {
            "$homeScore - $awayScore"
        } else {
            "- : -"
        }

        val minute = value("minute", "elapsed", "match_minute", "dakika")
        val league = value("league", "league_name", "lig")
        val id = value("id", "fixture_id").ifBlank {
            "$i-$home-$away"
        }

        result.add(
            LiveMatch(
                id = id,
                home = home,
                away = away,
                score = score,
                minute = minute,
                status = if (isLive) "CANLI" else "BAŞLAMADI",
                league = league
            )
        )
    }

    return result.sortedByDescending { it.status == "CANLI" }
}

@Composable
fun MatchCard(
    match: LiveMatch,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceDark)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = match.league.ifBlank { "FUTBOL" },
                    color = Muted,
                    fontSize = 11.sp
                )

                Text(
                    text = if (match.status == "CANLI") {
                        if (match.minute.isNotBlank())
                            "● CANLI ${match.minute}'"
                        else "● CANLI"
                    } else {
                        "BAŞLAMADI"
                    },
                    color = if (match.status == "CANLI") Emerald else Muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = match.home,
                color = WhiteText,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = match.away,
                    color = WhiteText,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = match.score,
                    color = Emerald,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}

@Composable
fun MatchDetailDialog(
    match: LiveMatch,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = SurfaceDark,
        title = {
            Text(
                "MAÇ ANALİZİ",
                color = Emerald,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "${match.home} - ${match.away}",
                    color = WhiteText,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Durum: ${match.status}",
                    color = if (match.status == "CANLI") Emerald else Muted
                )

                Text(
                    text = "Skor: ${match.score}",
                    color = WhiteText
                )

                HorizontalDivider(color = Muted.copy(alpha = 0.3f))

                Text(
                    text = "İstatistikler",
                    color = Emerald,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Bu maç için istatistik verisi henüz mevcut değil.",
                    color = Muted,
                    fontSize = 13.sp
                )

                Text(
                    text = "Tahminler, yeterli istatistik verisi sağlandığında gösterilecektir.",
                    color = Muted,
                    fontSize = 13.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) {
                Text("KAPAT", color = Emerald)
            }
        }
    )
}
