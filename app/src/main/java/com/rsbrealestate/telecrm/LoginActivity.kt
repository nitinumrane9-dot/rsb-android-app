package com.rsbrealestate.telecrm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject

class LoginActivity : AppCompatActivity() {

    private lateinit var session: SessionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        requestAllPermissions()

        if (session.isLoggedIn()) {
            startPersistentTrackingIfEmployee()
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B132B"))
            isFillViewport = true
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(56, 72, 56, 72)
        }

        val badge = TextView(this).apply {
            text = "RSB REAL ESTATE BUYERS • PUNE"
            setTextColor(Color.parseColor("#F4B942"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 12)
        }
        val title = TextView(this).apply {
            text = "Enterprise Tele-CRM"
            setTextColor(Color.WHITE)
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }
        val subtitle = TextView(this).apply {
            text = "Admin & Employee Official Cloud Calling Portal"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 48, 44, 48)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111C3A"))
                cornerRadius = 48f
                setStroke(2, Color.parseColor("#1E293B"))
            }
        }

        val userField = EditText(this).apply {
            hint = "Username (e.g. sonam, test or admin)"
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0B132B"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 28)
            }
        }

        val passField = EditText(this).apply {
            hint = "Password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setHintTextColor(Color.parseColor("#64748B"))
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0B132B"))
                cornerRadius = 28f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 36)
            }
        }

        val loginBtn = Button(this).apply {
            text = "Sign In & Start Shift"
            isAllCaps = false
            setTextColor(Color.parseColor("#0B132B"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F4B942"))
                cornerRadius = 32f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 132)
        }

        val statusTxt = TextView(this).apply {
            setTextColor(Color.parseColor("#FCA5A5"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        loginBtn.setOnClickListener {
            val u = userField.text.toString().trim()
            val p = passField.text.toString().trim()
            if (u.isEmpty() || p.isEmpty()) {
                statusTxt.text = "Please enter username and password"
                return@setOnClickListener
            }
            loginBtn.isEnabled = false
            loginBtn.text = "Signing in..."
            lifecycleScope.launch {
                val res = ApiClient.postJson(
                    ApiClient.MAIN_API_URL,
                    JSONObject().put("sub", "login").put("username", u).put("password", p)
                )
                if (res.optString("status") == "success") {
                    val user = res.getJSONObject("user")
                    session.saveUser(
                        user.optInt("id", 0),
                        user.optBoolean("is_admin", false),
                        user.optString("name", u),
                        user.optString("role", "Presales"),
                        user.optString("virtual_line", "+91 7965562217"),
                        user.optString("photo_url", "")
                    )
                    startPersistentTrackingIfEmployee()
                    startActivity(Intent(this@LoginActivity, DashboardActivity::class.java))
                    finish()
                } else {
                    loginBtn.isEnabled = true
                    loginBtn.text = "Sign In & Start Shift"
                    statusTxt.text = res.optString("message", "Invalid credentials")
                }
            }
        }

        card.addView(userField)
        card.addView(passField)
        card.addView(loginBtn)
        card.addView(statusTxt)
        container.addView(badge)
        container.addView(title)
        container.addView(subtitle)
        container.addView(card)
        root.addView(container)
        setContentView(root)
    }

    private fun startPersistentTrackingIfEmployee() {
        if (!session.isAdmin() && session.getEmpId() > 0) {
            val svc = Intent(this, LocationTrackingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(svc)
            } else {
                startService(svc)
            }
        }
    }

    private fun requestAllPermissions() {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 101)
        }
    }
}