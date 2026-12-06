package com.rsb.telecrm

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import org.json.JSONObject

class LoginActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("rsb_prefs", Context.MODE_PRIVATE)
        if (prefs.contains("emp_name")) {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_login)
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CALL_PHONE
        )
        if (Build.VERSION.SDK_INT >= 33) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 101)

        val etUser = findViewById<EditText>(R.id.etLoginUser)
        val etPass = findViewById<EditText>(R.id.etLoginPass)
        val btnSign = findViewById<Button>(R.id.btnSignIn)
        val tvStat = findViewById<TextView>(R.id.tvLoginStatus)

        btnSign.setOnClickListener {
            val u = etUser.text.toString().trim()
            val p = etPass.text.toString().trim()
            if (u.isEmpty() || p.isEmpty()) {
                tvStat.text = "Please enter username and password."
                return@setOnClickListener
            }
            btnSign.isEnabled = false
            tvStat.text = "Signing in..."
            Thread {
                val res = ApiClient.postJson(ApiClient.BASE_URL, JSONObject().apply {
                    put("sub", "login")
                    put("username", u)
                    put("password", p)
                })
                runOnUiThread {
                    btnSign.isEnabled = true
                    if (res.optString("status") == "success") {
                        val usr = res.getJSONObject("user")
                        ApiClient.saveSession(
                            this,
                            usr.optInt("id", 0),
                            usr.optBoolean("is_admin", false),
                            usr.optString("name", "Advisor"),
                            usr.optString("role", "Presales"),
                            usr.optString("virtual_line", "+91 8065882811"),
                            usr.optString("photo_url", "")
                        )
                        startActivity(Intent(this, DashboardActivity::class.java))
                        finish()
                    } else {
                        tvStat.text = res.optString("message", "Login failed")
                    }
                }
            }.start()
        }
    }
}