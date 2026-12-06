package com.rsbrealestate.telecrm

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class WebPortalActivity : AppCompatActivity() {

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra("url") ?: "https://rsb.magnacitypune.com/admin_dashboard.php"

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val top = TextView(this).apply {
            text = "←   Back to RSB Mobile App"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(32, 24, 32, 24)
            setBackgroundColor(Color.parseColor("#0F172A"))
            setOnClickListener { finish() }
        }
        val wv = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = WebViewClient()
        }
        wv.loadUrl(url)
        root.addView(top)
        root.addView(wv)
        setContentView(root)
    }
}