package com.rsbrealestate.telecrm

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.Manifest
import android.content.pm.PackageManager
import android.webkit.GeolocationPermissions
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * v10.13: HR (and employees): opens an HR web page inside the app (Salary & birthdays, Monthly review,
 * Documents, HR settings ...). The server gives a one-time link, so there is no second sign-in.
 */
class HrWebActivity : RsbActivity() {
    private lateinit var web: WebView
    private var fileCb: ValueCallback<Array<Uri>>? = null

    private val pickFile = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        fileCb?.onReceiveValue(uris.toTypedArray())
        fileCb = null
    }
    // [v10.17] "Take photo at the site": a fresh camera photo, not one from the gallery
    private var shotUri: Uri? = null
    private val takePhoto = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = shotUri
        fileCb?.onReceiveValue(if (ok && u != null) arrayOf(u) else null)
        fileCb = null
    }
    private val camPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) openCam() else { fileCb?.onReceiveValue(null); fileCb = null }
    }
    private fun openCam() {
        try {
            val dir = File(cacheDir, "checkin").apply { mkdirs() }
            val f = File(dir, "site_" + System.currentTimeMillis() + ".jpg")
            val u = FileProvider.getUriForFile(this, "$packageName.files", f)
            shotUri = u
            takePhoto.launch(u)
        } catch (e: Exception) { fileCb?.onReceiveValue(null); fileCb = null }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = SessionManager(this)
        if (!session.isEmployee()) { finish(); return }
        val path = intent.getStringExtra("path") ?: "rsb_hr_panel.php"
        val title = intent.getStringExtra("title") ?: "HR"

        val root = vbox().apply { setBackgroundColor(C.BG) }
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true }
        root.addView(RsbNav.topBar(this, title, session.getEmpName(), onBack = { if (web.canGoBack()) web.goBack() else finish() }))
        root.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))
        web = WebView(this).apply { setBackgroundColor(Color.WHITE) }
        CookieManager.getInstance().setAcceptCookie(true)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.loadWithOverviewMode = true
        web.settings.useWideViewPort = true
        web.settings.builtInZoomControls = true
        web.settings.displayZoomControls = false
        web.settings.setGeolocationEnabled(true)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                if (u.host?.endsWith("magnacitypune.com") == true) return false
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (e: Exception) { }
                return true
            }
            override fun onPageFinished(view: WebView, url: String) { progress.visibility = View.GONE; CookieManager.getInstance().flush() }
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) { progress.visibility = View.VISIBLE }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                if (params.isCaptureEnabled) { // camera only (site visit photo)
                    if (ContextCompat.checkSelfPermission(this@HrWebActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openCam()
                    else camPerm.launch(Manifest.permission.CAMERA)
                    return true
                }
                try { pickFile.launch("*/*") } catch (e: Exception) { fileCb = null; return false }
                return true
            }
            // site visit page asks for the phone's location (the app already has location permission)
            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                callback.invoke(origin, origin.contains("magnacitypune.com"), false)
            }
        }
        web.setDownloadListener { url, _, _, _, _ -> try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { } }
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        lifecycleScope.launch {
            val r = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "web_link").put("path", path))
            if (r.optString("status") == "success") web.loadUrl(ApiClient.BASE + "/" + r.optString("url"))
            else web.loadData("<p style='font-family:sans-serif;padding:20px'>" + android.text.TextUtils.htmlEncode(r.optString("message", "No internet.")) + "</p>", "text/html", "utf-8")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::web.isInitialized) { web.stopLoading(); web.destroy() }
        super.onDestroy()
    }
}