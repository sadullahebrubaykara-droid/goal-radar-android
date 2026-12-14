
package com.goalradar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val Background = Color(0xFF080D0B)
private val SurfaceDark = Color(0xFF111B16)
private val Emerald = Color(0xFF10B981)
private val Muted = Color(0xFF91A49A)
private val White = Color(0xFFF2F7F4)
private val Red = Color(0xFFEF5350)

data class LiveMatch(
    val id: String,
    val home: String,
    val away: String,
    val score: String,
    val minute: String,
    val status: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var matches by remember { mutableStateOf(listOf<LiveMatch>()) }
            var message by remember {
                mutableStateOf("Canlı maçlar kontrol ediliyor...")
            }
            var loading by remember { mutableStateOf(false) }
            var selectedMatch by remember { mutableStateOf<LiveMatch?>(null) }

            val scope = rememberCoroutineScope()

            suspend fun loadMatches() {
                loading = true
                try {
                    val response = withContext(Dispatchers.IO) {
                        val connection = URL(
                            "https://goal-radar-backend-ont2.onrender.com/api/matches/today"
                        ).openConnection() as HttpURLConnection

                        connection.connectTimeout = 30000
                        connection.readTimeout = 30000
                        connection.requestMethod = "GET"

                        try {
                            connection.inputStream.bufferedReader().use {
                                it.readText()
                            }
                        } finally {
                            connection.disconnect()
                        }
                    }

                    val json = JSONObject(response)
                    val data = json.optJSONArray("data")
                        ?: json.optJSONArray("veri")
                        ?: throw Exception("Maç verisi bulunamadı")

                    fun JSONObject.firstValue(vararg keys: String): String {
                        for (key in keys) {
                            val value = opt(key)
                            if (value != null && value != JSONObject.NULL) {
                                val result = value.toString().trim()
                                if (result.isNotEmpty() && result != "null") {
                                    return result
                                }
                            }
                        }
                        return ""
                    }

                    val liveStatuses = setOf(
                        "live", "1h", "2h", "ht", "et",
                        "p", "inplay", "in_play"
                    )

                    val result = (0 until data.length()).mapNotNull { i ->
                        val m = data.getJSONObject(i)

                        val status = m.firstValue(
                            "status", "match_status", "durum"
                        ).lowercase()

                        val isLive = status in liveStatuses ||
                            status.contains("live") ||
                            status.contains("in_play")

                        if (!isLive) return@mapNotNull null

                        val home = m.firstValue(
                            "home_name", "home_team", "home"
                        ).ifBlank { "-" }

                        val away = m.firstValue(
                            "away_name", "away_team", "away"
                        ).ifBlank { "-" }

                        val homeScore = m.firstValue(
                            "home_score", "home_goals"
                        ).ifBlank { "-" }

                        val awayScore = m.firstValue(
                            "away_score", "away_goals"
                        ).ifBlank { "-" }

                        val minute = m.firstValue(
                            "minute", "elapsed", "match_minute"
                        ).ifBlank { "-" }

                        LiveMatch(
                            id = m.firstValue(
                                "id", "match_id", "fixture_id"
                            ).ifBlank { i.toString() },
                            home = home,
                            away = away,
                            score = "$homeScore - $awayScore",
                            minute = minute,
                            status = status
                        )
                    }

                    matches = result
                    message = if (result.isEmpty()) {
                        "Şu anda canlı maç bulunamadı"
                    } else {
                        "${result.size} canlı maç takip ediliyor"
                    }

                } catch (e: Exception) {
                    message = "Veri alınamadı: ${e.message}"
                } finally {
                    loading = false
                }
            }

            LaunchedEffect(Unit) {
                while (true) {
                    loadMatches()
                    delay(120000)
                }
            }

            BackHandler(enabled = selectedMatch != null) {
                selectedMatch = null
            }

            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Emerald,
                    background = Background,
                    surface = SurfaceDark,
                    onPrimary = Background,
                    onBackground = White,
                    onSurface = White
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Background)
                        .padding(horizontal = 18.dp)
                ) {
                    Spacer(Modifier.height(22.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "GOAL RADAR",
                                color = Emerald,
                                fontSize = 27.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 2.sp
                            )
                            Text(
                                "FOOTBALL INTELLIGENCE",
                                color = Muted,
                                fontSize = 10.sp,
                                letterSpacing = 2.sp
                            )
                        }

                        Box(
                            modifier = Modifier
                                .border(
                                    1.dp,
                                    Emerald.copy(alpha = 0.5f),
                                    RoundedCornerShape(12.dp)
                                )
                                .background(
                                    SurfaceDark,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                "● LIVE",
                                color = Emerald,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(24.dp))

                    if (selectedMatch == null) {
                        Text(
                            "CANLI MAÇLAR",
                            color = White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(5.dp))

                        Text(
                            "Dünya genelindeki karşılaşmalar",
                            color = Muted,
                            fontSize = 13.sp
                        )

                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                message,
                                color = Muted,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )

                            Text(
                                if (loading) "YÜKLENİYOR..." else "↻ YENİLE",
                                color = Emerald,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clickable {
                                        scope.launch { loadMatches() }
                                    }
                                    .padding(8.dp)
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(matches, key = { it.id }) { match ->
                                MatchCard(
                                    match = match,
                                    onClick = { selectedMatch = match }
                                )
                            }

                            if (matches.isEmpty()) {
                                item {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 55.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(
                                            horizontalAlignment =
                                                Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                "◎",
                                                color = Emerald,
                                                fontSize = 42.sp
                                            )
                                            Spacer(Modifier.height(12.dp))
                                            Text(
                                                "Canlı maç bekleniyor",
                                                color = White,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "Maçlar otomatik güncellenecek.",
                                                color = Muted,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        val match = selectedMatch!!

                        Text(
                            "‹  MAÇLARA DÖN",
                            color = Emerald,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable { selectedMatch = null }
                                .padding(vertical = 10.dp)
                        )

                        Spacer(Modifier.height(18.dp))

                        Text(
                            "MAÇ DETAYI",
                            color = Muted,
                            fontSize = 12.sp,
                            letterSpacing = 2.sp
                        )

                        Spacer(Modifier.height(18.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    SurfaceDark,
                                    RoundedCornerShape(20.dp)
                                )
                                .border(
                                    1.dp,
                                    Emerald.copy(alpha = 0.35f),
                                    RoundedCornerShape(20.dp)
                                )
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "● CANLI  ${match.minute}'",
                                color = Emerald,
                                fontWeight = FontWeight.Bold
                            )

                            Spacer(Modifier.height(20.dp))

                            Text(
                                match.home,
                                color = White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )

                            Text(
                                match.score,
                                color = Emerald,
                                fontSize = 36.sp,
                                fontWeight = FontWeight.ExtraBold
                            )

                            Text(
                                match.away,
                                color = White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.height(24.dp))

                        Text(
                            "MAÇ ANALİZİ",
                            color = White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(Modifier.height(12.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    SurfaceDark,
                                    RoundedCornerShape(16.dp)
                                )
                                .padding(18.dp)
                        ) {
                            Text(
                                "İSTATİSTİKLER",
                                color = Emerald,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Bu maçın istatistik verileri henüz alınamadı.",
                                color = Muted,
                                fontSize = 13.sp
                            )

                            Spacer(Modifier.height(20.dp))

                            Text(
                                "TAHMİNLER",
                                color = Emerald,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Yeterli veri olmadan tahmin üretilmez.",
                                color = Muted,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MatchCard(match: LiveMatch, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp)
            .background(SurfaceDark, RoundedCornerShape(18.dp))
            .border(
                1.dp,
                Emerald.copy(alpha = 0.25f),
                RoundedCornerShape(18.dp)
            )
            .clickable { onClick() }
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "● CANLI  ${match.minute}'",
                color = Emerald,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                "DETAYLAR  ›",
                color = Muted,
                fontSize = 10.sp
            )
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    match.home,
                    color = White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(9.dp))
                Text(
                    match.away,
                    color = White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                match.score,
                color = Emerald,
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }

        Spacer(Modifier.height(12.dp))

        HorizontalDivider(color = Emerald.copy(alpha = 0.15f))

        Spacer(Modifier.height(10.dp))

        Text(
            "Analiz detaylarını görmek için dokun",
            color = Muted,
            fontSize = 11.sp
        )
    }
}
