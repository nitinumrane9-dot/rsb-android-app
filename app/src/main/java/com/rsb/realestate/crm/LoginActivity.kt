package com.rsb.realestate.crm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import kotlin.concurrent.thread

class LoginActivity : AppCompatActivity() {
    private var passVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("is_logged_in", false)) {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_login)

        val etUser = findViewById<EditText>(R.id.etUsername)
        val etPass = findViewById<EditText>(R.id.etPassword)
        val btnTogglePass = findViewById<ImageView>(R.id.btnTogglePass)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val tvError = findViewById<TextView>(R.id.tvLoginError)

        btnTogglePass.setOnClickListener {
            passVisible = !passVisible
            etPass.inputType = if (passVisible) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            etPass.setSelection(etPass.text.length)
        }

        btnLogin.setOnClickListener {
            val u = etUser.text.toString().trim()
            val p = etPass.text.toString().trim()
            if (u.isEmpty() || p.isEmpty()) {
                tvError.visibility = View.VISIBLE
                tvError.text = "Please enter username and password"
                return@setOnClickListener
            }

            btnLogin.isEnabled = false
            btnLogin.text = "Signing in..."
            tvError.visibility = View.GONE

            thread {
                val payload = JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "login")
                    .put("username", u)
                    .put("password", p)
                val res = ApiClient.postJson(ApiClient.CRM_API, payload)

                runOnUiThread {
                    btnLogin.isEnabled = true
                    btnLogin.text = "Sign in  ↗"
                    if (res.optString("status") == "success") {
                        val user = res.optJSONObject("user") ?: JSONObject()
                        prefs.edit()
                            .putBoolean("is_logged_in", true)
                            .putInt("emp_id", user.optInt("id", 0))
                            .putBoolean("is_admin", user.optBoolean("is_admin", false))
                            .putString("emp_name", user.optString("name", "Advisor"))
                            .putString("emp_role", user.optString("role", "Presales Executive"))
                            .putString("emp_email", user.optString("email", ""))
                            .putString("virtual_line", user.optString("virtual_line", "+91 8065882811"))
                            .putString("photo_url", user.optString("photo_url", ""))
                            .apply()

                        startActivity(Intent(this, DashboardActivity::class.java))
                        finish()
                    } else {
                        tvError.visibility = View.VISIBLE
                        tvError.text = res.optString("message", "Invalid credentials")
                    }
                }
            }
        }
    }
}