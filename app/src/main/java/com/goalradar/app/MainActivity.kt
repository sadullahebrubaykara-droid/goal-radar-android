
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
import android.view.ViewGroup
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

    private val serverUrl =
        "https://goal-radar-backend.onrender.com/api/matches/today"

    private val handler = Handler(Looper.getMainLooper())
    private var matches = JSONArray()
    private var selectedTab = "matches"
    private var loading = false
    private var lastUpdate = "Henüz güncellenmedi"

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var loadingText: TextView

    private val refreshRunnable = object : Runnable {
        override fun run() {
            loadMatches()
            handler.postDelayed(this, 120000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(16, 24, 32)
        window.navigationBarColor = Color.rgb(16, 24, 32)
        showMainScreen()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshRunnable)
        loadMatches()
        handler.postDelayed(refreshRunnable, 120000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(refreshRunnable)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun showMainScreen() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(16, 24, 32))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 15, 18, 12)
            setBackgroundColor(Color.rgb(16, 24, 32))
        }

        val title = text("GOL PUSULA", 23f, Color.WHITE, true)
        val subtitle = text(
            "Canlı futbol analiz ve tahmin merkezi",
            12f,
            Color.LTGRAY
        )

        header.addView(title)
        header.addView(subtitle)

        loadingText = text(
            "Sunucuya bağlanılıyor...",
            12f,
            Color.rgb(160, 175, 185)
        )
        loadingText.setPadding(0, 10, 0, 0)
        header.addView(loadingText)

        root.addView(header)

        val disclaimer = text(
            "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez.",
            10f,
            Color.rgb(220, 190, 130)
        ).apply {
            setPadding(16, 10, 16, 10)
            setBackgroundColor(Color.rgb(38, 42, 43))
        }
        root.addView(disclaimer)

        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 12, 14, 18)
        }
        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(createBottomNavigation())
        setContentView(root)
        renderContent()
    }

    private fun createBottomNavigation(): LinearLayout {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(4, 8, 4, 8)
            setBackgroundColor(Color.rgb(24, 34, 43))
        }

        val items = listOf(
            "matches" to "⚽\nMaçlar",
            "stats" to "📊\nİstatistik",
            "ai" to "✦\nYardım",
            "profile" to "👤\nProfil"
        )

        items.forEach { item ->
            val button = TextView(this).apply {
                text = item.second
                gravity = Gravity.CENTER
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                setTextColor(
                    if (selectedTab == item.first)
                        Color.rgb(22, 199, 132)
                    else Color.LTGRAY
                )
                setPadding(4, 5, 4, 5)
                setOnClickListener {
                    selectedTab = item.first
                    showMainScreen()
                }
            }

            nav.addView(
                button,
                LinearLayout.LayoutParams(0, 52, 1f)
            )
        }

        return nav
    }

    private fun renderContent() {
        content.removeAllViews()

        when (selectedTab) {
            "matches" -> showMatches()
            "stats" -> showStatistics()
            "ai" -> showHelp()
            "profile" -> showProfile()
        }
    }

    private fun showMatches() {
        addSectionTitle("CANLI MAÇLAR")

        val live = mutableListOf<JSONObject>()
        val upcoming = mutableListOf<JSONObject>()

        for (i in 0 until matches.length()) {
            val match = matches.optJSONObject(i) ?: continue
            if (isLive(match)) live.add(match)
            else if (!isFinished(match)) upcoming.add(match)
        }

        if (live.isEmpty()) {
            addInfoCard(
                "Şu anda canlı maç verisi alınamadı.",
                "Sunucu canlı maç bildirdiğinde maçlar bu bölümde görünecek."
            )
        } else {
            live.forEach { addMatchCard(it) }
        }

        addSectionTitle("BUGÜNÜN DİĞER MAÇLARI")

        if (upcoming.isEmpty()) {
            addInfoCard(
                "Listelenecek başka maç yok.",
                "Yeni fikstür geldiğinde bu alan otomatik güncellenecek."
            )
        } else {
            upcoming.forEach { addMatchCard(it) }
        }

        val footer = text(
            "Son güncelleme: $lastUpdate\nOtomatik yenileme: 2 dakika",
            11f,
            Color.LTGRAY
        )
        footer.setPadding(4, 15, 4, 8)
        content.addView(footer)

        val refresh = makeButton("ŞİMDİ YENİLE")
        refresh.setOnClickListener { loadMatches() }
        content.addView(refresh)
    }

    private fun addMatchCard(match: JSONObject) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 13, 14, 13)
            background = rounded(
                Color.rgb(29, 42, 51),
                14
            )
        }

        val league = value(
            match,
            "league_name", "league", "lig", "competition"
        ).ifBlank { "Lig bilgisi yok" }

        val country = value(
            match,
            "country", "country_name", "countryName"
        )

        val countryCode = value(
            match,
            "countryCode", "country_code"
        )

        val flag = countryFlag(countryCode, country)

        val leagueLine = text(
            "$flag  $league",
            12f,
            Color.rgb(180, 195, 205),
            true
        )
        card.addView(leagueLine)

        val live = isLive(match)
        val statusText = if (live) {
            val minute = value(match, "minute", "dakika")
            val added = value(match, "addedMinute", "added_minute")
            if (minute.isNotBlank() && minute != "0") {
                "● CANLI  $minute'${if (added.isNotBlank() && added != "0") "+$added" else ""}"
            } else "● CANLI"
        } else {
            val status = value(match, "status", "durum")
            if (isFinished(match)) "MAÇ TAMAMLANDI"
            else "BAŞLAMADI"
        }

        val statusView = text(
            statusText,
            11f,
            if (live) Color.rgb(22, 199, 132) else Color.LTGRAY,
            true
        )
        statusView.setPadding(0, 7, 0, 8)
        card.addView(statusView)

        val home = value(
            match, "home_team", "homeTeam", "home", "ev", "ev_sahibi"
        ).ifBlank { "Ev sahibi" }

        val away = value(
            match, "away_team", "awayTeam", "away", "deplasman", "misafir"
        ).ifBlank { "Deplasman" }

        val homeScore = scoreValue(
            match, "home_score", "homeScore", "evskoru", "ev_skoru"
        )
        val awayScore = scoreValue(
            match, "away_score", "awayScore", "deplasmanskoru", "deplasman_skoru"
        )

        val score = if (homeScore != null && awayScore != null) {
            "$homeScore  -  $awayScore"
        } else {
            "VS"
        }

        val teams = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val homeView = text(home, 14f, Color.WHITE, true)
        homeView.gravity = Gravity.CENTER
        teams.addView(
            homeView,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val scoreView = text(score, 19f, Color.WHITE, true)
        scoreView.gravity = Gravity.CENTER
        teams.addView(
            scoreView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val awayView = text(away, 14f, Color.WHITE, true)
        awayView.gravity = Gravity.CENTER
        teams.addView(
            awayView,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        card.addView(teams)

        val kickoff = value(match, "kickoff", "startTime", "date")
        if (kickoff.isNotBlank()) {
            val timeView = text(
    kickoffLabel(kickoff, live, isFinished(match)),
    11f,
    Color.rgb(180, 195, 205)
)
            timeView.gravity = Gravity.CENTER
            timeView.setPadding(0, 9, 0, 4)
            card.addView(timeView)
        }

        val analysis = match.optJSONObject("analysis")
            ?: match.optJSONObject("analiz")
            ?: match.optJSONObject("predictions")
            ?: match.optJSONObject("tahminler")

        val divider = View(this).apply {
            setBackgroundColor(Color.rgb(55, 70, 80))
        }
        val dividerParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 1
        )
        dividerParams.setMargins(0, 12, 0, 10)
        card.addView(divider, dividerParams)

        card.addView(
            text("İLK YARI: GOL OLUR MU?", 12f, Color.WHITE, true)
        )
        addPrediction(card, analysis, true)

        val gap = View(this)
        card.addView(
            gap,
            LinearLayout.LayoutParams(1, 10)
        )

        card.addView(
            text("MAÇIN KALANINDA: GOL OLUR MU?", 12f, Color.WHITE, true)
        )
        addPrediction(card, analysis, false)

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(0, 0, 0, 12)
        content.addView(card, params)
    }

    private fun addPrediction(
        card: LinearLayout,
        analysis: JSONObject?,
        firstHalf: Boolean
    ) {
        val probability = findProbability(analysis, firstHalf)

        if (probability == null) {
            card.addView(
                text(
                    "Gerçek analiz verisi henüz sunucudan gelmedi.",
                    11f,
                    Color.rgb(190, 195, 200)
                )
            )
            return
        }

        val yes = probability.coerceIn(0.0, 100.0)
        val no = 100.0 - yes

        addProbabilityLine(card, "OLUR", yes, Color.rgb(22, 199, 132))
        addProbabilityLine(card, "OLMAZ", no, Color.rgb(235, 75, 75))
    }

    private fun addProbabilityLine(
        parent: LinearLayout,
        label: String,
        percentage: Double,
        color: Int
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 7, 0, 2)
        }

        val labelView = text(label, 11f, color, true)
        row.addView(
            labelView,
            LinearLayout.LayoutParams(55, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        val bar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = percentage.toInt()
            progressTintList = android.content.res.ColorStateList.valueOf(color)
            progressBackgroundTintList =
                android.content.res.ColorStateList.valueOf(Color.rgb(65, 75, 82))
        }

        row.addView(
            bar,
            LinearLayout.LayoutParams(0, 12, 1f)
        )

        val valueView = text(
            "${percentage.toInt()}%",
            12f,
            Color.WHITE,
            true
        )
        valueView.gravity = Gravity.END
        row.addView(
            valueView,
            LinearLayout.LayoutParams(48, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        parent.addView(row)
    }

    private fun findProbability(
        analysis: JSONObject?,
        firstHalf: Boolean
    ): Double? {
        if (analysis == null) return null

        val keys = if (firstHalf) {
            arrayOf(
                "first_half_goal_probability",
                "firstHalfGoalProbability",
                "first_half_goal",
                "firstHalfGoal",
                "first_half_yes",
                "firstHalfYes",
                "first_half_goal_percent",
                "ilk_yari_gol",
                "ilkYariGol",
                "first_half_probability"
            )
        } else {
            arrayOf(
                "remaining_match_goal_probability",
                "remainingMatchGoalProbability",
                "remaining_goal_probability",
                "remainingGoalProbability",
                "remaining_match_goal",
                "remainingMatchGoal",
                "remaining_match_yes",
                "remainingMatchYes",
                "remaining_match_goal_percent",
                "kalan_mac_gol",
                "kalanMacGol",
                "remaining_probability"
            )
        }

        for (key in keys) {
            if (analysis.has(key) && !analysis.isNull(key)) {
                val raw = analysis.optDouble(key, Double.NaN)
                if (!raw.isNaN()) {
                    return if (raw in 0.0..1.0) raw * 100.0 else raw
                }
            }
        }

        val nestedKeys = if (firstHalf) {
            arrayOf("first_half", "firstHalf", "ilk_yari", "ilkYari")
        } else {
            arrayOf("remaining_match", "remainingMatch", "remaining", "kalan_mac")
        }

        for (key in nestedKeys) {
            val nested = analysis.optJSONObject(key) ?: continue
            val result = findProbability(nested, firstHalf)
            if (result != null) return result
        }

        return null
    }

    private fun showStatistics() {
        addSectionTitle("TAHMİN İSTATİSTİKLERİ")

        addInfoCard(
            "Doğrulanmış başarı istatistiği",
            "Başarı oranı, yalnızca geçmiş tahminler maç sonuçlarıyla karşılaştırılıp kaydedildiğinde hesaplanabilir. Şu anda doğrulanmış geçmiş kayıt verisi alınmadığı için oran gösterilmiyor."
        )

        var total = 0
        var completed = 0

        for (i in 0 until matches.length()) {
            val match = matches.optJSONObject(i) ?: continue
            total++
            if (isFinished(match)) completed++
        }

        addInfoCard(
            "Sunucudan alınan maç sayısı",
            "Listelenen maç: $total\nTamamlanan maç: $completed"
        )

        val refresh = makeButton("MAÇLARA DÖN")
        refresh.setOnClickListener {
            selectedTab = "matches"
            showMainScreen()
        }
        content.addView(refresh)
    }

    private fun showHelp() {
        addSectionTitle("GOL PUSULA YARDIM")

        addInfoCard(
            "Gol Pusula nasıl çalışır?",
            "Uygulama sunucudan maç bilgilerini ve analiz verilerini alır. Tahmin yüzdeleri ancak sunucu gerçek analiz değerleri gönderdiğinde gösterilir."
        )

        addInfoCard(
            "İlk yarı gol tahmini",
            "Maçın ilk yarısının kalan bölümünde gol olma ihtimalini ifade eder."
        )

        addInfoCard(
            "Maçın kalanında gol tahmini",
            "İlk yarı veya ikinci yarı fark etmeksizin, maçın kalan süresinde en az bir gol olma ihtimalini ifade eder."
        )

        addInfoCard(
            "Yüzdeler neden görünmeyebilir?",
            "Sunucu analiz alanı boş gönderirse uygulama tahmin uydurmaz. Gerçek analiz verisi geldiğinde yüzdeler ve doluluk çubukları gösterilir."
        )

        addInfoCard(
            "Yapay zekâ desteği",
            "Bu sürümde canlı yapay zekâ sohbet servisi henüz bağlı değil. Gerçek AI desteği için güvenli bir sunucu bağlantısı kurulması gerekiyor."
        )

        val refresh = makeButton("MAÇLARI YENİLE")
        refresh.setOnClickListener {
            selectedTab = "matches"
            showMainScreen()
            loadMatches()
        }
        content.addView(refresh)
    }

    private fun showProfile() {
        addSectionTitle("HESABIM")

        addInfoCard(
            "Profil ve üyelik",
            "Üyelik, giriş ve kullanıcı profili için güvenli hesap servisi henüz bağlanmadı."
        )

        addInfoCard(
            "Premium üyelik",
            "Ücretli üyelik ve ödeme sistemi temel uygulama tamamlandıktan sonra güvenli sunucu üzerinden eklenecek."
        )

        addInfoCard(
            "Bildirimler",
            "Anlık bildirimler için Firebase Cloud Messaging kurulumu ve sunucu bağlantısı gerekiyor. Bu sürümde bildirimlerin aktif olduğu varsayılmıyor."
        )
    }

    private fun loadMatches() {
        if (loading) return
        loading = true

        if (::loadingText.isInitialized) {
            loadingText.text = "Maç verileri güncelleniyor..."
        }

        Thread {
            var result: JSONArray? = null
            var error: String? = null
            var connection: HttpURLConnection? = null

            try {
                connection = URL(serverUrl).openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.setRequestProperty("Accept", "application/json")

                val code = connection.responseCode
                val stream = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }

                val response = stream.bufferedReader().use { it.readText() }

                if (code !in 200..299) {
                    throw Exception("Sunucu HTTP $code yanıtı verdi.")
                }

                val json = JSONObject(response)

                result = json.optJSONArray("matches")
                    ?: json.optJSONArray("data")
                    ?: json.optJSONArray("fixtures")

                if (result == null) {
                    throw Exception("Sunucu yanıtında maç listesi bulunamadı.")
                }

            } catch (e: Exception) {
                error = e.message ?: "Bağlantı hatası"
            } finally {
                connection?.disconnect()
            }

            runOnUiThread {
                loading = false

                if (result != null) {
                    matches = result!!
                    lastUpdate = SimpleDateFormat(
                        "HH:mm:ss",
                        Locale("tr", "TR")
                    ).format(Date())

                    loadingText.text =
                        "${matches.length()} maç alındı • Son güncelleme $lastUpdate"
                } else {
                    loadingText.text =
                        "Sunucu bağlantısı başarısız: ${error ?: "Bilinmeyen hata"}"
                }

                renderContent()
            }
        }.start()
    }

    private fun isLive(match: JSONObject): Boolean {
        if (match.optBoolean("live", false)) return true

        val status = value(match, "status", "durum")
            .lowercase(Locale.ROOT)

        return status in setOf(
            "live", "in_play", "1h", "2h", "ht",
            "extra_time", "live_in_progress",
            "canlı", "oynanıyor"
        )
    }

    private fun isFinished(match: JSONObject): Boolean {
        val status = value(match, "status", "durum")
            .lowercase(Locale.ROOT)

        return status in setOf(
            "ft", "finished", "full_time",
            "complete", "completed", "maç tamamlandı"
        )
    }

    private fun value(json: JSONObject, vararg keys: String): String {
        for (key in keys) {
            if (!json.has(key) || json.isNull(key)) continue
            val result = json.opt(key)?.toString()?.trim() ?: ""
            if (result.isNotBlank() && result != "null") return result
        }
        return ""
    }

    private fun scoreValue(json: JSONObject, vararg keys: String): String? {
        for (key in keys) {
            if (json.has(key) && !json.isNull(key)) {
                val result = json.opt(key)?.toString()
                if (!result.isNullOrBlank() && result != "null") return result
            }
        }
        return null
    }

    private fun formatKickoff(value: String): String {
        return try {
            val input = SimpleDateFormat(
                "yyyy-MM-dd'T'HH:mm:ss",
                Locale.US
            )
            input.timeZone = TimeZone.getTimeZone("UTC")

            val date = input.parse(value.take(19)) ?: return value

            val output = SimpleDateFormat(
                "dd.MM.yyyy HH:mm",
                Locale("tr", "TR")
            )
            output.timeZone = TimeZone.getTimeZone("Europe/Istanbul")
            output.format(date) + " (TSİ)"
        } catch (_: Exception) {
            value
        }
    }

    private fun countryFlag(code: String, country: String): String {
        val normalized = code.trim().uppercase(Locale.ROOT)

        if (normalized.length == 2 &&
            normalized.all { it in 'A'..'Z' }
        ) {
            val first = Character.codePointAt(normalized, 0)
            val second = Character.codePointAt(normalized, 1)
            val flag = String(
                Character.toChars(0x1F1E6 + first - 65)
            ) + String(
                Character.toChars(0x1F1E6 + second - 65)
            )
            return flag
        }

        return when (country.lowercase(Locale.ROOT)) {
            "türkiye", "turkey" -> "🇹🇷"
            "england", "ingiltere" -> "🏴"
            "germany", "almanya" -> "🇩🇪"
            "spain", "ispanya" -> "🇪🇸"
            "italy", "italya" -> "🇮🇹"
            "france", "fransa" -> "🇫🇷"
            "portugal" -> "🇵🇹"
            "netherlands", "hollanda" -> "🇳🇱"
            "belgium", "belçika" -> "🇧🇪"
            "brazil", "brezilya" -> "🇧🇷"
            "argentina", "arjantin" -> "🇦🇷"
            else -> "🌍"
        }
    }

    private fun addSectionTitle(value: String) {
        val title = text(value, 15f, Color.WHITE, true)
        title.setPadding(2, 10, 2, 12)
        content.addView(title)
    }

    private fun addInfoCard(title: String, description: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 14, 14, 14)
            background = rounded(Color.rgb(29, 42, 51), 12)
        }

        card.addView(text(title, 14f, Color.WHITE, true))

        val body = text(description, 12f, Color.LTGRAY)
        body.setPadding(0, 7, 0, 0)
        card.addView(body)

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        params.setMargins(0, 0, 0, 12)
        content.addView(card, params)
    }

    private fun makeButton(label: String): Button {
        return Button(this).apply {
            text = label
            textSize = 12f
            setTextColor(Color.WHITE)
            background = rounded(Color.rgb(22, 150, 105), 10)
            isAllCaps = false
        }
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

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }
    }
private fun kickoffLabel(
    kickoff: String,
    live: Boolean,
    finished: Boolean
): String {
    if (live) return "● MAÇ DEVAM EDİYOR"
    if (finished) return "✓ MAÇ TAMAMLANDI"

    return try {
        val input = SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ss",
            Locale.US
        )
        input.timeZone = TimeZone.getTimeZone("UTC")

        val date = input.parse(kickoff.take(19))
            ?: return "Başlangıç: ${formatKickoff(kickoff)}"

        val remaining = date.time - System.currentTimeMillis()

        if (remaining <= 0) {
            return "Başlangıç: ${formatKickoff(kickoff)}"
        }

        val totalMinutes = remaining / 60000
        val days = totalMinutes / 1440
        val hours = (totalMinutes % 1440) / 60
        val minutes = totalMinutes % 60

        val countdown = when {
            days > 0 -> "$days gün $hours saat"
            hours > 0 -> "$hours saat $minutes dakika"
            else -> "$minutes dakika"
        }

        "Başlamasına: $countdown"
    } catch (_: Exception) {
        "Başlangıç: ${formatKickoff(kickoff)}"
    }
}
}
