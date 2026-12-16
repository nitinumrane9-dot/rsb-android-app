package com.rsbrealestate.telecrm

import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Admin only: live map of all staff on Google Maps (like a delivery app).
 * Tap a person's photo (on the map or on their card) -> their exact spot opens in the Google Maps app.
 * Tap the rest of a card -> zoom to that person and show today's route.
 */
class LiveMapActivity : RsbActivity() {

    private class Person(
        val id: Int, val name: String, val role: String, val photo: String,
        val lat: Double, val lng: Double, val ageSec: Long, val online: Boolean, val gpsOn: Boolean,
        val battery: Int, val network: String, val speed: Double, val inOffice: Boolean, val officeDistM: Int,
        val device: String, val firstIn: String, val lastOut: String, val kmToday: Double, val warning: String,
        val gpsLive: Boolean, val devCount: Int, val movement: String, val lastSeenIst: String, val inOut: String,
        val visits: Int, val charging: Boolean, val devices: JSONArray, val history: JSONArray
    ) {
        val hasPos: Boolean get() = Math.abs(lat) > 0.1 && Math.abs(lng) > 0.1
        val state: String get() = when {
            !online -> "off"
            !gpsOn -> "nogps"
            inOffice -> "office"
            speed >= 3 -> "move"
            else -> "idle"
        }
    }

    private lateinit var mapView: MapView
    private var gmap: GoogleMap? = null
    private var poll: Job? = null
    private var team = listOf<Person>()
    private val markers = HashMap<Int, Marker>()
    private val markerState = HashMap<Int, String>()
    private val photoBmp = HashMap<Int, Bitmap>()
    private val photoLoading = HashSet<Int>()
    private var trailLine: Polyline? = null
    private var trailFor = 0
    private var trailCount = 0
    private var officeDrawn = false
    private var fitted = false
    private var selected = 0
    private var filter = "All"
    private var lastTrailAt = 0L
    private var lastUpdate = 0L

    private lateinit var subTxt: TextView
    private lateinit var chipRow: LinearLayout
    private lateinit var cardRow: LinearLayout
    private lateinit var detailBox: LinearLayout
    private lateinit var sheetSub: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val s = SessionManager(this)
        if (!s.isLoggedIn() || !s.isAdmin()) { finish(); return }
        // Built without a Google Maps key -> use the web map instead
        if (!hasMapsKey()) {
            startActivity(Intent(this, LiveMapWebActivity::class.java).putExtra("emp_id", intent.getIntExtra("emp_id", 0)))
            finish(); return
        }
        selected = intent.getIntExtra("emp_id", 0)

        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        mapView = MapView(this)
        root.addView(mapView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Top: back, title, refresh + filter chips
        val top = vbox().apply { setPadding(dp(14), dp(12), dp(14), 0) }
        val head = hbox()
        head.addView(circleBtn(R.drawable.ic_back, Color.WHITE, C.NAVY, 46, 20, "Back").apply { setOnClickListener { finish() } })
        val titleBox = vbox().apply {
            background = roundBg(Color.WHITE, 22)
            setPadding(dp(16), dp(9), dp(16), dp(9))
        }
        titleBox.addView(txt("Live team", 16f, C.TEXT, BOLD, 1))
        subTxt = txt("Loading…", 11f, C.MUTED, MEDIUM, 1).apply { setPadding(0, dp(3), 0, 0) }
        titleBox.addView(subTxt)
        head.addView(titleBox, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(10); marginEnd = dp(10)
        })
        head.addView(circleBtn(R.drawable.ic_history, Color.WHITE, C.NAVY, 46, 20, "Refresh").apply {
            setOnClickListener { lastTrailAt = 0; refreshNow() }
        })
        top.addView(head)
        chipRow = hbox().apply { setPadding(0, dp(10), 0, dp(4)) }
        top.addView(hScroll(chipRow))
        root.addView(top, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Bottom sheet: people cards + details of the selected person
        val sheet = vbox().apply {
            background = roundBg(Color.WHITE, 28)
            setPadding(0, dp(14), 0, dp(16))
            elevation = dpf(12f)
        }
        val sh = hbox().apply { setPadding(dp(18), 0, dp(18), dp(10)) }
        sh.addView(txt("Team status", 16f, C.TEXT, BOLD), lpWeight(this))
        sheetSub = txt("", 12f, C.MUTED, MEDIUM)
        sh.addView(sheetSub)
        sheet.addView(sh)
        cardRow = hbox().apply { setPadding(dp(14), 0, dp(14), 0) }
        sheet.addView(hScroll(cardRow))
        detailBox = vbox().apply { setPadding(dp(16), 0, dp(16), 0) }
        sheet.addView(detailBox)
        root.addView(sheet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            leftMargin = dp(8); rightMargin = dp(8); bottomMargin = dp(8)
        })

