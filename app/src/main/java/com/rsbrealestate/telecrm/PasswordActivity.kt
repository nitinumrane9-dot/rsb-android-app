package com.rsbrealestate.telecrm

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Change password (employee or Admin) and, for Admin, "Password requests":
 * employees who forgot the password get a one-time password from Admin.
 * extra "forced" = Admin gave a one-time password, the employee must set an own one now.
 * extra "mode" = "requests" opens the Admin list.
 */
class PasswordActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private var forced = false
    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn()) { finish(); return }
        forced = intent.getBooleanExtra("forced", false) || session.mustChangePw()
        val requests = intent.getStringExtra("mode") == "requests" && session.isAdmin()

        val root = vbox().apply { setBackgroundColor(C.BG) }
        root.addView(RsbNav.topBar(this, if (requests) "Password requests" else "Change password",
            if (requests) "Give a new password to an employee" else session.getEmpName(),
            onBack = { if (!forced) finish() }))
        val sc = ScrollView(this).apply { isFillViewport = true }
        body = vbox().apply { setPadding(dp(16), dp(4), dp(16), dp(30)) }
        sc.addView(body)
        root.addView(sc, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (forced) Toast.makeText(this@PasswordActivity, "Please set your new password first", Toast.LENGTH_SHORT).show()
                else finish()
            }
        })
        if (requests) loadRequests() else buildChange()
    }

    private fun input(label: String, password: Boolean, value: String = ""): Pair<LinearLayout, EditText> {
        val box = vbox().apply {
            background = roundBg(Color.WHITE, 18)
            setPadding(dp(16), dp(10), dp(16), dp(6))
        }
        box.addView(txt(label, 11f, C.MUTED, MEDIUM))
        val et = EditText(this).apply {
            setText(value)
            setTextColor(C.TEXT); textSize = 15f; typeface = MEDIUM; background = null
            setPadding(0, dp(6), 0, dp(6)); isSingleLine = true
            inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        box.addView(et)
        body.addView(box, lpMW(0, 10, this))
        return Pair(box, et)
    }

    private fun buildChange() {
        body.removeAllViews()
        val isAdmin = session.isAdmin()
        if (forced) {
            body.addView(card(14, C.BUTTER, 20).apply {
                addView(txt("Admin gave you a one-time password. Set your own new password to continue.", 13f, C.TEXT, BOLD))
            }, lpMW(0, 12, this))
        }
        val user = if (isAdmin) input("Admin username", false, "admin").second else null
        val old = input(if (forced) "One-time password (from Admin)" else "Current password", true).second
        val nw = input("New password", true).second
        val cf = input("Confirm new password", true).second
        val minLen = if (isAdmin) 8 else 6
        body.addView(txt("At least $minLen characters, letters and numbers (example: Rsb2026).", 11f, C.MUTED, REGULAR).apply {
            setPadding(dp(6), 0, 0, dp(6))
        })
        val status = txt("", 13f, C.RED, MEDIUM).apply { gravity = Gravity.CENTER }
        val btn = pillBtn("Save new password", C.NAVY, Color.WHITE, R.drawable.ic_check, 54)
        body.addView(btn, lpMW(8, 10, this))
        body.addView(status, lpMW(0, 10, this))
        if (forced) {
            body.addView(txt("Sign out", 13f, C.MUTED, BOLD).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(14))
                setOnClickListener {
                    Background.stopAll(this@PasswordActivity)
                    session.logout()
                    startActivity(Intent(this@PasswordActivity, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                    finish()
                }
            }, lpMW(ctx = this))
        }
        btn.setOnClickListener {
            val o = old.text.toString(); val n = nw.text.toString(); val c = cf.text.toString()
            when {
                o.isEmpty() || n.isEmpty() -> { status.text = "Please fill all boxes"; return@setOnClickListener }
                n != c -> { status.text = "New password and confirm password are not the same"; return@setOnClickListener }
                n.length < minLen -> { status.text = "New password must be at least $minLen characters"; return@setOnClickListener }
            }
            btn.isEnabled = false
            status.setTextColor(C.MUTED); status.text = "Saving..."
            lifecycleScope.launch {
                val req = JSONObject().put("sub", "change_password").put("old_password", o).put("new_password", n)
                if (user != null) req.put("admin_username", user.text.toString().trim())
                val res = ApiClient.postJson(ApiClient.MAIN_API_URL, req)
                btn.isEnabled = true
                if (res.optString("status") == "success") {
                    session.setMustChangePw(false)
                    status.setTextColor(C.GREEN); status.text = res.optString("message", "Password changed")
                    old.setText(""); nw.setText(""); cf.setText("")
                    val key = res.optString("recovery_key")
                    if (key.isNotEmpty()) showRecoveryKey(key) else done(res.optString("message", "Password changed"))
                } else {
                    status.setTextColor(C.RED); status.text = res.optString("message", "Could not change the password")
                }
            }
        }
    }

    private fun done(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        if (forced) {
            forced = false
            startActivity(Intent(this, LoginActivity::class.java)) // signed in -> continues to phone setup / home
        }
        finish()
    }

    private fun showRecoveryKey(key: String) {
        AlertDialog.Builder(this)
            .setTitle("Admin recovery key")
            .setMessage("Write this key on paper and keep it safe:\n\n$key\n\nIf you forget the Admin password, open the website → Forgot password → Admin and use this key. It is shown only now. Do not send it on WhatsApp.")
            .setCancelable(false)
            .setPositiveButton("I wrote it down") { _, _ -> done("Admin password changed") }
            .show()
    }

    // ------------------------------------------------------------------ Admin: password requests
    private fun loadRequests() {
        body.removeAllViews()
        body.addView(txt("Loading...", 13f, C.MUTED, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, dp(30), 0, 0) }, lpMW(ctx = this))
        lifecycleScope.launch {
            val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "pw_requests"))
            body.removeAllViews()
            if (res.optString("status") != "success") {
                body.addView(txt(res.optString("message", "Could not load"), 13f, C.RED, MEDIUM), lpMW(ctx = this@PasswordActivity)); return@launch
            }
            val reqs = res.optJSONArray("requests") ?: JSONArray()
            val emps = res.optJSONArray("employees") ?: JSONArray()
            body.addView(txt("Waiting for a new password (" + reqs.length() + ")", 15f, C.TEXT, BOLD).apply { setPadding(dp(4), dp(6), 0, dp(8)) })
            if (reqs.length() == 0) {
                body.addView(card(16).apply { addView(txt("No pending requests.", 13f, C.MUTED, MEDIUM)) }, lpMW(0, 10, this@PasswordActivity))
            }
            for (i in 0 until reqs.length()) {
                val r = reqs.getJSONObject(i)
                body.addView(row(r.optString("emp_name"), r.optString("emp_username") + " • asked " + r.optString("time_ist"), r.optInt("emp_id"), true), lpMW(0, 8, this@PasswordActivity))
            }
            body.addView(txt("All employees", 15f, C.TEXT, BOLD).apply { setPadding(dp(4), dp(16), 0, dp(8)) })
            for (i in 0 until emps.length()) {
                val e = emps.getJSONObject(i)
                val sub = e.optString("emp_role") + (if (e.optInt("must_change_pw") == 1) " • one-time password given" else "")
                body.addView(row(e.optString("emp_name"), sub, e.optInt("id"), false), lpMW(0, 8, this@PasswordActivity))
            }
        }
    }

    private fun row(name: String, sub: String, empId: Int, pending: Boolean): LinearLayout {
        val r = card(12, if (pending) C.BUTTER else Color.WHITE, 20).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r.addView(avatar(name, 40, 14))
        r.addView(vbox().apply {
            setPadding(dp(12), 0, dp(8), 0)
            addView(txt(name, 14f, C.TEXT, BOLD, 1))
            addView(txt(sub, 11f, C.MUTED, REGULAR, 2))
        }, lpWeight(this))
        r.addView(pill(if (pending) "Give password" else "Reset", if (pending) Color.WHITE else C.NAVY, if (pending) C.GREEN else C.BLUE_BG).apply {
            setOnClickListener { confirmReset(empId, name) }
        })
        return r
    }

    private fun confirmReset(empId: Int, name: String) {
        AlertDialog.Builder(this)
            .setTitle("New password for $name?")
            .setMessage("A one-time password is made now. $name's old password stops working. After signing in, $name must set an own password.")
            .setPositiveButton("Make password") { _, _ ->
                lifecycleScope.launch {
                    val res = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "pw_reset_emp").put("target_emp_id", empId))
                    val tmp = res.optString("temp_password")
                    if (res.optString("status") == "success" && tmp.isNotEmpty()) {
                        AlertDialog.Builder(this@PasswordActivity)
                            .setTitle("One-time password for $name")
                            .setMessage("$tmp\n\nTell this to $name on a call or in person. It works once.")
                            .setPositiveButton("Copy") { _, _ ->
                                (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("password", tmp))
                                Toast.makeText(this@PasswordActivity, "Copied", Toast.LENGTH_SHORT).show()
                            }
                            .setNegativeButton("Close", null).show()
                        loadRequests()
                    } else {
                        Toast.makeText(this@PasswordActivity, res.optString("message", "Could not reset"), Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null).show()
    }
}
