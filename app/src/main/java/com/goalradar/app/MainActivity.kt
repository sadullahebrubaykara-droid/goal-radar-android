
package com.goalradar.app

import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
            setBackgroundColor(android.graphics.Color.rgb(16, 24, 32))
        }

        val title = TextView(this).apply {
            text = "GOAL RADAR"
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.rgb(22, 199, 132))
        }

        val subtitle = TextView(this).apply {
            text = "CANLI FUTBOL ANALİZİ"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            setPadding(0, 20, 0, 0)
        }

        layout.addView(title)
        layout.addView(subtitle)

        setContentView(layout)
    }
}
