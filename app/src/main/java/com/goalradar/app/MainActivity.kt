
package com.goalradar.app

import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var resultText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 40, 24, 24)
            setBackgroundColor(Color.rgb(16, 24, 32))
        }

        val title = TextView(this).apply {
            text = "GOAL RADAR"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(22, 199, 132))
        }

        val subtitle = TextView(this).apply {
            text = "CANLI FUTBOL ANALİZİ"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setPadding(0, 12, 0, 24)
        }

        resultText = TextView(this).apply {
            text = "Maçlar yükleniyor..."
            textSize = 15f
            setTextColor(Color.WHITE)
        }

        layout.addView(title)
        layout.addView(subtitle)
        layout.addView(resultText)
        setContentView(layout)

        loadMatches()
    }

    private fun loadMatches() {
        executor.execute {
            try {
                val connection = URL(
                    "https://goal-radar-backend.onrender.com/api/matches/today"
                ).openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.connectTimeout = 20000
                connection.readTimeout = 20000

                val response = connection.inputStream
                    .bufferedReader()
                    .use { it.readText() }

                connection.disconnect()

                val formatted = try {
                    JSONObject(response).toString(2)
                } catch (e: Exception) {
                    response
                }

                runOnUiThread {
                    resultText.text = "SUNUCU BAĞLANTISI BAŞARILI\n\n$formatted"
                }

            } catch (e: Exception) {
                runOnUiThread {
                    resultText.text =
                        "BAĞLANTI HATASI\n\n${e.message}"
                }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdown()
        super.onDestroy()
    }
}
