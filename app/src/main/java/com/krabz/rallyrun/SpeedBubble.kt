package com.krabz.rallyrun

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/** In-app map widget, not an overlay permission or a speed-limit/compliance indicator. */
class SpeedBubble(private val host: Activity): TextView(host) {
    private val prefs get()=host.getSharedPreferences("rallyrun",Activity.MODE_PRIVATE)
    private fun dp(n: Int)=(n*resources.displayMetrics.density).toInt()
    init { gravity=Gravity.CENTER;importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES }
    fun refresh(fix: TripFix?, now: Long, driving: Boolean, foreground: Boolean, replaying: Boolean) {
        val mode=prefs.getString("speed_bubble","trips")
        visibility=if (foreground && !replaying && mode!="off" && (driving || mode=="always")) View.VISIBLE else View.GONE
        val look=Appearance(host)
        fun colour(key: String,fallback: Int): Int = try {
            if (prefs.getString("speed_palette","theme")!="custom") fallback
            else prefs.getString(key,null)?.let { Color.parseColor(it) } ?: fallback
        } catch (_: IllegalArgumentException) { fallback }
        val imperial=prefs.getBoolean("imperial",false)
        val value=DrivingGps.display(DrivingGps.speed(fix,now),imperial)
        val unit=if (imperial) "mph" else "km/h"
        text="$value\n$unit"
        contentDescription="GPS speed: ${if (value=="—") "unavailable" else "$value $unit"}. Estimate, not a speed limit."
        setTextColor(colour("speed_text",look.text))
        typeface=Typeface.create(prefs.getString("speed_font",prefs.getString("font","sans-serif")),Typeface.BOLD)
        val size=when(prefs.getString("speed_size","medium")) { "small" -> 72;"large" -> 104;else -> 88 }
        textSize=when(size) { 72 -> 19f;104 -> 27f;else -> 23f }
        background=GradientDrawable().apply {
            setColor(colour("speed_background",look.surface))
            cornerRadius=dp(if (prefs.getString("speed_shape","round")=="round") size/2 else 18).toFloat()
            setStroke(dp(2),colour("speed_border",look.accent))
        }
        val gravity=Gravity.CENTER_VERTICAL or if (prefs.getString("speed_side","right")=="left") Gravity.LEFT else Gravity.RIGHT
        val old=layoutParams as? FrameLayout.LayoutParams
        if (old==null || old.width!=dp(size) || old.gravity!=gravity) {
            layoutParams=FrameLayout.LayoutParams(dp(size),dp(size),gravity).apply { setMargins(dp(14),0,dp(14),0) }
        }
    }
}