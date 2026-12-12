package com.krabz.rallyrun

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity(), LocationListener {
    private lateinit var mapView: MapView
    private var map: MapLibreMap? = null
    private lateinit var status: TextView
    private lateinit var destinationText: TextView
    private lateinit var routeButton: Button
    private lateinit var followButton: Button
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val preferences by lazy { getSharedPreferences("rallyrun", MODE_PRIVATE) }
    private val locations by lazy { getSystemService(LOCATION_SERVICE) as LocationManager }
    private var start: LatLng? = null
    private var destination: LatLng? = null
    private var lastLocation: LatLng? = null
    private var destinationName = "Destination"
    private var startIsGps = false
    private var following = false
    private var busy = false
    private var foreground = false
    private var routeRevision = 0
    private var routeDistance: Double? = null
    private var routeSeconds = 0.0
    private var routePoints = listOf<Point>()
    private val ink = Color.rgb(14, 18, 24)
    private val panel = Color.rgb(23, 29, 37)
    private val accent = Color.rgb(200, 255, 77)
    private var lastFixNanos = 0L

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun rounded(colour: Int, radius: Int = 22, border: Boolean = false) = GradientDrawable().apply {
        setColor(colour)
        cornerRadius = dp(radius).toFloat()
        if (border) setStroke(dp(1), Color.rgb(55, 65, 77))
    }
    private fun label(text: String, size: Float = 14f) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(Color.rgb(239, 244, 250))
        setPadding(0, dp(4), 0, dp(4))
    }
    private fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 13f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(Color.WHITE)
        background = rounded(Color.rgb(39, 47, 58), 15)
        backgroundTintList = null
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(10), dp(8), dp(10), dp(8))
        setOnClickListener { action() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = ink
        window.navigationBarColor = ink
        val root = FrameLayout(this).apply {
            setBackgroundColor(ink)
            // Avoid Android 15 enforced edge-to-edge obscuring controls.
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
        mapView = MapView(this)
        mapView.onCreate(savedInstanceState)
        root.addView(mapView, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(ink, 24, true)
            elevation = dp(8).toFloat()
        }
        val brand = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        brand.addView(label("RALLYRUN", 22f).apply {
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.09f
        }, LinearLayout.LayoutParams(0, -2, 1f))
        brand.addView(label("ROAD MODE", 10f).apply {
            setTextColor(accent)
            letterSpacing = 0.12f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = rounded(Color.rgb(39, 49, 27), 10)
        })
        top.addView(brand)
        top.addView(label("Less scrolling. More exploring.", 12f).apply {
            setTextColor(Color.rgb(154, 168, 184))
        })
        val searchRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(panel, 16)
            setPadding(dp(12), 0, dp(6), 0)
        }
        val search = EditText(this).apply {
            hint = "Where are we heading?"
            isSingleLine = true
            contentDescription = "Destination search"
            textSize = 15f
            setTextColor(Color.WHITE)
            setHintTextColor(Color.rgb(154, 168, 184))
            background = null
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEARCH) {
                    searchPlace(text.toString())
                    true
                } else false
            }
        }
        searchRow.addView(search, LinearLayout.LayoutParams(0, dp(52), 1f))
        searchRow.addView(button("Go") { searchPlace(search.text.toString()) }.apply {
            setTextColor(ink)
            background = rounded(accent, 12)
        }, LinearLayout.LayoutParams(dp(54), dp(40)))
        top.addView(searchRow, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            setMargins(dp(14), dp(12), dp(14), 0)
        })

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = rounded(ink, 26, true)
            elevation = dp(10).toFloat()
        }
        val handle = View(this).apply { background = rounded(Color.rgb(73, 84, 98), 3) }
        bottom.addView(handle, LinearLayout.LayoutParams(dp(34), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(8)
        })
        bottom.addView(label("YOUR NEXT ROAD", 10f).apply {
            setTextColor(accent)
            letterSpacing = 0.15f
        })
        destinationText = label("Pick somewhere worth the drive.", 20f).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        bottom.addView(destinationText)
        status = label("Search above or hold the map to drop a pin.", 12f).apply {
            setTextColor(Color.rgb(170, 184, 199))
            maxLines = 3
        }
        bottom.addView(status)
        routeButton = button("Preview route  →") { previewRoute() }.apply {
            textSize = 16f
            setTextColor(ink)
            background = rounded(accent, 16)
        }
        bottom.addView(routeButton, LinearLayout.LayoutParams(-1, dp(50)).apply {
            topMargin = dp(10)
            bottomMargin = dp(10)
        })
        val controls = LinearLayout(this)
        fun addControl(view: View, last: Boolean = false) {
            controls.addView(view, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                if (!last) rightMargin = dp(6)
            })
        }
        addControl(button("Re-centre") { locate() })
        followButton = button("Follow: off") {
            following = !following
            followButton.text = if (following) "Follow: on" else "Follow: off"
            followButton.setTextColor(if (following) accent else Color.WHITE)
            if (following) locate()
        }
        addControl(followButton)
        addControl(button("Trips") { tripMenu() })
        addControl(button("Settings") { settings() }, true)
        bottom.addView(controls)
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(dp(14), 0, dp(14), dp(12))
        })
        setContentView(root)
        root.requestApplyInsets()
        mapView.getMapAsync { ready ->
            map = ready
            ready.uiSettings.isAttributionEnabled = true
            ready.uiSettings.isLogoEnabled = true
            fun fitOverlays() {
                ready.setPadding(dp(18), top.height + dp(28), dp(18), bottom.height + dp(28))
                ready.uiSettings.setAttributionMargins(dp(92), 0, 0, bottom.height + dp(28))
                ready.uiSettings.setLogoMargins(dp(16), 0, 0, bottom.height + dp(28))
                ready.uiSettings.setCompassMargins(0, top.height + dp(28), dp(18), 0)
            }
            bottom.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitOverlays() }
            top.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitOverlays() }
            root.post { fitOverlays() }
            ready.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty")) { style ->
                style.addSource(GeoJsonSource("route"))
                style.addLayer(LineLayer("route-line", "route").withProperties(
                    lineColor("#784dff"), lineWidth(6f)))
                for ((id, colour) in listOf("start" to "#159957", "destination" to "#784dff", "location" to "#1769e0")) {
                    style.addSource(GeoJsonSource(id))
                    style.addLayer(CircleLayer("$id-dot", id).withProperties(
                        circleRadius(8f), circleColor(colour),
                        circleStrokeColor("#ffffff"), circleStrokeWidth(2f)))
                }
                val initial = lastLocation
                ready.moveCamera(CameraUpdateFactory.newLatLngZoom(initial ?: LatLng(-25.3, 133.8), if (initial == null) 3.0 else 14.0))
                renderPoints()
            }
            ready.addOnMapLongClickListener { point ->
                chooseDestination(point, "Pinned destination")
                true
            }
        }
        // Ask once on first launch; respect a refusal on later launches.
        startIsGps = true
        if (hasLocationPermission()) {
            locate()
        } else if (!preferences.getBoolean("location_requested", false)) {
            locate()
        } else {
            status.text = "Location is off. Re-centre enables it; Settings also offers a manual start."
        }
    }

    private fun chooseDestination(point: LatLng, name: String) {
        destination = point
        destinationName = name
        clearRoute()
        destinationText.text = name
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(destinationText.windowToken, 0)
        renderPoints()
        status.text = if (lastLocation != null) "From your location · ready to preview."
            else "Waiting for your location. Re-centre to enable it, or use Settings for a manual start."
    }

    private fun clearRoute() {
        routeRevision++
        routeDistance = null
        routePoints = emptyList()
        map?.style?.getSourceAs<GeoJsonSource>("route")
            ?.setGeoJson(LineString.fromLngLats(emptyList<Point>()))
    }

    private fun renderPoints() {
        val style = map?.style ?: return
        for ((id, point) in listOf("start" to start, "destination" to destination, "location" to lastLocation)) {
            if (point != null) style.getSourceAs<GeoJsonSource>(id)?.setGeoJson(
                Feature.fromGeometry(Point.fromLngLat(point.longitude, point.latitude)))
        }
    }

    @Suppress("DEPRECATION")
    private fun searchPlace(query: String) {
        if (query.isBlank() || busy) return
        if (!Geocoder.isPresent()) {
            status.text = "No search provider on this device. Long-press the map instead."
            return
        }
        busy = true
        status.text = "Searching…"
        worker.execute {
            try {
                val addresses = Geocoder(this, Locale.getDefault()).getFromLocationName(query, 5).orEmpty()
                main.post {
                    if (!isDestroyed) {
                        if (addresses.isEmpty()) status.text = "No result. Try a town/country or pin the map."
                        else AlertDialog.Builder(this).setTitle("Choose destination")
                            .setItems(addresses.map { it.getAddressLine(0) ?: query }.toTypedArray()) { _, index ->
                                val address = addresses[index]
                                val point = LatLng(address.latitude, address.longitude)
                                chooseDestination(point, address.getAddressLine(0) ?: query)
                                map?.animateCamera(CameraUpdateFactory.newLatLngZoom(point, 13.0))
                            }.show()
                    }
                }
            } catch (e: Exception) {
                main.post { if (!isDestroyed) status.text = "Search unavailable. Long-press the map instead." }
            } finally { main.post { busy = false } }
        }
    }

    private fun previewRoute() {
        if (busy) return
        if (startIsGps) {
            if (lastLocation == null || android.os.SystemClock.elapsedRealtimeNanos() - lastFixNanos > 120_000_000_000L) {
                status.text = "Getting a fresh location before routing… Tap Preview again once located."
                locate()
                return
            }
            start = lastLocation
        }
        val from = start
        val to = destination
        if (from == null || to == null) {
            status.text = "Search for a destination or hold the map to drop a pin."
            return
        }
        busy = true
        routeButton.isEnabled = false
        val revision = routeRevision
        status.text = "Calculating road route…"
        worker.execute {
            try {
                val coordinates = "${from.longitude},${from.latitude};${to.longitude},${to.latitude}"
                val connection = URL("https://router.project-osrm.org/route/v1/driving/$coordinates?overview=full&geometries=geojson&steps=false")
                    .openConnection() as HttpURLConnection
                val body = try {
                    connection.connectTimeout = 15000
                    connection.readTimeout = 20000
                    connection.setRequestProperty("User-Agent", "RallyRun/0.1 (Android prototype)")
                    check(connection.responseCode == 200) { "Routing service unavailable." }
                    connection.inputStream.bufferedReader().use { reader ->
                        val buffer = CharArray(8192)
                        val result = StringBuilder()
                        while (true) {
                            val count = reader.read(buffer)
                            if (count == -1) break
                            check(result.length + count <= 8_000_000) { "Route response too large." }
                            result.append(buffer, 0, count)
                        }
                        result.toString()
                    }
                } finally { connection.disconnect() }
                val json = JSONObject(body)
                check(json.optString("code") == "Ok") { "No drivable route found." }
                val route = json.getJSONArray("routes").getJSONObject(0)
                val coords = route.getJSONObject("geometry").getJSONArray("coordinates")
                val points = (0 until coords.length()).map { i ->
                    val pair = coords.getJSONArray(i)
                    Point.fromLngLat(pair.getDouble(0), pair.getDouble(1))
                }
                check(points.size >= 2) { "No route geometry returned." }
                main.post {
                    if (!isDestroyed && revision == routeRevision) {
                        routePoints = points
                        routeDistance = route.getDouble("distance")
                        routeSeconds = route.getDouble("duration")
                        map?.style?.getSourceAs<GeoJsonSource>("route")?.setGeoJson(LineString.fromLngLats(points))
                        val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.latitude(), it.longitude()) }).build()
                        map?.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, dp(40)))
                        status.text = "${distanceLabel(routeDistance!!)} · about ${(routeSeconds / 60).toInt()} min\nPreview only — no turn-by-turn or corner guidance yet."
                    }
                }
            } catch (e: Exception) {
                main.post { if (!isDestroyed && revision == routeRevision) status.text = "Route failed: ${e.message ?: "check connection"}" }
            } finally {
                main.post { busy = false; if (!isDestroyed) routeButton.isEnabled = true }
            }
        }
    }

    private fun distanceLabel(metres: Double): String = if (preferences.getBoolean("imperial", false))
        String.format(Locale.getDefault(), "%.1f mi", metres / 1609.344)
        else String.format(Locale.getDefault(), "%.1f km", metres / 1000)

    private fun hasLocationPermission() =
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun locate() {
        if (!hasLocationPermission()) {
            preferences.edit().putBoolean("location_requested", true).apply()
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 10)
            return
        }
        val wasManual = !startIsGps
        startIsGps = true
        if (wasManual) clearRoute()
        beginLocation()
        val point = lastLocation
        if (point != null && android.os.SystemClock.elapsedRealtimeNanos() - lastFixNanos <= 120_000_000_000L) {
            if (routeDistance == null) start = point
            renderPoints()
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(point, 15.0))
            if (routeDistance == null) status.text = if (destination == null) "You're here. Search for your next destination."
                else "From your location · ready to preview."
        } else status.text = "Finding your location… Check that device location is switched on."
    }

    @Suppress("MissingPermission")
    private fun beginLocation() {
        if (!foreground || !hasLocationPermission()) return
        try {
            locations.removeUpdates(this)
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if (locations.isProviderEnabled(provider)) {
                    locations.requestLocationUpdates(provider, 3000L, 5f, this)
                    locations.getLastKnownLocation(provider)?.let {
                        if (android.os.SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 120_000_000_000L) onLocationChanged(it)
                    }
                }
            }
        } catch (_: SecurityException) { status.text = "Location unavailable. Settings has a manual-start option." }
        catch (_: IllegalArgumentException) { status.text = "GPS unavailable. Settings has a manual-start option." }
    }

    override fun onLocationChanged(location: Location) {
        if (location.elapsedRealtimeNanos < lastFixNanos) return
        val first = lastLocation == null
        lastFixNanos = location.elapsedRealtimeNanos
        lastLocation = LatLng(location.latitude, location.longitude)
        if (startIsGps && start == null) start = lastLocation
        if (first && startIsGps) status.text = if (destination == null)
            "You're here. Search for your next destination."
            else "From your location · ready to preview."
        renderPoints()
        if (following || (first && startIsGps)) lastLocation?.let {
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(it, 15.0))
        }
    }
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Legacy Android callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) locate()
        else status.text = "Location is off. You can enable it in Android settings or set a manual start in Settings."
    }

    private fun settings() {
        AlertDialog.Builder(this).setTitle("Make it yours")
            .setItems(arrayOf("Distance units", "Set start at map centre (without GPS)", "Use my location as start")) { _, choice ->
                when (choice) {
                    0 -> unitSettings()
                    1 -> map?.cameraPosition?.target?.let {
                        startIsGps = false
                        start = it
                        clearRoute()
                        renderPoints()
                        status.text = "Manual start set. Pick a destination and preview."
                    }
                    2 -> locate()
                }
            }.setNegativeButton("Done", null).show()
    }

    private fun unitSettings() {
        val imperial = preferences.getBoolean("imperial", false)
        AlertDialog.Builder(this).setTitle("Distance units")
            .setSingleChoiceItems(arrayOf("Kilometres", "Miles"), if (imperial) 1 else 0) { dialog, index ->
                preferences.edit().putBoolean("imperial", index == 1).apply()
                routeDistance?.let { status.text = "${distanceLabel(it)} · about ${(routeSeconds / 60).toInt()} min · preview only" }
                dialog.dismiss()
            }.setNegativeButton("Close", null).show()
    }

    private fun tripMenu() {
        AlertDialog.Builder(this).setTitle("Trip notes")
            .setItems(arrayOf("Save this route note", "View saved notes", "Share this route")) { _, index ->
                when (index) {
                    0 -> saveNote()
                    1 -> {
                        val notes = preferences.getStringSet("notes", emptySet()).orEmpty().sortedDescending()
                        AlertDialog.Builder(this).setTitle("Saved route notes")
                            .setMessage(if (notes.isEmpty()) "No saved notes yet." else notes.joinToString("\n\n"))
                            .setPositiveButton("Close", null).show()
                    }
                    2 -> {
                        val to = destination
                        if (to == null) status.text = "Choose a destination first."
                        else {
                            val text = "RallyRun route idea: $destinationName\nhttps://www.openstreetmap.org/?mlat=${to.latitude}&mlon=${to.longitude}#map=14/${to.latitude}/${to.longitude}"
                            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }, "Share destination"))
                        }
                    }
                }
            }.show()
    }

    private fun saveNote() {
        val distance = routeDistance
        if (distance == null) { status.text = "Preview a route before saving a note."; return }
        val input = EditText(this).apply { hint = "Optional trip note"; maxLines = 4 }
        AlertDialog.Builder(this).setTitle("Save local route note").setView(input)
            .setMessage("Stores destination name and route distance on this phone, not a GPS recording.")
            .setPositiveButton("Save") { _, _ ->
                val notes = preferences.getStringSet("notes", emptySet()).orEmpty().toMutableSet()
                if (notes.size >= 100) {
                    status.text = "Prototype limit: 100 notes. Existing notes were kept."
                } else {
                    val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(java.util.Date())
                    notes.add("$date · $destinationName · ${distanceLabel(distance)}\n${input.text.toString().take(1000)}")
                    preferences.edit().putStringSet("notes", notes).apply()
                    status.text = "Route note saved on this phone."
                }
            }.setNegativeButton("Cancel", null).show()
    }

    override fun onStart() { super.onStart(); foreground = true; mapView.onStart(); if (startIsGps) beginLocation() }
    override fun onResume() { super.onResume(); mapView.onResume() }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() {
        foreground = false
        try { locations.removeUpdates(this) } catch (_: SecurityException) { }
        mapView.onStop()
        super.onStop()
    }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); mapView.onSaveInstanceState(outState) }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() {
        worker.shutdownNow()
        mapView.onDestroy()
        super.onDestroy()
    }
}