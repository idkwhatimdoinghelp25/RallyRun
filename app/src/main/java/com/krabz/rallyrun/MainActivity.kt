package com.krabz.rallyrun

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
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

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun label(text: String, size: Float = 14f) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(Color.rgb(25, 35, 46))
        setPadding(dp(12), dp(5), dp(12), dp(5))
    }
    private fun button(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setOnClickListener { action() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            // Avoid Android 15 enforced edge-to-edge obscuring controls.
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
        root.addView(label("RallyRun", 25f))
        val searchRow = LinearLayout(this)
        val search = EditText(this).apply {
            hint = "Where to? Address or place"
            isSingleLine = true
            contentDescription = "Destination search"
        }
        searchRow.addView(search, LinearLayout.LayoutParams(0, dp(52), 1f))
        searchRow.addView(button("Search") { searchPlace(search.text.toString()) })
        root.addView(searchRow)
        destinationText = label("Long-press the map to choose a destination.")
        root.addView(destinationText)
        mapView = MapView(this)
        mapView.onCreate(savedInstanceState)
        root.addView(mapView, LinearLayout.LayoutParams(-1, 0, 1f))
        val row = LinearLayout(this)
        row.addView(button("Locate me") { locate() }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button("Start here") {
            map?.cameraPosition?.target?.let {
                start = it
                startIsGps = false
                clearRoute()
                renderPoints()
                status.text = "Start set to map centre. Choose a destination, then preview."
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row)
        val controls = LinearLayout(this)
        routeButton = button("Preview route") { previewRoute() }
        controls.addView(routeButton, LinearLayout.LayoutParams(0, -2, 1f))
        followButton = button("Follow: off") {
            following = !following
            followButton.text = if (following) "Follow: on" else "Follow: off"
            if (following) locate()
        }
        controls.addView(followButton, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(controls)
        status = label("Map loading… Internet required. Set up your route while parked.")
        root.addView(status)
        val extras = LinearLayout(this)
        extras.addView(button("Save / trips") { tripMenu() }, LinearLayout.LayoutParams(0, -2, 1f))
        extras.addView(button("Settings") { settings() }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(extras)
        setContentView(root)
        root.requestApplyInsets()
        mapView.getMapAsync { ready ->
            map = ready
            ready.uiSettings.isAttributionEnabled = true
            ready.uiSettings.isLogoEnabled = true
            ready.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty")) { style ->
                style.addSource(GeoJsonSource("route"))
                style.addLayer(LineLayer("route-line", "route").withProperties(
                    lineColor("#1769e0"), lineWidth(5f)))
                for ((id, colour) in listOf("start" to "#159957", "destination" to "#db4437", "location" to "#1769e0")) {
                    style.addSource(GeoJsonSource(id))
                    style.addLayer(CircleLayer("$id-dot", id).withProperties(
                        circleRadius(8f), circleColor(colour),
                        circleStrokeColor("#ffffff"), circleStrokeWidth(2f)))
                }
                ready.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(-25.3, 133.8), 3.0))
                renderPoints()
                status.text = "Search or long-press for a destination. Locate yourself or set a start at map centre."
            }
            ready.addOnMapLongClickListener { point ->
                chooseDestination(point, "Pinned destination")
                true
            }
        }
    }

    private fun chooseDestination(point: LatLng, name: String) {
        destination = point
        destinationName = name
        clearRoute()
        destinationText.text = "To: $name"
        renderPoints()
        status.text = "Destination selected. Choose a start, then tap Preview route."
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
        val from = start
        val to = destination
        if (from == null || to == null) {
            status.text = "Choose both a start (Locate me / Start here) and a destination."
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

    private fun locate() {
        if (checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 10)
            return
        }
        startIsGps = true
        beginLocation()
        val point = lastLocation
        if (point != null) {
            start = point
            clearRoute()
            renderPoints()
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(point, 15.0))
            status.text = "Location selected as start."
        } else status.text = "Waiting for location. Enable device location, or use Start here."
    }

    @Suppress("MissingPermission")
    private fun beginLocation() {
        if (!foreground) return
        try {
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                if (locations.isProviderEnabled(provider)) {
                    locations.requestLocationUpdates(provider, 3000L, 5f, this)
                    locations.getLastKnownLocation(provider)?.let {
                        if (android.os.SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 120_000_000_000L) onLocationChanged(it)
                    }
                }
            }
        } catch (_: SecurityException) { status.text = "Location permission unavailable. Use Start here." }
        catch (_: IllegalArgumentException) { status.text = "Location provider unavailable. Use Start here." }
    }

    override fun onLocationChanged(location: Location) {
        val first = lastLocation == null
        lastLocation = LatLng(location.latitude, location.longitude)
        if (startIsGps && start == null) start = lastLocation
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
        else status.text = "Location not enabled. Choose a start with the map instead."
    }

    private fun settings() {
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
        locations.removeUpdates(this)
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