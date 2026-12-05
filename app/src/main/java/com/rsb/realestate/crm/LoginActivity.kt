package com.rsb.realestate.crm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject
import kotlin.concurrent.thread

class LoginActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("rsb_crm_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("logged_in", false)) {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_login)

        val etUser = findViewById<EditText>(R.id.etUsername)
        val etPass = findViewById<EditText>(R.id.etPassword)
        val tvErr  = findViewById<TextView>(R.id.tvLoginError)
        val btnIn  = findViewById<Button>(R.id.btnLogin)

        btnIn.setOnClickListener {
            val u = etUser.text.toString().trim()
            val p = etPass.text.toString().trim()
            if (u.isEmpty() || p.isEmpty()) {
                tvErr.text = "Please enter your username and password"
                return@setOnClickListener
            }
            btnIn.isEnabled = false
            btnIn.text = "Signing In..."
            tvErr.text = ""

            thread {
                val payload = JSONObject()
                    .put("action", "native_mobile_api")
                    .put("sub", "login")
                    .put("username", u)
                    .put("password", p)
                val res = ApiClient.postJson(ApiClient.CRM_API, payload)
                runOnUiThread {
                    btnIn.isEnabled = true
                    btnIn.text = "Sign In"
                    if (res.optString("status") == "success") {
                        val user = res.getJSONObject("user")
                        prefs.edit()
                            .putBoolean("logged_in", true)
                            .putInt("emp_id", user.optInt("id", 0))
                            .putBoolean("is_admin", user.optBoolean("is_admin", false))
                            .putString("emp_name", user.optString("name", "Advisor"))
                            .putString("emp_role", user.optString("role", "Property Advisor"))
                            .putString("emp_email", user.optString("email", "advisor@rsbrealty.in"))
                            .putString("virtual_line", user.optString("virtual_line", "+91 8065882811"))
                            .putString("photo_url", user.optString("photo_url", ""))
                            .apply()
                        startActivity(Intent(this, DashboardActivity::class.java))
                        finish()
                    } else {
                        tvErr.text = res.optString("message", "Unable to sign in. Please try again.")
                    }
                }
            }
        }
    }
}