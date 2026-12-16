
package com.goalradar.app

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : Activity() {

    companion object {
        private const val SERVER_URL =
            "https://goal-radar-backend.onrender.com/api/matches/today"

        private const val REFRESH_INTERVAL = 120000L

        private const val BG = 0xFF101820.toInt()
        private const val PANEL = 0xFF1B2933.toInt()
        private const val GREEN = 0xFF16C784.toInt()
        private const val RED = 0xFFFF5555.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val MUTED = 0xFFB0BEC5.toInt()
    }

    private data class Match(
        val id: String,
        val home: String,
        val away: String,
        val league: String,
        val country: String,
        val countryCode: String,
        val homeScore: String,
        val awayScore: String,
        val status: String,
        val minute: String,
        val kickoff: String,
        val live: Boolean,
        val finished: Boolean,
        val analysis: JSONObject?,
        val raw: JSONObject
    )

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout

    private var matches = mutableListOf<Match>()
    private var selectedTab = "matches"
    private var selectedMatch: Match? = null
    private var loading = false
    private var lastError = ""
    private var lastUpdated = ""

    private val refreshRunnable = object : Runnable {
        override fun run() {
            loadMatches()
            handler.postDelayed(this, REFRESH_INTERVAL)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        createLayout()
        showMatches()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshRunnable)
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    private fun createLayout() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(PANEL)
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }

        addNavButton(navigation, "⚽\nMaçlar", "matches")
        addNavButton(navigation, "📊\nİstatistik", "stats")
        addNavButton(navigation, "💬\nYardım", "help")
        addNavButton(navigation, "👤\nProfil", "profile")

        root.addView(
            navigation,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(64)
            )
        )

        setContentView(root)
    }

    private fun addNavButton(
        parent: LinearLayout,
        label: String,
        tab: String
    ) {
        val button = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 12f
            setTextColor(if (selectedTab == tab) GREEN else WHITE)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener {
                selectedTab = tab
                selectedMatch = null
                refreshNavigation()
                renderTab()
            }
        }

        parent.addView(
            button,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )
    }

    private fun refreshNavigation() {
        val navigation = root.getChildAt(1) as? LinearLayout ?: return
        navigation.removeAllViews()
        addNavButton(navigation, "⚽\nMaçlar", "matches")
        addNavButton(navigation, "📊\nİstatistik", "stats")
        addNavButton(navigation, "💬\nYardım", "help")
        addNavButton(navigation, "👤\nProfil", "profile")
    }

    private fun renderTab() {
        when (selectedTab) {
            "matches" -> {
                if (selectedMatch != null) {
                    showMatchDetails(selectedMatch!!)
                } else {
                    showMatches()
                }
            }
            "stats" -> showStatistics()
            "help" -> showHelp()
            "profile" -> showProfile()
        }
    }

    private fun loadMatches() {
        if (loading) return
        loading = true

        Thread {
            var connection: HttpURLConnection? = null

            try {
                connection = URL(SERVER_URL)
                    .openConnection() as HttpURLConnection

                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.requestMethod = "GET"

                val responseCode = connection.responseCode

                if (responseCode !in 200..299) {
                    throw Exception("Sunucu yanıtı: $responseCode")
                }

                val response = connection.inputStream
                    .bufferedReader()
                    .use { it.readText() }

                val json = JSONObject(response)
                val array =
                    json.optJSONArray("matches")
                        ?: json.optJSONArray("data")
                        ?: json.optJSONArray("fixtures")
                        ?: JSONArray()

                val result = mutableListOf<Match>()

                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val match = parseMatch(item)

                    if (!match.finished) {
                        result.add(match)
                    }
                }

                result.sortWith(
                    compareByDescending<Match> { it.live }
                        .thenBy { kickoffTimestamp(it.kickoff) }
                )

                runOnUiThread {
                    matches = result
                    lastError = ""
                    lastUpdated = SimpleDateFormat(
                        "HH:mm:ss",
                        Locale("tr", "TR")
                    ).format(Date())

                    loading = false
                    if (selectedTab == "matches" && selectedMatch == null) {
                        showMatches()
                    }
                }

            } catch (e: Exception) {
                runOnUiThread {
                    lastError = e.message ?: "Veri alınamadı"
                    loading = false

                    if (matches.isEmpty() && selectedTab == "matches") {
                        showMatches()
                    }
                }
            } finally {
                connection?.disconnect()
            }
        }.start()
    }

    private fun parseMatch(item: JSONObject): Match {
        val analysis = item.optJSONObject("analysis")
            ?: item.optJSONObject("prediction")

        val status = stringValue(
            item,
            "status",
            "fixture_status",
            "state"
        )

        val liveValue = item.optBoolean("live", false)

        val live = liveValue || isLiveStatus(status)

        val finished = isFinishedStatus(status)

        return Match(
            id = stringValue(item, "id", "fixture_id", "match_id"),
            home = stringValue(
                item,
                "home",
                "homeTeam",
                "home_team",
                "home_name"
            ).ifBlank { "Ev sahibi" },
            away = stringValue(
                item,
                "away",
                "awayTeam",
                "away_team",
                "away_name"
            ).ifBlank { "Deplasman" },
            league = stringValue(
                item,
                "league",
                "league_name",
                "competition"
            ).ifBlank { "Lig bilgisi yok" },
            country = stringValue(
                item,
                "country",
                "country_name"
            ),
            countryCode = stringValue(
                item,
                "countryCode",
                "country_code"
            ),
            homeScore = scoreValue(item, "homeScore", "home_score"),
            awayScore = scoreValue(item, "awayScore", "away_score"),
            status = status,
            minute = stringValue(
                item,
                "minute",
                "elapsed",
                "match_minute"
            ),
            kickoff = stringValue(
                item,
                "kickoff",
                "date",
                "starting_at",
                "start_time"
            ),
            live = live,
            finished = finished,
            analysis = analysis,
            raw = item
        )
    }

    private fun stringValue(
        json: JSONObject,
        vararg keys: String
    ): String {
        for (key in keys) {
            val value = json.opt(key)
            if (value != null && value != JSONObject.NULL) {
                val result = value.toString()
                if (result.isNotBlank() && result != "null") {
                    return result
                }
            }
        }
        return ""
    }

    private fun scoreValue(
        json: JSONObject,
        vararg keys: String
    ): String {
        val value = stringValue(json, *keys)
        return if (value.isBlank()) "-" else value
    }

    private fun isLiveStatus(status: String): Boolean {
        val s = status.lowercase(Locale.ROOT)
        return s in listOf(
            "live", "1h", "2h", "ht", "inplay",
            "in_play", "first_half", "second_half",
            "extra_time", "et", "penalties"
        )
    }

    private fun isFinishedStatus(status: String): Boolean {
        val s = status.lowercase(Locale.ROOT)
        return s in listOf(
            "ft", "finished", "complete", "completed",
            "full_time", "after_extra_time",
            "after_penalties", "aet", "pen"
        )
    }

    private fun showMatches() {
        content.removeAllViews()
        addHeader()

        addText(
            "CANLI MAÇLAR",
            17f,
            GREEN,
            true
        )

        val liveMatches = matches.filter { it.live }

        if (liveMatches.isEmpty()) {
            addMessage("Şu anda sunucudan canlı maç bilgisi gelmiyor.")
        } else {
            liveMatches.forEach { addMatchCard(it) }
        }

        addSpace(16)

        addText(
            "YAKLAŞAN MAÇLAR",
            17f,
            WHITE,
            true
        )

        val upcoming = matches.filter { !it.live }

        if (upcoming.isEmpty()) {
            addMessage("Listelenecek yaklaşan maç bulunamadı.")
        } else {
            upcoming.forEach { addMatchCard(it) }
        }

        addSpace(12)

        if (loading) {
            addMessage("Maçlar güncelleniyor...")
        }

        if (lastError.isNotBlank()) {
            addMessage("Veri alınamadı: $lastError")
        }

        if (lastUpdated.isNotBlank()) {
            addMessage("Son güncelleme: $lastUpdated")
        }

        addText(
            "Veriler sunucudan alınır. Tahminler yalnızca gerçek analiz verisi geldiğinde gösterilir.",
            11f,
            MUTED
        )
    }

    private fun addHeader() {
        addText("GOL PUSULA", 25f, GREEN, true)
        addText(
            "Canlı futbol analiz ve tahmin platformu",
            13f,
            MUTED
        )
        addSpace(10)

        val disclaimer = card()
        disclaimer.addView(
            text(
                "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez.",
                11f,
                MUTED
            )
        )
        content.addView(disclaimer)
        addSpace(12)
    }

    private fun addMatchCard(match: Match) {
        val card = card()

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val flag = countryFlag(match.countryCode)

        top.addView(
            text(
                "$flag  ${match.country}  •  ${match.league}",
                12f,
                MUTED,
                true
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val state = when {
            match.live -> "● CANLI"
            match.finished -> "TAMAMLANDI"
            else -> "PROGRAMDA"
        }

        top.addView(
            text(
                state,
                10f,
                if (match.live) GREEN else MUTED,
                true
            )
        )

        card.addView(top)
        addSpaceTo(card, 10)

        val teams = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        teams.addView(
            text(match.home, 14f, WHITE, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        teams.addView(
            text(
                if (match.live || match.homeScore != "-" ||
                    match.awayScore != "-"
                ) {
                    "${match.homeScore} - ${match.awayScore}"
                } else {
                    "VS"
                },
                18f,
                WHITE,
                true
            )
        )

        teams.addView(
            text(match.away, 14f, WHITE, true),
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                gravity = Gravity.RIGHT
            }
        )

        card.addView(teams)
        addSpaceTo(card, 8)

        val timeLabel = when {
            match.live -> "● ${match.minute.ifBlank { "Canlı" }}'"
            else -> kickoffLabel(match.kickoff, match.live, match.finished)
        }

        card.addView(text(timeLabel, 12f, MUTED))

        addSpaceTo(card, 10)

        addProbabilitySummary(card, match.analysis)

        card.addView(
            text(
                "Maç detaylarını aç  ›",
                12f,
                GREEN,
                true
            )
        )

        card.setOnClickListener {
            selectedMatch = match
            showMatchDetails(match)
        }

        content.addView(
            card,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        )
    }

    private fun addProbabilitySummary(
        parent: LinearLayout,
        analysis: JSONObject?
    ) {
        if (analysis == null) {
            parent.addView(
                text(
                    "Tahmin verisi henüz mevcut değil.",
                    11f,
                    MUTED
                )
            )
            return
        }

        val firstHalf = findProbability(
            analysis,
            true
        )

        val remaining = findProbability(
            analysis,
            false
        )

        if (firstHalf == null && remaining == null) {
            parent.addView(
                text(
                    "Analiz verisi geldiğinde tahminler gösterilecek.",
                    11f,
                    MUTED
                )
            )
            return
        }

        if (firstHalf != null) {
            addTextTo(
                parent,
                "İlk yarıda gol",
                12f,
                WHITE,
                true
            )
            addProbabilityBar(parent, firstHalf)
        }

        if (remaining != null) {
            addTextTo(
                parent,
                "Maçın kalanında gol",
                12f,
                WHITE,
                true
            )
            addProbabilityBar(parent, remaining)
        }
    }

    private fun findProbability(
        json: JSONObject,
        firstHalf: Boolean
    ): Double? {
        val keys = if (firstHalf) {
            arrayOf(
                "firstHalfGoalProbability",
                "first_half_goal_probability",
                "firstHalfGoal",
                "first_half_goal",
                "firstHalfProbability",
                "first_half_probability",
                "first_half_goal_chance"
            )
        } else {
            arrayOf(
                "remainingGoalProbability",
                "remaining_goal_probability",
                "remainingMatchGoalProbability",
                "remaining_match_goal_probability",
                "remainingGoal",
                "remaining_goal",
                "matchRemainingProbability",
                "remaining_match_probability"
            )
        }

        for (key in keys) {
            if (json.has(key)) {
                val value = json.optDouble(key, Double.NaN)
                if (!value.isNaN()) {
                    return normalizeProbability(value)
                }
            }
        }

        val nestedKeys = arrayOf(
            "probabilities",
            "prediction",
            "predictions",
            "goals",
            "analysis",
            "firstHalf",
            "first_half",
            "remaining",
            "remainingMatch"
        )

        for (key in nestedKeys) {
            val nested = json.optJSONObject(key) ?: continue
            if (nested !== json) {
                val result = findProbability(nested, firstHalf)
                if (result != null) return result
            }
        }

        return null
    }

    private fun normalizeProbability(value: Double): Double {
        val normalized = if (value in 0.0..1.0) {
            value * 100.0
        } else {
            value
        }
        return normalized.coerceIn(0.0, 100.0)
    }

    private fun addProbabilityBar(
        parent: LinearLayout,
        probability: Double
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val yes = probability
        val no = 100.0 - probability

        row.addView(
            text(
                "OLUR ${yes.toInt()}%",
                11f,
                GREEN,
                true
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        row.addView(
            text(
                "OLMAZ ${no.toInt()}%",
                11f,
                RED,
                true
            ),
            LinearLayout.LayoutParams(0, -2, 1f).apply {
                gravity = Gravity.RIGHT
            }
        )

        parent.addView(row)

        val bar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = probability.toInt()
            progressTintList =
                android.content.res.ColorStateList.valueOf(GREEN)
            progressBackgroundTintList =
                android.content.res.ColorStateList.valueOf(RED)
        }

        parent.addView(
            bar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(9)
            )
        )

        addSpaceTo(parent, 8)
    }

    private fun showMatchDetails(match: Match) {
        content.removeAllViews()

        addBackButton()

        addText(
            "MAÇ DETAYI",
            23f,
            GREEN,
            true
        )

        addSpace(12)

        val mainCard = card()

        mainCard.addView(
            text(
                "${countryFlag(match.countryCode)} ${match.country} • ${match.league}",
                13f,
                MUTED,
                true
            )
        )

        addSpaceTo(mainCard, 18)

        mainCard.addView(
            text(match.home, 19f, WHITE, true).apply {
                gravity = Gravity.CENTER
            }
        )

        mainCard.addView(
            text(
                "${match.homeScore}  -  ${match.awayScore}",
                32f,
                GREEN,
                true
            ).apply {
                gravity = Gravity.CENTER
            }
        )

        mainCard.addView(
            text(match.away, 19f, WHITE, true).apply {
                gravity = Gravity.CENTER
            }
        )

        addSpaceTo(mainCard, 12)

        val state = if (match.live) {
            "CANLI • ${match.minute.ifBlank { "Dakika bilgisi yok" }}"
        } else {
            kickoffLabel(
                match.kickoff,
                match.live,
                match.finished
            )
        }

        mainCard.addView(
            text(state, 13f, GREEN, true).apply {
                gravity = Gravity.CENTER
            }
        )

        content.addView(mainCard)
        addSpace(14)

        addText(
            "GOL TAHMİNLERİ",
            17f,
            WHITE,
            true
        )

        val analysis = match.analysis

        if (analysis == null) {
            addMessage(
                "Bu maç için sunucudan analiz verisi gelmedi. Gerçek olasılık bulunmadığı için tahmin gösterilmiyor."
            )
        } else {
            val firstHalf = findProbability(analysis, true)
            val remaining = findProbability(analysis, false)

            if (firstHalf != null) {
                val predictionCard = card()
                predictionCard.addView(
                    text(
                        "İlk yarıda gol olasılığı",
                        15f,
                        WHITE,
                        true
                    )
                )
                addProbabilityBar(predictionCard, firstHalf)
                content.addView(predictionCard)
            } else {
                addMessage("İlk yarı gol olasılığı henüz sunulmadı.")
            }

            if (remaining != null) {
                val predictionCard = card()
                predictionCard.addView(
                    text(
                        "Maçın kalanında gol olasılığı",
                        15f,
                        WHITE,
                        true
                    )
                )
                addProbabilityBar(predictionCard, remaining)
                content.addView(predictionCard)
            } else {
                addMessage("Kalan maç gol olasılığı henüz sunulmadı.")
            }
        }

        addSpace(14)

        addText(
            "MAÇ İSTATİSTİKLERİ",
            17f,
            WHITE,
            true
        )

        showAvailableStatistics(match.raw)

        addSpace(12)

        addMessage(
            "Tahmin yüzdeleri yalnızca sunucunun sağladığı analiz alanlarından okunur. Eksik veriler tahmin olarak uydurulmaz."
        )
    }

    private fun addBackButton() {
        val button = Button(this).apply {
            text = "‹ Maç listesine dön"
            setTextColor(WHITE)
            setBackgroundColor(PANEL)
            setOnClickListener {
                selectedMatch = null
                showMatches()
            }
        }

        content.addView(
            button,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(44)
            )
        )

        addSpace(10)
    }

    private fun showAvailableStatistics(raw: JSONObject) {
        val stats = raw.optJSONObject("statistics")
            ?: raw.optJSONObject("stats")

        if (stats == null) {
            addMessage(
                "Bu maç için ayrıntılı istatistik verisi henüz bulunmuyor."
            )
            return
        }

        val labels = linkedMapOf(
            "possession" to "Topa sahip olma",
            "homePossession" to "Ev sahibi topa sahip olma",
            "awayPossession" to "Deplasman topa sahip olma",
            "shots" to "Şut",
            "shots_on_target" to "İsabetli şut",
            "corners" to "Korner",
            "yellow_cards" to "Sarı kart",
            "red_cards" to "Kırmızı kart"
        )

        var found = false

        for ((key, label) in labels) {
            if (stats.has(key)) {
                found = true
                addText(
                    "$label: ${stats.opt(key)}",
                    13f,
                    MUTED
                )
            }
        }

        if (!found) {
            addMessage("Gösterilebilecek istatistik alanı bulunamadı.")
        }
    }

    private fun showStatistics() {
        content.removeAllViews()

        addText("İSTATİSTİKLER", 24f, GREEN, true)
        addSpace(12)

        addMessage(
            "Tahmin başarı oranı henüz hesaplanmıyor. Doğru ve yanlış tahmin geçmişi sunucuda saklanıp doğrulanmadan başarı yüzdesi gösterilmeyecek."
        )

        addSpace(10)

        addText(
            "Yüklenen maç sayısı: ${matches.size}",
            15f,
            WHITE,
            true
        )

        addText(
            "Canlı maç sayısı: ${matches.count { it.live }}",
            15f,
            GREEN,
            true
        )

        addText(
            "Analiz verisi bulunan maç: ${matches.count { it.analysis != null }}",
            15f,
            WHITE,
            true
        )

        addSpace(12)

        addMessage(
            "Gerçek tahmin geçmişi ve başarı yüzdesi, backend kayıt sistemi tamamlandığında burada gösterilecek."
        )
    }

    private fun showHelp() {
        content.removeAllViews()

        addText("YARDIM VE DESTEK", 24f, GREEN, true)
        addSpace(12)

        addText(
            "Gol Pusula hakkında",
            17f,
            WHITE,
            true
        )

        addMessage(
            "Gol Pusula canlı maçları takip etmek ve mevcut verilere dayalı gol analizlerini görüntülemek için hazırlanıyor."
        )

        addText(
            "Tahminler nasıl okunur?",
            16f,
            WHITE,
            true
        )

        addMessage(
            "OLUR yüzdesi, sunucudan gelen gol olasılığıdır. OLMAZ yüzdesi bunun tamamlayıcısıdır. Bunlar kesin sonuç garantisi değildir."
        )

        addText(
            "Yapay zekâ desteği",
            16f,
            WHITE,
            true
        )

        addMessage(
            "Yapay zekâ asistanı henüz bir AI servisine bağlanmadı. Bu nedenle şu anda gerçek zamanlı yapay zekâ yanıtı verilmiyor."
        )

        addText(
            "Destek sistemi",
            16f,
            WHITE,
            true
        )

        addMessage(
            "Destek talebi oluşturma sistemi henüz sunucuya bağlanmadı."
        )
    }

    private fun showProfile() {
        content.removeAllViews()

        addText("PROFİL", 24f, GREEN, true)
        addSpace(12)

        addMessage(
            "Kullanıcı hesabı ve giriş sistemi henüz etkinleştirilmedi."
        )

        addText(
            "Üyelik sistemi",
            17f,
            WHITE,
            true
        )

        addMessage(
            "Ücretsiz ve Premium üyelik seçenekleri sonraki aşamada eklenecek. Şu anda ödeme veya abonelik işlemi yapılmıyor."
        )

        addText(
            "Bildirimler",
            17f,
            WHITE,
            true
        )

        addMessage(
            "Canlı maç ve tahmin bildirimleri için bildirim sunucusu henüz yapılandırılmadı."
        )
    }

    private fun kickoffLabel(
        kickoff: String,
        live: Boolean,
        finished: Boolean
    ): String {
        if (live) return "● MAÇ DEVAM EDİYOR"
        if (finished) return "✓ MAÇ TAMAMLANDI"

        val timestamp = kickoffTimestamp(kickoff)

        if (timestamp <= 0L) {
            return "Başlangıç: ${formatKickoff(kickoff)}"
        }

        val remaining = timestamp - System.currentTimeMillis()

        if (remaining <= 0L) {
            return "Başlangıç: ${formatKickoff(kickoff)}"
        }

        val totalMinutes = remaining / 60000L
        val days = totalMinutes / 1440
        val hours = (totalMinutes % 1440) / 60
        val minutes = totalMinutes % 60

        val countdown = when {
            days > 0 -> "$days gün $hours saat"
            hours > 0 -> "$hours saat $minutes dakika"
            else -> "$minutes dakika"
        }

        return "Başlamasına: $countdown"
    }

    private fun kickoffTimestamp(value: String): Long {
        if (value.isBlank()) return 0L

        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd"
        )

        for (pattern in formats) {
            try {
                val parser = SimpleDateFormat(pattern, Locale.US)
                parser.isLenient = false

                if (pattern.endsWith("'Z'")) {
                    parser.timeZone = TimeZone.getTimeZone("UTC")
                } else {
                    parser.timeZone = TimeZone.getTimeZone("UTC")
                }

                val parsed = parser.parse(value)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }

        return 0L
    }

    private fun formatKickoff(value: String): String {
        val timestamp = kickoffTimestamp(value)
        if (timestamp <= 0L) return "Saat bilgisi yok"

        return try {
            val formatter = SimpleDateFormat(
                "dd.MM.yyyy HH:mm",
                Locale("tr", "TR")
            )
            formatter.timeZone =
                TimeZone.getTimeZone("Europe/Istanbul")
            formatter.format(Date(timestamp))
        } catch (_: Exception) {
            "Saat bilgisi yok"
        }
    }

    private fun countryFlag(code: String): String {
        val normalized = code.trim().uppercase(Locale.ROOT)

        if (normalized.length != 2 ||
            normalized.any { it !in 'A'..'Z' }
        ) {
            return "🌍"
        }

        return try {
            val first = Character.codePointAt(normalized, 0) - 65 + 0x1F1E6
            val second = Character.codePointAt(normalized, 1) - 65 + 0x1F1E6
            String(Character.toChars(first)) +
                String(Character.toChars(second))
        } catch (_: Exception) {
            "🌍"
        }
    }

    private fun card(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = rounded(PANEL, 16)
        }
    }

    private fun addMessage(value: String) {
        val message = card()
        message.addView(text(value, 13f, MUTED))
        content.addView(
            message,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(9)
            }
        )
    }

    private fun addText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) {
        content.addView(text(value, size, color, bold))
    }

    private fun addTextTo(
        parent: LinearLayout,
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) {
        parent.addView(text(value, size, color, bold))
    }

    private fun addSpace(value: Int) {
        val space = View(this)
        content.addView(
            space,
            LinearLayout.LayoutParams(1, dp(value))
        )
    }

    private fun addSpaceTo(parent: LinearLayout, value: Int) {
        val space = View(this)
        parent.addView(
            space,
            LinearLayout.LayoutParams(1, dp(value))
        )
    }

    private fun text(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun rounded(
        color: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
