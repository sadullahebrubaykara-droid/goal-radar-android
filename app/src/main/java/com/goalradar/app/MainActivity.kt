
package com.goalradar.app

import android.app.AlertDialog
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
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private lateinit var root: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var matchList: LinearLayout
    private lateinit var statusText: TextView

    private var currentPage = "matches"

    @Volatile
    private var loading = false

    private val green = Color.rgb(22, 199, 132)
    private val red = Color.rgb(229, 72, 77)
    private val bg = Color.rgb(16, 24, 32)
    private val cardColor = Color.rgb(27, 39, 49)
    private val muted = Color.rgb(170, 180, 190)

    private val refreshTask = object : Runnable {
        override fun run() {
            if (currentPage == "matches") loadMatches()
            handler.postDelayed(this, 120000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        showSplashScreen()

        handler.postDelayed({
            buildApplication()
            showMatchesPage()
            loadMatches()
            showDisclaimer()
        }, 1800)
    }

    // AÇILIŞ EKRANI
    // Görsel kırpılmaz ve en-boy oranı korunur.
    private fun showSplashScreen() {
        val splash = FrameLayout(this).apply {
            setBackgroundColor(bg)
        }

        val image = ImageView(this).apply {
            setImageResource(R.drawable.file_0000000017fc8210836125e03078ab95)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = false
            setBackgroundColor(bg)
        }

        splash.addView(
            image,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        setContentView(splash)
    }

    private fun showDisclaimer() {
        val prefs = getSharedPreferences("gol_pusula", MODE_PRIVATE)

        if (prefs.getBoolean("disclaimer_seen", false)) return

        AlertDialog.Builder(this)
            .setTitle("Bilgilendirme")
            .setMessage(
                "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. " +
                "Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez."
            )
            .setCancelable(false)
            .setPositiveButton("Kabul ediyorum") { _, _ ->
                prefs.edit().putBoolean("disclaimer_seen", true).apply()
            }
            .show()
    }

    private fun buildApplication() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(18), dp(16), dp(12))
        }

        val title = TextView(this).apply {
            text = "GOL PUSULA"
            textSize = 27f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(green)
        }

        val subtitle = TextView(this).apply {
            text = "CANLI FUTBOL ANALİZİ"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }

        statusText = TextView(this).apply {
            text = "Maçlar yükleniyor..."
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(muted)
            setPadding(0, dp(8), 0, 0)
        }

        header.addView(title)
        header.addView(subtitle)
        header.addView(statusText)

        content = FrameLayout(this)

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(cardColor)
            setPadding(0, dp(8), 0, dp(8))
        }

        addNavButton(bottom, "⚽\nMaçlar", "matches")
        addNavButton(bottom, "✦\nYapay Zekâ", "ai")
        addNavButton(bottom, "●\nProfil", "profile")

        root.addView(header)

        root.addView(
            content,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(
            bottom,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(62)
            )
        )

        setContentView(root)
    }

    private fun addNavButton(
        parent: LinearLayout,
        label: String,
        page: String
    ) {
        val button = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f)
            setOnClickListener { navigate(page) }
        }

        parent.addView(button)
    }

    private fun navigate(page: String) {
        currentPage = page

        when (page) {
            "matches" -> showMatchesPage()
            "ai" -> showAiPage()
            "profile" -> showProfilePage()
        }
    }

    private fun showMatchesPage() {
        content.removeAllViews()

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val refresh = Button(this).apply {
            text = "MAÇLARI YENİLE"
            setTextColor(Color.WHITE)
            setBackgroundColor(green)
            setOnClickListener { loadMatches() }
        }

        matchList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(20))
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(matchList)
        }

        page.addView(refresh)

        page.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        content.addView(page)
    }

    private fun showAiPage() {
        content.removeAllViews()

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(20))
        }

        val title = makeText("GOL PUSULA ASİSTAN", 22f, green, true)
        title.gravity = Gravity.CENTER

        val info = makeText(
            "Futbol analiz asistanı",
            16f,
            Color.WHITE,
            true
        )
        info.gravity = Gravity.CENTER

        val description = makeText(
            "Burada maçlar, istatistikler ve tahminler hakkında " +
                "sorularını yanıtlayacak yapay zekâ yardımcısı bulunacak.\n\n" +
                "Yapay zekâ bağlantısı henüz etkin değil. " +
                "Bu ekrandaki bilgiler gerçek zamanlı yapay zekâ yanıtı değildir.",
            14f,
            muted
        )
        description.gravity = Gravity.CENTER
        description.setPadding(0, dp(20), 0, dp(20))

        val button = Button(this).apply {
            text = "MAÇLARA DÖN"
            setOnClickListener { navigate("matches") }
        }

        page.addView(title)
        page.addView(info)
        page.addView(description)
        page.addView(button)

        content.addView(page)
    }

    private fun showProfilePage() {
        content.removeAllViews()

        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(20))
        }

        val title = makeText("PROFİLİM", 24f, green, true)
        title.gravity = Gravity.CENTER

        val account = makeText(
            "Üyelik ve hesap bilgileri",
            16f,
            Color.WHITE,
            true
        )
        account.setPadding(0, dp(24), 0, dp(12))

        val status = makeText(
            "Üyelik durumu: Ücretsiz",
            15f,
            muted
        )

        val premium = Button(this).apply {
            text = "PREMIUM ÜYELİĞİ KEŞFET"
            setOnClickListener { showPremiumPage() }
        }

        val login = Button(this).apply {
            text = "HESAP SİSTEMİ YAKINDA"
            isEnabled = false
        }

        page.addView(title)
        page.addView(account)
        page.addView(status)
        page.addView(premium)
        page.addView(login)

        content.addView(page)
    }

    private fun showPremiumPage() {
        AlertDialog.Builder(this)
            .setTitle("Gol Pusula Premium")
            .setMessage(
                "Premium üyelik sistemi planlanmaktadır.\n\n" +
                    "Ücretlendirme ve ödeme sistemi henüz etkin değildir."
            )
            .setPositiveButton("Tamam", null)
            .show()
    }

    // BACKEND BAĞLANTISI
    private fun loadMatches() {
        if (loading) return

        loading = true

        if (currentPage == "matches" && ::statusText.isInitialized) {
            statusText.text = "Maçlar güncelleniyor..."
        }

        executor.execute {
            var connection: HttpURLConnection? = null

            try {
                connection = URL(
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
                } ?: throw Exception("Sunucudan yanıt alınamadı")

                val response = stream.bufferedReader().use { it.readText() }

                if (code !in 200..299) {
                    throw Exception("HTTP $code")
                }

                val json = JSONObject(response)
                val matches = extractMatches(json)

                runOnUiThread {
                    if (currentPage == "matches" && ::matchList.isInitialized) {
                        matchList.removeAllViews()

                        if (matches.isEmpty()) {
                            statusText.text = "Gösterilecek maç bulunamadı"
                            addMessage("Şu anda gösterilecek maç bulunmuyor.")
                        } else {
                            statusText.text = "${matches.size} maç bulundu"
                            matches.forEach { addMatchCard(it) }
                        }
                    }

                    loading = false
                }

            } catch (e: Exception) {
                runOnUiThread {
                    if (currentPage == "matches" && ::statusText.isInitialized) {
                        statusText.text = "Bağlantı hatası: ${e.message}"

                        if (::matchList.isInitialized &&
                            matchList.childCount == 0
                        ) {
                            addMessage(
                                "Sunucuya bağlanılamadı. Daha sonra tekrar deneyin."
                            )
                        }
                    }

                    loading = false
                }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun extractMatches(json: JSONObject): List<JSONObject> {
        val array = json.optJSONArray("matches")
            ?: json.optJSONArray("data")
            ?: json.optJSONArray("fixtures")
            ?: return emptyList()

        val result = mutableListOf<JSONObject>()

        for (i in 0 until array.length()) {
            array.optJSONObject(i)?.let { result.add(it) }
        }

        return result
    }

    private fun addMatchCard(match: JSONObject) {
        val home = firstString(
            match,
            "home_team", "homeTeam", "home", "ev", "ev_sahibi"
        ).ifBlank { "Ev sahibi" }

        val away = firstString(
            match,
            "away_team", "awayTeam", "away", "deplasman", "misafir"
        ).ifBlank { "Deplasman" }

        val league = firstString(
            match,
            "league_name", "league", "lig", "competition"
        )

        val homeScore = firstString(
            match,
            "home_score", "homeScore", "evskoru", "ev_skoru"
        ).ifBlank { "-" }

        val awayScore = firstString(
            match,
            "away_score", "awayScore", "deplasmanskoru", "deplasman_skoru"
        ).ifBlank { "-" }

        val status = firstString(
            match, "status", "durum"
        ).ifBlank { "Scheduled" }

        val minute = firstString(
            match, "minute", "dakika"
        )

        val liveStatuses = listOf(
            "live", "in_play", "1h", "2h", "ht",
            "extra_time", "live_in_progress", "canlı", "oynanıyor"
        )

        val live = match.optBoolean("live", false) ||
            match.optBoolean("canlı", false) ||
            liveStatuses.contains(status.lowercase(Locale.ROOT))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(cardColor, 16)
        }

        val leagueText = makeText(
            league.ifBlank { "FUTBOL MAÇI" },
            12f,
            muted,
            true
        )
        leagueText.gravity = Gravity.CENTER

        val dateText = makeText(formatKickoff(match), 12f, muted)
        dateText.gravity = Gravity.CENTER
        dateText.setPadding(0, dp(6), 0, dp(8))

        val label = makeText(
            if (live) {
                "● CANLI ${minute.takeIf {
                    it.isNotBlank() && it != "null"
                } ?: ""}"
            } else {
                statusLabel(status)
            },
            12f,
            if (live) green else muted,
            true
        )
        label.gravity = Gravity.CENTER

        val teams = makeText(
            "$home\n\n$away",
            18f,
            Color.WHITE,
            true
        )
        teams.gravity = Gravity.CENTER
        teams.setPadding(0, dp(12), 0, dp(8))

        val score = makeText(
            "$homeScore  -  $awayScore",
            22f,
            green,
            true
        )
        score.gravity = Gravity.CENTER

        val divider = View(this).apply {
            setBackgroundColor(Color.DKGRAY)
        }

        val predictionTitle = makeText(
            "GOL TAHMİNLERİ",
            14f,
            Color.WHITE,
            true
        )
        predictionTitle.setPadding(0, dp(14), 0, dp(8))

        val analysis = match.optJSONObject("analysis")
            ?: match.optJSONObject("analiz")
            ?: match.optJSONObject("predictions")
            ?: match.optJSONObject("tahminler")

        if (analysis == null) {
            val waiting = makeText(
                "Gerçek tahmin verisi bekleniyor.",
                12f,
                muted
            )
            waiting.gravity = Gravity.CENTER
            waiting.setPadding(0, dp(8), 0, dp(8))
            card.addView(waiting)
        } else {
            addPrediction(
                card,
                "İLK YARIDA GOL",
                analysis,
                listOf(
                    "first_half_goal_yes",
                    "first_half_goal_probability",
                    "firstHalfGoalProbability",
                    "ilk_yari_gol_olur",
                    "ilkYariGol"
                ),
                listOf(
                    "first_half_goal_no",
                    "first_half_no_probability",
                    "firstHalfNoProbability",
                    "ilk_yari_gol_olmaz"
                )
            )

            addPrediction(
                card,
                "MAÇIN KALANINDA GOL",
                analysis,
                listOf(
                    "remaining_goal_yes",
                    "remaining_goal_probability",
                    "remainingMatchGoalProbability",
                    "kalan_gol_olur",
                    "mac_kalan_gol"
                ),
                listOf(
                    "remaining_goal_no",
                    "remaining_no_probability",
                    "remainingMatchNoProbability",
                    "kalan_gol_olmaz"
                )
            )
        }

        card.addView(leagueText, 0)
        card.addView(dateText, 1)
        card.addView(label, 2)
        card.addView(teams, 3)
        card.addView(score, 4)

        card.addView(
            divider,
            5,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1)
            )
        )

        card.addView(predictionTitle, 6)

        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        params.bottomMargin = dp(12)

        matchList.addView(card, params)
    }

    private fun addPrediction(
        card: LinearLayout,
        title: String,
        analysis: JSONObject,
        yesKeys: List<String>,
        noKeys: List<String>
    ) {
        val yes = findProbability(analysis, yesKeys)
        var no = findProbability(analysis, noKeys)

        if (yes != null && no == null) {
            no = 100.0 - yes
        }

        val heading = makeText(title, 12f, Color.WHITE, true)
        heading.setPadding(0, dp(8), 0, dp(6))
        card.addView(heading)

        if (yes == null || no == null) {
            val waiting = makeText(
                "Tahmin yüzdeleri henüz mevcut değil.",
                12f,
                muted
            )
            card.addView(waiting)
            return
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val yesText = makeText(
            "OLUR  ${yes.toInt()}%",
            12f,
            green,
            true
        )

        val noText = makeText(
            "OLMAZ  ${no.toInt()}%",
            12f,
            red,
            true
        )

        row.addView(
            yesText,
            LinearLayout.LayoutParams(0, dp(28), 1f)
        )

        row.addView(
            noText,
            LinearLayout.LayoutParams(0, dp(28), 1f)
        )

        card.addView(row)

        val bars = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val yesBar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = yes.toInt()
            progressTintList =
                android.content.res.ColorStateList.valueOf(green)
        }

        val noBar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = no.toInt()
            progressTintList =
                android.content.res.ColorStateList.valueOf(red)
        }

        bars.addView(
            yesBar,
            LinearLayout.LayoutParams(0, dp(8), 1f).apply {
                rightMargin = dp(4)
            }
        )

        bars.addView(
            noBar,
            LinearLayout.LayoutParams(0, dp(8), 1f).apply {
                leftMargin = dp(4)
            }
        )

        card.addView(bars)
    }

    private fun findProbability(
        source: JSONObject,
        keys: List<String>
    ): Double? {
        for (key in keys) {
            if (!source.has(key)) continue

            val value = source.opt(key)

            val number = when (value) {
                is Number -> value.toDouble()
                is String -> value.replace("%", "").replace(",", ".")
                    .toDoubleOrNull()
                else -> null
            } ?: continue

            val percent = if (number in 0.0..1.0) {
                number * 100.0
            } else {
                number
            }

            if (percent in 0.0..100.0) return percent
        }

        return null
    }

    private fun firstString(
        json: JSONObject,
        vararg keys: String
    ): String {
        for (key in keys) {
            if (!json.has(key)) continue

            val value = json.opt(key)

            if (value == null || value == JSONObject.NULL) continue

            val result = value.toString()

            if (result.isNotBlank() && result != "null") {
                return result
            }
        }

        return ""
    }

    private fun formatKickoff(match: JSONObject): String {
        val value = firstString(
            match,
            "kickoff_utc",
            "kickoff",
            "datetime",
            "başlangıç",
            "start_time"
        )

        if (value.isBlank()) return "Saat bilgisi yok"

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd HH:mm:ss"
        )

        for (pattern in patterns) {
            try {
                val input = SimpleDateFormat(pattern, Locale.US)
                input.timeZone = TimeZone.getTimeZone("UTC")

                val date = input.parse(value) ?: continue

                val output = SimpleDateFormat(
                    "dd.MM.yyyy  HH:mm",
                    Locale("tr", "TR")
                )

                output.timeZone =
                    TimeZone.getTimeZone("Europe/Istanbul")

                return output.format(date)

            } catch (_: Exception) {
                // Try the next date format.
            }
        }

        return value
    }

    private fun statusLabel(status: String): String {
        return when (status.lowercase(Locale.ROOT)) {
            "scheduled", "not_started", "başlamadı" -> "BAŞLAMADI"
            "ft", "finished", "completed", "maç bitti" -> "MAÇ BİTTİ"
            "ht", "half_time", "devre arası" -> "DEVRE ARASI"
            "postponed", "ertelendi" -> "ERTELENDİ"
            "cancelled", "canceled", "iptal" -> "İPTAL"
            "pens", "penalties" -> "PENALTILAR"
            else -> status.uppercase(Locale("tr", "TR"))
        }
    }

    private fun addMessage(message: String) {
        val text = makeText(message, 15f, Color.WHITE)
        text.gravity = Gravity.CENTER
        text.setPadding(dp(20), dp(30), dp(20), dp(30))
        matchList.addView(text)
    }

    private fun makeText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }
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

    override fun onResume() {
        super.onResume()

        handler.removeCallbacks(refreshTask)
        handler.postDelayed(refreshTask, 120000)
    }

    override fun onPause() {
        handler.removeCallbacks(refreshTask)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacks(refreshTask)
        executor.shutdown()
        super.onDestroy()
    }
}
