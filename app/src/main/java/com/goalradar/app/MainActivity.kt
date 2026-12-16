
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
        val countryCode: String,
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
        showMainScreen()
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

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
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
            this.text = value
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

    private fun makeButton(
        label: String,
        color: Int,
        onClick: () -> Unit
    ): TextView {
        return text(label, 14f, WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = background(color, 12)
            setOnClickListener { onClick() }
        }
    }

    private fun vertical(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
    }

    private fun horizontal(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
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
        parent.addView(
            text(value, size, color, bold),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    private fun showMainScreen() {
        currentPage = "matches"
        selectedMatch = null

        root = vertical().apply {
            setBackgroundColor(BG)
        }

        val header = horizontal().apply {
            setPadding(dp(18), dp(18), dp(18), dp(12))
        }

        val logo = vertical()
        logo.addView(text("GOL PUSULA", 22f, GREEN, true))
        logo.addView(text("Canlı maç analiz merkezi", 11f, MUTED))
        header.addView(
            logo,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        statusText = text("Sunucu kontrol ediliyor", 11f, MUTED)
        header.addView(statusText)

        root.addView(header)

        val scroll = ScrollView(this)
        content = vertical().apply {
            setPadding(dp(16), dp(8), dp(16), dp(20))
        }

        scroll.addView(content)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(0, 0, 1f)
        )

        root.addView(createBottomNavigation())

        setContentView(root)

        showDisclaimer()
        renderMatches()
    }

    private fun showDisclaimer() {
        val box = vertical().apply {
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = background(0xFF25333E.toInt(), 12)
        }

        box.addView(
            text(
                "Bilgilendirme",
                13f,
                GREEN,
                true
            )
        )

        addSpace(box, 5)

        box.addView(
            text(
                "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. " +
                    "Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez.",
                11f,
                MUTED
            )
        )

        content.addView(box)
        addSpace(content, 15)
    }

    private fun createBottomNavigation(): LinearLayout {
        val nav = horizontal().apply {
            setBackgroundColor(0xFF17232D.toInt())
            setPadding(dp(5), dp(9), dp(5), dp(9))
            gravity = Gravity.CENTER
        }

        val items = listOf(
            "⚽\nMaçlar" to "matches",
            "📊\nİstatistik" to "stats",
            "💬\nYardım" to "help",
            "👤\nProfil" to "profile"
        )

        items.forEach { item ->
            val label = item.first
            val page = item.second

            val selected = currentPage == page

            val tab = text(
                label,
                12f,
                if (selected) GREEN else MUTED,
                selected
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(5), dp(5), dp(5))
                setOnClickListener {
                    when (page) {
                        "matches" -> showMainScreen()
                        "stats" -> showStatsScreen()
                        "help" -> showHelpScreen()
                        "profile" -> showProfileScreen()
                    }
                }
            }

            nav.addView(
                tab,
                LinearLayout.LayoutParams(0, dp(48), 1f)
            )
        }

        return nav
    }

    private fun renderMatches() {
        if (!::content.isInitialized) return

        content.removeAllViews()
        showDisclaimer()

        val liveMatches = matches.filter { it.live && !it.finished }
        val upcoming = matches.filter { !it.live && !it.finished }

        addLabel(content, "CANLI MAÇLAR", 17f, GREEN, true)
        addSpace(content, 8)

        if (liveMatches.isEmpty()) {
            emptyCard(
                content,
                "Şu anda canlı maç verisi bulunmuyor."
            )
        } else {
            liveMatches.forEach { match ->
                matchCard(match)
            }
        }

        addSpace(content, 18)
        addLabel(content, "GÜNÜN MAÇLARI", 17f, WHITE, true)
        addSpace(content, 8)

        if (upcoming.isEmpty()) {
            emptyCard(
                content,
                "Başlamamış maç bulunamadı."
            )
        } else {
            upcoming.forEach { match ->
                matchCard(match)
            }
        }

        addSpace(content, 15)

        addLabel(
            content,
            "Maç listesi otomatik olarak 2 dakikada bir yenilenir.",
            11f,
            MUTED
        )
    }

    private fun emptyCard(parent: LinearLayout, message: String) {
        val card = vertical().apply {
            setPadding(dp(15), dp(17), dp(15), dp(17))
            background = background(CARD)
        }

        card.addView(text(message, 13f, MUTED))
        parent.addView(card)
    }

    private fun matchCard(match: Match) {
        val card = vertical().apply {
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = background(CARD)
            isClickable = true
            setOnClickListener {
                showMatchDetail(match)
            }
        }

        val leagueLine = horizontal()

        leagueLine.addView(
            text(
                "${flag(match.countryCode, match.country)}  ${match.country} · ${match.league}",
                11f,
                MUTED
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val state = when {
            match.live -> "● CANLI"
            else -> kickoffLabel(match.kickoff)
        }

        leagueLine.addView(
            text(
                state,
                11f,
                if (match.live) GREEN else BLUE,
                true
            )
        )

        card.addView(leagueLine)
        addSpace(card, 12)

        val teams = horizontal()

        val teamNames = vertical()
        teamNames.addView(text(match.home, 15f, WHITE, true))
        addSpace(teamNames, 7)
        teamNames.addView(text(match.away, 15f, WHITE, true))

        teams.addView(
            teamNames,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        val score = vertical().apply {
            gravity = Gravity.END
        }

        if (match.live || match.homeScore.isNotBlank()) {
            score.addView(
                text(
                    "${match.homeScore.ifBlank { "-" }} : ${match.awayScore.ifBlank { "-" }}",
                    19f,
                    WHITE,
                    true
                )
            )
        } else {
            score.addView(
                text(kickoffLabel(match.kickoff), 13f, WHITE, true)
            )
        }

        if (match.live) {
            score.addView(
                text(
                    match.minute.ifBlank { "Canlı" },
                    11f,
                    GREEN
                )
            )
        }

        teams.addView(score)
        card.addView(teams)

        addSpace(card, 12)

        val predictionLine = horizontal()

        predictionLine.addView(
            text(
                "İlk yarı gol: ${predictionSummary(match.firstHalf)}",
                11f,
                MUTED
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        predictionLine.addView(
            text(
                "Kalan maç: ${predictionSummary(match.remaining)}",
                11f,
                MUTED
            )
        )

        card.addView(predictionLine)

        addSpace(content, 9)
        content.addView(card)
    }

    private fun predictionSummary(prediction: Prediction): String {
        val value = prediction.yes
        return if (value == null) "Veri yok" else "${value.toInt()}%"
    }

    private fun showMatchDetail(match: Match) {
        currentPage = "detail"
        selectedMatch = match

        content.removeAllViews()

        content.addView(
            makeButton("← Maçlara dön", 0xFF30414E.toInt()) {
                showMainScreen()
            }
        )

        addSpace(content, 15)

        addLabel(
            content,
            "${flag(match.countryCode, match.country)} ${match.country} · ${match.league}",
            12f,
            MUTED
        )

        addSpace(content, 12)

        val scoreCard = vertical().apply {
            setPadding(dp(16), dp(20), dp(16), dp(20))
            background = background(CARD)
            gravity = Gravity.CENTER
        }

        scoreCard.addView(text(match.home, 19f, WHITE, true))
        addSpace(scoreCard, 7)

        scoreCard.addView(
            text(
                "${match.homeScore.ifBlank { "-" }}  -  ${match.awayScore.ifBlank { "-" }}",
                29f,
                GREEN,
                true
            )
        )

        addSpace(scoreCard, 7)
        scoreCard.addView(text(match.away, 19f, WHITE, true))

        addSpace(scoreCard, 10)

        scoreCard.addView(
            text(
                if (match.live) "● ${match.minute} CANLI"
                else kickoffLabel(match.kickoff),
                12f,
                if (match.live) GREEN else MUTED
            )
        )

        content.addView(scoreCard)

        addSpace(content, 18)

        addLabel(content, "İLK YARI GOL TAHMİNİ", 15f, WHITE, true)
        addSpace(content, 8)
        predictionCard(match.firstHalf)

        addSpace(content, 15)

        addLabel(content, "MAÇIN KALANINDA GOL", 15f, WHITE, true)
        addSpace(content, 8)
        predictionCard(match.remaining)

        addSpace(content, 18)

        addLabel(content, "MAÇ İSTATİSTİKLERİ", 15f, WHITE, true)
        addSpace(content, 8)

        showAvailableStatistics(match.statistics)

        addSpace(content, 15)

        addLabel(
            content,
            "Tahminler, sunucudan gelen analiz verileriyle gösterilir. " +
                "Veri bulunmuyorsa yüzde üretilmez.",
            11f,
            MUTED
        )
    }

    private fun predictionCard(prediction: Prediction) {
        val card = vertical().apply {
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = background(CARD)
        }

        val yes = prediction.yes
        val no = prediction.no

        if (yes == null && no == null) {
            card.addView(
                text(
                    "Tahmin verisi henüz sunucudan gelmedi.",
                    13f,
                    MUTED
                )
            )
            content.addView(card)
            return
        }

        val yesValue = yes ?: (100.0 - (no ?: 0.0))
        val noValue = no ?: (100.0 - yesValue)

        val top = horizontal()

        top.addView(
            text("OLUR", 14f, GREEN, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        top.addView(
            text("OLMAZ", 14f, RED, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        card.addView(top)
        addSpace(card, 6)

        val values = horizontal()

        values.addView(
            text(
                "${yesValue.toInt()}%",
                21f,
                GREEN,
                true
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        values.addView(
            text(
                "${noValue.toInt()}%",
                21f,
                RED,
                true
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        card.addView(values)
        addSpace(card, 9)

        card.addView(
            progressBar(yesValue, GREEN)
        )

        addSpace(card, 8)

        card.addView(
            progressBar(noValue, RED)
        )

        content.addView(card)
    }

    private fun progressBar(
        percentage: Double,
        color: Int
    ): ProgressBar {
        return ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = percentage.toInt().coerceIn(0, 100)
            progressTintList =
                android.content.res.ColorStateList.valueOf(color)

            progressBackgroundTintList =
                android.content.res.ColorStateList.valueOf(
                    0xFF34434F.toInt()
                )

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(9)
            )
        }
    }

    private fun showAvailableStatistics(stats: JSONObject?) {
        if (stats == null || stats.length() == 0) {
            emptyCard(
                content,
                "Bu maç için henüz istatistik verisi bulunmuyor."
            )
            return
        }

        val keys = listOf(
            "possession",
            "shots",
            "shots_on_target",
            "corners",
            "yellow_cards",
            "red_cards"
        )

        val labels = mapOf(
            "possession" to "Topla oynama",
            "shots" to "Şut",
            "shots_on_target" to "İsabetli şut",
            "corners" to "Korner",
            "yellow_cards" to "Sarı kart",
            "red_cards" to "Kırmızı kart"
        )

        var shown = 0

        keys.forEach { key ->
            val value = stats.opt(key)

            if (value != null && value != JSONObject.NULL) {
                val line = horizontal()
                line.addView(
                    text(labels[key] ?: key, 13f, MUTED),
                    LinearLayout.LayoutParams(0, -2, 1f)
                )
                line.addView(text(value.toString(), 13f, WHITE, true))
                content.addView(line)
                addSpace(content, 9)
                shown++
            }
        }

        if (shown == 0) {
            emptyCard(
                content,
                "Sunucu henüz gösterilebilir istatistik göndermedi."
            )
        }
    }

    
private fun showStatsScreen() {
    currentPage = "stats"
    selectedMatch = null
    content.removeAllViews()

    addLabel(content, "İSTATİSTİK MERKEZİ", 21f, GREEN, true)
    addLabel(
        content,
        "Gol Pusula tahmin ve maç analizleri",
        12f,
        MUTED
    )
    addSpace(content, 18)

    val liveCount = matches.count { it.live && !it.finished }
    val upcomingCount = matches.count { !it.live && !it.finished }

    val firstHalfCount = matches.count {
        it.firstHalf.yes != null
    }

    val remainingCount = matches.count {
        it.remaining.yes != null
    }

    val analyzedCount = matches.count {
        it.firstHalf.yes != null || it.remaining.yes != null
    }

    addLabel(content, "GENEL DURUM", 15f, WHITE, true)
    addSpace(content, 9)

    infoCard("Toplam listelenen maç", matches.size.toString())
    infoCard("Canlı maç", liveCount.toString())
    infoCard("Başlamamış maç", upcomingCount.toString())
    infoCard("En az bir tahmini bulunan maç", analyzedCount.toString())

    addSpace(content, 14)

    addLabel(content, "TAHMİN ANALİZLERİ", 15f, WHITE, true)
    addSpace(content, 9)

    infoCard("İlk yarı gol tahmini bulunan maç", firstHalfCount.toString())
    infoCard("Kalan maç gol tahmini bulunan maç", remainingCount.toString())

    addSpace(content, 14)

    addLabel(content, "TAHMİN BAŞARISI", 15f, WHITE, true)

    addSpace(content, 8)

    emptyCard(
        content,
        "Doğru ve yanlış tahmin sayıları henüz hesaplanamıyor. " +
        "Bunun için tahminlerin maç sonunda gerçek sonuçlarla " +
        "karşılaştırılıp sunucuda saklanması gerekiyor."
    )

    addSpace(content, 14)

    addLabel(content, "SON ANALİZLER", 15f, WHITE, true)
    addSpace(content, 8)

    val recent = matches
        .filter {
            it.firstHalf.yes != null ||
            it.remaining.yes != null
        }
        .take(10)

    if (recent.isEmpty()) {
        emptyCard(
            content,
            "Henüz görüntülenebilecek tahmin analizi bulunmuyor."
        )
    } else {
        recent.forEach { match ->
            val card = vertical().apply {
                setPadding(dp(13), dp(12), dp(13), dp(12))
                background = background(CARD)
            }

            card.addView(
                text(
                    "${match.home} - ${match.away}",
                    14f,
                    WHITE,
                    true
                )
            )

            addSpace(card, 7)

            card.addView(
                text(
                    "İlk yarı: ${predictionSummary(match.firstHalf)}",
                    12f,
                    GREEN
                )
            )

            addSpace(card, 4)

            card.addView(
                text(
                    "Kalan maç: ${predictionSummary(match.remaining)}",
                    12f,
                    BLUE
                )
            )

            addSpace(content, 8)
            content.addView(card)
        }
    }

    addSpace(content, 15)

    addLabel(
        content,
        "Not: Gösterilen sayılar şu anda sunucudan yüklenen maçları " +
        "ve tahminleri ifade eder. Geçmiş maç başarı oranı değildir.",
        11f,
        MUTED
    )

    root.removeViewAt(root.childCount - 1)
    root.addView(createBottomNavigation())
}


    private fun showHelpScreen() {
    
private fun showHelpScreen() {
    currentPage = "help"
    selectedMatch = null
    content.removeAllViews()

    addLabel(content, "YARDIM VE DESTEK", 21f, GREEN, true)
    addLabel(
        content,
        "Gol Pusula hakkında merak ettiklerin",
        12f,
        MUTED
    )
    addSpace(content, 16)

    val questions = listOf(
        "Gol Pusula nasıl çalışır?" to
            "Uygulama maç bilgilerini sunucudan alır. " +
            "Canlı maçları ve sunucunun gönderdiği tahminleri gösterir.",

        "İlk yarı gol tahmini nedir?" to
            "İlk yarının kalan süresinde en az bir gol olup " +
            "olmayacağına ilişkin ayrı bir olasılık tahminidir.",

        "Maçın kalanında gol tahmini nedir?" to
            "Maçın o andan itibaren kalan bölümünde en az bir " +
            "gol olup olmayacağına ilişkin tahmindir.",

        "Tahminler neden değişiyor?" to
            "Maçın dakikası, skoru ve güncel istatistikleri " +
            "değiştikçe sunucunun hesapladığı olasılıklar da değişebilir.",

        "OLUR ve OLMAZ ne anlama geliyor?" to
            "OLUR gol gerçekleşmesi olasılığını, OLMAZ ise " +
            "gol gerçekleşmemesi olasılığını ifade eder.",

        "Tahminler kesin sonuç verir mi?" to
            "Hayır. Tahminler olasılık analizidir. Kesin sonuç " +
            "garantisi vermez ve yatırım tavsiyesi değildir.",

        "Canlı maçlar neden görünmüyor?" to
            "Sunucudan canlı maç verisi gelmiyorsa veya veri " +
            "kaynağında gecikme varsa canlı maçlar görüntülenmeyebilir.",

        "Başarı oranımı nereden görebilirim?" to
            "Doğrulanmış tahmin geçmişi ve maç sonuçları " +
            "kaydedildiğinde istatistik ekranında gösterilecektir."
    )

    questions.forEach { item ->
        val card = vertical().apply {
            setPadding(dp(14), dp(13), dp(14), dp(13))
            background = background(CARD)
        }

        val question = text(
            "＋  ${item.first}",
            14f,
            WHITE,
            true
        )

        val answer = text(
            item.second,
            12f,
            MUTED
        ).apply {
            visibility = View.GONE
            setPadding(dp(5), dp(12), dp(5), dp(3))
        }

        card.addView(question)
        card.addView(answer)

        card.setOnClickListener {
            val isVisible = answer.visibility == View.VISIBLE

            answer.visibility =
                if (isVisible) View.GONE else View.VISIBLE

            question.text =
                (if (isVisible) "＋  " else "−  ") + item.first
        }

        content.addView(card)
        addSpace(content, 8)
    }

    addSpace(content, 12)

    emptyCard(
        content,
        "Yapay zekâ destekli canlı yardım ve destek talebi " +
        "gönderme özelliği henüz servise bağlanmadı. " +
        "Bu özellik sonraki aşamada eklenecek."
    )

    root.removeViewAt(root.childCount - 1)
    root.addView(createBottomNavigation())
}


    private fun showProfileScreen() {
        currentPage = "profile"
        selectedMatch = null
        content.removeAllViews()

        addLabel(content, "PROFİL", 20f, GREEN, true)
        addSpace(content, 15)

        emptyCard(
            content,
            "Gol Pusula kullanıcı profili"
        )

        addSpace(content, 12)

        emptyCard(
            content,
            "Üyelik, giriş, Premium paket ve ödeme işlemleri henüz " +
                "hesap sistemine bağlanmamıştır. Bu ekranda aktif olmayan " +
                "bir üyelik veya ödeme işlemi gösterilmez."
        )

        root.removeViewAt(root.childCount - 1)
        root.addView(createBottomNavigation())
    }

    private fun loadMatches() {
        if (loading) return
        loading = true

        executor.execute {
            var connection: HttpURLConnection? = null

            try {
                connection = URL(SERVER_URL).openConnection()
                    as HttpURLConnection

                connection.requestMethod = "GET"
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty(
                    "Accept",
                    "application/json"
                )

                val code = connection.responseCode

                if (code !in 200..299) {
                    throw Exception("Sunucu HTTP $code")
                }

                val response = connection.inputStream
                    .bufferedReader()
                    .use { it.readText() }

                val json = JSONObject(response)
                val array = findMatchArray(json)

                val newMatches = mutableListOf<Match>()

                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    val match = parseMatch(item)

                    if (!match.finished) {
                        newMatches.add(match)
                    }
                }

                newMatches.sortByDescending { it.live }

                runOnUiThread {
                    matches.clear()
                    matches.addAll(newMatches)

                    if (currentPage == "matches") {
                        renderMatches()
                    } else if (currentPage == "detail" &&
                        selectedMatch != null
                    ) {
                        val updated = matches.find {
                            it.id == selectedMatch?.id
                        }

                        if (updated != null) {
                            showMatchDetail(updated)
                        } else {
                            showMainScreen()
                        }
                    }

                    statusText.text = "● Bağlı"
                    statusText.setTextColor(GREEN)
                }

            } catch (e: Exception) {
                runOnUiThread {
                    statusText.text = "Sunucuya ulaşılamadı"
                    statusText.setTextColor(RED)

                    if (matches.isEmpty() &&
                        currentPage == "matches"
                    ) {
                        renderMatches()
                    }
                }
            } finally {
                connection?.disconnect()
                loading = false
            }
        }
    }

    private fun findMatchArray(json: JSONObject): JSONArray {
        val possibleKeys = listOf(
            "matches",
            "data",
            "fixtures",
            "results"
        )

        for (key in possibleKeys) {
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
        val homeObject = item.optJSONObject("homeTeam")
            ?: item.optJSONObject("home_team")
            ?: item.optJSONObject("home")

        val awayObject = item.optJSONObject("awayTeam")
            ?: item.optJSONObject("away_team")
            ?: item.optJSONObject("away")

        val leagueObject = item.optJSONObject("league")
        val countryObject = item.optJSONObject("country")

        val home = firstString(
            item,
            "home_name",
            "homeTeamName",
            "home_team_name",
            "home"
        ).ifBlank {
            firstString(homeObject, "name", "title")
        }.ifBlank { "Ev sahibi" }

        val away = firstString(
            item,
            "away_name",
            "awayTeamName",
            "away_team_name",
            "away"
        ).ifBlank {
            firstString(awayObject, "name", "title")
        }.ifBlank { "Deplasman" }

        val league = firstString(
            item,
            "league_name",
            "competition_name"
        ).ifBlank {
            firstString(leagueObject, "name", "title")
        }.ifBlank { "Lig bilgisi yok" }

        val country = firstString(
            item,
            "country_name"
        ).ifBlank {
            firstString(countryObject, "name", "country")
        }.ifBlank {
            firstString(leagueObject, "country")
        }.ifBlank { "Uluslararası" }

        val countryCode = firstString(
            item,
            "country_code",
            "countryCode"
        ).ifBlank {
            firstString(countryObject, "code", "iso")
        }

        val status = firstString(
            item,
            "status",
            "short_status",
            "state"
        ).uppercase(Locale.ROOT)

        val liveValue = item.opt("live")
        val isLive = liveValue == true ||
            status in listOf(
                "LIVE", "1H", "2H", "HT", "ET",
                "P", "IN_PLAY", "INPLAY",
                "FIRST_HALF", "SECOND_HALF"
            )

        val finishedValue = item.opt("finished")
        val finished = finishedValue == true ||
            status in listOf(
                "FT", "AET", "PEN", "FINISHED",
                "FULL_TIME", "ENDED", "CANCELLED",
                "CANCELED", "ABD", "AWD", "WO"
            )

        val score = item.optJSONObject("score")
            ?: item.optJSONObject("scores")

        val homeScore = firstString(
            item,
            "home_score",
            "homeScore",
            "goals_home"
        ).ifBlank {
            firstString(score, "home", "home_score")
        }

        val awayScore = firstString(
            item,
            "away_score",
            "awayScore",
            "goals_away"
        ).ifBlank {
            firstString(score, "away", "away_score")
        }

        val minute = firstString(
            item,
            "minute",
            "elapsed",
            "match_minute"
        )

        val kickoff = firstString(
            item,
            "kickoff",
            "kickoff_time",
            "starting_at",
            "date",
            "datetime",
            "fixture_date"
        )

        val analysis = item.optJSONObject("analysis")
            ?: item.optJSONObject("prediction")
            ?: item.optJSONObject("predictions")

        val firstHalfObject = findNestedObject(
            item,
            listOf(
                "first_half",
                "firstHalf",
                "first_half_goal",
                "first_half_prediction",
                "firstHalfPrediction",
                "half_time"
            )
        ) ?: findNestedObject(
            analysis,
            listOf(
                "first_half",
                "firstHalf",
                "first_half_goal",
                "first_half_prediction",
                "firstHalfPrediction"
            )
        )

        val remainingObject = findNestedObject(
            item,
            listOf(
                "remaining",
                "remaining_match",
                "remainingMatch",
                "remaining_goal",
                "remaining_prediction",
                "match_remaining"
            )
        ) ?: findNestedObject(
            analysis,
            listOf(
                "remaining",
                "remaining_match",
                "remainingMatch",
                "remaining_goal",
                "remaining_prediction",
                "match_remaining"
            )
        )

        val firstHalf = readPrediction(
            firstHalfObject,
            item,
            analysis,
            listOf(
                "first_half_yes",
                "firstHalfYes",
                "first_half_goal_probability",
                "first_half_probability",
                "firstHalfProbability"
            ),
            listOf(
                "first_half_no",
                "firstHalfNo",
                "first_half_no_probability"
            )
        )

        val remaining = readPrediction(
            remainingObject,
            item,
            analysis,
            listOf(
                "remaining_yes",
                "remaining_match_yes",
                "remaining_goal_probability",
                "remaining_probability",
                "remainingMatchProbability",
                "match_remaining_probability"
            ),
            listOf(
                "remaining_no",
                "remaining_match_no",
                "remaining_no_probability"
            )
        )

        val statistics = item.optJSONObject("statistics")
            ?: item.optJSONObject("stats")
            ?: analysis?.optJSONObject("statistics")

        return Match(
            id = firstString(item, "id", "fixture_id", "match_id")
                .ifBlank { "$home-$away-$kickoff" },
            home = home,
            away = away,
            league = league,
            country = country,
            countryCode = countryCode,
            homeScore = homeScore,
            awayScore = awayScore,
            status = status,
            minute = minute,
            kickoff = kickoff,
            live = isLive,
            finished = finished,
            firstHalf = firstHalf,
            remaining = remaining,
            statistics = statistics
        )
    }

    private fun readPrediction(
        nested: JSONObject?,
        item: JSONObject,
        analysis: JSONObject?,
        yesKeys: List<String>,
        noKeys: List<String>
    ): Prediction {
        var yes = readNumber(nested, listOf("yes", "olur", "probability", "percentage"))
        var no = readNumber(nested, listOf("no", "olmaz", "no_probability"))

        if (yes == null) {
            yes = readNumber(item, yesKeys)
                ?: readNumber(analysis, yesKeys)
        }

        if (no == null) {
            no = readNumber(item, noKeys)
                ?: readNumber(analysis, noKeys)
        }

        yes = normalizePercentage(yes)
        no = normalizePercentage(no)

        if (yes == null && no != null) {
            yes = 100.0 - no
        }

        if (no == null && yes != null) {
            no = 100.0 - yes
        }

        return Prediction(yes, no)
    }

    private fun readNumber(
        obj: JSONObject?,
        keys: List<String>
    ): Double? {
        if (obj == null) return null

        for (key in keys) {
            val value = obj.opt(key)

            val number = when (value) {
                is Number -> value.toDouble()
                is String -> value.replace("%", "")
                    .replace(",", ".")
                    .toDoubleOrNull()
                else -> null
            }

            if (number != null && number.isFinite()) {
                return number
            }
        }

        return null
    }

    private fun normalizePercentage(value: Double?): Double? {
        if (value == null) return null

        val normalized = if (value in 0.0..1.0) {
            value * 100.0
        } else {
            value
        }

        return normalized.coerceIn(0.0, 100.0)
    }

    private fun findNestedObject(
        source: JSONObject?,
        keys: List<String>
    ): JSONObject? {
        if (source == null) return null

        for (key in keys) {
            val value = source.optJSONObject(key)
            if (value != null) return value
        }

        return null
    }

    private fun firstString(
        obj: JSONObject?,
        vararg keys: String
    ): String {
        if (obj == null) return ""

        for (key in keys) {
            val value = obj.opt(key)

            if (value != null && value != JSONObject.NULL) {
                if (value is JSONObject) {
                    val nested = firstString(
                        value,
                        "name",
                        "title",
                        "value"
                    )
                    if (nested.isNotBlank()) return nested
                } else {
                    val result = value.toString()
                    if (result.isNotBlank() && result != "null") {
                        return result
                    }
                }
            }
        }

        return ""
    }

    private fun kickoffLabel(value: String): String {
        if (value.isBlank()) return "Saat bilgisi yok"

        return try {
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd"
            )

            var date: Date? = null

            for (pattern in patterns) {
                try {
                    val format = SimpleDateFormat(
                        pattern,
                        Locale.US
                    )
                    format.timeZone = TimeZone.getTimeZone("UTC")
                    date = format.parse(value)
                    if (date != null) break
                } catch (_: Exception) {
                }
            }

            if (date == null) return value

            val output = SimpleDateFormat(
                "dd.MM HH:mm",
                Locale("tr", "TR")
            )
            output.timeZone = TimeZone.getTimeZone("Europe/Istanbul")

            output.format(date)

        } catch (_: Exception) {
            value
        }
    }

    private fun flag(code: String, country: String): String {
        val normalized = code.uppercase(Locale.ROOT)

        if (normalized.length == 2 &&
            normalized.all { it in 'A'..'Z' }
        ) {
            return try {
                normalized.map {
                    String(Character.toChars(0x1F1E6 + it.code - 65))
                }.joinToString("")
            } catch (_: Exception) {
                "🌍"
            }
        }

        return when (country.lowercase(Locale("tr", "TR"))) {
            "türkiye", "turkey" -> "🇹🇷"
            "ingiltere", "england" -> "🏴"
            "almanya", "germany" -> "🇩🇪"
            "ispanya", "spain" -> "🇪🇸"
            "italya", "italy" -> "🇮🇹"
            "fransa", "france" -> "🇫🇷"
            "portekiz", "portugal" -> "🇵🇹"
            "hollanda", "netherlands" -> "🇳🇱"
            "suudi arabistan", "saudi arabia" -> "🇸🇦"
            "brezilya", "brazil" -> "🇧🇷"
            "amerika", "united states" -> "🇺🇸"
            else -> "🌍"
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (currentPage != "matches") {
            showMainScreen()
        } else {
            super.onBackPressed()
        }
    }
}
