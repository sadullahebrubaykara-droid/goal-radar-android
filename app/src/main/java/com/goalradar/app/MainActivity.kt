package com.goalradar.app

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val SERVER_URL =
            "https://goal-radar-backend.onrender.com/api/matches/today"

        private const val REFRESH_INTERVAL = 120000L

        private const val BG = 0xFF101820.toInt()
        private const val CARD = 0xFF1B2732.toInt()
        private const val GREEN = 0xFF16C784.toInt()
        private const val RED = 0xFFFF5252.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val MUTED = 0xFF9EADB9.toInt()
        private const val BLUE = 0xFF3995FF.toInt()
    }

    data class Prediction(
        val yes: Double?,
        val no: Double?
    )

    data class Match(
        val id: String,
        val home: String,
        val away: String,
        val league: String,
        val country: String,
        val homeScore: String,
        val awayScore: String,
        val status: String,
        val minute: String,
        val kickoff: String,
        val live: Boolean,
        val finished: Boolean,
        val firstHalf: Prediction,
        val remaining: Prediction,
        val statistics: JSONObject?
    )

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val matches = mutableListOf<Match>()

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView

    private var currentPage = "matches"
    private var selectedMatch: Match? = null
    private var loading = false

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

        buildLayout()
        showDisclaimer()
        loadMatches()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshRunnable)
        handler.post(refreshRunnable)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshRunnable)
        executor.shutdown()
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun text(
        value: String,
        size: Float = 14f,
        color: Int = WHITE,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun background(
        color: Int,
        radius: Int = 14
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun vertical(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

    private fun horizontal(): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun addSpace(parent: LinearLayout, height: Int = 12) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun addLabel(
        parent: LinearLayout,
        value: String,
        size: Float = 15f,
        color: Int = WHITE,
        bold: Boolean = false
    ) {
        parent.addView(text(value, size, color, bold))
    }

    private fun makeButton(
        value: String,
        color: Int = GREEN,
        action: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = 14f
            setTextColor(if (color == GREEN) BG else WHITE)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = this@MainActivity.background(color, 12)
            setOnClickListener { action() }
        }
    }

    private fun buildLayout() {
        root = vertical()
        root.setBackgroundColor(BG)

        val header = vertical()
        header.setPadding(dp(18), dp(16), dp(18), dp(10))

        val titleRow = horizontal()
        titleRow.addView(
            text("⚽ GOL PUSULA", 22f, GREEN, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        titleRow.addView(
            makeButton("YENİLE", CARD) { loadMatches() }
        )

        header.addView(titleRow)

        statusText = text("Maç bağlantısı kontrol ediliyor...", 12f, MUTED)
        header.addView(statusText)

        root.addView(header)

        val scroll = ScrollView(this)
        content = vertical()
        content.setPadding(dp(16), dp(8), dp(16), dp(20))
        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                -1, 0, 1f
            )
        )

        root.addView(createBottomNavigation())

        setContentView(root)
    }

    private fun createBottomNavigation(): LinearLayout {
        val nav = horizontal()
        nav.setBackgroundColor(CARD)
        nav.gravity = Gravity.CENTER
        nav.setPadding(dp(4), dp(8), dp(4), dp(8))

        val items = listOf(
            "⚽\nMaçlar" to "matches",
            "📊\nİstatistik" to "stats",
            "🤖\nYardım" to "help",
            "👤\nProfil" to "profile"
        )

        items.forEach { item ->
            val button = TextView(this).apply {
                text = item.first
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(
                    if (currentPage == item.second) GREEN else MUTED
                )
                setPadding(dp(8), dp(5), dp(8), dp(5))
                setOnClickListener {
                    currentPage = item.second
                    selectedMatch = null
                    renderPage()
                }
            }

            nav.addView(
                button,
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }

        return nav
    }

    private fun renderPage() {
        root.removeViewAt(root.childCount - 1)
        root.addView(createBottomNavigation())

        content.removeAllViews()

        when (currentPage) {
            "matches" -> showMainScreen()
            "stats" -> showStatsScreen()
            "help" -> showHelpScreen()
            "profile" -> showProfileScreen()
            "detail" -> showMatchDetail()
            "ai" -> showAiScreen()
            "login" -> showLoginScreen()
            "premium" -> showPremiumScreen()
            "notifications" -> showNotificationScreen()
            "support" -> showSupportScreen()
        }
    }

    private fun showDisclaimer() {
        val card = vertical()
        card.background = background(CARD)
        card.setPadding(dp(16), dp(16), dp(16), dp(16))

        addLabel(card, "GOL PUSULA'YA HOŞ GELDİN", 19f, GREEN, true)
        addSpace(card)
        addLabel(
            card,
            "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. " +
                "Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez.",
            13f,
            MUTED
        )
        addSpace(card)
        card.addView(makeButton("ANLADIM", GREEN) {
            currentPage = "matches"
            renderPage()
        })

        content.addView(card)
    }

    private fun showMainScreen() {
        if (selectedMatch != null) {
            showMatchDetail()
            return
        }

        addLabel(content, "CANLI MAÇLAR", 18f, GREEN, true)
        addSpace(content, 8)

        val liveMatches = matches.filter { it.live && !it.finished }

        if (liveMatches.isEmpty()) {
            infoCard(
                "Şu anda canlı maç bulunamadı.",
                "Sunucudan canlı maç verisi geldiğinde burada gösterilecek."
            )
        } else {
            liveMatches.forEach { match ->
                matchCard(match)
            }
        }

        addSpace(content, 18)
        addLabel(content, "BUGÜNÜN MAÇLARI", 18f, WHITE, true)
        addSpace(content, 8)

        val upcoming = matches.filter { !it.live && !it.finished }

        if (upcoming.isEmpty()) {
            infoCard(
                "Listelenecek maç yok.",
                "Maç verileri yenilendiğinde burada görünecek."
            )
        } else {
            upcoming.forEach { match ->
                matchCard(match)
            }
        }

        addSpace(content, 16)
        content.addView(
            makeButton("MAÇLARI YENİLE", GREEN) {
                loadMatches()
            }
        )
    }

    private fun matchCard(match: Match) {
        val card = vertical()
        card.background = background(CARD)
        card.setPadding(dp(14), dp(14), dp(14), dp(14))

        val league = if (match.country.isNotBlank()) {
            "${match.country} • ${match.league}"
        } else {
            match.league
        }

        addLabel(card, league, 11f, MUTED)
        addSpace(card, 8)

        val teams = horizontal()

        teams.addView(
            text(match.home, 14f, WHITE, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val score = if (match.live || match.finished) {
            "${match.homeScore} - ${match.awayScore}"
        } else {
            kickoffLabel(match.kickoff)
        }

        teams.addView(text(score, 15f, GREEN, true))

        teams.addView(
            text(match.away, 14f, WHITE, true).apply {
                gravity = Gravity.END
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        card.addView(teams)
        addSpace(card, 8)

        val state = when {
            match.live -> "🔴 CANLI  ${match.minute}"
            match.finished -> "TAMAMLANDI"
            else -> match.status
        }

        addLabel(card, state, 12f, if (match.live) GREEN else MUTED)

        if (match.firstHalf.yes != null ||
            match.remaining.yes != null
        ) {
            addSpace(card, 10)
            predictionSummary(card, "İlk yarıda gol", match.firstHalf)
            predictionSummary(card, "Kalan maçta gol", match.remaining)
        }

        addSpace(card, 10)

        card.addView(makeButton("MAÇ DETAYI", BLUE) {
            selectedMatch = match
            currentPage = "detail"
            renderPage()
        })

        content.addView(card)
        addSpace(content, 10)
    }

    private fun predictionSummary(
        parent: LinearLayout,
        title: String,
        prediction: Prediction
    ) {
        val yes = prediction.yes ?: return
        val no = prediction.no ?: (100.0 - yes)

        addLabel(parent, title, 12f, MUTED)
        addLabel(
            parent,
            "OLUR %${yes.toInt()}     OLMAZ %${no.toInt()}",
            13f,
            WHITE,
            true
        )
        addProbabilityBar(parent, yes)
    }

    private fun addProbabilityBar(
        parent: LinearLayout,
        percentage: Double
    ) {
        val bar = horizontal()
        bar.background = background(RED, 8)
        bar.clipToOutline = true
        bar.layoutParams = LinearLayout.LayoutParams(-1, dp(9))

        val value = percentage.coerceIn(0.0, 100.0).toFloat()

        val greenPart = View(this)
        greenPart.setBackgroundColor(GREEN)

        bar.addView(
            greenPart,
            LinearLayout.LayoutParams(0, -1, value.coerceAtLeast(0.01f))
        )

        val redPart = View(this)
        redPart.setBackgroundColor(RED)

        bar.addView(
            redPart,
            LinearLayout.LayoutParams(
                0, -1, (100f - value).coerceAtLeast(0.01f)
            )
        )

        parent.addView(bar)
        addSpace(parent, 8)
    }

    private fun showMatchDetail() {
        val match = selectedMatch ?: run {
            currentPage = "matches"
            showMainScreen()
            return
        }

        content.addView(makeButton("← MAÇLARA DÖN", CARD) {
            selectedMatch = null
            currentPage = "matches"
            renderPage()
        })

        addSpace(content, 16)
        addLabel(content, match.league, 13f, MUTED)
        addSpace(content, 8)

        addLabel(
            content,
            "${match.home}  ${match.homeScore} - ${match.awayScore}  ${match.away}",
            19f,
            WHITE,
            true
        )

        addLabel(
            content,
            if (match.live) "CANLI • ${match.minute}" else match.status,
            13f,
            GREEN
        )

        addSpace(content, 18)
        addLabel(content, "İLK YARI GOL TAHMİNİ", 16f, GREEN, true)
        predictionCard(match.firstHalf)

        addSpace(content, 12)
        addLabel(content, "KALAN MAÇ GOL TAHMİNİ", 16f, GREEN, true)
        predictionCard(match.remaining)

        addSpace(content, 16)
        addLabel(content, "MAÇ İSTATİSTİKLERİ", 16f, WHITE, true)

        showAvailableStatistics(match)

        addSpace(content, 16)
        content.addView(makeButton("BU MAÇI YAPAY ZEKÂYA SOR", BLUE) {
            currentPage = "ai"
            renderPage()
        })
    }

    private fun predictionCard(prediction: Prediction) {
        val card = vertical()
        card.background = background(CARD)
        card.setPadding(dp(14), dp(14), dp(14), dp(14))

        val yes = prediction.yes
        val no = prediction.no

        if (yes == null) {
            addLabel(
                card,
                "Bu tahmin için sunucudan henüz veri gelmedi.",
                13f,
                MUTED
            )
        } else {
            addLabel(card, "OLUR  %${yes.toInt()}", 16f, GREEN, true)
            addProbabilityBar(card, yes)

            addLabel(
                card,
                "OLMAZ  %${(no ?: (100.0 - yes)).toInt()}",
                16f,
                RED,
                true
            )
        }

        content.addView(card)
    }

    private fun showAvailableStatistics(match: Match) {
        val stats = match.statistics

        if (stats == null || stats.length() == 0) {
            infoCard(
                "İstatistik verisi bulunamadı.",
                "Sunucu istatistik gönderdiğinde burada gösterilecek."
            )
            return
        }

        val keys = stats.keys()

        while (keys.hasNext()) {
            val key = keys.next()
            addLabel(
                content,
                "$key: ${stats.opt(key)}",
                13f,
                MUTED
            )
        }
    }

    private fun showStatsScreen() {
        addLabel(content, "İSTATİSTİKLER", 20f, GREEN, true)
        addSpace(content)

        val live = matches.count { it.live && !it.finished }
        val upcoming = matches.count { !it.live && !it.finished }
        val firstPredictions = matches.count { it.firstHalf.yes != null }
        val remainingPredictions = matches.count { it.remaining.yes != null }

        infoCard("Canlı maç", live.toString())
        infoCard("Yaklaşan maç", upcoming.toString())
        infoCard("İlk yarı tahmini bulunan maç", firstPredictions.toString())
        infoCard("Kalan maç tahmini bulunan maç", remainingPredictions.toString())

        addSpace(content)
        addLabel(content, "TAHMİN GEÇMİŞİ", 17f, WHITE, true)

        infoCard(
            "Başarı oranı henüz hesaplanmıyor.",
            "Gerçek tahmin kayıtları ve maç sonuçları eşleştirilmeden başarı yüzdesi gösterilmez."
        )
    }

    private fun showHelpScreen() {
        addLabel(content, "YARDIM MERKEZİ", 20f, GREEN, true)
        addSpace(content)

        infoCard(
            "Gol Pusula nasıl çalışır?",
            "Sunucudan alınan maç verileri ve tahminler uygulamada gösterilir."
        )

        infoCard(
            "İlk yarı gol tahmini nedir?",
            "İlk yarının kalan süresinde gol olma olasılığıdır."
        )

        infoCard(
            "Kalan maç tahmini nedir?",
            "Maçın kalan bölümünde en az bir gol olma olasılığıdır."
        )

        infoCard(
            "Tahminler neden değişir?",
            "Dakika, skor ve güncel maç istatistikleri değiştikçe tahminler de değişebilir."
        )

        infoCard(
            "OLUR ve OLMAZ ne demektir?",
            "OLUR gol olasılığını, OLMAZ gol olmama olasılığını ifade eder."
        )

        infoCard(
            "Tahminler kesin midir?",
            "Hayır. Tahminler kesin sonuç garantisi vermez."
        )

        addSpace(content)
        content.addView(makeButton("YAPAY ZEKÂYA SOR", BLUE) {
            currentPage = "ai"
            renderPage()
        })

        addSpace(content)
        content.addView(makeButton("DESTEK TALEBİ OLUŞTUR", CARD) {
            currentPage = "support"
            renderPage()
        })
    }

    private fun showAiScreen() {
        addLabel(content, "YAPAY ZEKÂ ASİSTANI", 20f, GREEN, true)
        addSpace(content)

        infoCard(
            "AI bağlantısı",
            "Bu ekranda gerçek sohbet hizmeti henüz sunucuya bağlanmış değil. Bağlantı kurulmadan yanıt üretilmez."
        )

        val question = EditText(this).apply {
            hint = "Sorunu buraya yaz..."
            setHintTextColor(MUTED)
            setTextColor(WHITE)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = background(CARD)
        }

        content.addView(question)
        addSpace(content)

        content.addView(makeButton("GÖNDER", GREEN) {
            Toast.makeText(
                this,
                "AI servisi henüz yapılandırılmadı.",
                Toast.LENGTH_LONG
            ).show()
        })
    }

    private fun showProfileScreen() {
        addLabel(content, "HESABIM", 20f, GREEN, true)
        addSpace(content)

        infoCard(
            "Üyelik durumu",
            "Şu anda misafir kullanımındasın. Hesap servisi henüz bağlanmadı."
        )

        content.addView(makeButton("GİRİŞ YAP / KAYIT OL", BLUE) {
            currentPage = "login"
            renderPage()
        })

        addSpace(content)
        content.addView(makeButton("PREMIUM ÜYELİK", GREEN) {
            currentPage = "premium"
            renderPage()
        })

        addSpace(content)
        content.addView(makeButton("BİLDİRİM AYARLARI", CARD) {
            currentPage = "notifications"
            renderPage()
        })

        addSpace(content)
        content.addView(makeButton("DESTEK TALEBİ", CARD) {
            currentPage = "support"
            renderPage()
        })
    }

    private fun showLoginScreen() {
        addLabel(content, "GİRİŞ / KAYIT", 20f, GREEN, true)
        addSpace(content)

        val email = EditText(this).apply {
            hint = "E-posta adresi"
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            inputType = 33
            background = background(CARD)
        }

        val password = EditText(this).apply {
            hint = "Şifre"
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            inputType = 129
            background = background(CARD)
        }

        content.addView(email)
        addSpace(content)
        content.addView(password)
        addSpace(content)

        content.addView(makeButton("DEVAM ET", GREEN) {
            Toast.makeText(
                this,
                "Güvenli hesap servisi henüz bağlanmadı.",
                Toast.LENGTH_LONG
            ).show()
        })
    }

    private fun showPremiumScreen() {
        addLabel(content, "GOL PUSULA PREMIUM", 20f, GREEN, true)
        addSpace(content)

        infoCard(
            "Premium üyelik",
            "Ücretli paketler daha sonra açılacaktır. Şu anda ödeme alınmaz."
        )

        infoCard(
            "Premium özellikleri",
            "Gelişmiş analizler, ek özellikler ve kişiselleştirilmiş kullanım seçenekleri planlanmaktadır."
        )
    }

    private fun showNotificationScreen() {
        addLabel(content, "BİLDİRİM AYARLARI", 20f, GREEN, true)
        addSpace(content)

        infoCard(
            "Tahmin bildirimleri",
            "Bildirim altyapısı henüz etkinleştirilmedi. FCM bağlantısı ve izin ayarları tamamlanmalıdır."
        )

        val enabled = Switch(this).apply {
            text = "Tahmin bildirimlerini aç"
            setTextColor(WHITE)
            isChecked = false
            isEnabled = false
        }

        content.addView(enabled)
    }

    private fun showSupportScreen() {
        addLabel(content, "DESTEK TALEBİ", 20f, GREEN, true)
        addSpace(content)

        val subject = EditText(this).apply {
            hint = "Konu"
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            background = background(CARD)
        }

        val message = EditText(this).apply {
            hint = "Mesajını yaz..."
            setTextColor(WHITE)
            setHintTextColor(MUTED)
            minLines = 4
            gravity = Gravity.TOP
            background = background(CARD)
        }

        content.addView(subject)
        addSpace(content)
        content.addView(message)
        addSpace(content)

        content.addView(makeButton("TALEBİ GÖNDER", GREEN) {
            Toast.makeText(
                this,
                "Destek servisi henüz sunucuya bağlanmadı.",
                Toast.LENGTH_LONG
            ).show()
        })
    }

    private fun infoCard(title: String, description: String) {
        val card = vertical()
        card.background = background(CARD)
        card.setPadding(dp(14), dp(14), dp(14), dp(14))

        addLabel(card, title, 14f, WHITE, true)
        addSpace(card, 5)
        addLabel(card, description, 12f, MUTED)

        content.addView(card)
        addSpace(content, 9)
    }

    private fun loadMatches() {
        if (loading) return
        loading = true

        runOnUiThread {
            statusText.text = "Maçlar yenileniyor..."
        }

        executor.execute {
            try {
                val connection =
                    URL(SERVER_URL).openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty("Accept", "application/json")

                val code = connection.responseCode

                if (code !in 200..299) {
                    throw Exception("Sunucu HTTP $code yanıtı verdi.")
                }

                val response = connection.inputStream
                    .bufferedReader()
                    .use { it.readText() }

                connection.disconnect()

                val json = JSONObject(response)
                val array = findMatchArray(json)

                val result = mutableListOf<Match>()

                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val match = parseMatch(item)

                    if (!match.finished) {
                        result.add(match)
                    }
                }

                result.sortByDescending { it.live }

                runOnUiThread {
                    matches.clear()
                    matches.addAll(result)

                    statusText.text =
                        "Bağlantı başarılı • ${matches.size} maç"

                    if (currentPage == "matches" ||
                        currentPage == "detail"
                    ) {
                        renderPage()
                    }

                    loading = false
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text =
                        "Bağlantı hatası: ${e.message ?: "Bilinmeyen hata"}"

                    if (matches.isEmpty() && currentPage == "matches") {
                        content.removeAllViews()
                        infoCard(
                            "Maç verileri alınamadı.",
                            "İnternet bağlantısını veya sunucu durumunu kontrol et."
                        )
                        content.addView(makeButton("TEKRAR DENE", GREEN) {
                            loadMatches()
                        })
                    }

                    loading = false
                }
            }
        }
    }

    private fun findMatchArray(json: JSONObject): JSONArray {
        val keys = listOf("matches", "data", "fixtures")

        for (key in keys) {
            val value = json.opt(key)
            if (value is JSONArray) return value

            if (value is JSONObject) {
                val nested = findMatchArray(value)
                if (nested.length() > 0) return nested
            }
        }

        return JSONArray()
    }

    private fun parseMatch(item: JSONObject): Match {
        val homeObject = item.optJSONObject("home")
            ?: item.optJSONObject("homeTeam")

        val awayObject = item.optJSONObject("away")
            ?: item.optJSONObject("awayTeam")

        val home = firstString(
            item,
            "home",
            "home_name",
            "homeTeamName"
        ).ifBlank {
            homeObject?.optString("name", "") ?: ""
        }

        val away = firstString(
            item,
            "away",
            "away_name",
            "awayTeamName"
        ).ifBlank {
            awayObject?.optString("name", "") ?: ""
        }

        val status = firstString(
            item,
            "status",
            "short_status",
            "state"
        )

        val minute = firstString(
            item,
            "minute",
            "elapsed",
            "time"
        )

        val scoreObject = item.optJSONObject("score")
        val homeScore = firstString(
            item,
            "home_score",
            "homeScore"
        ).ifBlank {
            scoreObject?.optString("home", "") ?: ""
        }

        val awayScore = firstString(
            item,
            "away_score",
            "awayScore"
        ).ifBlank {
            scoreObject?.optString("away", "") ?: ""
        }

        val live = item.optBoolean("live", false) ||
            status.uppercase(Locale.ROOT) in listOf(
                "LIVE", "1H", "2H", "HT", "ET", "IN_PLAY",
                "INPLAY", "PAUSED"
            )

        val finished = item.optBoolean("finished", false) ||
            status.uppercase(Locale.ROOT) in listOf(
                "FT", "AET", "PEN", "FINISHED", "ENDED"
            )

        val leagueObject = item.optJSONObject("league")
        val countryObject = item.optJSONObject("country")

        val league = firstString(item, "league", "league_name")
            .ifBlank {
                leagueObject?.optString("name", "") ?: ""
            }

        val country = firstString(item, "country", "country_name")
            .ifBlank {
                countryObject?.optString("name", "") ?: ""
            }

        val firstHalf = readPrediction(
            item,
            listOf(
                "first_half",
                "firstHalf",
                "first_half_goal",
                "first_half_prediction"
            )
        )

        val remaining = readPrediction(
            item,
            listOf(
                "remaining",
                "remaining_match",
                "remaining_goal",
                "remaining_prediction",
                "match_remaining"
            )
        )

        val statistics = item.optJSONObject("statistics")
            ?: item.optJSONObject("stats")

        return Match(
            id = firstString(item, "id", "fixture_id"),
            home = home.ifBlank { "Ev sahibi" },
            away = away.ifBlank { "Deplasman" },
            league = league.ifBlank { "Lig bilgisi yok" },
            country = country,
            homeScore = homeScore.ifBlank { "-" },
            awayScore = awayScore.ifBlank { "-" },
            status = status.ifBlank { "Bilinmiyor" },
            minute = minute,
            kickoff = firstString(
                item,
                "kickoff",
                "date",
                "starting_at",
                "match_date"
            ),
            live = live,
            finished = finished,
            firstHalf = firstHalf,
            remaining = remaining,
            statistics = statistics
        )
    }

    private fun readPrediction(
        item: JSONObject,
        keys: List<String>
    ): Prediction {
        var obj: JSONObject? = null

        for (key in keys) {
            obj = item.optJSONObject(key)
            if (obj != null) break
        }

        if (obj == null) {
            val analysis = item.optJSONObject("analysis")
            if (analysis != null) {
                for (key in keys) {
                    obj = analysis.optJSONObject(key)
                    if (obj != null) break
                }
            }
        }

        if (obj == null) return Prediction(null, null)

        val yes = readNumber(
            obj,
            listOf("yes", "olur", "goal_yes", "probability", "percentage")
        ) ?: return Prediction(null, null)

        val no = readNumber(
            obj,
            listOf("no", "olmaz", "goal_no")
        )

        val normalizedYes = normalizePercentage(yes)
        val normalizedNo = no?.let { normalizePercentage(it) }
            ?: (100.0 - normalizedYes)

        return Prediction(normalizedYes, normalizedNo)
    }

    private fun readNumber(
        obj: JSONObject,
        keys: List<String>
    ): Double? {
        for (key in keys) {
            val value = obj.opt(key)

            val number = when (value) {
                is Number -> value.toDouble()
                is String -> value.replace("%", "").toDoubleOrNull()
                else -> null
            }

            if (number != null) return number
        }

        return null
    }

    private fun normalizePercentage(value: Double): Double {
        return if (value in 0.0..1.0) value * 100.0
        else value.coerceIn(0.0, 100.0)
    }

    private fun firstString(
        obj: JSONObject,
        vararg keys: String
    ): String {
        for (key in keys) {
            val value = obj.opt(key)

            if (value != null && value != JSONObject.NULL) {
                val result = value.toString()
                if (result.isNotBlank() && result != "null") {
                    return result
                }
            }
        }

        return ""
    }

    private fun kickoffLabel(value: String): String {
        if (value.isBlank()) return "Başlama saati bekleniyor"

        return try {
            val inputFormats = listOf(
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd HH:mm:ss"
            )

            var date: Date? = null

            for (format in inputFormats) {
                try {
                    val parser = SimpleDateFormat(format, Locale.US)
                    parser.timeZone = TimeZone.getTimeZone("UTC")
                    date = parser.parse(value)
                    if (date != null) break
                } catch (_: Exception) {
                }
            }

            if (date == null) value
            else {
                val output = SimpleDateFormat(
                    "dd.MM HH:mm",
                    Locale("tr", "TR")
                )
                output.timeZone = TimeZone.getTimeZone("Europe/Istanbul")
                output.format(date)
            }
        } catch (_: Exception) {
            value
        }
    }

    override fun onBackPressed() {
        when (currentPage) {
            "detail" -> {
                selectedMatch = null
                currentPage = "matches"
            }
            "ai", "login", "premium", "notifications", "support" -> {
                currentPage = "profile"
            }
            else -> {
                currentPage = "matches"
            }
        }

        renderPage()
    }
}
