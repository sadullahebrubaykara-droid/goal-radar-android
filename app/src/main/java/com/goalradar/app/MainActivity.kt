
package com.goalradar.app

import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var matchList: LinearLayout
    private lateinit var statusText: TextView

    private val green = Color.rgb(22, 199, 132)
    private val red = Color.rgb(229, 72, 77)
    private val backgroundColor = Color.rgb(16, 24, 32)
    private val cardColor = Color.rgb(27, 39, 49)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(backgroundColor)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(20, 25, 20, 20)
        }

        val title = TextView(this).apply {
            text = "GOAL RADAR"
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
            setPadding(0, 12, 0, 8)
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
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(root)
        loadMatches()
    }

    private fun loadMatches() {
        statusText.text = "Maçlar sunucudan alınıyor..."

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
                    throw Exception("Sunucu HTTP $code")
                }

                val json = JSONObject(response)
                val matches = findMatches(json)

                runOnUiThread {
                    matchList.removeAllViews()

                    if (matches.isEmpty()) {
                        statusText.text = "Sunucu bağlı, maç verisi okunamadı."
                        addMessage("Maç bilgileri beklenen biçimde gelmedi.")
                    } else {
                        statusText.text = "${matches.size} maç bulundu"
                        matches.forEach { addMatchCard(it) }
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Bağlantı sorunu: ${e.message}"
                    matchList.removeAllViews()
                    addMessage("Maçlar yüklenemedi. Yeniden deneyebilirsin.")
                }
            }
        }
    }

    private fun findMatches(root: JSONObject): List<JSONObject> {
        val result = mutableListOf<JSONObject>()

        fun scan(value: Any?) {
            when (value) {
                is JSONObject -> {
                    val home = findTeam(value, true)
                    val away = findTeam(value, false)

                    if (home.isNotBlank() && away.isNotBlank()) {
                        result.add(value)
                    } else {
                        val keys = value.keys()
                        while (keys.hasNext()) {
                            scan(value.opt(keys.next()))
                        }
                    }
                }

                is JSONArray -> {
                    for (i in 0 until value.length()) {
                        scan(value.opt(i))
                    }
                }
            }
        }

        scan(root)
        return result.distinctBy { it.toString() }
    }

    private fun findTeam(obj: JSONObject, home: Boolean): String {
        val keys = if (home) {
            listOf("homeTeam", "home_team", "home", "localTeam",
                "local_team", "team1", "participant1")
        } else {
            listOf("awayTeam", "away_team", "away", "visitorTeam",
                "visitor_team", "team2", "participant2")
        }

        fun search(value: Any?, depth: Int): String {
            if (depth > 3) return ""

            if (value is JSONObject) {
                for (key in keys) {
                    if (value.has(key)) {
                        val name = teamName(value.opt(key))
                        if (name.isNotBlank()) return name
                    }
                }

                val iterator = value.keys()
                while (iterator.hasNext()) {
                    val found = search(value.opt(iterator.next()), depth + 1)
                    if (found.isNotBlank()) return found
                }
            }
            return ""
        }

        return search(obj, 0)
    }

    private fun teamName(value: Any?): String {
        if (value is String) return value

        if (value is JSONObject) {
            val names = listOf("name", "team_name", "shortName",
                "displayName", "title")

            for (key in names) {
                val name = value.optString(key, "")
                if (name.isNotBlank() && name != "null") return name
            }
        }

        return ""
    }

    private fun findText(obj: JSONObject, names: List<String>): String {
        for (name in names) {
            val value = obj.opt(name)
            if (value is String || value is Number) {
                val text = value.toString()
                if (text.isNotBlank() && text != "null") return text
            }
        }
        return ""
    }

    private fun addMatchCard(match: JSONObject) {
        val home = findTeam(match, true)
        val away = findTeam(match, false)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            background = rounded(cardColor, 16)
        }

        val status = findText(match, listOf(
            "status", "match_status", "state"
        ))

        val minute = findText(match, listOf(
            "minute", "elapsed", "time"
        ))

        val score = findText(match, listOf(
            "score", "result", "scores"
        ))

        val live = status.contains("live", true) ||
                status.contains("1H", true) ||
                status.contains("2H", true) ||
                status.contains("in_play", true)

        val label = TextView(this).apply {
            text = if (live) {
                "● CANLI  ${minute}"
            } else {
                status.ifBlank { "MAÇ" }
            }
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (live) green else Color.LTGRAY)
        }

        val teams = TextView(this).apply {
            text = "$home\n\n$away"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 14, 0, 8)
        }

        val scoreText = TextView(this).apply {
            text = score.ifBlank { "VS" }
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(green)
            typeface = Typeface.DEFAULT_BOLD
        }

        val divider = View(this).apply {
            setBackgroundColor(Color.DKGRAY)
        }

        val prediction = TextView(this).apply {
            text = "GOL TAHMİNLERİ"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, 14, 0, 8)
        }

        val waiting = TextView(this).apply {
            text = "Canlı istatistikler bekleniyor.\nGerçek tahmin yüzdeleri veri geldikçe gösterilecek."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.LTGRAY)
            setPadding(0, 8, 0, 4)
        }

        card.addView(label)
        card.addView(teams)
        card.addView(scoreText)
        card.addView(divider, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        ))
        card.addView(prediction)
        card.addView(waiting)

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = dp(12)
        matchList.addView(card, params)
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

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
