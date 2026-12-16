
package com.goalradar.app

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val BASE_URL =
            "https://goal-radar-backend.onrender.com"

        private const val MATCH_ENDPOINT = "/api/matches/today"
        private const val REFRESH_INTERVAL = 120000L

        private const val BG = 0xFF101820.toInt()
        private const val CARD = 0xFF1B2933.toInt()
        private const val GREEN = 0xFF16C784.toInt()
        private const val RED = 0xFFF05252.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val MUTED = 0xFFA8B4BE.toInt()
        private const val BLUE = 0xFF4DA3FF.toInt()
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
        val remaining: Prediction
    )

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())

    private val matches = mutableListOf<Match>()

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView

    private var selectedMatch: Match? = null
    private var currentPage = "matches"
    private var loading = false

    private val refreshTask = object : Runnable {
        override fun run() {
            if (!isFinishing && !isDestroyed) {
                loadMatches(false)
            }
            handler.postDelayed(this, REFRESH_INTERVAL)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        buildLayout()
        renderPage()
        loadMatches(true)
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(refreshTask)
        handler.postDelayed(refreshTask, REFRESH_INTERVAL)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshTask)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun buildLayout() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(12))
        }

        header.addView(
            text("GOL PUSULA", 23, GREEN, true)
        )

        header.addView(
            text("Canlı futbol • Akıllı maç analizi", 12, MUTED)
        )

        statusText = text("Sunucuya bağlanılıyor...", 12, MUTED)

        header.addView(statusText)
        root.addView(header)

        val scroll = ScrollView(this)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(5), dp(14), dp(18))
        }

        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        createBottomNavigation()

        setContentView(root)
    }

    private fun createBottomNavigation() {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(CARD)
            setPadding(dp(3), dp(8), dp(3), dp(8))
        }

        val items = listOf(
            "Maçlar" to "matches",
            "İstatistik" to "stats",
            "Yardım" to "help",
            "Profil" to "profile"
        )

        items.forEach { item ->
            val button = TextView(this).apply {
                text = item.first
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(WHITE)
                setOnClickListener {
                    currentPage = item.second
                    renderPage()
                }
            }

            nav.addView(
                button,
                LinearLayout.LayoutParams(0, dp(44), 1f)
            )
        }

        root.addView(nav)
    }

    private fun loadMatches(showLoading: Boolean) {
        if (loading) return

        loading = true

        if (showLoading) {
            statusText.text = "Maçlar yükleniyor..."
        }

        executor.execute {
            try {
                val connection =
                    URL(BASE_URL + MATCH_ENDPOINT)
                        .openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.connectTimeout = 15000
                connection.readTimeout = 20000
                connection.setRequestProperty(
                    "Accept",
                    "application/json"
                )

                val responseCode = connection.responseCode

                val stream =
                    if (responseCode in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }

                val response = stream
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()

                connection.disconnect()

                if (responseCode !in 200..299) {
                    throw Exception("Sunucu HTTP $responseCode")
                }

                val json = JSONObject(response)
                val array = findMatchArray(json)

                val result = mutableListOf<Match>()

                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    result.add(parseMatch(item))
                }

                result.sortWith(
                    compareByDescending<Match> { it.live && !it.finished }
                        .thenBy { it.finished }
                )

                runOnUiThread {
                    matches.clear()
                    matches.addAll(result)

                    statusText.text =
                        "Bağlantı başarılı • ${matches.size} maç"

                    loading = false
                    renderPage()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    loading = false

                    statusText.text =
                        "Bağlantı hatası: ${e.message ?: "Bilinmeyen hata"}"

                    if (matches.isEmpty()) {
                        renderConnectionError()
                    }
                }
            }
        }
    }

    private fun findMatchArray(json: JSONObject): JSONArray {
        val keys = listOf(
            "matches",
            "data",
            "fixtures",
            "results"
        )

        for (key in keys) {
            val value = json.opt(key)

            if (value is JSONArray) {
                return value
            }

            if (value is JSONObject) {
                val nested = findMatchArray(value)

                if (nested.length() > 0) {
                    return nested
                }
            }
        }

        return JSONArray()
    }

    private fun parseMatch(item: JSONObject): Match {

        val homeObject =
            item.optJSONObject("home")
                ?: item.optJSONObject("homeTeam")

        val awayObject =
            item.optJSONObject("away")
                ?: item.optJSONObject("awayTeam")

        val home = firstString(
            item,
            "home",
            "home_name",
            "homeTeamName",
            "home_team"
        ).ifBlank {
            homeObject?.optString("name", "").orEmpty()
        }

        val away = firstString(
            item,
            "away",
            "away_name",
            "awayTeamName",
            "away_team"
        ).ifBlank {
            awayObject?.optString("name", "").orEmpty()
        }

        val leagueObject = item.optJSONObject("league")
        val countryObject = item.optJSONObject("country")

        val league = firstString(
            item,
            "league_name",
            "leagueName"
        ).ifBlank {
            leagueObject?.optString("name", "").orEmpty()
        }

        val country = firstString(
            item,
            "country_name",
            "country"
        ).ifBlank {
            countryObject?.optString("name", "").orEmpty()
        }

        val score = item.optJSONObject("score")

        val homeScore = firstString(
            item,
            "home_score",
            "homeScore"
        ).ifBlank {
            score?.optString("home", "").orEmpty()
        }

        val awayScore = firstString(
            item,
            "away_score",
            "awayScore"
        ).ifBlank {
            score?.optString("away", "").orEmpty()
        }

        val status = firstString(
            item,
            "status",
            "short_status",
            "state"
        ).ifBlank {
            "Bilinmiyor"
        }

        val minute = firstString(
            item,
            "minute",
            "elapsed",
            "time"
        )

        val normalizedStatus = status.lowercase(Locale.ROOT)

        val live =
            item.optBoolean("live", false) ||
            normalizedStatus in listOf(
                "live",
                "1h",
                "2h",
                "ht",
                "in_play",
                "inplay"
            )

        val finished =
            item.optBoolean("finished", false) ||
            normalizedStatus in listOf(
                "ft",
                "finished",
                "full_time",
                "ended"
            )

        val analysis = item.optJSONObject("analysis")

        val firstHalf = readPrediction(
            item,
            analysis,
            listOf(
                "first_half",
                "firstHalf",
                "first_half_goal",
                "firstHalfPrediction"
            )
        )

        val remaining = readPrediction(
            item,
            analysis,
            listOf(
                "remaining",
                "remaining_match",
                "remainingMatch",
                "match_remaining",
                "remainingPrediction"
            )
        )

        return Match(
            id = firstString(
                item,
                "id",
                "fixture_id",
                "match_id"
            ).ifBlank {
                "${home}_$away"
            },

            home = home.ifBlank { "Ev sahibi" },
            away = away.ifBlank { "Deplasman" },
            league = league.ifBlank { "Lig bilgisi yok" },
            country = country,
            homeScore = homeScore.ifBlank { "-" },
            awayScore = awayScore.ifBlank { "-" },
            status = status,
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
            remaining = remaining
        )
    }

    private fun readPrediction(
        item: JSONObject,
        analysis: JSONObject?,
        keys: List<String>
    ): Prediction {

        var obj: JSONObject? = null

        for (key in keys) {
            obj = item.optJSONObject(key)
                ?: analysis?.optJSONObject(key)

            if (obj != null) break
        }

        if (obj == null) {
            return Prediction(null, null)
        }

        val yes = readNumber(
            obj,
            listOf(
                "yes",
                "olur",
                "goal_yes",
                "probability",
                "percentage",
                "yes_percentage"
            )
        ) ?: return Prediction(null, null)

        val no = readNumber(
            obj,
            listOf(
                "no",
                "olmaz",
                "goal_no",
                "no_percentage"
            )
        )

        val normalizedYes = normalizePercentage(yes)

        val normalizedNo =
            no?.let { normalizePercentage(it) }
                ?: (100.0 - normalizedYes)

        return Prediction(
            normalizedYes,
            normalizedNo
        )
    }

    private fun readNumber(
        obj: JSONObject,
        keys: List<String>
    ): Double? {

        for (key in keys) {
            val value = obj.opt(key)

            val number = when (value) {
                is Number -> value.toDouble()
                is String ->
                    value.replace("%", "")
                        .trim()
                        .toDoubleOrNull()
                else -> null
            }

            if (number != null && number.isFinite()) {
                return number
            }
        }

        return null
    }

    private fun normalizePercentage(value: Double): Double {
        return if (value in 0.0..1.0) {
            value * 100.0
        } else {
            value.coerceIn(0.0, 100.0)
        }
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

    private fun renderPage() {
        when (currentPage) {
            "matches" -> renderMatches()
            "detail" -> renderDetail()
            "stats" -> renderStats()
            "help" -> renderHelp()
            "profile" -> renderProfile()
            else -> renderMatches()
        }
    }

    private fun renderMatches() {
        content.removeAllViews()

        content.addView(
            text("Maçlar", 21, WHITE, true)
        )

        content.addView(
            text(
                "Canlı karşılaşmalar ve günün fikstürü",
                12,
                MUTED
            )
        )

        val liveMatches = matches.filter {
            it.live && !it.finished
        }

        val otherMatches = matches.filterNot {
            it.live && !it.finished
        }

        if (liveMatches.isNotEmpty()) {
            content.addView(
                sectionTitle("● CANLI MAÇLAR", GREEN)
            )

            liveMatches.forEach {
                content.addView(matchCard(it))
            }
        }

        content.addView(
            sectionTitle("BUGÜNÜN MAÇLARI", BLUE)
        )

        if (otherMatches.isEmpty() && liveMatches.isEmpty()) {
            content.addView(
                infoCard(
                    "Şu anda maç bulunamadı.",
                    "Sunucudan maç verisi geldiğinde burada görünecek."
                )
            )
        } else {
            otherMatches.forEach {
                content.addView(matchCard(it))
            }
        }

        content.addView(
            makeButton("ŞİMDİ YENİLE") {
                loadMatches(true)
            }
        )
    }

    private fun matchCard(match: Match): LinearLayout {

        val card = verticalCard()

        card.setOnClickListener {
            selectedMatch = match
            currentPage = "detail"
            renderPage()
        }

        card.addView(
            text(
                "${match.country} • ${match.league}",
                11,
                MUTED
            )
        )

        val matchState = when {
            match.finished -> "MAÇ TAMAMLANDI"
            match.live -> "● CANLI ${match.minute}"
            else -> match.kickoff.ifBlank {
                match.status
            }
        }

        card.addView(
            text(
                matchState,
                12,
                if (match.live) GREEN else MUTED,
                true
            )
        )

        val teams = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val names = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        names.addView(
            text(match.home, 15, WHITE, true)
        )

        names.addView(
            text(match.away, 15, WHITE, true)
        )

        teams.addView(
            names,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        teams.addView(
            text(
                "${match.homeScore} : ${match.awayScore}",
                20,
                WHITE,
                true
            )
        )

        card.addView(teams)

        card.addView(
            predictionLine(
                "İlk yarıda gol",
                match.firstHalf
            )
        )

        card.addView(
            predictionLine(
                "Maçın kalanında gol",
                match.remaining
            )
        )

        return card
    }

    private fun predictionLine(
        title: String,
        prediction: Prediction
    ): LinearLayout {

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }

        layout.addView(
            text(title, 12, MUTED)
        )

        if (prediction.yes == null || prediction.no == null) {
            layout.addView(
                text(
                    "Tahmin verisi henüz mevcut değil",
                    12,
                    MUTED
                )
            )

            return layout
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        row.addView(
            text(
                "OLUR ${prediction.yes.toInt()}%",
                12,
                GREEN,
                true
            ),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        row.addView(
            text(
                "OLMAZ ${prediction.no.toInt()}%",
                12,
                RED,
                true
            )
        )

        layout.addView(row)

        val bar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = prediction.yes.toInt().coerceIn(0, 100)
            progressTintList =
                android.content.res.ColorStateList.valueOf(GREEN)
            progressBackgroundTintList =
                android.content.res.ColorStateList.valueOf(RED)
        }

        layout.addView(
            bar,
            LinearLayout.LayoutParams(-1, dp(7))
        )

        return layout
    }

    private fun renderDetail() {
        content.removeAllViews()

        val match = selectedMatch ?: run {
            currentPage = "matches"
            renderMatches()
            return
        }

        content.addView(
            makeButton("← MAÇLARA DÖN") {
                currentPage = "matches"
                selectedMatch = null
                renderPage()
            }
        )

        content.addView(
            text(
                "${match.home}  ${match.homeScore} : ${match.awayScore}  ${match.away}",
                19,
                WHITE,
                true
            )
        )

        content.addView(
            text(
                "${match.country} • ${match.league} • ${match.status} ${match.minute}",
                12,
                MUTED
            )
        )

        content.addView(
            sectionTitle("İLK YARIDA GOL", GREEN)
        )

        content.addView(
            predictionLine(
                "Kalan ilk yarı süresinde gol",
                match.firstHalf
            )
        )

        content.addView(
            sectionTitle("MAÇIN KALANINDA GOL", BLUE)
        )

        content.addView(
            predictionLine(
                "Maç bitene kadar gol",
                match.remaining
            )
        )

        content.addView(
            infoCard(
                "Maç istatistikleri",
                "Sunucu istatistik gönderdiğinde burada gösterilecektir."
            )
        )
    }

    private fun renderStats() {
        content.removeAllViews()

        content.addView(
            text("İstatistikler", 21, WHITE, true)
        )

        content.addView(
            infoCard(
                "Maç verileri",
                "Toplam maç: ${matches.size}\n" +
                    "Canlı maç: ${matches.count { it.live && !it.finished }}\n" +
                    "Tamamlanan maç: ${matches.count { it.finished }}"
            )
        )

        content.addView(
            infoCard(
                "Tahmin başarı oranı",
                "Geçmiş tahmin sonuçları doğrulanmadığı için henüz başarı yüzdesi gösterilmiyor."
            )
        )
    }

    private fun renderHelp() {
        content.removeAllViews()

        content.addView(
            text("Yardım", 21, WHITE, true)
        )

        content.addView(
            infoCard(
                "Gol Pusula nasıl çalışır?",
                "Maçlar sunucudan alınır. Tahmin yüzdeleri yalnızca gerçek analiz verisi geldiğinde gösterilir."
            )
        )

        content.addView(
            infoCard(
                "Önemli bilgilendirme",
                "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez."
            )
        )
    }

    private fun renderProfile() {
        content.removeAllViews()

        content.addView(
            text("Profil", 21, WHITE, true)
        )

        content.addView(
            infoCard(
                "Hesap sistemi",
                "Kayıt, giriş ve üyelik işlemleri backend servisleri hazır olduğunda etkinleştirilecektir."
            )
        )

        content.addView(
            infoCard(
                "Bildirimler",
                "Bu sürüm maç listesini uygulama açıkken yeniler. Anlık bildirimler henüz etkin değildir."
            )
        )
    }

    private fun renderConnectionError() {
        content.removeAllViews()

        content.addView(
            infoCard(
                "Maç verileri alınamadı.",
                "İnternet bağlantısını veya sunucu durumunu kontrol et.\n$BASE_URL"
            )
        )

        content.addView(
            makeButton("TEKRAR DENE") {
                loadMatches(true)
            }
        )
    }

    private fun verticalCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(CARD, 14)

            val params = LinearLayout.LayoutParams(
                -1,
                -2
            )

            params.bottomMargin = dp(10)
            layoutParams = params
        }
    }

    private fun infoCard(
        title: String,
        message: String
    ): LinearLayout {

        val card = verticalCard()

        card.addView(
            text(title, 15, WHITE, true)
        )

        card.addView(
            text(message, 13, MUTED)
        )

        return card
    }

    private fun sectionTitle(
        value: String,
        color: Int
    ): TextView {
        return text(value, 13, color, true).apply {
            setPadding(0, dp(16), 0, dp(8))
        }
    }

    private fun makeButton(
        value: String,
        action: () -> Unit
    ): TextView {

        return TextView(this).apply {
            text = value
            gravity = Gravity.CENTER
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BG)
            background = rounded(GREEN, 10)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { action() }

            val params = LinearLayout.LayoutParams(
                -1,
                -2
            )

            params.topMargin = dp(10)
            layoutParams = params
        }
    }

    private fun text(
        value: String,
        size: Int,
        color: Int,
        bold: Boolean = false
    ): TextView {

        return TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }

            setPadding(0, dp(3), 0, dp(3))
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
        return (
            value * resources.displayMetrics.density
        ).toInt()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        currentPage = "matches"
        selectedMatch = null
        renderPage()
    }
}
