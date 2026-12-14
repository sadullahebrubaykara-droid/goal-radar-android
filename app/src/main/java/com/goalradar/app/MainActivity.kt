
package com.goalradar.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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
            var message by remember { mutableStateOf("Canlı maçlar kontrol ediliyor...") }
            var loading by remember { mutableStateOf(false) }

            suspend fun loadMatches() {
                loading = true
                try {
                    val response = withContext(Dispatchers.IO) {
                        val connection = URL(
                            "https://goal-radar-backend.onrender.com/api/matches/today"
                        ).openConnection() as HttpURLConnection

                        connection.connectTimeout = 20000
                        connection.readTimeout = 20000
                        connection.requestMethod = "GET"

                        try {
                            connection.inputStream.bufferedReader().use { it.readText() }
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
                        "p", "inplay", "in_play", "live"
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
                            id = m.firstValue("id", "match_id", "fixture_id")
                                .ifBlank { i.toString() },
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
                        "${result.size} canlı maç analiz ediliyor"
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

            MaterialTheme {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(Color(0xFF101820))
                        .padding(16.dp)
                ) {
                    Text(
                        "GOAL RADAR",
                        color = Color(0xFF16C784),
                        style = MaterialTheme.typography.headlineMedium
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        "SADECE CANLI MAÇ ANALİZİ",
                        color = Color(0xFF16C784)
                    )

                    Spacer(Modifier.height(12.dp))

                    Text(message, color = Color.White)

                    Spacer(Modifier.height(12.dp))

                    LazyColumn {
                        items(matches, key = { it.id }) { match ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = Color(0xFF1D2B36)
                                )
                            ) {
                                Column(Modifier.padding(14.dp)) {
                                    Text(
                                        "${match.minute}' | CANLI",
                                        color = Color(0xFF16C784)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "${match.home} - ${match.away}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        match.score,
                                        color = Color.White,
                                        style = MaterialTheme.typography.headlineSmall
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "İstatistikler bekleniyor",
                                        color = Color.LightGray
                                    )
                                    Text(
                                        "Tahmin: Veri yeterli değil",
                                        color = Color.Yellow
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
