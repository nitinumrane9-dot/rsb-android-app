package com.rsb.telecrm

import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class AdminWebPortalActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_portal)

        val title = intent.getStringExtra("title") ?: "Admin Panel"
        val url = intent.getStringExtra("url") ?: "https://rsb.magnacitypune.com/admin_dashboard.php"

        findViewById<TextView>(R.id.tvAdminPortalTitle).text = title
        val wv = findViewById<WebView>(R.id.webViewAdminPortal)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        wv.webViewClient = WebViewClient()
        wv.webChromeClient = WebChromeClient()

        findViewById<TextView>(R.id.btnBackAdminPortal).setOnClickListener { finish() }
        findViewById<TextView>(R.id.btnReloadAdminPortal).setOnClickListener { wv.reload() }

        wv.loadUrl(url)
    }
}