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
        // Old app version: the server refuses it -> must install the new APK
        val upd = ApiClient.updateUrl
        if (upd.isNotEmpty()) { showUpdateLock(upd); return }
        // One-time password from Admin -> set own password first
        if (this !is LoginActivity && this !is PasswordActivity) {
            val s0 = SessionManager(this)
            if (s0.isLoggedIn() && s0.mustChangePw()) {
                startActivity(Intent(this, PasswordActivity::class.java).putExtra("forced", true))
                finish()
                return
            }
        }
        // Employees: every screen locks if a required permission was switched off
        if (this !is LoginActivity && this !is PermissionGateActivity && this !is DashboardActivity && this !is NewLeadAlertActivity && this !is PasswordActivity) {
            val s = SessionManager(this)
            if (s.isLoggedIn() && s.isEmployee() && !PermissionGateActivity.allRequiredOk(this)) {
                startActivity(Intent(this, PermissionGateActivity::class.java))
                finish()
                return
            }
        }
        // [v10.13] Employees and HR: photo check-in first, then the rest of the app
        if (!CheckIn.exempt(this)) {
            val s2 = SessionManager(this)
            if (s2.isLoggedIn() && s2.isEmployee() && !ApiClient.loginExpired && (CheckIn.serverSaysRequired || !CheckIn.okToday(this))) {
                CheckIn.serverSaysRequired = false
                startActivity(Intent(this, CheckInActivity::class.java))
                finish()
                return
            }
        }
        if (ApiClient.loginExpired && this !is LoginActivity) {
            ApiClient.loginExpired = false
            Background.stopAll(this)
            SessionManager(this).logout()
            startActivity(Intent(this, LoginActivity::class.java).putExtra("expired", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            finish()
        }
    }

    private var updDlg: android.app.AlertDialog? = null
    fun showUpdateLock(url: String) {
        if (updDlg?.isShowing == true) return
        updDlg = android.app.AlertDialog.Builder(this)
            .setTitle("Update the RSB app")
            .setMessage("A new version of the app is ready. Download it and tap Install. The old app cannot be used any more.")
            .setCancelable(false)
            .setPositiveButton("Download update") { _, _ ->
                try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) } catch (e: Exception) { }
            }
            .show()
    }

    override fun onPause() {
        super.onPause()
        if (AppState.visible > 0) AppState.visible--
    }
}
