package com.rsb.telecrm

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

class StaffDirectoryActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#F8FAFC")) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.parseColor("#050A30")); setPadding(32, 34, 32, 34) }
        val btnBack = TextView(this).apply { text = "←  Staff Directory & Call"; setTextColor(Color.WHITE); textSize = 16f; setTypeface(null, android.graphics.Typeface.BOLD); setOnClickListener { finish() } }
        header.addView(btnBack); root.addView(header)

        val ll = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(28, 24, 28, 24) }
        root.addView(ScrollView(this).apply { addView(ll) })
        setContentView(root)

        Thread {
            val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply { put("sub", "team_hub") })
            runOnUiThread {
                val arr = res.optJSONArray("colleagues") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val c = arr.getJSONObject(i)
                    val ph = c.optString("emp_phone", "")
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setBackgroundResource(R.drawable.bg_white_card)
                        setPadding(28, 24, 28, 24)
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 14) }
                    }
                    val tv = TextView(this).apply {
                        text = "${c.optString("emp_name")}\n${c.optString("emp_role")}"
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val btnCall = Button(this).apply {
                        text = "📞 Call"
                        setOnClickListener {
                            if (ph.isNotEmpty()) startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$ph")))
                        }
                    }
                    card.addView(tv); card.addView(btnCall); ll.addView(card)
                }
            }
        }.start()
    }
}