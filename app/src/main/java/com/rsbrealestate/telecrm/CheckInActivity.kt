package com.rsbrealestate.telecrm

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.location.Location
import android.media.ExifInterface
import android.media.FaceDetector
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Remembers that today's check-in is done, so screens open without asking again. */
object CheckIn {
    private fun prefs(c: Context) = c.getSharedPreferences("rsb_checkin", Context.MODE_PRIVATE)
    fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    fun okToday(c: Context): Boolean = prefs(c).getString("ok_day", "") == today()
    fun markOk(c: Context) = prefs(c).edit().putString("ok_day", today()).apply()
    fun clear(c: Context) = prefs(c).edit().remove("ok_day").apply()

    /** The server said "check in first" (e.g. HR did not accept the check-in). */
    @Volatile var serverSaysRequired = false

    /** Screens that open without a check-in (sign-in, phone setup, leave request, password, alerts). */
    fun exempt(a: Activity): Boolean = a is LoginActivity || a is PermissionGateActivity || a is PasswordActivity ||
        a is NewLeadAlertActivity || a is CheckInActivity || a is MyHrActivity || a is NotificationsActivity

    fun homeIntent(c: Context): Intent =
        Intent(c, if (SessionManager(c).isHr()) HrActivity::class.java else DashboardActivity::class.java)
}

/**
 * Photo check-in / check-out. A live camera photo (front camera, no gallery) + GPS.
 * The server uses its own clock and decides: office / project site = accepted, elsewhere = HR checks.
 */
class CheckInActivity : RsbActivity() {

    private lateinit var session: SessionManager
    private lateinit var body: LinearLayout
    private lateinit var statusTxt: TextView
    private lateinit var mainBtn: LinearLayout
    private lateinit var preview: ImageView
    private var kind = "IN"
    private var photoFile: File? = null
    private var shotAt = 0L
    private var busy = false

