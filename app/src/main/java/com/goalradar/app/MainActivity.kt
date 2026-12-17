
package com.goalradar.app

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : AppCompatActivity() {

    companion object {
        private const val REFRESH_INTERVAL = 120000L
        private const val NOTIFICATION_REQUEST_CODE = 1001

        private const val BG = 0xFF101820.toInt()
        private const val CARD = 0xFF1B2933.toInt()
        private const val GREEN = 0xFF16C784.toInt()
        private const val RED = 0xFFF05252.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val MUTED = 0xFFA8B4BE.toInt()
        private const val BLUE = 0xFF4DA3FF.toInt()
    }

    private val repository by lazy {
        MatchRepository()
    }

    private val handler = Handler(Looper.getMainLooper())
    private val matches = mutableListOf<Match>()

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var statusText: TextView

    private var selectedMatch: Match? = null
    private var selectedAnalysis: AnalysisResponse? = null
    private var currentPage = "matches"
    private var loading = false
    private var detailLoading = false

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
        requestNotificationPermissionIfNeeded()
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
        super.onDestroy()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_REQUEST_CODE
            )
        }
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

        header.addView(text("GOL PUSULA", 23, GREEN, true))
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
                setTextColor(
                    if (currentPage == item.second) GREEN else WHITE
                )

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

        lifecycleScope.launch {
            try {
                val result = repository.loadTodayMatches()

                if (result.success && result.data != null) {
                    matches.clear()
                    matches.addAll(result.data)

                    matches.sortWith(
                        compareByDescending<Match> {
                            it.isLive && !it.isFinished
                        }.thenBy {
                            it.isFinished
                        }.thenBy {
                            it.kickoff.orEmpty()
                        }
                    )

                    statusText.text =
                        "Bağlantı başarılı • ${matches.size} maç"

                    renderPage()
                } else {
                    statusText.text =
                        result.message ?: "Maç verisi alınamadı."

                    if (matches.isEmpty()) {
                        renderConnectionError(
                            result.message
                                ?: "Sunucudan maç verisi alınamadı."
                        )
                    }
                }
            } catch (e: Exception) {
                statusText.text =
                    "Bağlantı hatası: ${e.localizedMessage ?: "Bilinmiyor"}"

                if (matches.isEmpty()) {
                    renderConnectionError(
                        e.localizedMessage ?: "Bağlantı kurulamadı."
                    )
                }
            } finally {
                loading = false
            }
        }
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

        content.addView(text("Maçlar", 21, WHITE, true))
        content.addView(
            text("Canlı karşılaşmalar ve günün fikstürü", 12, MUTED)
        )

        val liveMatches = matches.filter {
            it.isLive && !it.isFinished
        }

        val upcomingMatches = matches.filter {
            !it.isLive && !it.isFinished
        }

        val finishedMatches = matches.filter {
            it.isFinished
        }

        if (liveMatches.isNotEmpty()) {
            content.addView(sectionTitle("● CANLI MAÇLAR", GREEN))
            liveMatches.forEach {
                content.addView(matchCard(it))
            }
        }

        content.addView(sectionTitle("BAŞLAYACAK MAÇLAR", BLUE))

        if (upcomingMatches.isEmpty()) {
            content.addView(
                infoCard(
                    "Başlayacak maç yok",
                    "Yeni fikstür verisi geldiğinde burada gösterilecek."
                )
            )
        } else {
            upcomingMatches.forEach {
                content.addView(matchCard(it))
            }
        }

        if (finishedMatches.isNotEmpty()) {
            content.addView(sectionTitle("BİTEN MAÇLAR", MUTED))
            finishedMatches.forEach {
                content.addView(matchCard(it))
            }
        }

        if (matches.isEmpty()) {
            content.addView(
                infoCard(
                    "Şu anda maç bulunamadı.",
                    "Sunucudan maç verisi geldiğinde burada görünecek."
                )
            )
        }

        content.addView(makeButton("ŞİMDİ YENİLE") {
            loadMatches(true)
        })

        content.addView(
            text(
                "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez.",
                11,
                MUTED
            )
        )
    }

    private fun matchCard(match: Match): LinearLayout {
        val card = verticalCard()

        card.setOnClickListener {
            selectedMatch = match
            selectedAnalysis = null
            currentPage = "detail"
            loadMatchAnalysis(match.id)
            renderPage()
        }

        val country = match.league.country
            ?: match.homeTeam.country
            ?: ""

        card.addView(
            text(
                "$country • ${match.league.name}",
                11,
                MUTED
            )
        )

        val matchState = when {
            match.isFinished -> "MAÇ TAMAMLANDI"

            match.isLive -> {
                val minute = match.minute?.let { "$it'" } ?: "CANLI"
                val added = match.addedTime?.let { "+$it" } ?: ""
                "● CANLI $minute$added"
            }

            match.status == MatchStatus.POSTPONED -> "ERTELENDİ"
            match.status == MatchStatus.CANCELLED -> "İPTAL"

            else -> formatKickoff(match.kickoff)
        }

        card.addView(
            text(
                matchState,
                12,
                if (match.isLive) GREEN else MUTED,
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
            text(match.homeTeam.name, 15, WHITE, true)
        )

        names.addView(
            text(match.awayTeam.name, 15, WHITE, true)
        )

        teams.addView(
            names,
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        teams.addView(
            text(
                "${match.score.home ?: "-"} : ${match.score.away ?: "-"}",
                20,
                WHITE,
                true
            )
        )

        card.addView(teams)

        card.addView(
            predictionLine(
                "İlk yarının kalanında gol",
                match.firstHalfPrediction?.prediction
            )
        )

        card.addView(
            predictionLine(
                "Maçın kalanında gol",
                match.remainingMatchPrediction?.prediction
            )
        )

        return card
    }

    private fun predictionLine(
        title: String,
        prediction: Prediction?
    ): LinearLayout {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }

        layout.addView(text(title, 12, MUTED))

        val yes = prediction?.yesPercentage
        val no = prediction?.noPercentage

        if (yes == null || no == null) {
            layout.addView(
                text(
                    "Tahmin verisi henüz mevcut değil",
                    12,
                    MUTED
                )
            )
            return layout
        }

        val safeYes = yes.toInt().coerceIn(0, 100)
        val safeNo = no.toInt().coerceIn(0, 100)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        row.addView(
            text("OLUR $safeYes%", 12, GREEN, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        row.addView(
            text("OLMAZ $safeNo%", 12, RED, true)
        )

        layout.addView(row)

        val bar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = safeYes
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

    private fun loadMatchAnalysis(matchId: String) {
        if (detailLoading) return

        detailLoading = true

        lifecycleScope.launch {
            try {
                val result = repository.loadMatchAnalysis(matchId)

                if (result.success && result.data != null) {
                    selectedAnalysis = result.data
                    renderPage()
                }
            } catch (_: Exception) {
                // Analiz alınamazsa maç verisi gösterilmeye devam eder.
            } finally {
                detailLoading = false
            }
        }
    }

    private fun renderDetail() {
        content.removeAllViews()

        val match = selectedMatch ?: run {
            currentPage = "matches"
            renderMatches()
            return
        }

        content.addView(makeButton("← MAÇLARA DÖN") {
            currentPage = "matches"
            selectedMatch = null
            selectedAnalysis = null
            renderPage()
        })

        content.addView(
            text(
                "${match.homeTeam.name}  ${match.score.home ?: "-"} : ${match.score.away ?: "-"}  ${match.awayTeam.name}",
                19,
                WHITE,
                true
            )
        )

        content.addView(
            text(
                "${match.league.country ?: ""} • ${match.league.name} • ${match.status.name}",
                12,
                MUTED
            )
        )

        content.addView(sectionTitle("İLK YARIDA GOL", GREEN))

        content.addView(
            predictionLine(
                "Kalan ilk yarı süresinde gol",
                match.firstHalfPrediction?.prediction
            )
        )

        content.addView(sectionTitle("MAÇIN KALANINDA GOL", BLUE))

        content.addView(
            predictionLine(
                "Maç bitene kadar gol",
                match.remainingMatchPrediction?.prediction
            )
        )

        if (detailLoading) {
            content.addView(
                text("Analiz güncelleniyor...", 12, MUTED)
            )
        }

        val statistics =
            selectedAnalysis?.statistics ?: match.statistics

        content.addView(sectionTitle("MAÇ İSTATİSTİKLERİ", BLUE))

        if (statistics == null) {
            content.addView(
                infoCard(
                    "İstatistik verisi bulunamadı",
                    "Sunucu bu maç için henüz istatistik göndermedi."
                )
            )
        } else {
            val statsText = buildString {
                appendLine(
                    "Topa sahip olma: ${statValue(statistics.homePossession)}% - ${statValue(statistics.awayPossession)}%"
                )
                appendLine(
                    "Şut: ${statValue(statistics.homeShots)} - ${statValue(statistics.awayShots)}"
                )
                appendLine(
                    "İsabetli şut: ${statValue(statistics.homeShotsOnTarget)} - ${statValue(statistics.awayShotsOnTarget)}"
                )
                appendLine(
                    "Korner: ${statValue(statistics.homeCorners)} - ${statValue(statistics.awayCorners)}"
                )
                appendLine(
                    "Tehlikeli atak: ${statValue(statistics.homeDangerousAttacks)} - ${statValue(statistics.awayDangerousAttacks)}"
                )
                appendLine(
                    "Sarı kart: ${statValue(statistics.homeYellowCards)} - ${statValue(statistics.awayYellowCards)}"
                )
                append(
                    "Kırmızı kart: ${statValue(statistics.homeRedCards)} - ${statValue(statistics.awayRedCards)}"
                )
            }

            content.addView(
                infoCard("Ev sahibi - Deplasman", statsText)
            )
        }
    }

    private fun renderStats() {
        content.removeAllViews()

        content.addView(text("İstatistikler", 21, WHITE, true))

        content.addView(
            infoCard(
                "Maç verileri",
                "Toplam maç: ${matches.size}\n" +
                    "Canlı maç: ${matches.count { it.isLive && !it.isFinished }}\n" +
                    "Başlayacak maç: ${matches.count { !it.isLive && !it.isFinished }}\n" +
                    "Tamamlanan maç: ${matches.count { it.isFinished }}"
            )
        )

        content.addView(
            infoCard(
                "Tahmin başarı oranı",
                "Doğrulanmış tahmin geçmişi henüz bağlanmadığı için başarı yüzdesi gösterilmiyor. Gerçek sonuçlar alınmadan oran üretilmeyecek."
            )
        )

        content.addView(makeButton("MAÇLARI YENİLE") {
            loadMatches(true)
        })
    }

    private fun renderHelp() {
        content.removeAllViews()

        content.addView(text("Yardım", 21, WHITE, true))

        content.addView(
            infoCard(
                "Gol Pusula nasıl çalışır?",
                "Maçlar sunucudan alınır. Tahmin yüzdeleri yalnızca sunucudan gerçek analiz verisi geldiğinde gösterilir."
            )
        )

        content.addView(
            infoCard(
                "Önemli bilgilendirme",
                "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez."
            )
        )

        content.addView(
            infoCard(
                "Destek",
                "Destek talebi özelliği henüz bu ekrana bağlanmadı."
            )
        )
    }

    private fun renderProfile() {
        content.removeAllViews()

        content.addView(text("Profil", 21, WHITE, true))

        content.addView(
            infoCard(
                "Hesap sistemi",
                "Kayıt ve giriş servisleri henüz bu ekrana bağlanmadı."
            )
        )

        content.addView(
            infoCard(
                "Bildirimler",
                "Firebase bildirim altyapısı uygulamaya eklenmiştir. Otomatik tahmin bildirimleri için cihaz token'ının backend'e kaydedilmesi ve sunucu gönderiminin tamamlanması gerekir."
            )
        )
    }

    private fun renderConnectionError(message: String) {
        content.removeAllViews()

        content.addView(
            infoCard(
                "Maç verileri alınamadı.",
                message
            )
        )

        content.addView(makeButton("TEKRAR DENE") {
            loadMatches(true)
        })
    }

    private fun formatKickoff(value: String?): String {
        if (value.isNullOrBlank()) {
            return "Başlama saati bekleniyor"
        }

        return try {
            val inputFormats = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd HH:mm:ss",
                "yyyy-MM-dd'T'HH:mm:ssXXX"
            )

            var date: Date? = null

            for (pattern in inputFormats) {
                try {
                    val parser = SimpleDateFormat(
                        pattern,
                        Locale.US
                    ).apply {
                        timeZone = TimeZone.getTimeZone("UTC")
                    }

                    date = parser.parse(value)

                    if (date != null) break
                } catch (_: Exception) {
                    // Bir sonraki tarih biçimini dene.
                }
            }

            if (date == null) {
                value
            } else {
                SimpleDateFormat(
                    "dd.MM.yyyy HH:mm",
                    Locale("tr", "TR")
                ).format(date)
            }
        } catch (_: Exception) {
            value
        }
    }

    private fun statValue(value: Number?): String {
        return value?.toString() ?: "-"
    }

    private fun verticalCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(CARD, 14)

            val params = LinearLayout.LayoutParams(-1, -2)
            params.bottomMargin = dp(10)
            layoutParams = params
        }
    }

    private fun infoCard(
        title: String,
        message: String
    ): LinearLayout {
        val card = verticalCard()
        card.addView(text(title, 15, WHITE, true))
        card.addView(text(message, 13, MUTED))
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

            val params = LinearLayout.LayoutParams(-1, -2)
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
        return (value * resources.displayMetrics.density).toInt()
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (currentPage != "matches") {
            currentPage = "matches"
            selectedMatch = null
            selectedAnalysis = null
            renderPage()
        } else {
            super.onBackPressed()
        }
    }
}
