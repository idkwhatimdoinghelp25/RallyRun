package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*

class SettingsScreen(
    private val host: Activity,
    private val onChanged: () -> Unit,
    private val onManualStart: () -> Unit,
    private val onGpsStart: () -> Unit,
    private val onRoadAlerts: () -> Unit,
    private val onUpdates: () -> Unit,
    private val onCleanupInstallers: () -> Unit
) : Dialog(host, android.R.style.Theme_Material_NoActionBar) {
    private val prefs = host.getSharedPreferences("rallyrun", Activity.MODE_PRIVATE)
    private val look get() = Appearance(host)
    private var scroll: ScrollView? = null
    private var detailDialog: Dialog? = null
    private fun dp(n: Int) = (host.resources.displayMetrics.density * n).toInt()
    private fun shape(colour: Int, selected: Boolean = false) = GradientDrawable().apply {
        setColor(colour)
        cornerRadius = dp(16).toFloat()
        if (selected) setStroke(dp(2), look.accent) else setStroke(dp(1), look.border)
    }
    private fun text(value: String, size: Float, muted: Boolean = false) = TextView(host).apply {
        text = value
        textSize = size
        typeface = look.font(size >= 20)
        setTextColor(if (muted) look.muted else look.text)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        render()
    }

    private fun set(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
        onChanged()
        render()
    }

    private fun render() {
        val y = scroll?.scrollY ?: 0
        window?.statusBarColor = look.background
        window?.navigationBarColor = look.background
        window?.decorView?.systemUiVisibility = if (!look.dark) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0) else 0
        val root = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            background = look.backdrop()
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
        val heading = LinearLayout(host).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        heading.addView(text("‹  Back", 16f).apply {
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(look.text)
            setOnClickListener { dismiss() }
        }, LinearLayout.LayoutParams(dp(90), dp(48)))
        heading.addView(text("Your setup", 23f), LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(heading)
        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), 0, dp(20), dp(24))
        }
        fun section(title: String, description: String) {
            content.addView(text(title, 20f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
            content.addView(text(description, 13f, true), LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(5); bottomMargin = dp(12)
            })
        }
        fun choices(key: String, default: String, options: List<Pair<String, String>>) {
            val row = LinearLayout(host)
            options.forEachIndexed { index, (name, value) ->
                val selected = prefs.getString(key, default) == value
                row.addView(text(name, 14f).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(10), dp(4), dp(10))
                    minHeight = dp(52)
                    background = shape(look.surface, selected)
                    if (selected) typeface = look.font(true)
                    setOnClickListener { set(key, value) }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (index < options.lastIndex) rightMargin = dp(8)
                })
            }
            content.addView(row)
        }
        fun swatches(key: String, default: String) {
        val colours = listOf("Lime" to "#c8ff4d", "Ice" to "#59dfff", "Coral" to "#ff866f", "Violet" to "#784dff", "Rose" to "#ff79c6")
            val row = LinearLayout(host)
            colours.forEachIndexed { index, (name, value) ->
                val column = LinearLayout(host).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                }
                val selected = prefs.getString(key, default).equals(value, true)
                column.addView(text(if (selected) "✓" else "", 22f).apply {
                    gravity = Gravity.CENTER
                    setTextColor(if (value == "#784dff") Color.WHITE else Color.rgb(14, 18, 24))
                    background = shape(Color.parseColor(value))
                    contentDescription = "$name${if (selected) ", selected" else ""}"
                    setOnClickListener { set(key, value) }
                }, LinearLayout.LayoutParams(dp(46), dp(46)))
                column.addView(text(name, 11f, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(6), 0, 0)
                })
                row.addView(column, LinearLayout.LayoutParams(0, -2, 1f))
            }
            content.addView(row)
            val extra = LinearLayout(host)
            listOf("Gold" to "#ffca28", "Mint" to "#38efac", "Red" to "#ff344f", "Blue" to "#367dff", "White" to "#f5f7ff").forEach { (name, value) ->
                extra.addView(text(name, 12f).apply {
                    gravity = Gravity.CENTER; setTextColor(Color.rgb(14, 18, 24))
                    minHeight = dp(48); background = shape(Color.parseColor(value), prefs.getString(key, default).equals(value, true))
                    setOnClickListener { set(key, value) }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(2), dp(8), dp(2), dp(8)) })
            }
            content.addView(extra)
        }
        fun action(title: String, subtitle: String, callback: () -> Unit) {
            val card = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = shape(look.surface)
                setOnClickListener { callback() }
                isFocusable = true
            }
            card.addView(text(title, 16f))
            card.addView(text(subtitle, 12f, true).apply { setPadding(0, dp(4), 0, 0) })
            content.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        section("Camera notes", "Personal/imported points, not a live police feed or radar detector.")
        action("Camera notes & nearby warnings", "Import camera GeoJSON, save map pins, enable foreground warnings.") { onRoadAlerts() }
        section("Appearance", "Choose a look. Your changes are saved automatically.")
        choices("appearance", "dark", listOf("System" to "system", "Dark" to "dark", "Light" to "light"))
        section("Dashboard style", "Static gradients, waves, carbon fibres, brushed metal, instrument grids or angular prisms. No moving effects while driving.")
        choices("skin", "solid", listOf("Solid" to "solid", "Two-tone" to "two", "Wave" to "wave"))
        choices("skin", "solid", listOf("Carbon" to "carbon", "Brushed" to "brushed"))
        choices("skin", "solid", listOf("Grid" to "grid", "Prism" to "prism"))
        fun preset(p: DashboardPreset) {
            val selected=prefs.getString("skin","solid")==p.skin &&
                prefs.getString("primary","").equals(p.primary,true) &&
                prefs.getString("secondary","").equals(p.secondary,true) &&
                prefs.getString("accent","").equals(p.accent,true)
            val card=LinearLayout(host).apply {
                orientation=LinearLayout.VERTICAL;setPadding(dp(14),dp(12),dp(14),dp(12))
                background=shape(look.surface,selected);isFocusable=true
                contentDescription="${p.title}${if (selected) ", selected" else ""}. Apply dashboard colours and accent."
                setOnClickListener {
                    prefs.edit().putString("primary",p.primary).putString("secondary",p.secondary)
                        .putString("accent",p.accent).putString("skin",p.skin).apply()
                    onChanged();render()
                }
            }
            card.addView(text("${if (selected) "✓  " else ""}${p.title}",16f))
            card.addView(LinearLayout(host).apply {
                for (hex in listOf(p.primary,p.secondary,p.accent)) addView(View(host).apply {
                    background=shape(Color.parseColor(hex))
                },LinearLayout.LayoutParams(0,dp(20),1f).apply { setMargins(dp(2),dp(8),dp(2),0) })
            })
            content.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        }
        DashboardPresets.classic.forEach { preset(it) }
        section("More wave moods", "Eight more static, console-inspired palettes. Tap a card to apply; your font, route colour and other settings stay yours.")
        DashboardPresets.extraWaves.forEach { preset(it) }
        section("Textures & geometry", "Eight non-wave looks across four new static styles. Use your own primary, secondary and accent colours with any style. These are UI textures, not automotive paint finishes.")
        DashboardPresets.textures.forEach { preset(it) }
        fun custom(title: String, key: String, current: Int) {
            action(title, "Colour board · RGB sliders · exact hex code") {
                detailDialog = ColourEditor(host, title, current) { value ->
                    val editor = prefs.edit().putString(key, value)
                    if (key.startsWith("speed_")) editor.putString("speed_palette","custom")
                    if (key == "primary" || key == "secondary") {
                        if (prefs.getString("skin", "solid") == "solid") editor.putString("skin", "two")
                    }
                    editor.apply(); onChanged(); render()
                }.also { it.show() }
            }
        }
        custom("Primary dashboard colour", "primary", look.background)
        custom("Secondary dashboard colour", "secondary", look.secondary)
        section("Accent colour", "Buttons, highlights and selected controls.")
        swatches("accent", "#c8ff4d")
        custom("Custom accent / hex", "accent", look.accent)
        section("Route colour", "Make the route stand out your way.")
        swatches("route_colour", "#784dff")
        custom("Custom route / hex", "route_colour", look.route)
        section("GPS speed bubble", "Live GPS estimate on the map—not a speed limit or a calibrated speedometer. Unavailable/stale speed shows —, not zero. Configure while parked.")
        choices("speed_bubble","trips",listOf("Off" to "off","During trips" to "trips","Always on map" to "always"))
        choices("speed_side","right",listOf("Left" to "left","Right" to "right"))
        choices("speed_size","medium",listOf("Small" to "small","Medium" to "medium","Large" to "large"))
        choices("speed_shape","round",listOf("Round" to "round","Soft square" to "square"))
        choices("speed_font","sans-serif",listOf("Clean" to "sans-serif","Condensed" to "sans-serif-condensed","Mono" to "monospace"))
        choices("speed_palette","theme",listOf("Follow app colours" to "theme","Custom colours" to "custom"))
        fun bubbleColour(key: String,fallback: Int): Int=try { prefs.getString(key,null)?.let { Color.parseColor(it) } ?: fallback } catch (_: IllegalArgumentException) { fallback }
        custom("Speed bubble background / hex","speed_background",bubbleColour("speed_background",look.surface))
        custom("Speed bubble text / hex","speed_text",bubbleColour("speed_text",look.text))
        custom("Speed bubble border / hex","speed_border",bubbleColour("speed_border",look.accent))
        section("Font", "Built-in fonts. No downloads or accounts.")
        choices("font", "sans-serif", listOf("Clean" to "sans-serif", "Condensed" to "sans-serif-condensed", "Mono" to "monospace"))
        section("Distance", "Used in route summaries and replay cues.")
        val units = LinearLayout(host)
        listOf("Kilometres" to false, "Miles" to true).forEach { (title, imperial) ->
            units.addView(text(title, 15f).apply {
                gravity = Gravity.CENTER
                minHeight = dp(52)
                background = shape(look.surface, prefs.getBoolean("imperial", false) == imperial)
                setOnClickListener {
                    prefs.edit().putBoolean("imperial", imperial).apply()
                    onChanged(); render()
                }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        }
        content.addView(units)
        section("Bend detail", "Detailed includes gentler curves. Map shape is approximate, not a road survey or speed rating.")
        choices("bend_detail", "detailed", listOf("Balanced" to "balanced", "Detailed" to "detailed"))
        section("Replay audio", "Optional spoken bend and route instructions during simulation only. Music is ducked while speech plays.")
        val voice = Switch(host).apply {
            text = "Speak replay cues"
            textSize = 16f
            typeface = look.font()
            setTextColor(look.text)
            minHeight = dp(52)
            isChecked = prefs.getBoolean("replay_voice", false)
            setOnCheckedChangeListener { _, checked -> prefs.edit().putBoolean("replay_voice", checked).apply() }
        }
        content.addView(voice)
        section("Planned-trip callouts", "Experimental foreground GPS matching. Pauses off-route or on uncertain GPS. No automatic rerouting, grades, hazards or safe-speed advice. Just drive never has route callouts.")
        content.addView(Switch(host).apply {
            text="Speak live planned-trip cues";setTextColor(look.text);minHeight=dp(52)
            isChecked=prefs.getBoolean("live_voice",true)
            setOnCheckedChangeListener { _,checked -> prefs.edit().putBoolean("live_voice",checked).apply();onChanged() }
        })
        action("Co-driver personality, accent & voice", "Four script personalities; filter installed accents, audition speakers, set rate/pitch. Used by planned trips and replay.") {
            detailDialog = VoiceScreen(host).also { it.show() }
        }
        section("Callout language", "Rally-style wording: Easy left, into right bend. No invented 1–6 grades, hazards or speed advice.")
        choices("cue_style", "rally", listOf("Plain" to "plain", "Rally" to "rally"))
        section("Start location", "Your current location is used by default.")
        action("Use my location", "Request permission or return to your GPS start.") { dismiss(); onGpsStart() }
        action("Set a manual start", "Use the centre of the map instead of GPS.") { dismiss(); onManualStart() }
        val version=host.packageManager.getPackageInfo(host.packageName,0).versionName
        section("App updates", "Checks this project's public GitHub debug releases at startup. Only published, newer package/signer-compatible builds are offered; CI artifacts and main releases are separate. GitHub sees your IP and request metadata, not your profile, trips or account tokens. No silent installs.")
        val updatePrefs=host.getSharedPreferences("rallyrun_updates",Activity.MODE_PRIVATE)
        content.addView(Switch(host).apply {
            text="Check for updates automatically";setTextColor(look.text);minHeight=dp(52)
            isChecked=updatePrefs.getBoolean("automatic",true)
            setOnCheckedChangeListener { _,checked -> updatePrefs.edit().putBoolean("automatic",checked).apply() }
        })
        action("Check for updates now", "Current version: $version · configure/install updates while parked") { dismiss();onUpdates() }
        content.addView(Switch(host).apply {
            text="Remove older managed APKs after updates";setTextColor(look.text);minHeight=dp(52)
            isChecked=updatePrefs.getBoolean("cleanup_managed",true)
            setOnCheckedChangeListener { _,checked -> updatePrefs.edit().putBoolean("cleanup_managed",checked).apply() }
        })
        action("Clean old APK downloads", "For previous browser downloads: select APKs, review the verified older RallyRun Next installers, then confirm deletion. Current/newer and unrelated files stay.") {
            dismiss();onCleanupInstallers()
        }
        content.addView(text("RallyRun Next · $version\nOptional My Ring accounts. No paid themes. No subscriptions.", 12f, true).apply {
            setPadding(0, dp(24), 0, dp(10))
        })
        scroll = ScrollView(host).apply { addView(content); isFillViewport = true }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        window?.setLayout(-1, -1)
        root.requestApplyInsets()
        scroll?.post { scroll?.scrollTo(0, y) }
    }
    override fun dismiss() { detailDialog?.dismiss(); detailDialog = null; super.dismiss() }
}