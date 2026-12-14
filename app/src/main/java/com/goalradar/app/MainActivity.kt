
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
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            var matches by remember { mutableStateOf(listOf<String>()) }
            var message by remember { mutableStateOf("Maçlar yükleniyor...") }

            LaunchedEffect(Unit) {
                try {
                    val response = withContext(Dispatchers.IO) {
                        URL("https://goal-radar-backend.onrender.com/api/matches/today").readText()
                    }

                    val json = JSONObject(response)

                    val data = when {
                        json.has("data") -> json.getJSONArray("data")
                        json.has("veri") -> json.getJSONArray("veri")
                        else -> throw Exception("Maç listesi bulunamadı")
                    }

                    matches = (0 until data.length()).mapNotNull { i ->
                        val m = data.getJSONObject(i)

                        val home = m.optString("home_team")
                            .ifBlank { m.optString("home_name") }
                            .ifBlank { m.optString("ev_takımı") }

                        val away = m.optString("away_team")
                            .ifBlank { m.optString("away_name") }
                            .ifBlank { m.optString("deplasman_takımı") }

                        if (home.isBlank() || away.isBlank()) {
                            null
                        } else {
                            val homeScore = m.optString("home_score")
                                .ifBlank { m.optString("ev_skoru") }
                            val awayScore = m.optString("away_score")
                                .ifBlank { m.optString("deplasman_skoru") }

                            "$home - $away | $homeScore:$awayScore"
                        }
                    }

                    message = "${matches.size} maç bulundu"

                } catch (e: Exception) {
                    message = "Bağlantı hatası: ${e.message}"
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

                    Spacer(Modifier.height(12.dp))

                    Text(message, color = Color.White)

                    Spacer(Modifier.height(12.dp))

                    LazyColumn {
                        items(matches) { match ->
                            Text(
                                match,
                                color = Color.White,
                                modifier = Modifier.padding(12.dp)
                            )
                            HorizontalDivider(color = Color.DarkGray)
                        }
                    }
                }
            }
        }
    }
}
