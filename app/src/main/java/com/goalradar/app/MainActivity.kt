
package com.goalradar.app

import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private lateinit var matchList: LinearLayout
    private lateinit var statusText: TextView

    @Volatile
    private var loading = false

    private val green = Color.rgb(22, 199, 132)
    private val red = Color.rgb(229, 72, 77)
    private val backgroundColor = Color.rgb(16, 24, 32)
    private val cardColor = Color.rgb(27, 39, 49)

    private val refreshTask = object : Runnable {
        override fun run() {
            loadMatches()
            handler.postDelayed(this, 120000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(20, 22, 20, 12)
        }

        val title = TextView(this).apply {
            text = "GOL PUSULA"
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(green)
        }

        val subtitle = TextView(this).apply {
            text = "CANLI FUTBOL ANALİZİ"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }

        statusText = TextView(this).apply {
            text = "Maçlar yükleniyor..."
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(0, 10, 0, 8)
        }

        val refresh = Button(this).apply {
            text = "MAÇLARI YENİLE"
            setTextColor(Color.WHITE)
            setBackgroundColor(green)
            setOnClickListener { loadMatches() }
        }

        header.addView(title)
        header.addView(subtitle)
        header.addView(statusText)
        header.addView(refresh)

        matchList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 8, 14, 20)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(matchList)
        }

        root.addView(header)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)
        loadMatches()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshTask)
        handler.postDelayed(refreshTask, 120000)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshTask)
        super.onPause()
    }

    private fun loadMatches() {
        if (loading) return

        loading = true
        statusText.text = "Maçlar güncelleniyor..."

        executor.execute {
            try {
                val connection = URL(
                    "https://goal-radar-backend.onrender.com/api/matches/today"
                ).openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.connectTimeout = 25000
                connection.readTimeout = 25000

                val code = connection.responseCode

                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val response = stream.bufferedReader().use { it.readText() }
                connection.disconnect()

                if (code !in 200..299) {
                    throw Exception("HTTP $code")
                }

                val json = JSONObject(response)
                val matches = extractMatches(json)

                runOnUiThread {
                    matchList.removeAllViews()

                    if (matches.isEmpty()) {
                        statusText.text = "Maç bulunamadı"
                        addMessage("Şu anda gösterilecek maç bulunmuyor.")
                    } else {
                        statusText.text = "${matches.size} maç bulundu"
                        matches.forEach { addMatchCard(it) }
                    }

                    loading = false
                }

            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Bağlantı hatası: ${e.message}"
                    addMessage("Sunucuya bağlanılamadı. Daha sonra tekrar deneyin.")
                    loading = false
                }
            }
        }
    }

    private fun extractMatches(json: JSONObject): List<JSONObject> {
        val array = json.optJSONArray("data")
            ?: json.optJSONArray("matches")
            ?: return emptyList()

        val result = mutableListOf<JSONObject>()

        for (i in 0 until array.length()) {
            val match = array.optJSONObject(i)
            if (match != null) result.add(match)
        }

        return result
    }

    private fun addMatchCard(match: JSONObject) {

        val home = match.optString(
            "home_team",
            match.optString("homeTeam", "Ev sahibi")
        )

        val away = match.optString(
            "away_team",
            match.optString("awayTeam", "Deplasman")
        )

        val league = match.optString(
            "league_name",
            match.optString("league", "")
        )

        val homeScore = scoreValue(match, "home_score", "homeScore")
        val awayScore = scoreValue(match, "away_score", "awayScore")

        val minute = match.optString("minute", "")
        val status = match.optString("status", "Scheduled")

        val liveStatuses = listOf(
            "live", "in_play", "1h", "2h", "ht",
            "extra_time", "live_in_progress"
        )

        val live = match.optBoolean("live", false) ||
            liveStatuses.contains(status.lowercase(Locale.ROOT))

        val dateTime = formatKickoff(match)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            background = rounded(cardColor, 16)
        }

        val leagueText = TextView(this).apply {
            text = league
            textSize = 12f
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
        }

        val dateText = TextView(this).apply {
            text = dateTime
            textSize = 12f
            setTextColor(Color.rgb(180, 190, 200))
            gravity = Gravity.CENTER
            setPadding(0, 5, 0, 8)
        }

        val label = TextView(this).apply {
            text = if (live) {
                "● CANLI ${minute.takeIf { it.isNotBlank() && it != "null" } ?: ""}"
            } else {
                statusLabel(status)
            }

            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (live) green else Color.LTGRAY)
        }

        val teams = TextView(this).apply {
            text = "$home\n\n$away"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, 12, 0, 8)
        }

        val score = TextView(this).apply {
            text = "$homeScore  -  $awayScore"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(green)
        }

        val line = View(this).apply {
            setBackgroundColor(Color.DKGRAY)
        }

        val predictionTitle = TextView(this).apply {
            text = "GOL TAHMİNLERİ"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, 14, 0, 8)
        }

        val predictionInfo = TextView(this).apply {
            text = "Canlı tahmin verisi bekleniyor."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
        }

        card.addView(leagueText)
        card.addView(dateText)
        card.addView(label)
        card.addView(teams)
        card.addView(score)

        card.addView(
            line,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            )
        )

        card.addView(predictionTitle)
        card.addView(predictionInfo)

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        params.bottomMargin = dp(12)
        matchList.addView(card, params)
    }

    private fun scoreValue(
        match: JSONObject,
        primary: String,
        fallback: String
    ): String {
        val value = if (match.has(primary)) {
            match.opt(primary)
        } else {
            match.opt(fallback)
        }

        return if (value == null || value == JSONObject.NULL) "-" else value.toString()
    }

    private fun formatKickoff(match: JSONObject): String {
        return try {
            val utc = match.optString("kickoff_utc", "")

            if (utc.isNotBlank() && utc != "null") {
                val input = SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss'Z'",
                    Locale.US
                )

                input.timeZone = TimeZone.getTimeZone("UTC")

                val date = input.parse(utc)

                val output = SimpleDateFormat(
                    "dd.MM.yyyy  HH:mm",
                    Locale("tr", "TR")
                )

                output.timeZone = TimeZone.getTimeZone("Europe/Istanbul")

                if (date != null) output.format(date) else "Saat bilgisi yok"
            } else {
                match.optString("datetime", "Saat bilgisi yok")
            }
        } catch (e: Exception) {
            "Saat bilgisi yok"
        }
    }

    private fun statusLabel(status: String): String {
        return when (status.uppercase(Locale.ROOT)) {
            "SCHEDULED" -> "BAŞLAMADI"
            "FT" -> "MAÇ BİTTİ"
            "HT" -> "DEVRE ARASI"
            "POSTPONED" -> "ERTELENDİ"
            "CANCELLED" -> "İPTAL"
            "PENS" -> "PENALTILAR"
            else -> status.uppercase(Locale("tr", "TR"))
        }
    }

    private fun addMessage(message: String) {
        val text = TextView(this).apply {
            this.text = message
            textSize = 15f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(20, 30, 20, 30)
        }

        matchList.addView(text)
    }

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshTask)
        executor.shutdown()
        super.onDestroy()
    }
}
