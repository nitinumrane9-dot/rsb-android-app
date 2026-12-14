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

        // [LOCATION FIX] Employee without Location permission must not jump to Dashboard
        // (Dashboard sends them back here -> endless loop, tracking never starts). Show permission dialog instead (onResume).
        if (session.isLoggedIn() && (session.isAdmin() || hasLocationPermissions())) {
            startPersistentTrackingIfEmployee()
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#F5F6FA"))
            isFillViewport = true
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(56, 72, 56, 72)
        }

        val badge = TextView(this).apply {
            text = "RSB REAL ESTATE BUYERS • PUNE"
            setTextColor(Color.parseColor("#059669"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 12)
        }
        val title = TextView(this).apply {
            text = "RSB Tele-CRM"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }
        val subtitle = TextView(this).apply {
            text = "Sign in to your official advisor account"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 48)
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(44, 48, 44, 48)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 48f
                setStroke(2, Color.parseColor("#E2E8F0"))
            }
        }

        val userField = EditText(this).apply {
            hint = "Username"
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 15f
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F8FAFC"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#CBD5E1"))
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 28)
            }
        }

        val passField = EditText(this).apply {
            hint = "Password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setHintTextColor(Color.parseColor("#94A3B8"))
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 15f
            setPadding(36, 32, 36, 32)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F8FAFC"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#CBD5E1"))
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 36)
            }
        }

        val loginBtn = Button(this).apply {
            text = "Sign In"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 32f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 132)
        }

        val statusTxt = TextView(this).apply {
            setTextColor(Color.parseColor("#DC2626"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        loginBtn.setOnClickListener {
            if (!hasAllRequiredPermissions()) {
                showMandatoryPermissionDialog()
                return@setOnClickListener
            }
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
                    loginBtn.text = "Sign In"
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

    override fun onResume() {
        super.onResume()
        if (session.isLoggedIn()) {
            if (hasAllRequiredPermissions()) {
                startPersistentTrackingIfEmployee()
                startActivity(Intent(this, DashboardActivity::class.java))
                finish()
            } else {
                showMandatoryPermissionDialog()
            }
        }
    }

    private fun hasAllRequiredPermissions(): Boolean {
        val fineOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val bgOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        } else true
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else true
        return fineOk && bgOk && notifOk
    }

    private fun showMandatoryPermissionDialog() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Permissions Required")
            .setMessage("You are not allowed to use this app, you have to allow all permissions (Location: Allow all the time & Notifications).")
            .setCancelable(false)
            .setPositiveButton("Open Settings") { _, _ ->
                val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = android.net.Uri.fromParts("package", packageName, null)
                }
                startActivity(intent)
            }
            .show()
    }

    private fun hasLocationPermissions(): Boolean {
        val fineOk = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val bgOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED
        } else true
        return fineOk && bgOk
    }

    private fun startPersistentTrackingIfEmployee() {
        if (!session.isAdmin() && session.getEmpId() > 0) {
            // [LOCATION FIX] Android 14: starting a location foreground service without Location permission crashes the app
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
            try {
                val svc = Intent(this, LocationTrackingService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svc)
                } else {
                    startService(svc)
                }
            } catch (e: Exception) { }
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
        } else {
            requestBackgroundLocationIfNeeded()
        }
    }

    // [LOCATION FIX] "Allow all the time" (background location) was never requested by the app.
    // Android 10+ requires it to be asked separately, only after foreground location is granted.
    private fun requestBackgroundLocationIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 102)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            requestBackgroundLocationIfNeeded()
        }
        if (session.isLoggedIn()) {
            startPersistentTrackingIfEmployee()
        }
    }
}