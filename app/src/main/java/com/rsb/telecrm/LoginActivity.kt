package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class LoginActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("RSB_CRM", Context.MODE_PRIVATE)
        if (prefs.getBoolean("logged_in", false)) {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }
        setContentView(R.layout.activity_login)

        val etUser = findViewById<EditText>(R.id.etUsername)
        val etPass = findViewById<EditText>(R.id.etPassword)
        val btnSign = findViewById<Button>(R.id.btnSignIn)

        btnSign.setOnClickListener {
            val u = etUser.text.toString().trim()
            val p = etPass.text.toString().trim()
            if (u.isEmpty() || p.isEmpty()) {
                Toast.makeText(this, "Enter username and password", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            btnSign.isEnabled = false
            btnSign.text = "Signing in..."
            Thread {
                val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                    put("sub", "login")
                    put("username", u)
                    put("password", p)
                })
                runOnUiThread {
                    btnSign.isEnabled = true
                    btnSign.text = "Sign in   ↗"
                    if (res.optString("status") == "success") {
                        val user = res.getJSONObject("user")
                        prefs.edit()
                            .putBoolean("logged_in", true)
                            .putInt("emp_id", user.optInt("id", 0))
                            .putBoolean("is_admin", user.optBoolean("is_admin", false))
                            .putString("emp_name", user.optString("name", "Advisor"))
                            .putString("emp_role", user.optString("role", "Presales"))
                            .putString("virtual_line", user.optString("virtual_line", "+91 8065882811"))
                            .putString("photo_url", user.optString("photo_url", ""))
                            .apply()
                        startActivity(Intent(this, DashboardActivity::class.java))
                        finish()
                    } else {
                        Toast.makeText(this, res.optString("message", "Login failed"), Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }
    }
}