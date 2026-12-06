package com.rsbrealestate.telecrm

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.json.JSONObject

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val session = SessionManager(this)
        if (session.isLoggedIn()) {
            startActivity(Intent(this, DashboardActivity::class.java))
            finish()
            return
        }

        val root = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#F5F6FA")) }
        val container = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(container)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 72, 56, 72)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, 64f, 64f, 64f, 64f)
            }
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val logoBox = TextView(this).apply {
            text = "RSB"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F4B942"))
                cornerRadius = 24f
            }
            layoutParams = LinearLayout.LayoutParams(108, 108).apply { setMargins(0, 0, 28, 0) }
        }
        val brandCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brandCol.addView(TextView(this).apply {
            text = "RSB Real Estate"
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
        })
        brandCol.addView(TextView(this).apply {
            text = "Tele-CRM • Pune"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
        })
        brandRow.addView(logoBox)
        brandRow.addView(brandCol)
        hero.addView(brandRow)

        val badge = TextView(this).apply {
            text = "🛡️  Secure staff login"
            setTextColor(Color.parseColor("#E2E8F0"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(28, 14, 28, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = 40f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 48, 0, 28)
            }
        }
        hero.addView(badge)

        hero.addView(TextView(this).apply {
            text = "Every lead.\nEvery call.\nOne pocket CRM."
            setTextColor(Color.WHITE)
            textSize = 32f
            typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(6f, 1.08f)
        })
        container.addView(hero)

        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }

        val userBox = createInputCard("Login username", "Enter your username", false)
        val passBox = createInputCard("Password", "Enter password", true)
        form.addView(userBox.first)
        form.addView(passBox.first)

        val statusTxt = TextView(this).apply {
            setTextColor(Color.parseColor("#DC2626"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(8, 12, 8, 12)
        }
        form.addView(statusTxt)

        val signInBtn = Button(this).apply {
            text = "Sign in   ↗"
            isAllCaps = false
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0F172A"))
                cornerRadius = 44f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 136).apply {
                setMargins(0, 18, 0, 28)
            }
        }
        form.addView(signInBtn)

        val gpsInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 28, 36, 28)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 36f
            }
        }
        gpsInfo.addView(TextView(this).apply {
            text = "🟢  GPS & attendance auto-check-in"
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
        })
        gpsInfo.addView(TextView(this).apply {
            text = "Background location & attendance sync active after login"
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
            setPadding(0, 6, 0, 0)
        })
        form.addView(gpsInfo)
        container.addView(form)
        setContentView(root)

        signInBtn.setOnClickListener {
            val u = userBox.second.text.toString().trim()
            val p = passBox.second.text.toString().trim()
            if (u.isEmpty() || p.isEmpty()) {
                statusTxt.text = "Please enter both username and password."
                return@setOnClickListener
            }
            signInBtn.isEnabled = false
            signInBtn.text = "Signing in..."
            statusTxt.text = ""

            lifecycleScope.launch {
                val res = ApiClient.postJson(
                    ApiClient.BASE_BACKEND_URL,
                    JSONObject().put("action", "native_mobile_api").put("sub", "login").put("username", u).put("password", p)
                )
                if (res.optString("status") == "success") {
                    val user = res.getJSONObject("user")
                    session.saveUser(
                        user.optInt("id", 0),
                        user.optBoolean("is_admin", false),
                        user.optString("name", u),
                        user.optString("role", "Presales"),
                        user.optString("virtual_line", "+91 8065882811"),
                        user.optString("photo_url", "")
                    )
                    startActivity(Intent(this@LoginActivity, DashboardActivity::class.java))
                    finish()
                } else {
                    signInBtn.isEnabled = true
                    signInBtn.text = "Sign in   ↗"
                    statusTxt.text = res.optString("message", "Invalid credentials")
                }
            }
        }
    }

    private fun createInputCard(label: String, hintStr: String, isPass: Boolean): Pair<LinearLayout, EditText> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 24, 36, 24)
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = 36f
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, 0, 0, 24)
            }
        }
        card.addView(TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#64748B"))
            textSize = 12f
        })
        val edit = EditText(this).apply {
            hint = hintStr
            setTextColor(Color.parseColor("#0F172A"))
            setHintTextColor(Color.parseColor("#94A3B8"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            background = null
            setPadding(0, 10, 0, 4)
            inputType = if (isPass) (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD) else InputType.TYPE_CLASS_TEXT
        }
        card.addView(edit)
        return Pair(card, edit)
    }
}