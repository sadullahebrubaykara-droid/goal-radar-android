
package com.goalradar.app

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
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
    private val aiService = AiService()

    private val activityScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var pageTitle: TextView
    private lateinit var preferences: SharedPreferences

    private var matches: List<Match> = emptyList()
    private var predictionHistory: List<PredictionHistory> = emptyList()
    private var selectedMatch: Match? = null

    private var currentPage = "matches"
    private var loading = false
    private var lastError: String? = null

    private val aiConversation = mutableListOf<AiMessage>()

    private val green = Color.rgb(25, 160, 90)
    private val red = Color.rgb(210, 55, 55)
    private val dark = Color.rgb(18, 25, 39)
    private val panel = Color.rgb(31, 42, 59)
    private val white = Color.WHITE
    private val muted = Color.rgb(180, 190, 205)
    private val blue = Color.rgb(60, 135, 220)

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

        preferences = getSharedPreferences(
            "gol_pusula_settings",
            MODE_PRIVATE
        )

        createLayout()
        handleNotificationIntent(intent)
        loadMatches()

        refreshHandler.postDelayed(refreshRunnable, 120000L)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        val matchId = intent?.getStringExtra(
            NotificationService.EXTRA_MATCH_ID
        ) ?: return

        openMatch(matchId)
    }

    // --------------------------------------------------
    // ANA TASARIM VE NAVİGASYON
    // --------------------------------------------------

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

    // --------------------------------------------------
    // MAÇ VERİLERİ
    // --------------------------------------------------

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

                when (currentPage) {
                    "matches" -> showMatches()
                    "detail" -> selectedMatch?.let {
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
            "Bu uygulamadaki analiz ve tahminler bilgilendirme amaçlıdır. " +
                "Yatırım tavsiyesi değildir. Kesin sonuç garantisi vermez.",
            12f,
            muted
        )

        val liveMatches = matches.filter {
            it.isLive && !it.isFinished
        }

        val upcomingMatches = matches.filter {
            !it.isLive &&
                !it.isFinished &&
                it.status != MatchStatus.CANCELLED &&
                it.status != MatchStatus.POSTPONED
        }

        val finishedMatches = matches.filter {
            it.isFinished || it.status == MatchStatus.FINISHED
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
            liveMatches.forEach { addMatchCard(it) }
        }

        addSectionTitle("BAŞLAYACAK MAÇLAR (${upcomingMatches.size})")

        if (upcomingMatches.isEmpty()) {
            addText("Başlayacak maç bulunamadı.", 13f, muted)
        } else {
            upcomingMatches.forEach { addMatchCard(it) }
        }

        addSectionTitle("BİTEN MAÇLAR (${finishedMatches.size})")

        finishedMatches.take(10).forEach {
            addMatchCard(it)
        }

        addButton("↻ Maçları yenile") {
            loadMatches()
        }
    }

    private fun addMatchCard(match: Match) {
        val card = createCard()

        val country = match.league.country.orEmpty()
        val league = match.league.name.orEmpty()

        val leagueName = if (country.isNotBlank()) {
            "$country • $league"
        } else {
            league
        }

        card.addView(textView(leagueName, 12f, muted))

        val statusText = when {
            match.isLive ->
                "CANLI • ${match.minute ?: 0}'" +
                    (match.addedTime?.let { "+$it" } ?: "")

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
                "${match.homeTeam.name}  " +
                    "${match.score.home ?: "-"} : " +
                    "${match.score.away ?: "-"}  " +
                    "${match.awayTeam.name}",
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

        card.addView(
            button("Maç detayını aç") {
                openMatch(match.id)
            }
        )

        content.addView(card)
    }

    private fun addPrediction(
        card: LinearLayout,
        title: String,
        yes: Double?,
        no: Double?
    ) {
        card.addView(textView(title, 12f, white, true))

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

        val bar = ProgressBar(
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

    // --------------------------------------------------
    // MAÇ DETAYI VE ANALİZ
    // --------------------------------------------------

    private fun openMatch(matchId: String) {
        val match = matches.firstOrNull {
            it.id == matchId
        }

        if (match != null) {
            selectedMatch = match
            showMatchDetail(match)
            return
        }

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
                    addButton("Maçlara dön") { showMatches() }
                }
            } catch (e: Exception) {
                content.removeAllViews()
                addText(
                    e.localizedMessage ?: "Maç alınamadı.",
                    14f,
                    red
                )
                addButton("Maçlara dön") { showMatches() }
            }
        }
    }

    private fun showMatchDetail(match: Match) {
        currentPage = "detail"
        selectedMatch = match
        pageTitle.text = "Maç analizi"
        content.removeAllViews()

        addSectionTitle(match.league.name.orEmpty())

        addText(
            "${match.homeTeam.name}  " +
                "${match.score.home ?: "-"} : " +
                "${match.score.away ?: "-"}  " +
                "${match.awayTeam.name}",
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

        addButton("Bu maçı yapay zekâya sor") {
            showAiChat(match)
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
                    // Analiz cevabı alındı. Yeni analiz alanlarının
                    // Match modeline aktarılması repository/model
                    // eşleştirmesi gerektirir.
                    openMatch(matchId)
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
                addButton("Geri dön") {
                    selectedMatch?.let { showMatchDetail(it) }
                        ?: showMatches()
                }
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
        addText("$label:  $left  -  $right", 13f, white)
    }

    // --------------------------------------------------
    // GERÇEK TAHMİN GEÇMİŞİ VE İSTATİSTİK
    // --------------------------------------------------

    private fun showStatistics() {
        currentPage = "stats"
        pageTitle.text = "Tahmin istatistikleri"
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

        addButton("Tahmin geçmişini yükle") {
            loadPredictionHistory()
        }

        if (predictionHistory.isEmpty()) {
            addText(
                "Tahmin geçmişi henüz yüklenmedi veya kayıt bulunmuyor.",
                13f,
                muted
            )
            return
        }

        val completed = predictionHistory.filter {
            it.result == PredictionResult.CORRECT ||
                it.result == PredictionResult.INCORRECT
        }

        val correct = completed.count {
            it.result == PredictionResult.CORRECT
        }

        val incorrect = completed.count {
            it.result == PredictionResult.INCORRECT
        }

        val successRate = if (completed.isNotEmpty()) {
            correct * 100.0 / completed.size
        } else {
            null
        }

        addStat("Sonuçlanan tahmin", completed.size, null)
        addStat("Doğru tahmin", correct, null)
        addStat("Yanlış tahmin", incorrect, null)

        addText(
            "Gerçek başarı oranı: " +
                (successRate?.let {
                    String.format(Locale.US, "%.1f%%", it)
                } ?: "Henüz hesaplanamıyor"),
            17f,
            green,
            true
        )

        predictionHistory.forEach { item ->
            val card = createCard()

            card.addView(
                textView(
                    "${item.homeTeam} - ${item.awayTeam}",
                    14f,
                    white,
                    true
                )
            )

            card.addView(
                textView(
                    "Tahmin: ${item.predictedYesPercentage.toInt()}% OLUR / " +
                        "${item.predictedNoPercentage.toInt()}% OLMAZ",
                    12f,
                    muted
                )
            )

            val resultText = when (item.result) {
                PredictionResult.CORRECT -> "DOĞRU"
                PredictionResult.INCORRECT -> "YANLIŞ"
                PredictionResult.PENDING -> "BEKLEMEDE"
                PredictionResult.VOID -> "GEÇERSİZ"
                else -> "BİLİNMİYOR"
            }

            val resultColor = when (item.result) {
                PredictionResult.CORRECT -> green
                PredictionResult.INCORRECT -> red
                else -> muted
            }

            card.addView(
                textView(resultText, 13f, resultColor, true)
            )

            content.addView(card)
        }
    }

    private fun loadPredictionHistory() {
        content.removeAllViews()
        addText("Tahmin geçmişi yükleniyor...", 14f, muted)

        activityScope.launch {
            try {
                val result = repository.loadPredictionHistory()

                if (result.success && result.data != null) {
                    predictionHistory = result.data
                    showStatistics()
                } else {
                    content.removeAllViews()
                    addText(
                        result.message ?: "Tahmin geçmişi alınamadı.",
                        14f,
                        red
                    )
                    addButton("Tekrar dene") {
                        loadPredictionHistory()
                    }
                }
            } catch (e: Exception) {
                content.removeAllViews()
                addText(
                    e.localizedMessage ?: "Geçmiş yüklenemedi.",
                    14f,
                    red
                )
            }
        }
    }

    // --------------------------------------------------
    // YARDIM VE YAPAY ZEKÂ
    // --------------------------------------------------

    private fun showHelp() {
        currentPage = "help"
        pageTitle.text = "Yardım ve destek"
        content.removeAllViews()

        addSectionTitle("GOL PUSULA YARDIM")

        addText(
            "Maçlar, tahminler ve uygulamanın kullanımı hakkında yardım alabilirsin.",
            14f,
            white
        )

        addButton("Yapay zekâ ile sohbet et") {
            showAiChat(null)
        }

        addButton("Destek talebi oluştur") {
            showSupport()
        }

        addButton("Sık sorulan sorular") {
            showFaq()
        }

        addButton("Maçlara dön") {
            showMatches()
        }
    }

    private fun showAiChat(match: Match?) {
        currentPage = "ai"
        pageTitle.text = "Yapay zekâ asistanı"
        content.removeAllViews()

        addSectionTitle("GOL PUSULA ASİSTANI")

        addText(
            "Sorularını yazabilirsin. Yapay zekâ bağlantısı sunucuda etkinleştirilmediği sürece gerçek AI cevabı üretilemez.",
            12f,
            muted
        )

        val conversationBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        aiConversation.forEach { message ->
            val isUser = message.role == AiMessageRole.USER
            conversationBox.addView(
                textView(
                    (if (isUser) "SEN: " else "ASİSTAN: ") +
                        message.content,
                    13f,
                    if (isUser) blue else white
                )
            )
        }

        content.addView(conversationBox)

        val input = EditText(this).apply {
            hint = "Sorunu veya sorunu yaz..."
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(12, 12, 12, 12)
            setBackgroundColor(panel)
        }

        content.addView(input)

        addButton("Gönder") {
            val message = input.text.toString().trim()

            if (message.isBlank()) {
                toast("Lütfen bir mesaj yaz.")
            } else {
                sendAiMessage(message, match)
            }
        }

        addButton("Destek talebi oluştur") {
            showSupport()
        }

        addButton("Yardım ekranına dön") {
            showHelp()
        }
    }

    private fun sendAiMessage(message: String, match: Match?) {
        aiConversation.add(
            AiMessage(AiMessageRole.USER, message)
        )

        currentPage = "ai"
        content.removeAllViews()
        addText("Asistan yanıtı bekleniyor...", 14f, muted)

        activityScope.launch {
            try {
                val result = aiService.sendMessage(
                    message = message,
                    matchId = match?.id,
                    conversation = aiConversation.toList()
                )

                if (result.success && result.answer.isNotBlank()) {
                    aiConversation.add(
                        AiMessage(
                            AiMessageRole.ASSISTANT,
                            result.answer
                        )
                    )
                } else {
                    aiConversation.add(
                        AiMessage(
                            AiMessageRole.ASSISTANT,
                            result.error
                                ?: "Yapay zekâ bağlantısı şu anda etkin değil. Destek talebi oluşturabilirsin."
                        )
                    )
                }
            } catch (e: Exception) {
                aiConversation.add(
                    AiMessage(
                        AiMessageRole.ASSISTANT,
                        e.localizedMessage ?: "Asistan bağlantı hatası."
                    )
                )
            }

            showAiChat(match)
        }
    }

    private fun showFaq() {
        currentPage = "faq"
        pageTitle.text = "Sık sorulan sorular"
        content.removeAllViews()

        addSectionTitle("SIK SORULAN SORULAR")

        addFaqItem(
            "Tahminler kesin midir?",
            "Hayır. Tahminler istatistiksel olasılıklardır. Kesin sonuç garantisi vermez."
        )

        addFaqItem(
            "OLUR ve OLMAZ ne anlama gelir?",
            "OLUR kalan sürede gol olma, OLMAZ ise gol olmama olasılığını gösterir."
        )

        addFaqItem(
            "Tahminler ne zaman güncellenir?",
            "Sunucudan yeni canlı maç verisi alındığında güncellenmesi hedeflenir."
        )

        addFaqItem(
            "Premium üyelik ne sağlar?",
            "Premium paket henüz ödeme ve üyelik sunucusuna bağlanmamıştır."
        )

        addButton("Yardım ekranına dön") {
            showHelp()
        }
    }

    private fun addFaqItem(question: String, answer: String) {
        val card = createCard()
        card.addView(textView(question, 14f, white, true))
        card.addView(textView(answer, 13f, muted))
        content.addView(card)
    }

    // --------------------------------------------------
    // DESTEK TALEBİ
    // --------------------------------------------------

    private fun showSupport() {
        currentPage = "support"
        pageTitle.text = "Destek talebi"
        content.removeAllViews()

        addSectionTitle("BİZE ULAŞ")

        addText(
            "Sorunu ve iletişim bilgilerini yaz. Bu ekran şu an talebi yerel olarak hazırlar; sunucuya gönderim endpoint'i henüz mevcut değil.",
            13f,
            muted
        )

        val subject = createInput("Konu")
        val email = createInput("E-posta adresin")
        val message = createInput("Sorunun açıklaması", true)

        content.addView(subject)
        content.addView(email)
        content.addView(message)

        addButton("Talep metnini hazırla") {
            val subjectText = subject.text.toString().trim()
            val emailText = email.text.toString().trim()
            val messageText = message.text.toString().trim()

            if (subjectText.isBlank() || messageText.isBlank()) {
                toast("Konu ve açıklama alanlarını doldur.")
            } else {
                val draft =
                    "Konu: $subjectText\n" +
                    "E-posta: $emailText\n" +
                    "Açıklama: $messageText"

                val clipboard =
                    getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager

                clipboard.setPrimaryClip(
                    android.content.ClipData.newPlainText(
                        "Gol Pusula destek talebi",
                        draft
                    )
                )

                toast("Talep metni kopyalandı. Sunucu gönderimi henüz etkin değil.")
            }
        }

        addButton("Yardım ekranına dön") {
            showHelp()
        }
    }

    // --------------------------------------------------
    // PROFİL, KAYIT VE ÜYELİK
    // --------------------------------------------------

    private fun showProfile() {
        currentPage = "profile"
        pageTitle.text = "Profil"
        content.removeAllViews()

        addSectionTitle("HESABIM")

        val savedName = preferences.getString("profile_name", "") ?: ""
        val savedEmail = preferences.getString("profile_email", "") ?: ""

        addText(
            if (savedName.isBlank()) "Misafir kullanıcı" else savedName,
            18f,
            white,
            true
        )

        addText(
            if (savedEmail.isBlank()) {
                "Henüz hesap bağlantısı yapılmadı."
            } else {
                savedEmail
            },
            13f,
            muted
        )

        addButton("Giriş yap") {
            showLogin()
        }

        addButton("Yeni hesap oluştur") {
            showRegister()
        }

        addButton("Profil bilgilerini düzenle") {
            showEditProfile()
        }

        addButton("Üyelik ve Premium") {
            showMembership()
        }

        addButton("Bildirim ve uygulama ayarları") {
            showSettings()
        }

        addText(
            "Hesap bilgileri şu an cihazda tutulur. Güvenli sunucu hesabı henüz bağlanmamıştır.",
            12f,
            muted
        )
    }

    private fun showLogin() {
        currentPage = "login"
        pageTitle.text = "Giriş yap"
        content.removeAllViews()

        addSectionTitle("HESABINA GİRİŞ")

        val email = createInput("E-posta")
        val password = createInput("Şifre")

        password.inputType =
            android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD

        content.addView(email)
        content.addView(password)

        addButton("Giriş bilgilerini kontrol et") {
            if (
                email.text.toString().isBlank() ||
                password.text.toString().isBlank()
            ) {
                toast("E-posta ve şifre gerekli.")
            } else {
                toast("Giriş sunucusu henüz bağlanmadı.")
            }
        }

        addButton("Kayıt ekranı") {
            showRegister()
        }

        addButton("Profil ekranına dön") {
            showProfile()
        }
    }

    private fun showRegister() {
        currentPage = "register"
        pageTitle.text = "Kayıt ol"
        content.removeAllViews()

        addSectionTitle("YENİ HESAP")

        val name = createInput("Ad soyad")
        val email = createInput("E-posta")
        val password = createInput("Şifre")

        password.inputType =
            android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD

        content.addView(name)
        content.addView(email)
        content.addView(password)

        addButton("Hesap oluştur") {
            if (
                name.text.toString().isBlank() ||
                email.text.toString().isBlank() ||
                password.text.toString().length < 6
            ) {
                toast("Bilgileri kontrol et. Şifre en az 6 karakter olmalı.")
            } else {
                toast("Kayıt sunucusu henüz bağlanmadı.")
            }
        }

        addButton("Giriş ekranına dön") {
            showLogin()
        }
    }

    private fun showEditProfile() {
        currentPage = "edit_profile"
        pageTitle.text = "Profil düzenle"
        content.removeAllViews()

        addSectionTitle("PROFİL BİLGİLERİ")

        val name = createInput("Ad soyad")
        val email = createInput("E-posta")

        name.setText(
            preferences.getString("profile_name", "")
        )

        email.setText(
            preferences.getString("profile_email", "")
        )

        content.addView(name)
        content.addView(email)

        addButton("Bilgileri cihazıma kaydet") {
            preferences.edit()
                .putString("profile_name", name.text.toString().trim())
                .putString("profile_email", email.text.toString().trim())
                .apply()

            toast("Profil bilgileri bu cihaza kaydedildi.")
            showProfile()
        }

        addText(
            "Bu kayıt henüz çevrim içi hesabınla eşitlenmez.",
            12f,
            muted
        )
    }

    private fun showMembership() {
        currentPage = "membership"
        pageTitle.text = "Üyelik"
        content.removeAllViews()

        addSectionTitle("ÜCRETSİZ ÜYELİK")

        addText(
            "Temel maç listesi ve mevcut analiz özellikleri.",
            14f,
            white
        )

        addText(
            "Mevcut üyelik: Ücretsiz",
            15f,
            green,
            true
        )

        addSectionTitle("PREMIUM ÜYELİK")

        addText(
            "Premium üyelik sistemi ileride ödeme, hesap ve abonelik altyapısıyla etkinleştirilecektir.",
            13f,
            muted
        )

        addText(
            "Şu anda ödeme alınmaz ve Premium üyelik başlatılmaz.",
            13f,
            red
        )

        addButton("Profil ekranına dön") {
            showProfile()
        }
    }

    // --------------------------------------------------
    // BİLDİRİM VE UYGULAMA AYARLARI
    // --------------------------------------------------

    private fun showSettings() {
        currentPage = "settings"
        pageTitle.text = "Ayarlar"
        content.removeAllViews()

        addSectionTitle("BİLDİRİM AYARLARI")

        val allNotifications = addSettingSwitch(
            "Tüm tahmin bildirimleri",
            "all_predictions",
            true
        )

        val liveNotifications = addSettingSwitch(
            "Canlı maç bildirimleri",
            "live_notifications",
            true
        )

        val goalNotifications = addSettingSwitch(
            "Gol olduğunda bildirim",
            "goal_notifications",
            true
        )

        val soundNotifications = addSettingSwitch(
            "Bildirim sesi",
            "sound_enabled",
            true
        )

        addSectionTitle("DİL")

        val languageOptions = arrayOf(
            "Türkçe",
            "English"
        )

        val languageSpinner = Spinner(this)

        languageSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            languageOptions
        )

        languageSpinner.setSelection(
            if (
                preferences.getString("language", "Türkçe") == "English"
            ) 1 else 0
        )

        content.addView(languageSpinner)

        addButton("Ayarları kaydet") {
            preferences.edit()
                .putBoolean("all_predictions", allNotifications.isChecked)
                .putBoolean("live_notifications", liveNotifications.isChecked)
                .putBoolean("goal_notifications", goalNotifications.isChecked)
                .putBoolean("sound_enabled", soundNotifications.isChecked)
                .putString(
                    "language",
                    languageSpinner.selectedItem.toString()
                )
                .apply()

            toast("Ayarlar cihaza kaydedildi.")
        }

        addText(
            "Bu tercihler cihazda saklanır. Sunucu üzerinden bildirim gönderimi ayrıca etkinleştirilmelidir.",
            12f,
            muted
        )

        addButton("Profil ekranına dön") {
            showProfile()
        }
    }

    private fun addSettingSwitch(
        label: String,
        key: String,
        defaultValue: Boolean
    ): Switch {
        val control = Switch(this).apply {
            text = label
            textSize = 14f
            setTextColor(white)
            isChecked = preferences.getBoolean(key, defaultValue)
            setPadding(4, 10, 4, 10)
        }

        content.addView(control)
        return control
    }

    // --------------------------------------------------
    // ORTAK ARAYÜZ YARDIMCILARI
    // --------------------------------------------------

    private fun createInput(
        hintText: String,
        multiline: Boolean = false
    ): EditText {
        return EditText(this).apply {
            hint = hintText
            setTextColor(white)
            setHintTextColor(muted)
            setPadding(12, 12, 12, 12)
            setBackgroundColor(panel)

            if (multiline) {
                minLines = 4
                gravity = Gravity.TOP
                inputType =
                    android.text.InputType.TYPE_CLASS_TEXT or
                        android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 6, 0, 8)
            }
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

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 8, 0, 8)
            }
        }
    }

    private fun addSectionTitle(value: String) {
        val view = textView(value, 16f, white, true)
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
            setPadding(2, 5, 2, 5)

            if (bold) {
                typeface = Typeface.DEFAULT_BOLD
            }
        }
    }

    private fun button(
        label: String,
        action: () -> Unit
    ): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(white)
            setOnClickListener { action() }

            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 5, 0, 5)
            }
        }
    }

    private fun addButton(
        label: String,
        action: () -> Unit
    ) {
        content.addView(button(label, action))
    }

    private fun toast(message: String) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show()
    }

    private fun formatKickoff(value: String?): String {
        if (value.isNullOrBlank()) {
            return "Başlama saati bekleniyor"
        }

        return try {
            val formats = listOf(
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss",
                "yyyy-MM-dd HH:mm:ss"
            )

            var parsed: Date? = null

            for (pattern in formats) {
                try {
                    parsed = SimpleDateFormat(
                        pattern,
                        Locale.US
                    ).parse(value)

                    if (parsed != null) break
                } catch (_: Exception) {
                    // Sonraki tarih biçimini dene.
                }
            }

            if (parsed == null) {
                value
            } else {
                SimpleDateFormat(
                    "dd.MM.yyyy HH:mm",
                    Locale("tr", "TR")
                ).format(parsed)
            }
        } catch (_: Exception) {
            value
        }
    }

    override fun onDestroy() {
        refreshHandler.removeCallbacks(refreshRunnable)
        activityScope.cancel()
        super.onDestroy()
    }
}
