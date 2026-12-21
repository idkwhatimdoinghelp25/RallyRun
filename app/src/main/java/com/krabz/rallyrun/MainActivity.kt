package com.krabz.rallyrun

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.ComponentName
import android.net.Uri
import android.provider.OpenableColumns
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
import org.json.JSONArray
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.BackgroundLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.FeatureCollection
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
    private lateinit var recordTripButton: Button
    private lateinit var justDriveButton: Button
    private lateinit var liveCueText: TextView
    private lateinit var speedBubble: SpeedBubble
    private var drivingFix: TripFix?=null
    private var plannedTrip=false
    private var liveGuide: LiveRouteGuide?=null
    private var livePath: ReplayPath?=null
    private var liveCues=listOf<BendCue>()
    private var driveSpeech: DriveSpeech?=null
    private var latestGuidance=""
    private var liveResumeAt=Long.MAX_VALUE
    private val driveTick=object : Runnable {
        override fun run() {
            if (!foreground) return
            refreshDrivingUi()
            val now=android.os.SystemClock.elapsedRealtime()
            if (activeTrip!=null && plannedTrip && (drivingFix==null || !DrivingGps.guidanceFresh(drivingFix!!,now))) {
                liveGuide?.pause();driveSpeech?.stop()
                latestGuidance="Callouts paused · waiting for fresh, accurate GPS"
                refreshDrivingUi()
            }
            main.postDelayed(this,1000)
        }
    }
    private var activeTrip: TripRecorder? = null
    private var pendingTrip: TripSummary? = null
    private var walkingSummary: TripSummary? = null
    private lateinit var walkingButton: Button
    private var statsError = false
    private var summaryDialog: android.app.Dialog? = null
    private var deferredSummaryId: String? = null
    private var statsScreen: StatsScreen? = null
    private var statsPickerTrip: String? = null
    private var statsPickerCover = false
    private var profileScreen: ProfileScreen? = null
    private var shedSetupOffer: AlertDialog? = null
    private var friendsScreen: MyRingScreen? = null
    private lateinit var updateBanner: TextView
    private var updateOffer: UpdateOffer? = null
    private val appUpdates by lazy { AppUpdates(this, {
        foreground && activeTrip==null && pendingTrip==null && walkingSummary==null && !WalkingService.running && !isDestroyed && !isFinishing &&
            profileScreen?.isShowing!=true && settingsScreen?.isShowing!=true && replay?.isShowing!=true
    }) { offer ->
        updateOffer=offer
        if (::updateBanner.isInitialized) {
            updateBanner.text=offer?.let { "Update ${it.pointer.version} available · tap while parked" } ?: ""
            updateBanner.visibility=if (offer!=null && activeTrip==null && pendingTrip==null && walkingSummary==null) View.VISIBLE else View.GONE
        }
    } }
    private var personalPickerKind = 0
    private var personalPickerCar: String? = null
    private val personalWorker = Executors.newSingleThreadExecutor()
    private var tripActionDialog: android.app.Dialog? = null
    private var lastTripCheckpoint = 0L
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val musicWorker = Executors.newSingleThreadExecutor()
    private val roadWorker = Executors.newSingleThreadExecutor()
    private var roadScreen: RoadAlertsScreen? = null
    private var roadPoints = listOf<RoadAlert>()
    private var cameraSnapshot: CameraSnapshot? = null
    private var cameraStatus = "No Australian OSM snapshot downloaded."
    private var fetchingCameras = false
    private var cameraDownloadDialog: AlertDialog? = null
    private lateinit var cameraCredit: TextView
    private var nextRoadExpiry = Long.MAX_VALUE
    private lateinit var roadBanner: TextView
    private var roadFix: Location? = null
    private val roadChimed = mutableMapOf<String,Long>()
    private var alertTone: android.media.ToneGenerator? = null
    private val roadTick = object : Runnable {
        override fun run() {
            if (!foreground) return
            if (System.currentTimeMillis() >= nextRoadExpiry) renderRoadAlerts()
            updateRoadWarning(false)
            updateTripUi()
            if (activeTrip != null && android.os.SystemClock.elapsedRealtime()-lastTripCheckpoint >= 10_000) checkpointTrip()
            main.postDelayed(this,5000)
        }
    }
    private var musicScanStatus = "Folders are scanned once; use Rescan after adding songs."
    private var scanningMusic = false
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
    private var routeInstructions = listOf<BendCue>()
    private val appearance get() = Appearance(this)
    private val ink get() = appearance.background
    private val panel get() = appearance.surface
    private val accent get() = appearance.accent
    private val themeViews = linkedMapOf<View, String>()
    private var lastDark: Boolean? = null
    private var replay: ReplayScreen? = null
    private var settingsScreen: SettingsScreen? = null
    private var replaying = false
    private lateinit var replayButton: Button
    private lateinit var bottomPanel: View
    private lateinit var topPanel: LinearLayout
    private val parkedOnlyViews=mutableListOf<View>()
    private var refitKeyboardOverlays: (() -> Unit)?=null
    private var lastFixNanos = 0L
    private var music: MediaController? = null
    private var musicFuture: ListenableFuture<MediaController>? = null
    private var musicScreen: MusicScreen? = null
    private var musicBrowser: MusicBrowserScreen? = null
    private lateinit var musicRow: View
    private lateinit var musicTitle: TextView
    private lateinit var musicPlay: Button
    private val musicListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { refreshMusic() }
    }

    private fun dp(value: Int) = (resources.displayMetrics.density * value).toInt()
    private fun rounded(colour: Int, radius: Int = 22, border: Boolean = false) = GradientDrawable().apply {
        setColor(colour)
        cornerRadius = dp(radius).toFloat()
        if (border) setStroke(dp(1), appearance.border)
    }
    private fun <T : View> themed(view: T, role: String): T {
        themeViews[view] = role
        paint(view, role)
        return view
    }
    private fun paint(view: View, role: String) {
        val look = appearance
        if (view is TextView) {
            view.typeface = look.font(view.typeface?.isBold == true)
            view.setTextColor(when (role) {
                "primary" -> look.accentText
                "accent", "chip" -> look.accentInk
                "muted" -> look.muted
                else -> look.text
            })
            if (view is EditText) view.setHintTextColor(look.muted)
        }
        when (role) {
            "root" -> view.setBackgroundColor(look.background)
            "card" -> view.background = look.backdrop(dp(24).toFloat())
            "surface" -> view.background = rounded(look.surface, 16)
            "button" -> view.background = rounded(look.button, 15)
            "primary" -> view.background = rounded(look.accent, 16)
            "chip" -> view.background = rounded(look.button, 10)
        }
    }
    private fun applyAppearance() {
        themeViews.forEach { (view, role) -> paint(view, role) }
        if (::followButton.isInitialized && following) followButton.setTextColor(appearance.accentInk)
        window.statusBarColor = ink
        window.navigationBarColor = ink
        window.decorView.systemUiVisibility = if (!appearance.dark) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0) else 0
        val darkChanged = lastDark != null && lastDark != appearance.dark
        lastDark = appearance.dark
        if (darkChanged) loadMapStyle(false)
        else map?.style?.let { style ->
            style.getLayerAs<LineLayer>("route-line")?.setProperties(lineColor(appearance.route))
            style.getLayerAs<CircleLayer>("destination-dot")?.setProperties(circleColor(appearance.route))
            style.getLayerAs<CircleLayer>("replay-dot")?.setProperties(circleColor(accent))
        }
        routeDistance?.let { status.text = "${distanceLabel(it)} · about ${(routeSeconds / 60).toInt()} min\nStart planned trip for GPS callouts · replay is simulation." }
        updateTripUi()
        refreshDrivingUi()
        if (foreground && preferences.getString("speed_bubble","trips")=="always") beginLocation()
    }
    private fun label(text: String, size: Float = 14f) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(Color.rgb(239, 244, 250))
        setPadding(0, dp(4), 0, dp(4))
    }.also { themed(it, "text") }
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
    }.also { themed(it, "button") }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deferredSummaryId=savedInstanceState?.getString("deferred_summary_id")
        statsPickerTrip=savedInstanceState?.getString("stats_picker_trip")
        statsPickerCover=savedInstanceState?.getBoolean("stats_picker_cover",false) ?: false
        personalPickerKind=savedInstanceState?.getInt("personal_picker_kind",0) ?: 0
        personalPickerCar=savedInstanceState?.getString("personal_picker_car")
        try {
            val state = TripStore(this).read()
            activeTrip = state.active?.let { TripRecorder(it) }; pendingTrip = state.pending
            walkingSummary=WalkingService.latest ?: WalkingStore(this).read()
            plannedTrip=activeTrip!=null && preferences.getBoolean("trip_planned",false)
        } catch (_: Exception) {
            statsError = true
            Toast.makeText(this,"Trip stats couldn't be read. Existing data was left untouched.",Toast.LENGTH_LONG).show()
        }
        roadPoints = RoadAlertStore(this).all()
        roadWorker.execute {
            val cached = CameraCache(this).read()
            main.post {
                if (!isDestroyed && !isFinishing) {
                    cameraSnapshot = cached
                    cameraStatus = if (cached == null) "No downloaded snapshot available. Download is manual." else "Offline cache loaded. Refresh is manual."
                    refreshRoadAlerts(); roadScreen?.takeIf { it.isShowing }?.refresh()
                }
            }
        }
        MapLibre.getInstance(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.statusBarColor = ink
        window.navigationBarColor = ink
        var explicitKeyboardVisible: Boolean?=null
        var applyKeyboardVisibility: ((Boolean) -> Unit)?=null
        val root = FrameLayout(this).apply {
            setBackgroundColor(ink)
            isFocusableInTouchMode = true
            // Avoid Android 15 enforced edge-to-edge obscuring controls.
            setOnApplyWindowInsetsListener { view, insets ->
                if(android.os.Build.VERSION.SDK_INT>=30) {
                    val bars=insets.getInsets(android.view.WindowInsets.Type.systemBars())
                    view.setPadding(bars.left,bars.top,bars.right,bars.bottom)
                    explicitKeyboardVisible=insets.isVisible(android.view.WindowInsets.Type.ime())
                    applyKeyboardVisibility?.invoke(explicitKeyboardVisible==true)
                } else view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
        themed(root, "root")
        mapView = MapView(this)
        mapView.onCreate(savedInstanceState)
        root.addView(mapView, FrameLayout.LayoutParams(-1, -1))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(ink, 24, true)
            elevation = dp(8).toFloat()
        }
        themed(top, "card")
        topPanel=top
        top.tag="trip_top_panel"
        val brand = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        brand.addView(label("RALLYRUN", 22f).apply {
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.09f
        }, LinearLayout.LayoutParams(0, -2, 1f))
        brand.addView(themed(label("♫ MUSIC", 11f).apply {
            setTextColor(accent)
            letterSpacing = 0.12f
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = rounded(Color.rgb(39, 49, 27), 10)
            minHeight = dp(44); gravity = Gravity.CENTER
            contentDescription = "Open local music player"
            isFocusable = true
            setOnClickListener { showMusic() }
        }, "chip"))
        top.addView(brand)
        parkedOnlyViews+=brand
        val tagline=themed(label("Less scrolling. More exploring.", 12f).apply {
            setTextColor(Color.rgb(154, 168, 184))
        }, "muted")
        top.addView(tagline)
        parkedOnlyViews+=tagline
        val searchRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(panel, 16)
            setPadding(dp(12), 0, dp(6), 0)
        }
        themed(searchRow, "surface")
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
        themed(search, "text")
        searchRow.addView(search, LinearLayout.LayoutParams(0, dp(52), 1f))
        searchRow.addView(themed(button("Go") { searchPlace(search.text.toString()) }.apply {
            setTextColor(ink)
            background = rounded(accent, 12)
        }, "primary"), LinearLayout.LayoutParams(dp(54), dp(40)))
        top.addView(searchRow, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })
        parkedOnlyViews+=searchRow
        searchRow.tag="trip_search"
        val nowPlaying = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE }
        musicRow = nowPlaying
        musicTitle = themed(label("", 12f), "muted").apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            setOnClickListener { showMusic() }
        }
        nowPlaying.addView(musicTitle, LinearLayout.LayoutParams(0, dp(44), 1f))
        musicPlay = button("Play") {
            music?.let { player -> if (player.isPlaying) player.pause() else {
                if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(0)
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            } }
        }
        nowPlaying.addView(musicPlay, LinearLayout.LayoutParams(dp(72), dp(42)))
        nowPlaying.addView(button("Browse") { showMusicBrowser() }, LinearLayout.LayoutParams(dp(80), dp(42)).apply { leftMargin = dp(6) })
        top.addView(nowPlaying)
        roadBanner = themed(label("",13f),"accent").apply {
            visibility = View.GONE
            setOnClickListener { showRoadAlerts() }
        }
        top.addView(roadBanner)
        cameraCredit = themed(label("Cameras © OpenStreetMap contributors · ODbL",10f),"muted").apply {
            visibility = View.GONE
            setOnClickListener { openCameraLicence() }
        }
        top.addView(cameraCredit)
        liveCueText=themed(label("",14f),"accent").apply { maxLines=3;visibility=View.GONE }
        top.addView(liveCueText)
        root.addView(top, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            setMargins(dp(14), dp(12), dp(14), 0)
        })

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = rounded(ink, 26, true)
            elevation = dp(10).toFloat()
        }
        bottomPanel = bottom
        bottom.tag="trip_bottom_panel"
        themed(bottom, "card")
        val handle = View(this).apply { background = rounded(Color.rgb(73, 84, 98), 3) }
        bottom.addView(handle, LinearLayout.LayoutParams(dp(34), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(8)
        })
        parkedOnlyViews+=handle
        val nextRoad=themed(label("YOUR NEXT ROAD", 10f).apply {
            setTextColor(accent)
            letterSpacing = 0.15f
        }, "accent")
        bottom.addView(nextRoad)
        parkedOnlyViews+=nextRoad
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
        themed(status, "muted")
        bottom.addView(status)
        parkedOnlyViews+=destinationText
        parkedOnlyViews+=status
        updateBanner=themed(label("",13f),"accent").apply {
            visibility=View.GONE;isFocusable=true;minHeight=dp(48)
            setOnClickListener { appUpdates.details() }
        }
        bottom.addView(updateBanner)
        routeButton = button("Plan route  →") { previewRoute() }.apply {
            textSize = 16f
            setTextColor(ink)
            background = rounded(accent, 16)
        }
        themed(routeButton, "primary")
        bottom.addView(routeButton, LinearLayout.LayoutParams(-1, dp(50)).apply {
            topMargin = dp(10)
            bottomMargin = dp(10)
        })
        replayButton = button("Replay route  ·  simulation") { startReplay() }.apply { visibility = View.GONE }
        bottom.addView(replayButton, LinearLayout.LayoutParams(-1, dp(44)).apply { bottomMargin = dp(8) })
        val drivingActions=LinearLayout(this)
        recordTripButton = button("Start planned trip") { tripAction(true) }.apply { visibility = View.GONE }
        drivingActions.addView(recordTripButton,LinearLayout.LayoutParams(0,dp(48),1f).apply { rightMargin=dp(4) })
        justDriveButton=button("Just drive") { tripAction(false) }.apply { contentDescription="Just drive. Record GPS stats without a destination or route callouts." }
        drivingActions.addView(justDriveButton,LinearLayout.LayoutParams(0,dp(48),1f))
        walkingButton=button("Get steppin’") { walkingAction() }.apply { contentDescription="Get steppin’. Start or manage a background walking recording." }
        drivingActions.addView(walkingButton,LinearLayout.LayoutParams(0,dp(48),1f).apply { leftMargin=dp(4) })
        bottom.addView(drivingActions,LinearLayout.LayoutParams(-1,dp(48)).apply { bottomMargin=dp(8) })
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
            followButton.setTextColor(if (following) appearance.accentInk else appearance.text)
            if (following) locate()
        }
        addControl(followButton)
        addControl(button("♫ Music") { showMusic() }.apply {
            contentDescription="Open local music player"
            tag="trip_music"
            visibility=View.GONE
        },true)
        bottom.addView(controls)
        val navigation=LinearLayout(this)
        listOf("Profile" to { showProfile() },"Sh!tbox\nShed" to { showShed() },"Friends" to { showFriends() },"Settings" to { settings() }).forEachIndexed { index,(title,action) ->
            navigation.addView(button(title,action).apply { textSize=12f;setPadding(dp(3),dp(2),dp(3),dp(2));contentDescription=title.replace('\n',' ') },LinearLayout.LayoutParams(0,dp(48),1f).apply { if(index<3) rightMargin=dp(4) })
        }
        bottom.addView(navigation)
        navigation.tag="trip_navigation"
        parkedOnlyViews+=navigation
        speedBubble=SpeedBubble(this)
        root.addView(speedBubble)
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(dp(14), 0, dp(14), dp(12))
        })
        // Resizing alone lifts the tall bottom card over the search field. Remove that
        // card while the IME is visible, including Back-to-dismiss (focus may remain).
        applyKeyboardVisibility={ visible ->
            val desired=if(visible) View.GONE else if(replaying) View.INVISIBLE else View.VISIBLE
            if(bottom.visibility!=desired) {
                bottom.visibility=desired
                root.post { refitKeyboardOverlays?.invoke() }
            }
        }
        val visibleWindow=android.graphics.Rect()
        root.viewTreeObserver.addOnGlobalLayoutListener {
            root.getWindowVisibleDisplayFrame(visibleWindow)
            val fullHeight=maxOf(root.rootView.height,resources.displayMetrics.heightPixels)
            applyKeyboardVisibility?.invoke(MapKeyboardLayout.keyboardVisible(
                explicitKeyboardVisible,fullHeight,visibleWindow.bottom,dp(100)))
        }
        setContentView(root)
        root.requestFocus()
        applyAppearance()
        connectMusic()
        root.requestApplyInsets()
        mapView.getMapAsync { ready ->
            map = ready
            ready.uiSettings.isAttributionEnabled = true
            ready.uiSettings.isLogoEnabled = true
            var appliedOverlayHeights: Pair<Int,Int>?=null
            fun fitOverlays() {
                val bottomHeight=if(bottom.visibility==View.GONE) 0 else bottom.height
                val topHeight=if(top.visibility==View.GONE) 0 else top.height
                val heights=topHeight to bottomHeight
                // MapLibre's padding/margin setters request another layout even
                // for identical values. Do not feed that layout back into itself.
                if(appliedOverlayHeights==heights) return
                appliedOverlayHeights=heights
                ready.setPadding(dp(18), topHeight + dp(28), dp(18), bottomHeight + dp(28))
                ready.uiSettings.setAttributionMargins(dp(92), 0, 0, bottomHeight + dp(28))
                ready.uiSettings.setLogoMargins(dp(16), 0, 0, bottomHeight + dp(28))
                ready.uiSettings.setCompassMargins(0, topHeight + dp(28), dp(18), 0)
            }
            bottom.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitOverlays() }
            top.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitOverlays() }
            root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitOverlays() }
            refitKeyboardOverlays={ fitOverlays() }
            root.post { fitOverlays() }
            loadMapStyle(true)
            ready.addOnMapLongClickListener { point ->
                if(activeTrip!=null) {
                    Toast.makeText(this,"End the trip while parked before changing map destinations or notes.",Toast.LENGTH_SHORT).show()
                    return@addOnMapLongClickListener true
                }
                AlertDialog.Builder(this).setTitle("Selected map point")
                    .setItems(arrayOf("Set destination","Save camera / temporary check note")) { _,choice ->
                        if (choice == 0) chooseDestination(point,"Pinned destination") else showRoadAlerts(point)
                    }.setNegativeButton("Cancel",null).show()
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

    private fun loadMapStyle(resetCamera: Boolean) {
        val ready = map ?: return
        ready.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty")) { style ->
            if (appearance.dark) {
                // Retain original layer geometry/widths/visibility; recolour the base map.
                for (layer in style.layers) {
                    val id = layer.id.lowercase(Locale.ROOT)
                    when (layer) {
                        is BackgroundLayer -> layer.setProperties(backgroundColor("#101820"))
                        is FillLayer -> layer.setProperties(fillColor(when {
                            "water" in id -> "#142f44"
                            "park" in id || "wood" in id || "grass" in id -> "#182e29"
                            "building" in id -> "#2a3542"
                            else -> "#18212c"
                        }))
                        is FillExtrusionLayer -> layer.setProperties(fillExtrusionColor("#2a3542"))
                        is LineLayer -> layer.setProperties(lineColor(when {
                            "motorway" in id || "trunk" in id -> "#97744c"
                            "water" in id -> "#244660"
                            else -> "#475566"
                        }))
                        is SymbolLayer -> layer.setProperties(textColor("#becbd9"), textHaloColor("#101820"), textHaloWidth(1f))
                    }
                }
            }
            style.addSource(GeoJsonSource("route"))
            style.addLayer(LineLayer("route-casing", "route").withProperties(
                lineColor(if (appearance.dark) "#071018" else "#ffffff"), lineWidth(10f)))
            style.addLayer(LineLayer("route-line", "route").withProperties(lineColor(appearance.route), lineWidth(6f)))
            for ((id, colour) in listOf("start" to Color.parseColor("#159957"), "destination" to appearance.route,
                "location" to Color.parseColor("#1769e0"), "replay" to accent)) {
                style.addSource(GeoJsonSource(id))
                style.addLayer(CircleLayer("$id-dot", id).withProperties(circleRadius(if (id == "replay") 10f else 8f),
                    circleColor(colour), circleStrokeColor("#ffffff"), circleStrokeWidth(2f)))
            }
            for ((id,colour) in listOf("road-cameras" to "#ffca28","road-checks" to "#59dfff")) {
                style.addSource(GeoJsonSource(id))
                style.addLayer(CircleLayer("$id-dot",id).withProperties(circleRadius(7f),circleColor(colour),
                    circleStrokeColor("#101820"),circleStrokeWidth(2f)))
            }
            if (resetCamera) {
                val initial = lastLocation
                ready.moveCamera(CameraUpdateFactory.newLatLngZoom(initial ?: LatLng(-25.3, 133.8), if (initial == null) 3.0 else 14.0))
            }
            if (routePoints.size >= 2) style.getSourceAs<GeoJsonSource>("route")?.setGeoJson(LineString.fromLngLats(routePoints))
            renderPoints()
            renderRoadAlerts()
        }
    }

    private fun renderRoadAlerts() {
        val now = System.currentTimeMillis()
        nextRoadExpiry = roadPoints.map { it.expiresAt }.filter { it > now }.minOrNull() ?: Long.MAX_VALUE
        for ((source,temporary) in listOf("road-cameras" to false,"road-checks" to true)) {
            val features = roadPoints.filter { it.active(now) && (it.kind == "temporary") == temporary }.map {
                Feature.fromGeometry(Point.fromLngLat(it.longitude,it.latitude))
            }
            map?.style?.getSourceAs<GeoJsonSource>(source)?.setGeoJson(FeatureCollection.fromFeatures(features))
        }
    }
    private fun refreshRoadAlerts() {
        roadPoints = RoadAlertStore(this).all() + cameraSnapshot?.points.orEmpty()
        if (::cameraCredit.isInitialized) cameraCredit.visibility = if (cameraSnapshot == null) View.GONE else View.VISIBLE
        renderRoadAlerts(); updateRoadWarning(false)
        if (foreground && preferences.getBoolean("road_alerts_enabled",false)) beginLocation()
    }
    private fun showRoadAlerts(point: LatLng? = map?.cameraPosition?.target) {
        hideKeyboard()
        roadScreen?.dismiss()
        roadScreen = RoadAlertsScreen(this,point?.latitude,point?.longitude,::refreshRoadAlerts,::importRoadCameras,
            { cameraSnapshot },{ cameraStatus },::confirmCameraDownload) { note ->
            settingsScreen?.dismiss()
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(note.latitude,note.longitude),16.0))
        }.also { it.show() }
    }
    private fun openCameraLicence() {
        try { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(AustraliaCameras.COPYRIGHT_URL))) }
        catch (_: android.content.ActivityNotFoundException) { Toast.makeText(this,AustraliaCameras.COPYRIGHT_URL,Toast.LENGTH_LONG).show() }
    }
    private fun confirmCameraDownload() {
        if (fetchingCameras) { Toast.makeText(this,"A camera download is already running.",Toast.LENGTH_SHORT).show(); return }
        cameraDownloadDialog = AlertDialog.Builder(this).setTitle("Download Australia camera data?")
            .setMessage("Fetch mapped fixed-camera nodes across Australia from OpenStreetMap via Private.coffee. This service was unavailable during development and may still fail.\n\nThe request is for the whole country; your GPS location and personal notes are not sent. The service sees your network address. Download is capped at 6 MB.\n\nOn success, this replaces only the previous downloaded OSM snapshot; personal/imported notes stay untouched. On any failure, the old cache stays. No automatic background polling.\n\nCommunity data may be incomplete or outdated. No live police, mobile deployment or radar/laser coverage. © OpenStreetMap contributors, ODbL.")
            .setNegativeButton("Cancel",null).setNeutralButton("Licence") { _,_ -> openCameraLicence() }
            .setPositiveButton("Download") { _,_ -> downloadAustraliaCameras() }.show()
    }
    private fun downloadAustraliaCameras() {
        if (fetchingCameras) return
        val now = System.currentTimeMillis()
        val last = preferences.getLong("camera_fetch_attempt",0)
        if (last > 0 && now >= last && now-last < 120_000) {
            Toast.makeText(this,"Please wait two minutes between download attempts. Any previous cache is still available.",Toast.LENGTH_LONG).show(); return
        }
        preferences.edit().putLong("camera_fetch_attempt",now).apply()
        fetchingCameras = true
        cameraStatus = "Downloading Australian fixed-camera nodes… existing cache stays active."
        roadScreen?.takeIf { it.isShowing }?.refresh()
        roadWorker.execute {
            try {
                val snapshot = AustraliaCameras.download()
                CameraCache(this).save(snapshot)
                main.post {
                    if (isDestroyed || isFinishing) return@post
                    fetchingCameras = false; cameraSnapshot = snapshot
                    cameraStatus = "Download succeeded: ${snapshot.points.size} mapped camera nodes. Not a complete camera register."
                    refreshRoadAlerts(); roadScreen?.takeIf { it.isShowing }?.refresh()
                    Toast.makeText(this,"${snapshot.points.size} OSM camera points cached for offline warnings.",Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                val detail = if (error is IllegalArgumentException) error.message else "Camera source unavailable or download failed. Try later."
                main.post {
                    if (isDestroyed || isFinishing) return@post
                    fetchingCameras = false
                    cameraStatus = "$detail Previous cache kept; personal notes unchanged."
                    roadScreen?.takeIf { it.isShowing }?.refresh()
                    Toast.makeText(this,cameraStatus,Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    private fun importRoadCameras() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
                putExtra(Intent.EXTRA_LOCAL_ONLY,true); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },52)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this,"No file picker is available.",Toast.LENGTH_LONG).show()
        }
    }
    private fun readRoadCameras(uri: Uri) {
        if (uri.scheme != "content") return
        Toast.makeText(this,"Reading camera file…",Toast.LENGTH_SHORT).show()
        roadWorker.execute {
            try {
                val bytes = java.io.ByteArrayOutputStream()
                contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer); if (n < 0) break
                        require(bytes.size()+n <= 2_000_000) { "Choose a camera file smaller than 2 MB." }
                        bytes.write(buffer,0,n)
                    }
                } ?: throw IllegalArgumentException("Cannot open this file.")
                val imported = RoadAlerts.importGeoJson(bytes.toString("UTF-8"),System.currentTimeMillis())
                main.post {
                    if (isFinishing || isDestroyed) return@post
                    try {
                        val added = RoadAlertStore(this).merge(imported)
                        refreshRoadAlerts(); roadScreen?.takeIf { it.isShowing }?.refresh()
                        Toast.makeText(this,"$added camera notes added; ${imported.size-added} duplicates skipped. Source is unverified.",Toast.LENGTH_LONG).show()
                    } catch (e: IllegalArgumentException) { Toast.makeText(this,e.message,Toast.LENGTH_LONG).show() }
                }
            } catch (e: Exception) {
                val message = if (e is IllegalArgumentException) e.message else "Could not read this GeoJSON camera file. Check Format / help."
                main.post { if (!isFinishing && !isDestroyed) Toast.makeText(this,message,Toast.LENGTH_LONG).show() }
            }
        }
    }
    private fun updateRoadWarning(chime: Boolean) {
        if (!::roadBanner.isInitialized) return
        roadBanner.visibility = View.GONE
        refreshTripChrome()
        val fix = roadFix ?: return
        val age = (android.os.SystemClock.elapsedRealtimeNanos()-fix.elapsedRealtimeNanos)/1_000_000
        if (!foreground || replaying || !preferences.getBoolean("road_alerts_enabled",false) ||
            !RoadAlerts.eligibleFix(age,if (fix.hasAccuracy()) fix.accuracy else Float.POSITIVE_INFINITY)) return
        val near = RoadAlerts.nearby(roadPoints,fix.latitude,fix.longitude,System.currentTimeMillis())
        val (note,metres) = near.firstOrNull() ?: return
        val distance = if (preferences.getBoolean("imperial",false)) "${(metres*3.28084/10).toInt()*10} ft" else "${(metres/10).toInt()*10} m"
        roadBanner.text = "${if (note.kind == "temporary") "Check note" else "Saved camera"} nearby · $distance\n${note.label} · unverified, not route-matched"
        roadBanner.visibility = View.VISIBLE
        refreshTripChrome()
        val now = android.os.SystemClock.elapsedRealtime()
        if (chime && preferences.getBoolean("road_alerts_chime",false) && near.any { now-(roadChimed[it.first.id] ?: -600_001L) >= 600_000L }) {
            near.forEach { roadChimed[it.first.id] = now }
            try {
                alertTone?.release()
                alertTone = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION,65)
                alertTone?.startTone(android.media.ToneGenerator.TONE_PROP_BEEP,150)
                main.postDelayed({ alertTone?.release(); alertTone = null },350)
            } catch (_: RuntimeException) { alertTone?.release(); alertTone = null }
        }
    }

    private fun chooseDestination(point: LatLng, name: String) {
        if (activeTrip!=null && plannedTrip) { Toast.makeText(this,"End the planned trip while parked before changing its destination.",Toast.LENGTH_LONG).show();return }
        destination = point
        destinationName = name
        clearRoute()
        destinationText.text = name
        hideKeyboard()
        renderPoints()
        status.text = if (lastLocation != null) "From your location · ready to preview."
            else "Waiting for your location. Re-centre to enable it, or use Settings for a manual start."
    }

    private fun clearRoute() {
        liveGuide=null;livePath=null;liveCues=emptyList();driveSpeech?.stop()
        if (activeTrip!=null && plannedTrip) latestGuidance="Callouts paused · route changed. End the trip and plan again when parked."
        replay?.dismiss()
        routeRevision++
        routeDistance = null
        routePoints = emptyList()
        routeInstructions = emptyList()
        replayButton.visibility = View.GONE
        updateTripUi()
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
        hideKeyboard()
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
        if (activeTrip!=null && plannedTrip) { Toast.makeText(this,"End the planned trip while parked before replanning. Current trip stats are kept.",Toast.LENGTH_LONG).show();return }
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
                val connection = URL("https://router.project-osrm.org/route/v1/driving/$coordinates?overview=full&geometries=geojson&steps=true")
                    .openConnection() as HttpURLConnection
                val body = try {
                    connection.connectTimeout = 15000
                    connection.readTimeout = 20000
                    connection.setRequestProperty("User-Agent", "RallyRun/0.4 (Android prototype)")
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
                val path=ReplayPath(points.map { RoadPoint(it.latitude(),it.longitude()) })
                val instructions = RouteInstructions.parse(route,path)
                val supported=points.size<=25_000 && path.length in 1.0..1_000_000.0
                val drivingCues=if (supported) RouteInstructions.combine(path.cues(preferences.getString("bend_detail","detailed")=="detailed"),instructions) else emptyList()
                main.post {
                    if (!isDestroyed && revision == routeRevision) {
                        routePoints = points
                        routeInstructions = instructions
                        livePath=if (supported) path else null;liveCues=drivingCues
                        routeDistance = route.getDouble("distance")
                        routeSeconds = route.getDouble("duration")
                        replayButton.visibility = View.VISIBLE
                        updateTripUi()
                        map?.style?.getSourceAs<GeoJsonSource>("route")?.setGeoJson(LineString.fromLngLats(points))
                        val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.latitude(), it.longitude()) }).build()
                        map?.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, dp(40)))
                        status.text = "${distanceLabel(routeDistance!!)} · about ${(routeSeconds / 60).toInt()} min\nStart planned trip for GPS callouts · replay is simulation."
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

    private fun connectMusic() {
        if (musicFuture != null || isDestroyed) return
        val future = MediaController.Builder(this, SessionToken(this, ComponentName(this, MusicService::class.java))).buildAsync()
        musicFuture = future
        future.addListener({
            if (!isDestroyed) {
                try {
                    val player = future.get()
                    music = player
                    player.addListener(musicListener)
                    if (player.mediaItemCount == 0) {
                        val saved = JSONArray(preferences.getString("music_queue", "[]") ?: "[]")
                        val items = (0 until saved.length().coerceAtMost(MusicLibrary.MAX_TRACKS)).mapNotNull { index ->
                            val entry = saved.getJSONObject(index)
                            val uri = Uri.parse(entry.getString("uri"))
                            if (uri.scheme != "content") null else MediaItem.Builder().setMediaId(uri.toString()).setUri(uri)
                                .setMediaMetadata(MediaMetadata.Builder().setTitle(entry.optString("title", "Local track")).build()).build()
                        }
                        if (items.isNotEmpty()) {
                            player.setMediaItems(items)
                            // Restore the queue, but never auto-play on app launch.
                        }
                    }
                    refreshMusic()
                } catch (_: Exception) {
                    musicFuture = null
                    Toast.makeText(this, "Music player couldn't connect. Tap Music to retry.", Toast.LENGTH_LONG).show()
                }
            }
        }, java.util.concurrent.Executor { main.post(it) })
    }
    private fun refreshMusic() {
        val player = music ?: return
        musicRow.visibility = if (player.mediaItemCount > 0 && activeTrip==null) View.VISIBLE else View.GONE
        refreshTripChrome()
        musicTitle.text = player.playerError?.let { "File unavailable — tap Music" }
            ?: player.mediaMetadata.title ?: "Local music"
        musicPlay.text = if (player.isPlaying) "Pause" else "Play"
    }
    private fun showMusic() {
        hideKeyboard()
        val player = music
        if (player == null) {
            connectMusic()
            Toast.makeText(this, "Music is starting. Tap Music again in a moment.", Toast.LENGTH_SHORT).show()
            return
        }
        musicScreen?.dismiss()
        musicScreen = MusicScreen(this, player, ::chooseMusic, ::chooseMusicFolder, ::rescanMusic,
            { musicScanStatus }, ::showMusicBrowser).also { it.show() }
    }
    private fun showMusicBrowser() {
        hideKeyboard()
        val player = music ?: run { showMusic(); return }
        musicBrowser?.dismiss()
        musicBrowser = MusicBrowserScreen(this,player).also { it.show() }
    }
    private fun chooseMusicFolder() {
        if (scanningMusic) { Toast.makeText(this, "Let this scan finish first.", Toast.LENGTH_SHORT).show(); return }
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            }, 51)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No folder picker is available on this device.", Toast.LENGTH_LONG).show()
        }
    }
    private fun rescanMusic() {
        val roots = preferences.getStringSet("music_folders", emptySet()).orEmpty().map { Uri.parse(it) }
        if (roots.isEmpty()) chooseMusicFolder() else scanMusicFolders(roots)
    }
    private fun scanMusicFolders(roots: List<Uri>) {
        if (scanningMusic) return
        scanningMusic = true
        musicScanStatus = "Scanning ${roots.size} folder(s), including subfolders…"
        musicWorker.execute {
            try {
                val result = MusicLibrary.scan(contentResolver, roots) { Thread.currentThread().isInterrupted }
                main.post {
                    if (!isDestroyed) {
                        val count = appendMusic(result.tracks)
                        musicScanStatus = "$count new tracks · ${result.tracks.size} audio files found" +
                            (if (result.unreadableFolders > 0) " · ${result.unreadableFolders} folders unreadable; grant them again" else "") +
                            (if (result.limited) " · scan limit reached" else "")
                        Toast.makeText(this, musicScanStatus, Toast.LENGTH_LONG).show()
                    }
                    scanningMusic = false
                }
            } catch (_: Exception) {
                main.post { scanningMusic = false; musicScanStatus = "Couldn't scan this folder. Select it again to renew access." }
            }
        }
    }
    private fun appendMusic(tracks: List<LocalTrack>): Int {
        val player = music ?: run { musicScanStatus = "Open Music and tap Rescan to load these folders."; return 0 }
        val existing = (0 until player.mediaItemCount).map {
            MusicLibrary.key(Uri.parse(player.getMediaItemAt(it).mediaId))
        }.toMutableSet()
        val items = tracks.filter { existing.size < MusicLibrary.MAX_TRACKS && existing.add(MusicLibrary.key(it.uri)) }.map { track ->
            MediaItem.Builder().setMediaId(track.uri.toString()).setUri(track.uri)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).build()).build()
        }
        if (items.isNotEmpty()) player.addMediaItems(items)
        val saved = JSONArray()
        for (index in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(index)
            saved.put(JSONObject().put("uri", item.mediaId).put("title", item.mediaMetadata.title?.toString() ?: "Local track"))
        }
        preferences.edit().putString("music_queue", saved.toString()).apply()
        refreshMusic()
        return items.size
    }
    private fun chooseMusic() {
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "audio/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }, 50)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "No Android file picker is available on this device.", Toast.LENGTH_LONG).show()
        }
    }
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if(appUpdates.installerResult(requestCode,resultCode,data)) return
        if (PersonalMedia.accepts(requestCode)) {
            if (requestCode != personalPickerKind) {
                Toast.makeText(this,"Open Profile and choose the file again. Nothing was changed.",Toast.LENGTH_LONG).show();return
            }
            if (resultCode == RESULT_OK && data != null) acceptPersonalMedia(data,requestCode)
            else { showPersonalResult(personalPickerCar);personalPickerKind=0;personalPickerCar=null }
            return
        }
        if (resultCode != RESULT_OK || data == null) {
            if (requestCode == 61 || requestCode == 62) statsPickerTrip?.let { id ->
                if (statsScreen?.isShowing == true) statsScreen?.mediaUpdated(id)
                else { statsScreen=StatsScreen(this,::tripMenu,::chooseTripMedia,id).also { it.show() } }
                statsPickerTrip=null
            }
            return
        }
        if (requestCode == 61 || requestCode == 62) { acceptTripMedia(data,requestCode == 61);return }
        if (requestCode == 52) { data.data?.let { readRoadCameras(it) }; return }
        if (requestCode == 51) {
            val uri = data.data ?: return
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val folders = preferences.getStringSet("music_folders", emptySet()).orEmpty().toMutableSet()
                folders.add(uri.toString())
                preferences.edit().putStringSet("music_folders", folders).apply()
                scanMusicFolders(listOf(uri))
            } catch (_: SecurityException) {
                musicScanStatus = "Folder access wasn't granted. Please select the folder again."
                Toast.makeText(this, musicScanStatus, Toast.LENGTH_LONG).show()
            }
            return
        }
        if (requestCode != 50) return
        val clip = data.clipData
        val uris = if (clip != null) (0 until clip.itemCount.coerceAtMost(1000)).map { clip.getItemAt(it).uri }
            else listOfNotNull(data.data)
        val tracks = mutableListOf<LocalTrack>()
        for (uri in uris) {
            if (uri.scheme != "content") continue
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) { /* Some providers grant session-only access. */ }
            val title = try {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: "Local track"
            } catch (_: Exception) { "Local track" }
            tracks.add(LocalTrack(uri, title.take(250)))
        }
        val count = appendMusic(tracks)
        Toast.makeText(this, "$count tracks added. Press Play when ready.", Toast.LENGTH_SHORT).show()
    }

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
        if (wasManual && !(activeTrip!=null && plannedTrip)) clearRoute()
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
                    locations.requestLocationUpdates(provider, if (activeTrip != null) 1000L else 3000L, if (activeTrip != null) 0f else 5f, this)
                    locations.getLastKnownLocation(provider)?.let {
                        if (android.os.SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 120_000_000_000L) onLocationChanged(it)
                    }
                }
            }
        } catch (_: SecurityException) { status.text = "Location unavailable. Settings has a manual-start option." }
        catch (_: IllegalArgumentException) { status.text = "GPS unavailable. Settings has a manual-start option." }
    }

    override fun onLocationChanged(location: Location) {
        if (foreground && !replaying && location.provider == LocationManager.GPS_PROVIDER && location.hasAccuracy()) {
            val fix=TripFix(location.latitude,location.longitude,location.elapsedRealtimeNanos/1_000_000,
                location.accuracy.toDouble(),if (location.hasSpeed()) location.speed.toDouble() else null,
                if (android.os.Build.VERSION.SDK_INT >= 26 && location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond.toDouble() else null)
            val now=android.os.SystemClock.elapsedRealtime()
            activeTrip?.add(fix,now)
            if (drivingFix==null || fix.timeMs>drivingFix!!.timeMs) {
                drivingFix=fix
                if (activeTrip!=null && plannedTrip && fix.timeMs>=liveResumeAt) {
                    val guidance=liveGuide?.update(fix,now,preferences.getBoolean("imperial",false),
                        preferences.getString("co_driver_personality","professional") ?: "professional",
                        preferences.getString("cue_style","rally")=="rally")
                    if (guidance!=null) {
                        latestGuidance=guidance.status
                        if (guidance.status.startsWith("Callouts paused")) driveSpeech?.stop()
                        guidance.speech?.let { words ->
                            if (preferences.getBoolean("live_voice",true) && driveSpeech?.say(words)!=true)
                                latestGuidance+=" · Audio unavailable/busy; visual cue only"
                        }
                    }
                }
                refreshDrivingUi()
            }
        }
        if (location.elapsedRealtimeNanos < lastFixNanos) return
        val first = lastLocation == null
        lastFixNanos = location.elapsedRealtimeNanos
        lastLocation = LatLng(location.latitude, location.longitude)
        roadFix = Location(location)
        updateRoadWarning(true)
        if (startIsGps && start == null) start = lastLocation
        if (first && startIsGps) status.text = if (destination == null)
            "You're here. Search for your next destination."
            else "From your location · ready to preview."
        renderPoints()
        if (!replaying && (following || (first && startIsGps))) lastLocation?.let {
            map?.animateCamera(CameraUpdateFactory.newLatLngZoom(it, 15.0))
        }
    }
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
    @Deprecated("Legacy Android callback")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if(requestCode==41) {
            if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED) launchWalk()
            else Toast.makeText(this,"Walking wasn't started. Precise location is required; steps/notifications are optional.",Toast.LENGTH_LONG).show()
            return
        }
        if (requestCode == 10 && grantResults.any { it == PackageManager.PERMISSION_GRANTED }) locate()
        else status.text = "Location is off. You can enable it in Android settings or set a manual start in Settings."
    }

    private fun settings() {
        hideKeyboard()
        settingsScreen = SettingsScreen(this, ::applyAppearance, {
            if (activeTrip!=null && plannedTrip) {
                Toast.makeText(this,"End the planned trip while parked before changing its start.",Toast.LENGTH_LONG).show()
                return@SettingsScreen
            }
            map?.cameraPosition?.target?.let {
                startIsGps = false
                start = it
                clearRoute()
                renderPoints()
                status.text = "Manual start set. Pick a destination and preview."
            }
        }, { locate() }, { showRoadAlerts() }, { appUpdates.check(true) }, { appUpdates.cleanupDownloads() }).also { screen ->
            screen.setOnDismissListener { settingsScreen = null }
            screen.show()
        }
    }

    private fun hideKeyboard() {
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
            .hideSoftInputFromWindow(window.decorView.windowToken, 0)
        currentFocus?.clearFocus()
        (mapView.parent as? View)?.requestFocus()
    }

    private fun startReplay() {
        if(walkingSummary!=null || WalkingService.running) { Toast.makeText(this,"End the walk before starting a route simulation.",Toast.LENGTH_LONG).show();return }
        if (activeTrip != null) { Toast.makeText(this,"End the real trip before using replay. Simulations never count as driving stats.",Toast.LENGTH_LONG).show();return }
        if (routePoints.size < 2 || replay != null || busy) return
        hideKeyboard()
        val snapshot = routePoints.map { RoadPoint(it.latitude(), it.longitude()) }
        val instructions = routeInstructions.toList()
        val detailed = preferences.getString("bend_detail", "detailed") == "detailed"
        val revision = routeRevision
        replayButton.isEnabled = false
        replayButton.text = "Preparing replay…"
        worker.execute {
            try {
                val path = ReplayPath(snapshot)
                check(path.length > 0) { "This route has no length." }
                val cues = RouteInstructions.combine(path.cues(detailed), instructions)
                main.post {
                    if (!isDestroyed && foreground && revision == routeRevision && activeTrip==null && pendingTrip==null) {
                        val camera = map?.cameraPosition
                        replaying = true
                        refreshDrivingUi()
                        roadBanner.visibility = View.GONE
                        bottomPanel.visibility = View.INVISIBLE
                        replay = ReplayScreen(this, path, cues) { point ->
                            map?.style?.getSourceAs<GeoJsonSource>("replay")?.setGeoJson(
                                Feature.fromGeometry(Point.fromLngLat(point.longitude, point.latitude)))
                            map?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(point.latitude, point.longitude), 15.0))
                        }.also { screen ->
                            screen.setOnDismissListener {
                                replaying = false
                                replay = null
                                bottomPanel.visibility = View.VISIBLE
                                drivingFix=null;refreshDrivingUi()
                                if (!isDestroyed) {
                                    map?.style?.getSourceAs<GeoJsonSource>("replay")?.setGeoJson(FeatureCollection.fromFeatures(emptyArray<Feature>()))
                                    if (camera != null) map?.moveCamera(CameraUpdateFactory.newCameraPosition(camera))
                                }
                            }
                            screen.show()
                        }
                    }
                }
            } catch (error: Exception) {
                main.post { if (!isDestroyed) status.text = "Replay unavailable: ${error.message}" }
            } finally {
                main.post {
                    if (!isDestroyed) {
                        replayButton.isEnabled = true
                        replayButton.text = "Replay route  ·  simulation"
                    }
                }
            }
        }
    }

    /** Planning is a parked activity. Keep only recording/map controls and live alerts underway. */
    private fun refreshTripChrome() {
        if (!::topPanel.isInitialized || !::bottomPanel.isInitialized || !::replayButton.isInitialized) return
        val recording=activeTrip!=null
        val parkedVisibility=if(recording) View.GONE else View.VISIBLE
        parkedOnlyViews.forEach { it.visibility=parkedVisibility }
        routeButton.visibility=parkedVisibility
        replayButton.visibility=if(!recording && routeDistance!=null) View.VISIBLE else View.GONE
        musicRow.visibility=if(!recording && (music?.mediaItemCount ?: 0)>0) View.VISIBLE else View.GONE
        bottomPanel.findViewWithTag<View>("trip_music")?.visibility=if(recording) View.VISIBLE else View.GONE
        topPanel.setPadding(dp(if(recording) 12 else 16),dp(if(recording) 6 else 14),
            dp(if(recording) 12 else 16),dp(if(recording) 6 else 14))
        bottomPanel.setPadding(dp(if(recording) 10 else 18),dp(if(recording) 8 else 14),
            dp(if(recording) 10 else 18),dp(if(recording) 8 else 14))
        liveCueText.maxLines=if(recording) 2 else 3
        topPanel.visibility=if((0 until topPanel.childCount).any { topPanel.getChildAt(it).visibility==View.VISIBLE }) View.VISIBLE else View.GONE
        topPanel.post { refitKeyboardOverlays?.invoke() }
    }
    private fun refreshDrivingUi() {
        if (::updateBanner.isInitialized) updateBanner.visibility=if (foreground && updateOffer!=null && activeTrip==null && pendingTrip==null && walkingSummary==null) View.VISIBLE else View.GONE
        if (!::speedBubble.isInitialized) return
        speedBubble.refresh(drivingFix,android.os.SystemClock.elapsedRealtime(),activeTrip!=null,foreground,replaying)
        if (::liveCueText.isInitialized) {
            liveCueText.visibility=if (activeTrip!=null && plannedTrip && !replaying) View.VISIBLE else View.GONE
            liveCueText.text=latestGuidance.ifBlank { "Callouts paused · route wasn't restored. Stats continue; end/replan when parked." }
        }
        refreshTripChrome()
        if (!preferences.getBoolean("live_voice",true)) driveSpeech?.stop()
    }
    private fun syncWalk() {
        try {
            var saved=WalkingService.latest ?: WalkingStore(this).read()
            val pending=TripStore(this).pendingSummary()
            if(!WalkingService.running && saved!=null && pending?.id==saved.id) {
                // Complete an interrupted two-phase handoff before offering Save/Don't save.
                WalkingStore(this).write(null);saved=null
            }
            walkingSummary=saved;pendingTrip=pending
        } catch(_: Exception) { statsError=true }
    }
    private fun launchWalk() {
        if(!foreground || isFinishing || isDestroyed) return
        syncWalk()
        if(statsError || activeTrip!=null || pendingTrip!=null || replaying || busy) {
            Toast.makeText(this,"Finish/review the existing activity first. Existing data was kept.",Toast.LENGTH_LONG).show();return
        }
        try {
            val intent=Intent(this,WalkingService::class.java).setAction(WalkingService.START)
            if(android.os.Build.VERSION.SDK_INT>=26) startForegroundService(intent) else startService(intent)
            main.postDelayed({ if(foreground && !isDestroyed) updateTripUi() },700)
        } catch(e: Exception) { Toast.makeText(this,"Couldn't start walking: ${e.message}",Toast.LENGTH_LONG).show() }
    }
    private fun walkingAction() {
        hideKeyboard();syncWalk()
        if(statsError) { Toast.makeText(this,"Saved activity data needs recovery; existing entries were left untouched.",Toast.LENGTH_LONG).show();return }
        if(pendingTrip!=null) { reviewTrip();return }
        if(activeTrip!=null || replaying || busy) { Toast.makeText(this,"End the drive/replay or wait for planning first.",Toast.LENGTH_LONG).show();return }
        val walk=WalkingService.latest ?: walkingSummary
        if(walk!=null) {
            val active=WalkingService.running
            val dialog=ResponsiveSummaryDialog(this,if(active) "Get steppin’ · recording" else "Recover saved walk",
                "${StatsText.detail(walk,preferences.getBoolean("imperial",false))}\n\n${if(active) WalkingService.message else "Recording was interrupted. Resume from the saved checkpoint, or end that saved portion. Unrecorded time/distance/steps are NOT guessed."}")
                .action("Back") { it.dismiss() }.action("End & review",primary=true) { modal ->
                    try {
                        if(active && WalkingService.running) startService(Intent(this,WalkingService::class.java).setAction(WalkingService.END))
                        else { TripStore(this).finishWalk(walk);WalkingStore(this).write(null) }
                        modal.dismiss()
                        main.postDelayed({
                            if(foreground && !isDestroyed) { updateTripUi();if(pendingTrip!=null && walkingSummary==null) reviewTrip() }
                        },700)
                    } catch(e: Exception) { Toast.makeText(this,e.message ?: "Walk kept; please retry.",Toast.LENGTH_LONG).show() }
                }
            if(!active) dialog.action("Resume recording") { it.dismiss();requestWalkPermissions() }
            tripActionDialog=dialog;dialog.show();return
        }
        tripActionDialog=AlertDialog.Builder(this).setTitle("Get steppin’?")
            .setMessage("Record a walk's GPS distance, elapsed time, average/peak speed and hardware steps when available. No destination or car needed.\n\nAn ongoing notification and location foreground service keep it recording with the screen off or another app open. A partial wake lock uses extra battery. Tap End & keep summary in the notification, or return here to end/review. No GPS track is retained or uploaded.\n\nPrecise location is required. Physical activity permission and a step-counter sensor are optional; without them, steps show unavailable, not invented. Notification permission is recommended. Stops count in elapsed time. GPS can undercount; steps are sensor estimates.\n\nForce-stop, reboot, revoked permissions or manufacturer battery restrictions can interrupt recording. Saved checkpoints recover recorded portions, not missing intervals. Start only when ready.")
            .setNegativeButton("Cancel",null).setPositiveButton("Start walk") { _,_ -> requestWalkPermissions() }.show()
    }
    private fun requestWalkPermissions() {
        val requested=mutableListOf<String>()
        if(checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
            requested+=Manifest.permission.ACCESS_FINE_LOCATION;requested+=Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if(android.os.Build.VERSION.SDK_INT>=29 && checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION)!=PackageManager.PERMISSION_GRANTED) requested+=Manifest.permission.ACTIVITY_RECOGNITION
        if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) requested+=Manifest.permission.POST_NOTIFICATIONS
        if(requested.isEmpty()) launchWalk() else requestPermissions(requested.toTypedArray(),41)
    }
    private fun updateTripUi() {
        if (!::recordTripButton.isInitialized) return
        syncWalk()
        val trip = activeTrip?.summary(android.os.SystemClock.elapsedRealtime())
        recordTripButton.visibility = if (trip != null || pendingTrip != null || routeDistance != null) View.VISIBLE else View.GONE
        recordTripButton.text = when {
            trip != null -> "End trip · ${distanceLabel(trip.metres)} · ${StatsText.duration(trip.durationMs)}"
            pendingTrip != null -> "Review finished trip"
            else -> "Start planned trip"
        }
        if (::justDriveButton.isInitialized) justDriveButton.visibility=if (trip==null && pendingTrip==null && walkingSummary==null) View.VISIBLE else View.GONE
        if(::walkingButton.isInitialized) {
            walkingButton.visibility=if(trip==null && pendingTrip==null) View.VISIBLE else View.GONE
            walkingButton.text=walkingSummary?.let { "${if(WalkingService.running) "Walk" else "Recover walk"} · ${distanceLabel(it.metres)}" } ?: "Get steppin’"
        }
        if(walkingSummary!=null) recordTripButton.visibility=View.GONE
        replayButton.isEnabled = activeTrip == null
        refreshDrivingUi()
    }
    private fun checkpointTrip() {
        val now = android.os.SystemClock.elapsedRealtime()
        val trip = activeTrip?.summary(now) ?: return
        try { TripStore(this).checkpoint(trip) }
        catch (_: Exception) { Toast.makeText(this,"Trip checkpoint couldn't be saved. Recording is still in memory; keep the app open and end/review when parked.",Toast.LENGTH_LONG).show() }
        lastTripCheckpoint = now
    }
    private fun tripAction(planned: Boolean=true) {
        if(walkingSummary!=null || WalkingService.running) { Toast.makeText(this,"End and save the walk before starting a drive.",Toast.LENGTH_LONG).show();return }
        if (pendingTrip != null) { reviewTrip();return }
        if (activeTrip != null) {
            tripActionDialog = AlertDialog.Builder(this).setTitle("End trip?")
                .setMessage("End GPS recording and review your summary while parked. The planned route can stay on the map.")
                .setNegativeButton("Keep recording",null).setPositiveButton("End & review") { _,_ ->
                    val summary = activeTrip?.summary(android.os.SystemClock.elapsedRealtime()) ?: return@setPositiveButton
                    try { TripStore(this).finish(summary) }
                    catch (e: Exception) { Toast.makeText(this,e.message ?: "Couldn't save the summary; recording continues.",Toast.LENGTH_LONG).show();return@setPositiveButton }
                    activeTrip = null; pendingTrip = summary
                    liveGuide=null;driveSpeech?.close();driveSpeech=null;plannedTrip=false
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    updateTripUi();beginLocation();reviewTrip()
                }.show()
            return
        }
        if (statsError) { Toast.makeText(this,"Existing stats couldn't be read. Starting a trip is disabled to protect them.",Toast.LENGTH_LONG).show();return }
        if (replaying || busy) { Toast.makeText(this,"Close replay or wait for route planning before starting.",Toast.LENGTH_LONG).show();return }
        if (planned && routeDistance==null) { Toast.makeText(this,"Plan a route first, or choose Just drive.",Toast.LENGTH_LONG).show();return }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this,"Precise GPS permission is needed for trip stats. Grant it, then tap Start trip again.",Toast.LENGTH_LONG).show()
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION),10);return
        }
        if (!locations.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            tripActionDialog = AlertDialog.Builder(this).setTitle("Turn on GPS first")
                .setMessage("Trip stats need precise satellite location, not network estimates.")
                .setNegativeButton("Cancel",null).setPositiveButton("Location settings") { _,_ -> startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }.show();return
        }
        tripActionDialog = AlertDialog.Builder(this).setTitle(if (planned) "Start planned drive?" else "Just drive?")
            .setMessage((if (planned) "Foreground GPS-matched route callouts are experimental. They pause off-route, on uncertain position, GPS loss or backgrounding. No automatic rerouting, road survey, hazard detection or safe-speed/corner grades. Follow road signs and conditions, not the app. Voice uses your chosen Android engine; online voices may send cue text to its provider.\n\n" else "No destination needed. Record actual distance, time and speed estimates. No route callouts, even if a route is displayed.\n\n")+
                "The screen stays awake. Start and end while parked. Recording and callouts pause when backgrounded or locked; background time is excluded and GPS gaps aren't filled in. A private recovery summary is checkpointed about every 10 seconds. No GPS track is saved or uploaded. End with Save to Trips or Don't save. Speed is an estimate, not a speed limit; no safety score.")
            .setNegativeButton("Cancel",null).setPositiveButton("Start trip") { _,_ ->
                val now = android.os.SystemClock.elapsedRealtime()
                val summary = TripSummary(java.util.UUID.randomUUID().toString(),TripStart.title(planned,destinationName),System.currentTimeMillis())
                try { TripStore(this).checkpoint(summary) }
                catch (e: Exception) { Toast.makeText(this,e.message ?: "Couldn't start recording.",Toast.LENGTH_LONG).show();return@setPositiveButton }
                activeTrip = TripRecorder(summary).also { it.resume(now) }
                liveResumeAt=now
                plannedTrip=planned;preferences.edit().putBoolean("trip_planned",planned).apply()
                liveGuide=if (planned) livePath?.let { LiveRouteGuide(it,liveCues) } else null
                driveSpeech?.close();driveSpeech=if (planned) DriveSpeech(this) else null
                latestGuidance=if (liveGuide!=null) "Waiting for fresh GPS and forward route match" else "Callouts unavailable for this route; GPS stats still record"
                drivingFix=null
                following=true;followButton.text="Follow: on";followButton.setTextColor(appearance.accentInk)
                lastTripCheckpoint = now
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                hideKeyboard();beginLocation();updateTripUi()
                Toast.makeText(this,"Recording trip · waiting for fresh, accurate GPS. Backgrounding pauses recording.",Toast.LENGTH_LONG).show()
            }.show()
    }
    private fun reviewTrip(automatic: Boolean=false) {
        if (summaryDialog?.isShowing == true) return
        val trip = pendingTrip ?: return
        if(automatic && deferredSummaryId==trip.id) return
        if (!trip.carAsked) { askTripCar(trip);return }
        val dialog = ResponsiveSummaryDialog(this,if(trip.activity=="walk") "Walk complete" else "Trip complete",
            StatsText.detail(trip,preferences.getBoolean("imperial",false)),
            "Save this summary to Profile → Trips? It isn't an online post. Later keeps it waiting on this phone; use Review finished trip to return.")
        summaryDialog = dialog
        dialog.action("Save to Trips",primary=true) {
                try {
                    TripStore(this).savePending();pendingTrip = null;dialog.dismiss();updateTripUi();showStats()
                } catch (e: Exception) { Toast.makeText(this,e.message ?: "Save failed; the pending trip was kept.",Toast.LENGTH_LONG).show() }
        }
        dialog.action("Don't save") {
                try {
                    TripStore(this).discardPending();pendingTrip = null;dialog.dismiss();updateTripUi()
                    Toast.makeText(this,"This trip was not saved to Trips. Earlier saved trips are unchanged.",Toast.LENGTH_LONG).show()
                } catch (e: Exception) { Toast.makeText(this,e.message ?: "Couldn't discard; summary was kept.",Toast.LENGTH_LONG).show() }
        }
        dialog.action("Later") { deferredSummaryId=trip.id;dialog.dismiss();updateTripUi() }
        dialog.setOnCancelListener { deferredSummaryId=trip.id;updateTripUi() }
        dialog.show()
    }
    private fun showStats() {
        hideKeyboard()
        if (pendingTrip != null) { reviewTrip();return }
        if (profileScreen?.isShowing != true) showProfile()
        statsScreen?.dismiss()
        statsScreen = StatsScreen(this,::tripMenu,::chooseTripMedia).also { it.show() }
    }
    private fun showProfile() {
        hideKeyboard()
        if (profileScreen?.isShowing == true) return
        profileScreen=ProfileScreen(this,::showStats,::choosePersonalMedia).also { it.show() }
    }
    private fun showFriends() {
        if(activeTrip!=null || pendingTrip!=null) {
            Toast.makeText(this,"Finish the trip and open Friends while parked.",Toast.LENGTH_LONG).show();return
        }
        friendsScreen?.dismiss();friendsScreen=MyRingScreen(this).also { it.show() }
    }
    private fun showShed() {
        if(activeTrip!=null || pendingTrip!=null || walkingSummary!=null || WalkingService.running) {
            Toast.makeText(this,"Finish the drive/walk and use Sh!tbox Shed while parked.",Toast.LENGTH_LONG).show();return
        }
        hideKeyboard();startActivity(Intent(this,ShedActivity::class.java))
    }
    private fun maybeOfferShedSetup() {
        if(!foreground || isFinishing || isDestroyed || activeTrip!=null || pendingTrip!=null || walkingSummary!=null || WalkingService.running ||
            profileScreen?.isShowing==true || friendsScreen?.isShowing==true || settingsScreen?.isShowing==true || replay?.isShowing==true || shedSetupOffer?.isShowing==true) return
        try {
            val privateStore=ShedStore(this)
            if(privateStore.prompted()) return
            val cars=PersonalStore(this).read().cars
            if(cars.isEmpty() || cars.none { val d=privateStore.read(it.id);!d.confirmed || ShedRules.missing(it,d).isNotEmpty() }) return
            privateStore.markPrompted()
            shedSetupOffer=AlertDialog.Builder(this).setTitle("New · Sh!tbox Shed")
                .setMessage("Use your existing Garage cars for factory diagnostic references. Some optional vehicle details are missing. Add them privately, or skip and select a pack manually. VIN is optional; nothing is shared automatically.")
                .setNegativeButton("Not now",null).setPositiveButton("Open Shed") { _,_ -> showShed() }.show()
        } catch(_: Exception) { /* A failed local read must never replace Garage data. */ }
    }
    private fun showPersonalResult(carId: String?) {
        if (profileScreen?.isShowing == true) profileScreen?.mediaUpdated(carId)
        else profileScreen=ProfileScreen(this,::showStats,::choosePersonalMedia,carId).also { it.show() }
    }
    private fun choosePersonalMedia(kind: Int, carId: String?) {
        if (!PersonalMedia.accepts(kind)) return
        try {
            val s=PersonalStore(this).read()
            if (kind == PersonalMedia.CAR_COVER || kind == PersonalMedia.CAR_MEMORIES) {
                val car=s.cars.firstOrNull { it.id==carId } ?: error("Save your car first.")
                require(kind != PersonalMedia.CAR_MEMORIES || car.memories.size < PersonalEdits.MAX_MEDIA) { "This car has ${PersonalEdits.MAX_MEDIA} media links. Remove a link to add another; originals aren't deleted." }
            }
            personalPickerKind=kind;personalPickerCar=carId
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE);type=if (kind==PersonalMedia.CAR_MEMORIES) "*/*" else "image/*"
                if (kind==PersonalMedia.CAR_MEMORIES) { putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("image/*","video/*"));putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true) }
                putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            },kind)
        } catch (e: Exception) {
            personalPickerKind=0;personalPickerCar=null
            Toast.makeText(this,e.message ?: "No document picker is installed.",Toast.LENGTH_LONG).show()
        }
    }
    private fun acceptPersonalMedia(data: Intent, kind: Int) {
        val carId=personalPickerCar
        val clip=data.clipData
        if ((clip?.itemCount ?: 1) > PersonalEdits.MAX_MEDIA) {
            Toast.makeText(this,"Choose up to ${PersonalEdits.MAX_MEDIA} files. Nothing was linked.",Toast.LENGTH_LONG).show()
            showPersonalResult(carId);personalPickerKind=0;personalPickerCar=null;return
        }
        val uris=(if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri } else listOfNotNull(data.data)).distinct()
        personalWorker.execute {
            val linked=mutableListOf<TripMemory>()
            for (uri in if (kind==PersonalMedia.CAR_MEMORIES) uris else uris.take(1)) try {
                if (uri.scheme != "content" || uri.toString().length > 4096) continue
                val mime=contentResolver.getType(uri) ?: continue
                if (mime.length > 120 || (!mime.startsWith("image/") && (kind!=PersonalMedia.CAR_MEMORIES || !mime.startsWith("video/")))) continue
                val grants=contentResolver.persistedUriPermissions
                if (grants.size >= 450 && grants.none { it.uri==uri && it.isReadPermission }) continue
                contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val name=contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "Car memory"
                linked.add(TripMemory(uri.toString(),mime,name.take(160)))
            } catch (_: Exception) { /* Inaccessible originals are never copied or substituted. */ }
            main.post {
                if (isDestroyed || isFinishing) return@post
                try {
                    require(linked.isNotEmpty()) { "No lasting image/video access was available. The provider may not support it, or Android file grants may be full. Existing links were kept." }
                    val store=PersonalStore(this)
                    when (kind) {
                        PersonalMedia.AVATAR -> store.profile { it.copy(avatar=linked.first().uri) }
                        PersonalMedia.BANNER -> store.profile { it.copy(banner=linked.first().uri) }
                        PersonalMedia.CAR_COVER -> store.car(requireNotNull(carId)) { it.copy(cover=linked.first().uri) }
                        PersonalMedia.CAR_MEMORIES -> store.car(requireNotNull(carId)) { it.copy(memories=PersonalEdits.media(it.memories+linked)) }
                    }
                    Toast.makeText(this,"${linked.size} link(s) saved${if (linked.size<uris.size) "; some files were skipped" else ""}. Originals weren't copied or deleted.",Toast.LENGTH_LONG).show()
                } catch (e: Exception) { Toast.makeText(this,e.message ?: "Couldn't save links. Existing details were kept.",Toast.LENGTH_LONG).show() }
                showPersonalResult(carId);personalPickerKind=0;personalPickerCar=null
            }
        }
    }
    private fun askTripCar(trip: TripSummary) {
        val input=AutoCompleteTextView(this).apply {
            hint="e.g. Subaru Forester · or skip";isSingleLine=true
            filters=arrayOf(android.text.InputFilter.LengthFilter(80));setPadding(dp(20),dp(12),dp(20),dp(12))
            val previous=try { TripStore(this@MainActivity).read().saved.map { it.car } } catch (_: Exception) { emptyList() }
            val garage=try { PersonalStore(this@MainActivity).read().cars.map { it.name.ifBlank { listOfNotNull(it.fields["make"],it.fields["model"]).joinToString(" ") } } } catch (_: Exception) { emptyList() }
            val cars=(previous+garage).filter { it.isNotBlank() && it.length<=80 }.distinct().takeLast(60)
            setAdapter(ArrayAdapter(this@MainActivity,android.R.layout.simple_dropdown_item_1line,cars));threshold=1
        }
        val dialog=AlertDialog.Builder(this).setTitle("What car were you in?")
            .setMessage("Add the car to this drive's summary. You can change it later. This stays on your phone.")
            .setView(input).setCancelable(false).setPositiveButton("Use this car",null).setNeutralButton("Skip",null).create()
        summaryDialog=dialog
        fun choose(value: String) {
            try { pendingTrip=TripStore(this).pendingCar(trip.id,value);dialog.dismiss();hideKeyboard();reviewTrip() }
            catch (e: Exception) { Toast.makeText(this,e.message ?: "Couldn't save the car choice.",Toast.LENGTH_LONG).show() }
        }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (input.text.isBlank()) input.error="Enter a car, or choose Skip." else choose(input.text.toString())
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { choose("") }
        }
        dialog.show()
    }
    private fun chooseTripMedia(id: String, cover: Boolean) {
        val trip=try { TripStore(this).read().saved.firstOrNull { it.id==id } } catch (_: Exception) { null } ?: return
        if (!cover && trip.memories.size >= TripEdits.MAX_MEMORIES) {
            Toast.makeText(this,"This drive has ${TripEdits.MAX_MEMORIES} memory links. Remove a link before adding another; originals aren't deleted.",Toast.LENGTH_LONG).show();return
        }
        statsPickerTrip=id;statsPickerCover=cover
        try {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE);type=if (cover) "image/*" else "*/*"
                if (!cover) { putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("image/*","video/*"));putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true) }
                putExtra(Intent.EXTRA_LOCAL_ONLY,true)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            },if (cover) 61 else 62)
        } catch (_: android.content.ActivityNotFoundException) { Toast.makeText(this,"No document picker is installed.",Toast.LENGTH_LONG).show() }
    }
    private fun acceptTripMedia(data: Intent, cover: Boolean) {
        val id=statsPickerTrip ?: run { Toast.makeText(this,"Open the drive and choose its media again. Nothing was changed.",Toast.LENGTH_LONG).show();return }
        if (cover != statsPickerCover) return
        val clip=data.clipData
        if ((clip?.itemCount ?: 1) > TripEdits.MAX_MEMORIES) {
            Toast.makeText(this,"Choose up to ${TripEdits.MAX_MEMORIES} files. Nothing was linked.",Toast.LENGTH_LONG).show();return
        }
        val uris=(if (clip != null) (0 until clip.itemCount).map { clip.getItemAt(it).uri } else listOfNotNull(data.data)).distinct()
        val before=try { TripStore(this).read().saved.firstOrNull { it.id==id } } catch (_: Exception) { null } ?: return
        if (!cover && (before.memories.map { it.uri }+uris.map { it.toString() }).distinct().size > TripEdits.MAX_MEMORIES) {
            Toast.makeText(this,"Up to ${TripEdits.MAX_MEMORIES} memories per drive. Choose fewer files; nothing was linked.",Toast.LENGTH_LONG).show();return
        }
        roadWorker.execute {
            val linked=mutableListOf<TripMemory>()
            for (uri in if (cover) uris.take(1) else uris) try {
                if (uri.scheme != "content") continue
                val mime=contentResolver.getType(uri) ?: continue
                if (!mime.startsWith("image/") && (!mime.startsWith("video/") || cover)) continue
                val grants=contentResolver.persistedUriPermissions
                if (grants.size >= 450 && grants.none { it.uri==uri && it.isReadPermission }) continue
                contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val name=contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "Memory"
                linked.add(TripMemory(uri.toString(),mime,name.take(160)))
            } catch (_: Exception) { /* Never substitute a path or copy an inaccessible original. */ }
            main.post {
                if (isDestroyed || isFinishing) return@post
                try {
                    require(linked.isNotEmpty()) { "No lasting file access was available. Choose local images/videos with a different document provider. No trip links changed." }
                    TripStore(this).updateSaved(id) { trip -> if (cover) TripEdits.apply(trip,cover=linked.first().uri) else TripEdits.apply(trip,memories=trip.memories+linked) }
                    if (statsScreen?.isShowing == true) statsScreen?.mediaUpdated(id)
                    else { statsScreen=StatsScreen(this,::tripMenu,::chooseTripMedia,id).also { it.show() } }
                    Toast.makeText(this,"${linked.size} ${if (cover) "cover" else "memory"} link(s) saved${if (linked.size < uris.size) "; some files were skipped" else ""}. Originals weren't copied or deleted.",Toast.LENGTH_LONG).show()
                    statsPickerTrip=null
                } catch (e: Exception) { Toast.makeText(this,e.message ?: "Couldn't link media. Existing drive details were kept.",Toast.LENGTH_LONG).show() }
            }
        }
    }
    private fun tripMenu() {
        hideKeyboard()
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

    override fun onStart() {
        super.onStart(); foreground = true; mapView.onStart()
        syncWalk();updateTripUi()
        liveResumeAt=android.os.SystemClock.elapsedRealtime()
        activeTrip?.resume(liveResumeAt)
        if (activeTrip != null) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (startIsGps || activeTrip != null || preferences.getBoolean("road_alerts_enabled",false) || preferences.getString("speed_bubble","trips")=="always") beginLocation()
        main.post(roadTick)
        main.post(driveTick)
        if (activeTrip!=null && plannedTrip && driveSpeech==null) driveSpeech=DriveSpeech(this)
        if (pendingTrip != null && walkingSummary==null) main.post { if (!isDestroyed && foreground) reviewTrip(automatic=true) }
    }
    override fun onResume() { super.onResume(); mapView.onResume(); applyAppearance();appUpdates.startup();main.postDelayed({ maybeOfferShedSetup() },900) }
    override fun onPause() { mapView.onPause(); super.onPause() }
    override fun onStop() {
        shedSetupOffer?.dismiss();shedSetupOffer=null
        appUpdates.pause()
        friendsScreen?.dismiss();friendsScreen=null;profileScreen?.pauseRingMedia()
        liveGuide?.pause();driveSpeech?.close();driveSpeech=null;drivingFix=null
        main.removeCallbacks(driveTick)
        activeTrip?.pause(android.os.SystemClock.elapsedRealtime()); checkpointTrip()
        foreground = false
        main.removeCallbacks(roadTick)
        roadBanner.visibility = View.GONE
        alertTone?.release(); alertTone = null
        replay?.dismiss()
        refreshDrivingUi()
        try { locations.removeUpdates(this) } catch (_: SecurityException) { }
        mapView.onStop()
        super.onStop()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("deferred_summary_id",deferredSummaryId)
        outState.putString("stats_picker_trip",statsPickerTrip);outState.putBoolean("stats_picker_cover",statsPickerCover)
        outState.putInt("personal_picker_kind",personalPickerKind);outState.putString("personal_picker_car",personalPickerCar)
        super.onSaveInstanceState(outState);mapView.onSaveInstanceState(outState)
    }
    override fun onLowMemory() { super.onLowMemory(); mapView.onLowMemory() }
    override fun onDestroy() {
        shedSetupOffer?.dismiss()
        appUpdates.close()
        friendsScreen?.dismiss()
        driveSpeech?.close();driveSpeech=null
        settingsScreen?.dismiss()
        replay?.dismiss()
        musicScreen?.dismiss()
        musicBrowser?.dismiss()
        roadScreen?.dismiss()
        cameraDownloadDialog?.dismiss()
        summaryDialog?.dismiss();statsScreen?.dismiss();profileScreen?.dismiss();tripActionDialog?.dismiss()
        alertTone?.release(); alertTone = null
        music?.removeListener(musicListener)
        musicFuture?.let { MediaController.releaseFuture(it) }
        music = null
        worker.shutdownNow()
        musicWorker.shutdownNow()
        roadWorker.shutdownNow()
        personalWorker.shutdownNow()
        main.removeCallbacksAndMessages(null)
        mapView.onDestroy()
        super.onDestroy()
    }
}