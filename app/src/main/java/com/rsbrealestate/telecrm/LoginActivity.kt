package com.rsbrealestate.telecrm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject

class LoginActivity : RsbActivity() {

    private lateinit var session: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (session.isLoggedIn()) {
            goNext()
            return
        }
        // Old app login (without sign-in token) -> sign in once again
        if (getSharedPreferences("rsb_telecrm_prefs", MODE_PRIVATE).getBoolean("logged_in", false)) session.logout()

        val scroll = ScrollView(this).apply {
            setBackgroundColor(C.BG)
            isFillViewport = true
        }
        val col = vbox().apply { setPadding(dp(18), dp(20), dp(18), dp(24)) }

        // Navy hero card (from the approved design)
        val hero = card(22, C.NAVY, 30)
        val brandRow = hbox()
        brandRow.addView(logoView(54, 16))
        val brandCol = vbox().apply { setPadding(dp(12), 0, 0, 0) }
        brandCol.addView(txt("RSB Real Estate Buyers", 15f, Color.WHITE, BOLD))
        brandCol.addView(txt("Tele-CRM • Pune", 12f, Color.parseColor("#AEB5CC"), MEDIUM).apply { setPadding(0, dp(3), 0, 0) })
        brandRow.addView(brandCol)
        hero.addView(brandRow)
        hero.addView(spacer(1, 56))
        hero.addView(pill("Secure staff sign-in", Color.WHITE, C.NAVY_3).apply { layoutParams = lpMW(0, 14, this@LoginActivity).apply { width = LinearLayout.LayoutParams.WRAP_CONTENT } })
        hero.addView(txt("Every lead.\nEvery call.\nOne pocket CRM.", 30f, Color.WHITE, BOLD).apply { setLineSpacing(0f, 1.05f) })
        col.addView(hero, lpMW(0, 18, this))

        val userBox = field("Username", "Enter your username", false)
        val passBox = field("Password", "Enter your password", true)
        col.addView(userBox.first, lpMW(0, 10, this))
        col.addView(passBox.first, lpMW(0, 18, this))

        val status = txt("", 13f, C.RED, MEDIUM).apply { gravity = Gravity.CENTER }
        if (intent.getBooleanExtra("expired", false)) status.text = "Please sign in again."

        val btn = pillBtn("Sign in", C.NAVY, Color.WHITE, R.drawable.ic_chevron, 54)
        col.addView(btn, lpMW(0, 12, this))
        col.addView(txt("Forgot password?", 13f, C.BLUE, BOLD).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(10))
            setOnClickListener { forgotDialog(userBox.second.text.toString().trim()) }
        }, lpMW(0, 4, this))
        col.addView(status, lpMW(0, 16, this))

        val note = card(14, Color.WHITE, 20).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        note.addView(circleBtn(R.drawable.ic_shield, C.GREEN_BG, C.GREEN, 40, 20))
        val nCol = vbox().apply { setPadding(dp(12), 0, 0, 0) }
        nCol.addView(txt("Client numbers stay hidden", 13f, C.TEXT, BOLD))
        nCol.addView(txt("Calls go through the office line. Staff location is shared only during the shift.", 11f, C.MUTED, REGULAR).apply { setPadding(0, dp(3), 0, 0) })
        note.addView(nCol, lpWeight(this))
        col.addView(note)

        scroll.addView(col)
        setContentView(scroll)

        val doLogin: () -> Unit = {
            val u = userBox.second.text.toString().trim()
            val p = passBox.second.text.toString()
            if (u.isEmpty() || p.isEmpty()) {
                status.text = "Please enter username and password"
            } else {
                btn.isEnabled = false
                (btn.getChildAt(btn.childCount - 1) as? TextView)?.text = "Signing in..."
                lifecycleScope.launch {
                    val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "login").put("username", u).put("password", p))
                    val token = res.optString("token", "")
                    if (res.optString("status") == "success" && token.isNotEmpty()) {
                        val user = res.getJSONObject("user")
                        session.saveUser(
                            user.optInt("id", 0), user.optBoolean("is_admin", false), user.optString("name", u),
                            user.optString("role", "Presales"), user.optString("virtual_line", ""), user.optString("photo_url", ""), token
                        )
                        session.setMustChangePw(user.optBoolean("must_change_pw", false))
                        if (session.mustChangePw()) {
                            startActivity(Intent(this@LoginActivity, PasswordActivity::class.java).putExtra("forced", true))
                            finish()
                        } else goNext()
                    } else {
                        btn.isEnabled = true
                        (btn.getChildAt(btn.childCount - 1) as? TextView)?.text = "Sign in"
                        status.text = res.optString("message", "Wrong username or password")
                    }
                }
            }
        }
        btn.setOnClickListener { doLogin() }
        passBox.second.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { doLogin(); true } else false
        }
    }

    /** Employee: username + registered mobile -> Admin gets an alert and gives a one-time password. */
    private fun forgotDialog(prefill: String) {
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0) }
        box.addView(txt("Enter your username and the mobile number registered with the company. Admin will give you a new password.", 13f, C.MUTED, REGULAR))
        val u = EditText(this).apply { hint = "Username"; setText(prefill); isSingleLine = true; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        val m = EditText(this).apply { hint = "Registered mobile number"; isSingleLine = true; inputType = InputType.TYPE_CLASS_PHONE }
        box.addView(u, lpMW(10, 0, this)); box.addView(m, lpMW(4, 0, this))
        android.app.AlertDialog.Builder(this)
            .setTitle("Forgot password")
            .setView(box)
            .setPositiveButton("Send to Admin") { _, _ ->
                val un = u.text.toString().trim(); val mo = m.text.toString().trim()
                if (un.isEmpty() || mo.length < 10) { Toast.makeText(this, "Enter username and 10 digit mobile", Toast.LENGTH_LONG).show(); return@setPositiveButton }
                lifecycleScope.launch {
                    val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "forgot_password").put("username", un).put("mobile", mo))
                    android.app.AlertDialog.Builder(this@LoginActivity).setTitle("Forgot password")
                        .setMessage(res.optString("message", "Please try again."))
                        .setPositiveButton("OK", null).show()
                }
            }
            .setNeutralButton("I am Admin") { _, _ ->
                try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(ApiClient.BASE + "/rsb_password_center.php?page=forgot&who=admin"))) } catch (e: Exception) { }
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun field(label: String, hint: String, password: Boolean): Pair<LinearLayout, EditText> {
        val box = vbox().apply {
            background = roundBg(Color.WHITE, 18)
            setPadding(dp(16), dp(10), dp(16), dp(6))
        }
        box.addView(txt(label, 11f, C.MUTED, MEDIUM))
        val et = EditText(this).apply {
            this.hint = hint
            setHintTextColor(C.HINT)
            setTextColor(C.TEXT)
            textSize = 15f
            typeface = MEDIUM
            background = null
            setPadding(0, dp(6), 0, dp(6))
            isSingleLine = true
            inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = if (password) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
        }
        box.addView(et)
        return Pair(box, et)
    }

    /** Employee -> must allow all phone settings first. Admin -> no location at all, only notifications. */
    private fun goNext() {
        if (session.isAdmin()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 301)
                return
            }
            openDashboard()
        } else {
            if (PermissionGateActivity.allRequiredOk(this)) openDashboard()
            else {
                startActivity(Intent(this, PermissionGateActivity::class.java))
                finish()
            }
        }
    }

    private fun openDashboard() {
        Background.ensureRunning(this)
        startActivity(Intent(this, DashboardActivity::class.java))
        finish()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 301) openDashboard() // admin: notifications are optional
    }
}
