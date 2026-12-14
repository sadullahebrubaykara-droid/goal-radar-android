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
            var message by remember { mutableStateOf("Canlı maçlar yükleniyor...") }

            LaunchedEffect(Unit) {
                try {
                    val response = withContext(Dispatchers.IO) {
                        URL("https://goal-radar-backend.onrender.com/api/matches/today").readText()
                    }
                    val data = JSONObject(response).getJSONArray("data")
                    matches = (0 until data.length()).map { i ->
                        val m = data.getJSONObject(i)
                        "${m.optString("home_name")} - ${m.optString("away_name")} | ${m.optString("home_score")}:${m.optString("away_score")}"
                    }
                    message = "${matches.size} maç bulundu"
                } catch (e: Exception) {
                    message = "Bağlantı kurulamadı: ${e.message}"
                }
            }

            MaterialTheme {
                Column(
                    Modifier.fillMaxSize()
                        .background(Color(0xFF101820))
                        .padding(16.dp)
                ) {
                    Text("GOAL RADAR", color = Color(0xFF16C784), style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(12.dp))
                    Text(message, color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    LazyColumn {
                        items(matches) { match ->
                            Text(match, color = Color.White, modifier = Modifier.padding(12.dp))
                            HorizontalDivider(color = Color.DarkGray)
                        }
                    }
                }
            }
        }
    }
}
