
package com.goalradar.app

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val repository = MatchRepository()
    private val activityScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var pageTitle: TextView

    private var matches: List<Match> = emptyList()
    private var selectedMatch: Match? = null
    private var currentPage = "matches"
    private var loading = false
    private var lastError: String? = null

    private val green = Color.rgb(25, 160, 90)
    private val red = Color.rgb(210, 55, 55)
    private val dark = Color.rgb(18, 25, 39)
    private val panel = Color.rgb(31, 42, 59)
    private val white = Color.WHITE
    private val muted = Color.rgb(180, 190, 205)

    private val refreshHandler =
        android.os.Handler(android.os.Looper.getMainLooper())

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (currentPage == "matches") {
                loadMatches()
            }
            refreshHandler.postDelayed(this, 120000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        createLayout()
        handleNotificationIntent(intent)
        loadMatches()

        refreshHandler.postDelayed(refreshRunnable, 120000L)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: android.content.Intent?) {
        val matchId = intent?.getStringExtra(
            NotificationService.EXTRA_MATCH_ID
        ) ?: return

        openMatch(matchId)
    }

    private fun createLayout() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(dark)
            setPadding(16, 12, 16, 8)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 8, 4, 12)
        }

        val brand = TextView(this).apply {
            text = "⚽ GOL PUSULA"
            textSize = 23f
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
        }

        pageTitle = TextView(this).apply {
            text = "Canlı maç analizleri"
            textSize = 13f
            setTextColor(muted)
        }

        header.addView(brand)
        header.addView(pageTitle)

        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8, 0, 20)
        }

        scroll.addView(content)

        val navigation = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 4)
        }

        navigation.addView(navButton("Maçlar") { showMatches() })
        navigation.addView(navButton("İstatistik") { showStatistics() })
        navigation.addView(navButton("Yardım") { showHelp() })
        navigation.addView(navButton("Profil") { showProfile() })

        root.addView(header)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        root.addView(navigation)

        setContentView(root)
    }

    private fun navButton(
        label: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            setTextColor(white)
            setOnClickListener { action() }

            layoutParams = LinearLayout.LayoutParams(
                0,
                52,
                1f
            )
        }
    }

    private fun loadMatches() {
        if (loading) return

        loading = true
        lastError = null

        if (currentPage == "matches") {
            content.removeAllViews()
            addText("Maçlar yükleniyor...", 15f, muted)
        }

        activityScope.launch {
            try {
                val result = repository.loadTodayMatches()

                if (result.success && result.data != null) {
                    matches = result.data
                    lastError = null
                } else {
                    lastError = result.message ?: "Maçlar alınamadı."
                }
            } catch (e: Exception) {
                lastError = e.localizedMessage ?: "Bağlantı hatası."
            } finally {
                loading = false

                if (currentPage == "matches") {
                    showMatches()
                } else if (currentPage == "detail") {
                    selectedMatch?.let {
                        showMatchDetail(it)
                    }
                }
            }
        }
    }

    private fun showMatches() {
        currentPage = "matches"
        selectedMatch = null
        pageTitle.text = "Canlı maçlar ve günlük fikstür"
        content.removeAllViews()

        addSectionTitle("GOL PUSULA")

        addText(
            "Tahminler bilgilendirme amaçlıdır. Kesin sonuç garantisi vermez.",
            12f,
            muted
        )

        val liveMatches = matches.filter {
            it.isLive && !it.isFinished
        }

        val upcomingMatches = matches.filter {
            !it.isLive && !it.isFinished &&
                it.status != MatchStatus.CANCELLED &&
                it.status != MatchStatus.POSTPONED
        }

        val finishedMatches = matches.filter {
            it.isFinished ||
                it.status == MatchStatus.FINISHED
        }

        if (loading && matches.isEmpty()) {
            addText("Maçlar yükleniyor...", 15f, muted)
            return
        }

        lastError?.let {
            addText("Sunucu: $it", 13f, red)
            addButton("Tekrar dene") { loadMatches() }
        }

        addSectionTitle("🔴 CANLI MAÇLAR (${liveMatches.size})")

        if (liveMatches.isEmpty()) {
            addText("Şu anda canlı maç bulunmuyor.", 13f, muted)
        } else {
            liveMatches.forEach { match ->
                addMatchCard(match)
            }
        }

        addSectionTitle("BAŞLAYACAK MAÇLAR (${upcomingMatches.size})")

        if (upcomingMatches.isEmpty()) {
            addText("Başlayacak maç bulunamadı.", 13f, muted)
        } else {
            upcomingMatches.forEach { match ->
                addMatchCard(match)
            }
        }

        addSectionTitle("BİTEN MAÇLAR (${finishedMatches.size})")

        finishedMatches.take(10).forEach { match ->
            addMatchCard(match)
        }

        addButton("↻ Maçları yenile") {
            loadMatches()
        }
    }

    private fun addMatchCard(match: Match) {
        val card = createCard()

        val leagueName = buildString {
            append(match.league.country)
            if (match.league.country.isNotBlank()) append(" • ")
            append(match.league.name)
        }

        card.addView(
            textView(
                leagueName,
                12f,
                muted
            )
        )

        val statusText = when {
            match.isLive -> {
                "CANLI • ${match.minute ?: 0}'" +
                    (match.addedTime?.let { "+$it" } ?: "")
            }
            match.isFinished -> "MAÇ BİTTİ"
            else -> formatKickoff(match.kickoff)
        }

        card.addView(
            textView(
                statusText,
                12f,
                if (match.isLive) green else muted
            )
        )

        card.addView(
            textView(
                "${match.homeTeam.name}  ${match.score.home ?: "-"} : " +
                    "${match.score.away ?: "-"}  ${match.awayTeam.name}",
                16f,
                white,
                true
            )
        )

        if (match.isLive) {
            addPrediction(
                card,
                "İLK YARIDA KALAN SÜREDE GOL",
                match.firstHalfPrediction?.prediction?.yesPercentage,
                match.firstHalfPrediction?.prediction?.noPercentage
            )

            addPrediction(
                card,
                "MAÇIN KALANINDA GOL",
                match.remainingMatchPrediction?.prediction?.yesPercentage,
                match.remainingMatchPrediction?.prediction?.noPercentage
            )
        } else if (!match.isFinished) {
            card.addView(
                textView(
                    "Maç başladığında canlı analiz yapılacak.",
                    12f,
                    muted
                )
            )
        }

        val detailButton = button("Maç detayını aç") {
            openMatch(match.id)
        }

        card.addView(detailButton)
        content.addView(card)
    }

    private fun addPrediction(
        card: LinearLayout,
        title: String,
        yes: Double?,
        no: Double?
    ) {
        card.addView(
            textView(title, 12f, white, true)
        )

        if (yes == null || no == null) {
            card.addView(
                textView(
                    "Analiz verisi henüz bulunmuyor.",
                    12f,
                    muted
                )
            )
            return
        }

        val yesValue = yes.coerceIn(0.0, 100.0)
        val noValue = no.coerceIn(0.0, 100.0)

        card.addView(
            textView(
                "OLUR  ${yesValue.toInt()}%",
                14f,
                green,
                true
            )
        )

        card.addView(
            textView(
                "OLMAZ  ${noValue.toInt()}%",
                14f,
                red,
                true
            )
        )

        val bar = android.widget.ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = yesValue.toInt()
            progressTintList =
                android.content.res.ColorStateList.valueOf(green)
        }

        card.addView(
            bar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                12
            )
        )
    }

    private fun openMatch(matchId: String) {
        val match = matches.firstOrNull {
            it.id == matchId
        }

        if (match != null) {
            selectedMatch = match
            showMatchDetail(match)
        } else {
            currentPage = "detail"
            pageTitle.text = "Maç detayı"
            content.removeAllViews()
            addText("Maç bilgileri yükleniyor...", 15f, muted)

            activityScope.launch {
                try {
                    val result = repository.loadMatchDetail(matchId)

                    if (result.success && result.data != null) {
                        selectedMatch = result.data
                        matches = matches.filterNot {
                            it.id == matchId
                        } + result.data

                        showMatchDetail(result.data)
                    } else {
                        content.removeAllViews()
                        addText(
                            result.message ?: "Maç bulunamadı.",
                            14f,
                            red
                        )
                        addButton("Maçlara dön") {
                            showMatches()
                        }
                    }
                } catch (e: Exception) {
                    content.removeAllViews()
                    addText(
                        e.localizedMessage ?: "Maç alınamadı.",
                        14f,
                        red
                    )
                }
            }
        }
    }

    private fun showMatchDetail(match: Match) {
        currentPage = "detail"
        selectedMatch = match
        pageTitle.text = "Maç analizi"
        content.removeAllViews()

        addSectionTitle(match.league.name)

        addText(
            "${match.homeTeam.name}  ${match.score.home ?: "-"} : " +
                "${match.score.away ?: "-"}  ${match.awayTeam.name}",
            20f,
            white,
            true
        )

        addText(
            if (match.isLive) {
                "CANLI • ${match.minute ?: 0}'"
            } else if (match.isFinished) {
                "MAÇ TAMAMLANDI"
            } else {
                formatKickoff(match.kickoff)
            },
            13f,
            green
        )

        addSectionTitle("İLK YARI TAHMİNİ")

        addPrediction(
            content,
            "İlk yarının kalan bölümünde gol",
            match.firstHalfPrediction?.prediction?.yesPercentage,
            match.firstHalfPrediction?.prediction?.noPercentage
        )

        addSectionTitle("MAÇIN KALANI TAHMİNİ")

        addPrediction(
            content,
            "Maçın kalanında gol",
            match.remainingMatchPrediction?.prediction?.yesPercentage,
            match.remainingMatchPrediction?.prediction?.noPercentage
        )

        addSectionTitle("MAÇ İSTATİSTİKLERİ")

        val stats = match.statistics

        if (stats == null) {
            addText("İstatistik verisi henüz bulunmuyor.", 13f, muted)
        } else {
            addStat("Topla oynama", stats.homePossession, stats.awayPossession, "%")
            addStat("Şut", stats.homeShots, stats.awayShots)
            addStat("İsabetli şut", stats.homeShotsOnTarget, stats.awayShotsOnTarget)
            addStat("Korner", stats.homeCorners, stats.awayCorners)
            addStat("Tehlikeli atak", stats.homeDangerousAttacks, stats.awayDangerousAttacks)
            addStat("Atak", stats.homeAttacks, stats.awayAttacks)
            addStat("Sarı kart", stats.homeYellowCards, stats.awayYellowCards)
            addStat("Kırmızı kart", stats.homeRedCards, stats.awayRedCards)
        }

        addButton("Analizi yenile") {
            refreshMatchAnalysis(match.id)
        }

        addButton("Maç listesine dön") {
            showMatches()
        }
    }

    private fun refreshMatchAnalysis(matchId: String) {
        content.removeAllViews()
        addText("Analiz yenileniyor...", 14f, muted)

        activityScope.launch {
            try {
                val result = repository.loadMatchAnalysis(matchId)

                if (result.success && result.data != null) {
                    val updated = matches.firstOrNull {
                        it.id == matchId
                    }

                    if (updated != null) {
                        showMatchDetail(updated)
                    } else {
                        openMatch(matchId)
                    }
                } else {
                    content.removeAllViews()
                    addText(
                        result.message ?: "Analiz alınamadı.",
                        14f,
                        red
                    )
                    addButton("Tekrar dene") {
                        refreshMatchAnalysis(matchId)
                    }
                }
            } catch (e: Exception) {
                content.removeAllViews()
                addText(
                    e.localizedMessage ?: "Analiz bağlantı hatası.",
                    14f,
                    red
                )
            }
        }
    }

    private fun addStat(
        label: String,
        home: Number?,
        away: Number?,
        suffix: String = ""
    ) {
        val left = home?.let { "$it$suffix" } ?: "-"
        val right = away?.let { "$it$suffix" } ?: "-"

        addText(
            "$label:  $left  -  $right",
            13f,
            white
        )
    }

    private fun showStatistics() {
        currentPage = "stats"
        pageTitle.text = "Analiz istatistikleri"
        content.removeAllViews()

        addSectionTitle("MAÇ VERİLERİ")

        val liveCount = matches.count {
            it.isLive && !it.isFinished
        }

        val finishedCount = matches.count {
            it.isFinished
        }

        val upcomingCount = matches.count {
            !it.isLive && !it.isFinished
        }

        addStat("Toplam maç", matches.size, null)
        addStat("Canlı maç", liveCount, null)
        addStat("Başlayacak maç", upcomingCount, null)
        addStat("Tamamlanan maç", finishedCount, null)

        addSectionTitle("TAHMİN GEÇMİŞİ")

        addText(
            "Gerçekleşen tahminlerin başarı oranı, sunucuda doğrulanmış tahmin geçmişi ve maç sonuçlarıyla hesaplanmalıdır. Şu anda doğrulanmış geçmiş verisi bulunmadığı için başarı yüzdesi gösterilmiyor.",
            13f,
            muted
        )

        addButton("Verileri yenile") {
            loadMatches()
        }
    }

    private fun showHelp() {
        currentPage = "help"
        pageTitle.text = "Yardım ve destek"
        content.removeAllViews()

        addSectionTitle("GOL PUSULA YARDIM")

        addText(
            "Canlı maçlar, tahminler ve uygulama kullanımı hakkında yardım alabilirsin.",
            14f,
            white
        )

        addText(
            "Yapay zekâ sohbeti ve destek talebi için sunucu bağlantısı henüz tamamlanmadı. Bu ekranda henüz gönderilmiş bir destek talebi veya aktif AI bağlantısı bulunmuyor.",
            13f,
            muted
        )

        addButton("Maçlara dön") {
            showMatches()
        }
    }

    private fun showProfile() {
        currentPage = "profile"
        pageTitle.text = "Profil"
        content.removeAllViews()

        addSectionTitle("HESAP")

        addText(
            "Gol Pusula kullanıcı profili",
            16f,
            white,
            true
        )

        addText(
            "Kayıt, giriş, profil düzenleme ve Premium üyelik işlemleri için sunucu kimlik doğrulama sistemi henüz tamamlanmadı.",
            13f,
            muted
        )

        addText(
            "Üyelik: Ücretsiz temel sürüm",
            14f,
            green
        )

        addButton("Maçlara dön") {
            showMatches()
        }
    }

    private fun formatKickoff(value: String?): String {
        if (value.isNullOrBlank()) return "Başlama saati bekleniyor"

        return try {
            val parsed = try {
                SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss",
                    Locale.US
                ).parse(value)
            } catch (_: Exception) {
                SimpleDateFormat(
                    "yyyy-MM-dd HH:mm:ss",
                    Locale.US
                ).parse(value)
            }

            if (parsed == null) value
            else SimpleDateFormat(
                "dd.MM.yyyy HH:mm",
                Locale("tr", "TR")
            ).format(parsed)
        } catch (_: Exception) {
            value
        }
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(14, 14, 14, 14)

            background = GradientDrawable().apply {
                setColor(panel)
                cornerRadius = 18f
            }

            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )

            params.setMargins(0, 8, 0, 8)
            layoutParams = params
        }
    }

    private fun addSectionTitle(value: String) {
        val view = textView(
            value,
            16f,
            white,
            true
        )

        view.setPadding(0, 18, 0, 8)
        content.addView(view)
    }

    private fun addText(
        value: String,
        size: Float,
        color: Int,
        bold: Boolean = false
    ) {
        content.addView(
            textView(value, size, color, bold)
        )
    }

    private fun textView(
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
            setPadding(0, 5, 0, 5)
        }
    }

    private fun button(
        label: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setOnClickListener { action() }
        }
    }

    private fun addButton(
        label: String,
        action: () -> Unit
    ) {
        content.addView(button(label, action))
    }

    override fun onDestroy() {
        refreshHandler.removeCallbacks(refreshRunnable)
        activityScope.cancel()
        super.onDestroy()
    }
}