    private val camPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) openCamera() else say("Please allow the camera. The check-in needs a live photo.", C.RED)
    }
    private val locPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) start() else say("Please allow location. The check-in needs your location.", C.RED)
    }
    private val camera = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val f = photoFile
        if (res.resultCode != Activity.RESULT_OK || f == null || !f.exists() || f.length() < 2000) {
            say("No photo taken. Press the button and take your photo.", C.RED)
            return@registerForActivityResult
        }
        // the file is written by the camera just now (a photo from the gallery cannot reach it)
        if (f.lastModified() < shotAt - 5000) { say("Please take a new photo with the camera.", C.RED); return@registerForActivityResult }
        process(f)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = SessionManager(this)
        if (!session.isLoggedIn() || !session.isEmployee()) { finish(); return }
        kind = if (intent.getStringExtra("kind") == "OUT") "OUT" else "IN"

        val root = vbox().apply { setBackgroundColor(C.BG) }
        val backAct: (() -> Unit)? = if (kind == "OUT") fun() { finish() } else fun() { moveTaskToBack(true) }
        root.addView(RsbNav.topBar(this, if (kind == "IN") "Check in" else "Check out", session.getEmpName(), null, backAct))
        val sc = ScrollView(this).apply { isFillViewport = true }
        body = vbox().apply { setPadding(dp(18), dp(8), dp(18), dp(40)); gravity = Gravity.CENTER_HORIZONTAL }
        sc.addView(body)
        root.addView(sc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        val c = card(20, Color.WHITE, 26)
        val first = session.getEmpName().trim().split(" ").firstOrNull { it.isNotBlank() } ?: ""
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val hello = if (hour < 12) "Good morning" else if (hour < 17) "Good afternoon" else "Good evening"
        val who = if (first.isNotEmpty()) ", $first" else ""
        c.addView(txt(if (kind == "IN") "📸  $hello$who!" else "📸  Going home$who?", 22f, C.TEXT, BOLD).apply { gravity = Gravity.CENTER })
        c.addView(txt(if (kind == "IN") "Take a selfie to start your day. The app checks your photo and location. Until you check in, leads and calls stay locked."
                      else "Take a selfie to end your day. Your work time is counted until this check-out.",
            13f, C.MUTED, REGULAR).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(14)) })
        preview = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE; background = roundBg(C.LINE, 20) }
        c.addView(preview, LinearLayout.LayoutParams(dp(160), dp(200)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12) })
        statusTxt = txt("", 13f, C.TEXT, MEDIUM).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(12)) }
        c.addView(statusTxt)
        mainBtn = pillBtn(if (kind == "IN") "Take photo & check in" else "Take photo & check out", C.NAVY, Color.WHITE, R.drawable.ic_camera, 56).apply { setOnClickListener { start() } }
        c.addView(mainBtn, lpMW(0, 0, this))
        c.addView(txt("In the office or at a project site it is accepted at once. Somewhere else (client meeting), write where you are — HR will check it.",
            11f, C.HINT, REGULAR).apply { gravity = Gravity.CENTER; setPadding(0, dp(14), 0, 0) })
        body.addView(c, lpMW(10, 14, this))

        if (kind == "IN") {
            body.addView(pillBtn("Ask for leave today", Color.WHITE, C.NAVY, R.drawable.ic_calendar, 46).apply {
                setOnClickListener { startActivity(Intent(this@CheckInActivity, MyHrActivity::class.java)) }
            }, lpMW(0, 10, this))
            body.addView(pillBtn("Sign out", Color.WHITE, C.RED, R.drawable.ic_logout, 46).apply { setOnClickListener { signOut() } }, lpMW(0, 0, this))
            onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() { moveTaskToBack(true) }
            })
            checkStatus()
        }
    }

    private fun say(s: String, color: Int = C.TEXT) { statusTxt.text = s; statusTxt.setTextColor(color) }

    private fun setBusy(b: Boolean) { busy = b; mainBtn.alpha = if (b) 0.5f else 1f; mainBtn.isEnabled = !b }

    /** Already checked in today (or a day off)? Then go straight to work. */
    private fun checkStatus() {
        say("Checking…", C.MUTED)
        lifecycleScope.launch {
            val r = ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "ci_status"))
            if (r.optString("status") != "success") { say(r.optString("message", "No internet. Please check your connection."), C.RED); return@launch }
            val s = r.optJSONObject("state") ?: JSONObject()
            if (s.optBoolean("can_work", false)) {
                CheckIn.markOk(this@CheckInActivity)
                if (!s.optBoolean("required", true) && s.optString("reason").isNotEmpty())
                    Toast.makeText(this@CheckInActivity, s.optString("reason"), Toast.LENGTH_LONG).show()
                goHome()
                return@launch
            }
            CheckIn.clear(this@CheckInActivity)
            say(s.optString("rejected_note").ifEmpty { "You have not checked in today." }, if (s.optString("rejected_note").isNotEmpty()) C.RED else C.TEXT)
        }
    }

    private fun start() {
        if (busy) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            locPerm.launch(Manifest.permission.ACCESS_FINE_LOCATION); return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            camPerm.launch(Manifest.permission.CAMERA); return
        }
        // [v10.17] face is a must: Isha asks for it before the camera opens
        say("Show your face clearly to the camera, then take the photo.", C.NAVY)
        Isha.say(this, ishaLine("show"))
        openCamera()
    }

    private var faceTries = 0
    private fun ishaLine(k: String): String = when (Isha.lang(this) + ":" + k) {
        "hi:show" -> "कृपया अपना चेहरा कैमरे में साफ़ दिखाइए, फिर फोटो लीजिए।"
        "mr:show" -> "कृपया तुमचा चेहरा कॅमेऱ्यात स्पष्ट दाखवा, मग फोटो काढा."
        "hi:miss" -> "चेहरा नहीं दिख रहा! चेहरा नहीं दिख रहा! फोटो में आपका चेहरा नहीं है। कृपया चेहरे के साथ फिर से फोटो लीजिए।"
        "mr:miss" -> "चेहरा दिसत नाही! चेहरा दिसत नाही! फोटोमध्ये तुमचा चेहरा नाही. कृपया चेहऱ्यासह पुन्हा फोटो काढा."
        "en:miss" -> "Face missing! Face missing! Your face is not in the photo. Please take the photo again with your face."
        else -> "Please show your face clearly to the camera, then take the photo."
    }

    private fun openCamera() {
        try {
            val dir = File(cacheDir, "checkin").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val f = File(dir, "selfie_" + System.currentTimeMillis() + ".jpg")
            photoFile = f
            val uri: Uri = FileProvider.getUriForFile(this, "$packageName.files", f)
            val i = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                putExtra("android.intent.extras.CAMERA_FACING", 1)          // front camera (most phones)
                putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            shotAt = System.currentTimeMillis()
            camera.launch(i)
        } catch (e: Exception) {
            say("Could not open the camera: " + (e.message ?: "error"), C.RED)
        }
    }

    private fun process(f: File) {
        setBusy(true)
        say("Checking your photo and location…", C.MUTED)
        lifecycleScope.launch {
            val shot = withContext(Dispatchers.Default) { prepare(f) }
            try { f.delete() } catch (e: Exception) { }
            if (shot == null) { setBusy(false); say("The photo could not be read. Please take it again.", C.RED); return@launch }
            preview.setImageBitmap(shot.first); preview.visibility = View.VISIBLE
            if (!shot.third) { // [v10.17] no face = nothing is sent to the server
                faceTries++
                preview.visibility = View.GONE
                setBusy(false)
                say("⚠️ Face missing! Your face is not in the photo. Show your face clearly in good light and take the photo again.", C.RED)
                Isha.say(this@CheckInActivity, ishaLine("miss"))
                return@launch
            }
            val loc = getLocation()
            if (loc == null) { setBusy(false); say("Could not get your location. Turn on Location (GPS), go near a window and try again.", C.RED); return@launch }
            send(shot.second, shot.third, loc, "")
        }
    }

    /** Small, upright JPEG + whether a face is seen. */
    private fun prepare(f: File): Triple<Bitmap, String, Boolean>? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        var sample = 1
        while (o.outWidth / (sample * 2) >= 1024 && o.outHeight / (sample * 2) >= 1024) sample *= 2
        var bmp = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })!!
        val rot = when (ExifInterface(f.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f; ExifInterface.ORIENTATION_ROTATE_180 -> 180f; ExifInterface.ORIENTATION_ROTATE_270 -> 270f; else -> 0f
        }
        val scale = minOf(1f, 1024f / maxOf(bmp.width, bmp.height))
        if (rot != 0f || scale < 1f) {
            val m = Matrix().apply { postScale(scale, scale); postRotate(rot) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        Triple(bmp, Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP), hasFace(bmp))
    } catch (e: Throwable) { null }

    private fun hasFace(src: Bitmap): Boolean {
        if (hasFace1(src)) return true
        for (deg in listOf(90f, 270f)) {
            try {
                val m = Matrix().apply { postRotate(deg) }
                if (hasFace1(Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true))) return true
            } catch (e: Throwable) { }
        }
        return false
    }

    private fun hasFace1(src: Bitmap): Boolean = try {
        val w0 = minOf(480, src.width)
        val h0 = (src.height * (w0.toFloat() / src.width)).toInt()
        val w = if (w0 % 2 == 0) w0 else w0 - 1
        val small = Bitmap.createScaledBitmap(src, w, h0, true).copy(Bitmap.Config.RGB_565, false)
        val faces = arrayOfNulls<FaceDetector.Face>(3)
        FaceDetector(small.width, small.height, 3).findFaces(small, faces) > 0
    } catch (e: Throwable) { false }

    @android.annotation.SuppressLint("MissingPermission")
    private suspend fun getLocation(): Location? {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val fused = LocationServices.getFusedLocationProviderClient(this)
        var best: Location? = null
        for (i in 0 until 3) {
            val cts = CancellationTokenSource()
            val l = try { withTimeoutOrNull(15000) { fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await() } } catch (e: Exception) { null }
            if (l == null) cts.cancel()
            if (l != null && (best == null || l.accuracy < best.accuracy)) best = l
            if (best != null && best.accuracy <= 60f) break
        }
        return best
    }

    private fun isMock(l: Location): Boolean =
        if (Build.VERSION.SDK_INT >= 31) l.isMock else @Suppress("DEPRECATION") l.isFromMockProvider

    private fun send(photo: String, face: Boolean, loc: Location, note: String) {
        setBusy(true)
        say("Saving…", C.MUTED)
        lifecycleScope.launch {
            val req = JSONObject().put("sub", "ci_submit").put("kind", kind).put("lat", loc.latitude).put("lng", loc.longitude)
                .put("acc", loc.accuracy.toDouble()).put("mock", if (isMock(loc)) 1 else 0).put("face", if (face) 1 else 0)
                .put("photo", photo).put("note", note)
            val r = ApiClient.postJson(ApiClient.MAIN_API_URL, req)
            setBusy(false)
            when (r.optString("status")) {
                "success" -> {
                    if (kind == "IN") CheckIn.markOk(this@CheckInActivity)
                    Toast.makeText(this@CheckInActivity, r.optString("message", "Done."), Toast.LENGTH_LONG).show()
                    if (kind == "IN") goHome() else finish()
                }
                "need_note" -> askWhere(r.optString("message")) { send(photo, face, loc, it) }
                else -> say(r.optString("message", "Could not save. Please try again."), C.RED)
            }
        }
    }

    private fun askWhere(msg: String, done: (String) -> Unit) {
        val e = EditText(this).apply { hint = "Where are you? e.g. Client visit at Kharadi"; setSingleLine(false); minLines = 2 }
        val box = vbox().apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) }
        AlertDialog.Builder(this).setTitle("You are not in the office").setMessage(msg).setView(box)
            .setPositiveButton("Send to HR") { _, _ ->
                val t = e.text.toString().trim()
                if (t.length < 3) say("Please write where you are.", C.RED) else done(t)
            }
            .setNegativeButton("Cancel") { _, _ -> say("Not saved. Press the button to try again.", C.MUTED) }.show()
    }

    private fun goHome() {
        startActivity(CheckIn.homeIntent(this).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    private fun signOut() {
        AlertDialog.Builder(this).setTitle("Sign out?").setPositiveButton("Sign out") { _, _ ->
            lifecycleScope.launch {
                ApiClient.postJson(ApiClient.MAIN_API_URL, JSONObject().put("sub", "logout"))
                Background.stopAll(this@CheckInActivity)
                CheckIn.clear(this@CheckInActivity)
                session.logout()
                startActivity(Intent(this@CheckInActivity, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
                finish()
            }
        }.setNegativeButton("Cancel", null).show()
    }
}