        // "Show everyone" button above the sheet
        val fit = circleBtn(R.drawable.ic_group, Color.WHITE, C.NAVY, 46, 20, "Show everyone").apply {
            setOnClickListener { selectPerson(0); fitAll(true) }
        }
        root.addView(fit, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.END or Gravity.BOTTOM).apply {
            rightMargin = dp(18); bottomMargin = dp(300)
        })
        sheet.addOnLayoutChangeListener { _, _, t, _, b, _, _, _, _ ->
            val h = b - t
            (fit.layoutParams as FrameLayout.LayoutParams).bottomMargin = h + dp(20)
            fit.requestLayout()
            gmap?.setPadding(0, dp(120), 0, h + dp(8))
        }

        setContentView(root)
        renderChips()

        mapView.onCreate(savedInstanceState?.getBundle("map"))
        mapView.getMapAsync { m ->
            gmap = m
            m.uiSettings.isMapToolbarEnabled = false
            m.uiSettings.isCompassEnabled = false
            m.uiSettings.isZoomControlsEnabled = false
            m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(18.5569678, 73.9548516), 12f))
            // Tap a photo on the map -> open Google Maps app at that person's spot
            m.setOnMarkerClickListener { mk ->
                val id = (mk.tag as? Int) ?: 0
                if (id > 0) { selectPerson(id, moveCamera = false); openInGoogleMaps(id) }
                true
            }
            m.setOnMapClickListener { selectPerson(0) }
            if (team.isNotEmpty()) drawTeam()
        }
    }

    private fun hasMapsKey(): Boolean = try {
        val ai = packageManager.getApplicationInfo(packageName, PackageManager.GET_META_DATA)
        !ai.metaData?.getString("com.google.android.geo.API_KEY").isNullOrBlank()
    } catch (e: Exception) { false }

    // ---------- data ----------

    private fun startPolling() {
        poll?.cancel()
        poll = lifecycleScope.launch {
            while (isActive) {
                load()
                delay(5000)
            }
        }
    }

    private fun refreshNow() { lifecycleScope.launch { load() } }

    private suspend fun load() {
        val sel = selected
        val wantTrail = sel > 0 && (sel != trailFor || System.currentTimeMillis() - lastTrailAt > 15000)
        val req = JSONObject().put("sub", "live_team")
        if (wantTrail) req.put("view_emp_id", sel)
        val res = ApiClient.postJson(ApiClient.MAIN_API_URL, req)
        if (res.optString("status") != "success" || isFinishing) return
        lastUpdate = System.currentTimeMillis()
        val arr = res.optJSONArray("team") ?: JSONArray()
        val list = ArrayList<Person>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            list.add(Person(
                e.optInt("id"), e.optString("name"), e.optString("role"), e.optString("photo"),
                e.optDouble("lat", 0.0), e.optDouble("lng", 0.0), e.optLong("age_sec", -1), e.optBoolean("online"),
                e.optBoolean("gps_on"), e.optInt("battery", -1), e.optString("network"), e.optDouble("speed_kmh", 0.0),
                e.optBoolean("inside_office"), e.optInt("office_dist_m", 0), e.optString("device"),
                e.optString("first_in"), e.optString("last_out"), e.optDouble("km_today", 0.0), e.optString("warning"),
                e.optString("gps_status") == "ON", e.optInt("devices_count", 0), e.optString("movement"),
                e.optString("last_seen_ist"), e.optString("in_out"), e.optInt("visits", 0), e.optBoolean("charging"),
                e.optJSONArray("devices") ?: JSONArray(), e.optJSONArray("device_history") ?: JSONArray()
            ))
        }
        team = list
        res.optJSONObject("office")?.let { drawOffice(it) }
        if (wantTrail) {
            lastTrailAt = System.currentTimeMillis()
            drawTrail(sel, res.optJSONArray("trail") ?: JSONArray())
        }
        drawTeam()
    }

    // ---------- map drawing ----------

    private fun drawOffice(o: JSONObject) {
        val m = gmap ?: return
        if (officeDrawn) return
        val lat = o.optDouble("lat", 0.0); val lng = o.optDouble("lng", 0.0)
        if (Math.abs(lat) < 0.1) return
        officeDrawn = true
        val ll = LatLng(lat, lng)
        m.addCircle(CircleOptions().center(ll).radius(o.optDouble("radius", 100.0))
            .strokeColor(C.GOLD).strokeWidth(dpf(2f)).fillColor(Color.argb(40, 242, 181, 68)))
        m.addMarker(MarkerOptions().position(ll).anchor(0.5f, 0.5f).zIndex(-1f)
            .icon(BitmapDescriptorFactory.fromBitmap(officeBitmap())))
    }

    private fun drawTeam() {
        val m = gmap
        val on = team.count { it.online }
        subTxt.text = "$on of ${team.size} online • updated just now"
        renderChips()
        renderCards()
        renderDetail()
        if (m == null) return
        val seen = HashSet<Int>()
        for (p in team) {
            if (!p.hasPos) continue
            seen.add(p.id)
            val ll = LatLng(p.lat, p.lng)
            val key = p.state + "|" + (if (photoBmp.containsKey(p.id)) "p" else "i") + "|" + (p.id == selected)
            var mk = markers[p.id]
            if (mk == null) {
                mk = m.addMarker(MarkerOptions().position(ll).anchor(0.5f, 0.36f).zIndex(if (p.online) 2f else 1f)
                    .icon(BitmapDescriptorFactory.fromBitmap(personBitmap(p))))
                if (mk != null) { mk.tag = p.id; markers[p.id] = mk; markerState[p.id] = key }
            } else {
                if (mk.position.latitude != p.lat || mk.position.longitude != p.lng) glide(mk, ll)
                if (markerState[p.id] != key) {
                    mk.setIcon(BitmapDescriptorFactory.fromBitmap(personBitmap(p)))
                    markerState[p.id] = key
                }
                mk.zIndex = if (p.id == selected) 5f else if (p.online) 2f else 1f
            }
            loadPhoto(p)
        }
        markers.keys.filter { it !in seen }.forEach { markers.remove(it)?.remove(); markerState.remove(it) }
        if (!fitted) {
            fitted = true
            if (selected > 0) team.firstOrNull { it.id == selected && it.hasPos }?.let { zoomTo(it) } else fitAll(false)
        }
    }

    /** Smooth move of a marker to its new spot (like a delivery app). */
    private fun glide(mk: Marker, to: LatLng) {
        val from = mk.position
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1200
            addUpdateListener { a ->
                val f = a.animatedFraction.toDouble()
                try { mk.position = LatLng(from.latitude + (to.latitude - from.latitude) * f, from.longitude + (to.longitude - from.longitude) * f) } catch (e: Exception) { }
            }
            start()
        }
    }

    private fun drawTrail(id: Int, pts: JSONArray) {
        val m = gmap ?: return
        trailLine?.remove(); trailLine = null
        trailFor = id
        val ll = ArrayList<LatLng>()
        for (i in 0 until pts.length()) {
            val a = pts.optJSONArray(i) ?: continue
            ll.add(LatLng(a.optDouble(0), a.optDouble(1)))
        }
        trailCount = ll.size
        if (ll.size > 1 && id == selected) {
            trailLine = m.addPolyline(PolylineOptions().addAll(ll).color(C.NAVY).width(dpf(5f)).geodesic(false))
        }
        renderDetail()
    }

    private fun fitAll(animate: Boolean) {
        val m = gmap ?: return
        val pts = team.filter { it.hasPos }.map { LatLng(it.lat, it.lng) }
        if (pts.isEmpty()) return
        try {
            val cu = if (pts.size == 1) CameraUpdateFactory.newLatLngZoom(pts[0], 15f)
            else CameraUpdateFactory.newLatLngBounds(LatLngBounds.builder().apply { pts.forEach { include(it) } }.build(), dp(60))
            if (animate) m.animateCamera(cu) else m.moveCamera(cu)
        } catch (e: Exception) { }
    }

    private fun zoomTo(p: Person) {
        try { gmap?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(p.lat, p.lng), 16f)) } catch (e: Exception) { }
    }

    private fun selectPerson(id: Int, moveCamera: Boolean = true) {
        if (id == selected && id != 0) { if (moveCamera) team.firstOrNull { it.id == id && it.hasPos }?.let { zoomTo(it) }; return }
        selected = id
        trailLine?.remove(); trailLine = null; trailCount = 0; trailFor = 0
        lastTrailAt = 0
        markerState.clear() // redraw the ring of the selected person
        if (id > 0 && moveCamera) team.firstOrNull { it.id == id && it.hasPos }?.let { zoomTo(it) }
        drawTeam()
        if (id > 0) refreshNow()
    }

    private fun openInGoogleMaps(id: Int) {
        val p = team.firstOrNull { it.id == id } ?: return
        if (!p.hasPos) return
        val ll = "${p.lat},${p.lng}"
        val label = Uri.encode(p.name)
        val gm = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$ll?q=$ll($label)")).setPackage("com.google.android.apps.maps")
        try { startActivity(gm) } catch (e: Exception) {
            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/search/?api=1&query=$ll"))) } catch (e2: Exception) { }
        }
    }

    // ---------- marker pictures ----------

    private fun ringColor(state: String): Int = when (state) {
        "move" -> C.GREEN
        "office" -> C.BLUE
        "nogps" -> C.RED
        "off" -> Color.parseColor("#9AA0B0")
        else -> C.GOLD
    }

    /** Round photo (or initials) with a coloured ring + the name under it. */
    private fun personBitmap(p: Person): Bitmap {
        val size = dp(if (p.id == selected) 60 else 52)
        val labelH = dp(22)
        val name = p.name.split(" ").firstOrNull() ?: p.name
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dpf(11f); typeface = BOLD }
        val labelW = (tp.measureText(name) + dp(16)).roundToInt()
        val w = maxOf(size, labelW) + dp(4)
        val bmp = Bitmap.createBitmap(w, size + labelH + dp(4), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = w / 2f; val cy = size / 2f + dp(2)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ringColor(p.state) }
        c.drawCircle(cx, cy, size / 2f, ring)
        val inner = size / 2f - dp(4)
        val photo = photoBmp[p.id]
        if (photo != null) {
            val sh = BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = (inner * 2) / minOf(photo.width, photo.height).toFloat()
            val mtx = android.graphics.Matrix().apply {
                setScale(scale, scale)
                postTranslate(cx - photo.width * scale / 2f, cy - photo.height * scale / 2f)
            }
            sh.setLocalMatrix(mtx)
            c.drawCircle(cx, cy, inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = sh })
        } else {
            c.drawCircle(cx, cy, inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            val ip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = C.NAVY; textSize = inner * 0.8f; typeface = BOLD; textAlign = Paint.Align.CENTER
            }
            c.drawText(initialsOf(p.name), cx, cy - (ip.descent() + ip.ascent()) / 2f, ip)
        }
        if (!p.online) c.drawCircle(cx, cy, inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 255, 255, 255) })
        // name label
        val top = size + dp(4).toFloat()
        val rect = RectF(cx - labelW / 2f, top, cx + labelW / 2f, top + labelH)
        c.drawRoundRect(rect, labelH / 2f, labelH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (p.id == selected) C.GOLD else C.NAVY })
        if (p.id == selected) tp.color = C.NAVY
        tp.textAlign = Paint.Align.CENTER
        c.drawText(name, cx, rect.centerY() - (tp.descent() + tp.ascent()) / 2f, tp)
        return bmp
    }

    private fun officeBitmap(): Bitmap {
        val s = dp(44)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawCircle(s / 2f, s / 2f, s / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.NAVY })
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = C.GOLD; textSize = dpf(12f); typeface = BOLD; textAlign = Paint.Align.CENTER }
        c.drawText("RSB", s / 2f, s / 2f - (tp.descent() + tp.ascent()) / 2f, tp)
        return bmp
    }

    private fun loadPhoto(p: Person) {
        if (!p.photo.startsWith("http") || photoBmp.containsKey(p.id) || !photoLoading.add(p.id)) return
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val conn = java.net.URL(p.photo).openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 10000; conn.readTimeout = 15000
                val raw = conn.inputStream.use { android.graphics.BitmapFactory.decodeStream(it) }
                conn.disconnect()
                if (raw != null) {
                    val side = minOf(raw.width, raw.height)
                    val sq = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side)
                    val small = Bitmap.createScaledBitmap(sq, dp(56), dp(56), true)
                    withContext(Dispatchers.Main) {
                        photoBmp[p.id] = small
                        markerState.remove(p.id)
                        drawTeam()
                    }
                }
            } catch (e: Exception) { }
        }
    }

    // ---------- cards & chips ----------

    private fun matches(p: Person): Boolean = when (filter) {
        "Moving" -> p.state == "move"
        "In office" -> p.state == "office"
        "Outside" -> p.online && !p.inOffice
        "Offline" -> !p.online
        else -> true
    }

    private fun renderChips() {
        chipRow.removeAllViews()
        listOf("All", "Moving", "In office", "Outside", "Offline").forEach { f ->
            val n = team.count { p -> when (f) {
                "Moving" -> p.state == "move"; "In office" -> p.state == "office"
                "Outside" -> p.online && !p.inOffice; "Offline" -> !p.online; else -> true } }
            chipRow.addView(chip("$f  $n", f == filter).apply {
                elevation = dpf(3f)
                setOnClickListener { filter = f; renderChips(); renderCards() }
            })
            chipRow.addView(spacer(8, 1))
        }
    }

    private fun ago(sec: Long): String = when {
        sec < 0 -> "–"
        sec < 60 -> "${sec}s ago"
        sec < 3600 -> "${sec / 60} min ago"
        sec < 86400 -> "${sec / 3600} hr ago"
        else -> "${sec / 86400} d ago"
    }

    private fun statusOf(p: Person): Triple<String, Int, Int> = when (p.state) {
        "off" -> Triple("Offline • " + ago(p.ageSec), C.MUTED, Color.parseColor("#E6E9F2"))
        "nogps" -> Triple("Location OFF", C.RED, C.RED_BG)
        "office" -> Triple("In office", C.BLUE, C.BLUE_BG)
        "move" -> Triple("Moving • ${p.speed.roundToInt()} km/h", C.GREEN, C.GREEN_BG)
        else -> Triple("Stopped", Color.parseColor("#8A6510"), C.BUTTER)
    }

    private fun renderCards() {
        cardRow.removeAllViews()
        val list = team.filter { matches(it) }
        sheetSub.text = "${list.size} people"
        if (list.isEmpty()) {
            cardRow.addView(txt("Nobody here right now", 13f, C.MUTED, MEDIUM).apply { setPadding(dp(6), dp(10), 0, dp(10)) })
            return
        }
        for (p in list) {
            val sel = p.id == selected
            val c = vbox().apply {
                background = roundBg(if (sel) Color.parseColor("#FFF8E6") else C.BG, 22, if (sel) C.GOLD else 0, if (sel) 2 else 0)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                isClickable = true
                setOnClickListener { selectPerson(if (selected == p.id) 0 else p.id) }
            }
            val row = hbox()
            // Photo: tap -> Google Maps app
            val av = FrameLayout(this).apply {
                isClickable = true
                setOnClickListener { selectPerson(p.id, moveCamera = false); openInGoogleMaps(p.id) }
            }
            av.addView(avatar(p.name, 46, 23).apply { layoutParams = FrameLayout.LayoutParams(dp(46), dp(46)) })
            val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; background = ovalBg(Color.TRANSPARENT) }
            av.addView(img, FrameLayout.LayoutParams(dp(46), dp(46)))
            photoBmp[p.id]?.let { img.setImageBitmap(it) }
            row.addView(av)
            val nm = vbox().apply { setPadding(dp(10), 0, 0, 0) }
            nm.addView(txt(p.name, 14f, C.TEXT, BOLD, 1))
            nm.addView(txt(p.role, 11f, C.MUTED, MEDIUM, 1).apply { setPadding(0, dp(3), 0, 0) })
            row.addView(nm, lpWeight(this))
            c.addView(row)
            val st = statusOf(p)
            c.addView(hbox().apply {
                setPadding(0, dp(10), 0, 0)
                addView(pill(st.first, st.second, st.third))
            })
            // Same as the website: GPS ON/OFF + internet online/offline with logged-in device count
            c.addView(hbox().apply {
                setPadding(0, dp(6), 0, 0)
                addView(pill(if (p.gpsLive) "GPS: ON" else "GPS: OFF", if (p.gpsLive) C.GREEN else C.RED, if (p.gpsLive) C.GREEN_BG else C.RED_BG))
                addView(spacer(6, 1))
                addView(pill(if (p.online) "Net: ONLINE (${p.devCount} device" + (if (p.devCount == 1) ")" else "s)") else "Net: OFFLINE",
                    if (p.online) C.BLUE else C.RED, if (p.online) C.BLUE_BG else C.RED_BG))
            })
            if (p.movement.isNotBlank()) c.addView(txt(p.movement, 11f, C.MUTED, BOLD, 1).apply { setPadding(0, dp(6), 0, 0) })
            if (p.warning.isNotBlank()) c.addView(txt("⚠ " + p.warning, 11f, Color.parseColor("#B42318"), BOLD, 3).apply {
                background = roundBg(Color.parseColor("#FDE7E7"), 12)
                setPadding(dp(9), dp(7), dp(9), dp(7))
            }, lpMW(8, 0, this))
            val stats = hbox().apply { setPadding(0, dp(10), 0, 0) }
            fun stat(v: String, l: String) = stats.addView(vbox().apply {
                background = roundBg(Color.WHITE, 14)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                addView(txt(v, 13f, C.TEXT, BOLD, 1))
                addView(txt(l, 10f, C.HINT, MEDIUM, 1).apply { setPadding(0, dp(2), 0, 0) })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
            stat(if (p.online && p.battery >= 0) "${p.battery}%" + (if (p.charging) " ⚡" else "") else "–", "Battery")
            stat(String.format("%.1f km", p.kmToday), "Today")
            stat(ago(p.ageSec), "Last seen")
            c.addView(stats)
            cardRow.addView(c, LinearLayout.LayoutParams(dp(268), ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })
        }
    }

    private fun renderDetail() {
        detailBox.removeAllViews()
        val p = team.firstOrNull { it.id == selected } ?: return
        val dist = if (p.inOffice) "Inside" else if (p.officeDistM >= 1000) String.format("%.1f km", p.officeDistM / 1000.0) else if (p.officeDistM > 0) "${p.officeDistM} m" else "–"
        val items = listOf(
            "FIRST ENTRY" to p.firstIn.ifBlank { "–" }, "LAST EXIT" to p.lastOut.ifBlank { "–" },
            "IN / OUT TIME" to p.inOut.ifBlank { "–" }, "TRAVELLED" to String.format("%.2f km", p.kmToday),
            "VISITS" to p.visits.toString(), "FROM OFFICE" to dist,
            "NETWORK" to (if (p.online) p.network.ifBlank { "Online" } else "Offline"), "LAST SEEN" to p.lastSeenIst.ifBlank { "–" },
            "PHONE" to p.device.ifBlank { "–" }, "ROUTE TODAY" to (if (trailCount > 1) "$trailCount points" else "No route yet")
        )
        var i = 0
        while (i < items.size) {
            val r = hbox().apply { setPadding(0, dp(8), 0, 0) }
            for (k in 0..1) {
                val cell = items.getOrNull(i + k) ?: break
                r.addView(vbox().apply {
                    background = roundBg(C.BG, 14)
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                    addView(txt(cell.first, 10f, C.HINT, BOLD, 1))
                    addView(txt(cell.second, 13f, C.TEXT, BOLD, 1).apply { setPadding(0, dp(3), 0, 0) })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (k == 0) marginEnd = dp(8) })
            }
            detailBox.addView(r)
            i += 2
        }
        renderDevices(p)
        if (p.hasPos) detailBox.addView(pillBtn("Open in Google Maps", C.NAVY, Color.WHITE, R.drawable.ic_place, 48).apply {
            setOnClickListener { openInGoogleMaps(p.id) }
        }, lpMW(12, 0, this))
    }

    /** Logged-in phones right now + device-wise last seen history (same as the website radar). */
    private fun renderDevices(p: Person) {
        detailBox.addView(txt("LOGGED-IN DEVICE (${p.devices.length()})", 10f, C.HINT, BOLD, 1).apply { setPadding(dp(2), dp(14), 0, dp(4)) })
        if (p.devices.length() == 0) {
            detailBox.addView(txt("Currently not logged in (0 active devices) • Last seen " + p.lastSeenIst.ifBlank { "–" }, 12f, C.MUTED, BOLD, 3).apply {
                background = roundBg(C.BG, 14)
                setPadding(dp(12), dp(10), dp(12), dp(10))
            }, lpMW(4, 0, this))
        }
        for (i in 0 until p.devices.length()) {
            val d = p.devices.optJSONObject(i) ?: continue
            detailBox.addView(vbox().apply {
                background = roundBg(C.GREEN_BG, 14)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                addView(hbox().apply {
                    addView(txt(d.optString("label"), 13f, C.TEXT, BOLD, 2), lpWeight(this@LiveMapActivity))
                    addView(pill("ACTIVE NOW", Color.WHITE, C.GREEN))
                })
                addView(txt("IP: " + d.optString("ip") + " • Login: " + d.optString("login"), 11f, C.MUTED, MEDIUM, 2).apply { setPadding(0, dp(4), 0, 0) })
                addView(txt("Last seen: " + d.optString("last_seen") + " IST", 11f, C.GREEN, BOLD, 1).apply { setPadding(0, dp(2), 0, 0) })
            }, lpMW(4, 0, this))
        }
        if (p.history.length() > 0) {
            detailBox.addView(txt("DEVICE-WISE LAST SEEN HISTORY (${p.history.length()})", 10f, C.HINT, BOLD, 1).apply { setPadding(dp(2), dp(12), 0, dp(4)) })
            for (i in 0 until p.history.length()) {
                val d = p.history.optJSONObject(i) ?: continue
                val on = d.optBoolean("online")
                detailBox.addView(hbox().apply {
                    background = roundBg(C.BG, 14)
                    setPadding(dp(12), dp(9), dp(12), dp(9))
                    addView(vbox().apply {
                        addView(txt(d.optString("label") + " (" + d.optString("ip") + ")", 12f, C.TEXT, BOLD, 2))
                        addView(txt("Login: " + d.optString("login") + " • Last seen: " + d.optString("last_seen"), 10.5f, C.MUTED, MEDIUM, 2).apply { setPadding(0, dp(2), 0, 0) })
                    }, lpWeight(this@LiveMapActivity))
                    addView(pill(if (on) "Active now" else ago(d.optLong("age_sec", -1)), if (on) C.GREEN else C.MUTED, if (on) C.GREEN_BG else Color.parseColor("#E6E9F2")))
                }, lpMW(4, 0, this))
            }
        }
    }

    // ---------- MapView lifecycle ----------

    override fun onStart() { super.onStart(); if (::mapView.isInitialized) mapView.onStart() }
    override fun onResume() {
        super.onResume()
        if (::mapView.isInitialized) { mapView.onResume(); startPolling() }
    }
    override fun onPause() {
        poll?.cancel()
        if (::mapView.isInitialized) mapView.onPause()
        super.onPause()
    }
    override fun onStop() { if (::mapView.isInitialized) mapView.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); if (::mapView.isInitialized) mapView.onLowMemory() }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::mapView.isInitialized) {
            val b = Bundle(); mapView.onSaveInstanceState(b); outState.putBundle("map", b)
        }
    }
    override fun onDestroy() {
        poll?.cancel()
        if (::mapView.isInitialized) try { mapView.onDestroy() } catch (e: Exception) { }
        super.onDestroy()
    }
}
