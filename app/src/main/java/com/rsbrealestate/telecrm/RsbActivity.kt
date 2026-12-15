package com.rsbrealestate.telecrm

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity

/** Knows whether any RSB screen is open right now (used to open the new-lead popup directly). */
object AppState {
    @Volatile var visible = 0
    fun inForeground(): Boolean = visible > 0
}

/** Base for every screen: light status bar on the grey background, sign-in check, foreground tracking. */
open class RsbActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ApiClient.init(this)
        try {
            window.statusBarColor = C.BG
            window.navigationBarColor = C.BG
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        } catch (e: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        AppState.visible++
        if (ApiClient.loginExpired && this !is LoginActivity) {
            ApiClient.loginExpired = false
            Background.stopAll(this)
            SessionManager(this).logout()
            startActivity(Intent(this, LoginActivity::class.java).putExtra("expired", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            finish()
        }
    }

    override fun onPause() {
        super.onPause()
        if (AppState.visible > 0) AppState.visible--
    }
}