package com.rsb.telecrm

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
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

        val etUser = findViewById<EditText>(R.id.etLoginUser)
        val etPass = findViewById<EditText>(R.id.etLoginPass)
        val btnLogin = findViewById<Button>(R.id.btnLoginSubmit)

        btnLogin.setOnClickListener {
            val u = etUser.text.toString().trim()
            val p = etPass.text.toString().trim()
            if (u.isEmpty() || p.isEmpty()) {
                Toast.makeText(this, "Please enter username & password", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            btnLogin.isEnabled = false
            btnLogin.text = "Signing in..."

            thread {
                val payload = JSONObject().apply {
                    put("action", "native_mobile_api")
                    put("sub", "login")
                    put("username", u)
                    put("password", p)
                }
                val res = ApiClient.postJson(ApiClient.CRM_API, payload)
                runOnUiThread {
                    btnLogin.isEnabled = true
                    btnLogin.text = "Sign In Now"
                    if (res.optString("status") == "success") {
                        val usr = res.getJSONObject("user")
                        prefs.edit()
                            .putBoolean("logged_in", true)
                            .putInt("emp_id", usr.optInt("id", 0))
                            .putBoolean("is_admin", usr.optBoolean("is_admin", false))
                            .putString("emp_name", usr.optString("name", "Advisor"))
                            .putString("emp_role", usr.optString("role", "Presales"))
                            .putString("virtual_line", usr.optString("virtual_line", "+91 8065882811"))
                            .putString("photo_url", usr.optString("photo_url", ""))
                            .apply()
                        startActivity(Intent(this, DashboardActivity::class.java))
                        finish()
                    } else {
                        Toast.makeText(this, res.optString("message", "Invalid login"), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
}