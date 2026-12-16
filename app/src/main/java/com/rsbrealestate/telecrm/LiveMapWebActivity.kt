package com.rsbrealestate.telecrm

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.json.JSONObject

/** Fallback live map (web page) — used only when the app was built without a Google Maps key. */
class LiveMapWebActivity : RsbActivity() {

    private lateinit var web: WebView
    private var poll: Job? = null
    private var ready = false
    @Volatile private var selected = 0
    private var lastTrailAt = 0L

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val s = SessionManager(this)
        if (!s.isLoggedIn() || !s.isAdmin()) { finish(); return }
        window.statusBarColor = C.BG
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(Bridge(), "Android")
        }
        setContentView(web)
        web.loadUrl("file:///android_asset/live_map.html")
    }

    inner class Bridge {
        @JavascriptInterface
        fun action(a: String) {
            runOnUiThread {
                when (a) {
                    "back" -> finish()
                    "refresh" -> { lastTrailAt = 0; refreshNow() }
                    "ready" -> {
                        ready = true
                        val focus = intent.getIntExtra("emp_id", 0)
                        if (focus > 0) web.evaluateJavascript("window.focusEmp($focus)", null)
                        startPolling()
                    }
                    else -> if (a.startsWith("gmaps:")) {
                        // Exact spot in the Google Maps app (or browser if the app is missing)
                        val ll = a.removePrefix("gmaps:")
                        val gm = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("geo:$ll?q=$ll"))
                        gm.setPackage("com.google.android.apps.maps")
                        try { startActivity(gm) } catch (e: Exception) {
                            try { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/maps/search/?api=1&query=$ll"))) } catch (e2: Exception) { }
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun select(id: Int) {
            selected = id
            lastTrailAt = 0
            if (id > 0) runOnUiThread { refreshNow() }
        }
    }

    override fun onResume() {
        super.onResume()
        if (ready) startPolling()
    }

    override fun onPause() {
        super.onPause()
        poll?.cancel()
    }

    private fun startPolling() {
        poll?.cancel()
        poll = lifecycleScope.launch {
            while (isActive) {
                load()
                delay(5000)
            }
        }
    }

    private fun refreshNow() { lifecycleScope.launch { load() } }

    private suspend fun load() {
        val sel = selected
        val wantTrail = sel > 0 && System.currentTimeMillis() - lastTrailAt > 15000
        val req = JSONObject().put("sub", "live_team")
        if (wantTrail) req.put("view_emp_id", sel)
        val res = ApiClient.postJson(ApiClient.MAIN_API_URL, req)
        if (res.optString("status") != "success" || isFinishing) return
        val trail = res.optJSONArray("trail")
        res.remove("trail")
        web.evaluateJavascript("window.updateTeam(" + res.toString() + ")", null)
        if (wantTrail && trail != null) {
            lastTrailAt = System.currentTimeMillis()
            web.evaluateJavascript("window.setTrail($sel," + trail.toString() + ")", null)
        }
    }

    override fun onDestroy() {
        poll?.cancel()
        if (::web.isInitialized) { try { web.destroy() } catch (e: Exception) { } }
        super.onDestroy()
    }
}
