package com.krabz.rallyrun

import android.app.Activity
import android.app.AlertDialog
import android.app.Dialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import java.util.Locale

class RoadAlertsScreen(private val host: Activity, private val latitude: Double?, private val longitude: Double?,
    private val onChanged: () -> Unit, private val importFile: () -> Unit,
    private val snapshot: () -> CameraSnapshot?, private val downloadStatus: () -> String,
    private val download: () -> Unit,
    private val onView: (RoadAlert) -> Unit) : Dialog(host,android.R.style.Theme_Material_NoActionBar) {
    private val look = Appearance(host)
    private val prefs = host.getSharedPreferences("rallyrun",Activity.MODE_PRIVATE)
    private val store = RoadAlertStore(host)
    private var child: Dialog? = null
    private fun dp(n: Int) = (host.resources.displayMetrics.density*n).toInt()
    private fun text(value: String, size: Float = 13f) = TextView(host).apply {
        text = value; textSize = size; setTextColor(look.text); typeface = look.font(size >= 20)
        setPadding(0,dp(6),0,dp(6))
    }
    private fun button(value: String, action: () -> Unit) = Button(host).apply {
        text = value; isAllCaps = false; textSize = 13f; setTextColor(look.accentText)
        backgroundTintList = ColorStateList.valueOf(look.accent); setOnClickListener { action() }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        refresh()
    }
    fun refresh() {
        val screen = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(look.background)
            isFocusableInTouchMode = true
            setOnApplyWindowInsetsListener { view,insets ->
                view.setPadding(dp(18)+insets.systemWindowInsetLeft,dp(10)+insets.systemWindowInsetTop,
                    dp(18)+insets.systemWindowInsetRight,dp(10)+insets.systemWindowInsetBottom); insets
            }
        }
        val root = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
        val header = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(text("Camera notes",23f),LinearLayout.LayoutParams(0,-2,1f))
        header.addView(button("Back") { dismiss() },LinearLayout.LayoutParams(dp(72),dp(48)))
        screen.addView(header)
        root.addView(text("Personal notes + optional OSM fixed-camera download. Not a live police feed or radar/laser detector. Coverage can be incomplete. No points does NOT mean a clear road.").apply { setTextColor(look.muted) })
        root.addView(button("Australia · download / refresh") { download() },LinearLayout.LayoutParams(-1,dp(50)))
        val cached = snapshot()
        val age = cached?.let { ((System.currentTimeMillis()-it.downloadedAt).coerceAtLeast(0)/(24*60*60*1000L)) }
        val date = cached?.let { java.text.SimpleDateFormat("d MMM yyyy, HH:mm",Locale.getDefault()).format(java.util.Date(it.downloadedAt)) }
        root.addView(text(if (cached == null) "No Australian OSM camera cache installed. Source was unavailable during development."
            else "${cached.points.size} mapped camera nodes · downloaded $date\nOSM database timestamp: ${cached.osmTimestamp}${if (age!! >= 30) "\nCache is $age days old. Refresh when convenient." else ""}",12f).apply { setTextColor(look.muted) })
        root.addView(text(downloadStatus(),12f).apply { setTextColor(look.muted) })
        root.addView(button("© OpenStreetMap contributors · ODbL") {
            try { host.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(AustraliaCameras.COPYRIGHT_URL))) }
            catch (_: android.content.ActivityNotFoundException) { Toast.makeText(host,AustraliaCameras.COPYRIGHT_URL,Toast.LENGTH_LONG).show() }
        },LinearLayout.LayoutParams(-1,dp(44)))
        fun toggle(label: String,key: String) {
            root.addView(CheckBox(host).apply {
                text = label; textSize = 14f; setTextColor(look.text)
                buttonTintList = ColorStateList.valueOf(look.accent)
                isChecked = prefs.getBoolean(key,false)
                setOnCheckedChangeListener { _,enabled -> prefs.edit().putBoolean(key,enabled).apply(); onChanged() }
            })
        }
        toggle("Nearby warnings · 500 m · app open only","road_alerts_enabled")
        toggle("Short chime with a nearby warning","road_alerts_chime")
        val label = EditText(host).apply {
            hint = "Optional label"; isSingleLine = true; setTextColor(look.text); setHintTextColor(look.muted)
            filters = arrayOf(android.text.InputFilter.LengthFilter(80))
        }
        root.addView(label,LinearLayout.LayoutParams(-1,dp(48)))
        root.addView(text(if (latitude != null && longitude != null)
            String.format(Locale.ROOT,"Save at selected map point: %.5f, %.5f",latitude,longitude)
            else "Long-press the map to select a point first.",12f))
        fun save(temporary: Boolean) {
            if (latitude == null || longitude == null) return
            try {
                store.add(latitude,longitude,label.text.toString().trim(),temporary)
                onChanged(); refresh()
                Toast.makeText(host,if (temporary) "Personal check note saved · expires in 2 hours" else "Camera note saved on this device",Toast.LENGTH_LONG).show()
            } catch (e: IllegalArgumentException) { Toast.makeText(host,e.message,Toast.LENGTH_LONG).show() }
        }
        val add = LinearLayout(host)
        add.addView(button("Save camera") { save(false) }.apply { isEnabled = latitude != null },LinearLayout.LayoutParams(0,dp(52),1f))
        add.addView(button("Save check · 2 h") { save(true) }.apply { isEnabled = latitude != null },LinearLayout.LayoutParams(0,dp(52),1f))
        root.addView(add)
        val files = LinearLayout(host)
        files.addView(button("Import cameras") { importFile() },LinearLayout.LayoutParams(0,dp(48),1f))
        files.addView(button("Format / help") {
            child = AlertDialog.Builder(host).setTitle("Camera-file import")
                .setMessage("While parked, choose a GeoJSON FeatureCollection (max 2 MB / 2,000 camera points). Coordinates are [longitude, latitude]. Each Point needs an explicit camera tag: properties.alert_type = camera, speed_camera or red_light_camera; OSM highway = speed_camera; or enforcement = maxspeed / traffic_signals.\n\nNo source is downloaded automatically. Imports are labelled unverified and don't prove a camera is active. Check licensing and freshness with your source. Re-importing the same coordinates skips duplicates.\n\nNearby means straight-line distance, not route-matched or ahead. Parallel/opposite roads may alert. Requires a fresh GPS fix accurate to 75 m or better; no warnings while the app is backgrounded or during replay. Amber map dots = cameras; blue = temporary check notes. Follow local laws on warning devices.")
                .setPositiveButton("Got it",null).show()
        },LinearLayout.LayoutParams(0,dp(48),1f))
        root.addView(files)
        val now = System.currentTimeMillis()
        val personal = store.all()
        val notes = (personal + cached?.points.orEmpty()).sortedBy { !it.active(now) }
        root.addView(text("${personal.size} personal/imported · ${cached?.points?.size ?: 0} downloaded · tap a point for details",12f))
        screen.addView(ScrollView(host).apply { addView(root) },LinearLayout.LayoutParams(-1,0,1.2f))
        val list = ListView(host)
        list.adapter = object : ArrayAdapter<RoadAlert>(host,android.R.layout.simple_list_item_1,notes) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val note = getItem(position)!!
                return ((convertView as? TextView) ?: text("")).apply {
                    text = "${note.label}\n${note.source} · ${if (!note.active(now)) "expired" else if (note.expiresAt > 0) "${((note.expiresAt-now)/60_000).coerceAtLeast(1)} min left" else "camera"}"
                    textSize = 14f; setTextColor(if (note.active(now)) look.text else look.muted)
                    setPadding(dp(8),dp(12),dp(8),dp(12))
                }
            }
        }
        list.setOnItemClickListener { _,_,position,_ ->
            val note = notes[position]
            val builder = AlertDialog.Builder(host).setTitle(note.label)
                .setMessage("${note.latitude}, ${note.longitude}\n${note.source}\nThis is a note, not confirmation of current enforcement.")
                .setPositiveButton("View on map") { _,_ -> dismiss(); onView(note) }
                .setNegativeButton("Cancel",null)
            if (!note.id.startsWith("osm:node:")) builder.setNeutralButton("Remove…") { _,_ ->
                    child = AlertDialog.Builder(host).setTitle("Remove this note?").setMessage("Remove ‘${note.label}’ from this device? This cannot be undone here.")
                        .setNegativeButton("Cancel",null).setPositiveButton("Remove") { _,_ -> store.remove(note.id); onChanged(); refresh() }.show()
                }
            child = builder.show()
        }
        val frame = FrameLayout(host)
        val empty = text("No camera data loaded. Download Australia, add a personal pin or import a file while parked. An unavailable source is not camera coverage.",15f).apply { gravity = Gravity.CENTER }
        frame.addView(list,FrameLayout.LayoutParams(-1,-1)); frame.addView(empty,FrameLayout.LayoutParams(-1,-1)); list.emptyView = empty
        screen.addView(frame,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(screen); window?.setLayout(-1,-1); screen.requestFocus(); screen.requestApplyInsets()
    }
    override fun dismiss() { child?.dismiss(); super.dismiss() }
}