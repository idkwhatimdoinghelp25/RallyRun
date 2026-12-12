package com.krabz.rallyrun

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface

class Appearance(private val context: Context) {
    private val prefs get() = context.getSharedPreferences("rallyrun", Context.MODE_PRIVATE)
    val dark: Boolean get() = when (prefs.getString("appearance", "dark")) {
        "light" -> false
        "system" -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        else -> true
    }
    val background get() = Color.parseColor(if (dark) "#0e1218" else "#f6f8fc")
    val surface get() = Color.parseColor(if (dark) "#171d25" else "#e9eef6")
    val button get() = Color.parseColor(if (dark) "#272f3a" else "#dce4ef")
    val text get() = Color.parseColor(if (dark) "#eff4fa" else "#152133")
    val muted get() = Color.parseColor(if (dark) "#aab8c7" else "#526176")
    val border get() = Color.parseColor(if (dark) "#37414d" else "#bccada")
    val accent get() = Color.parseColor(prefs.getString("accent", "#c8ff4d") ?: "#c8ff4d")
    val route get() = Color.parseColor(prefs.getString("route_colour", "#784dff") ?: "#784dff")
    val accentInk get() = if (dark) accent else Color.rgb(
        (Color.red(accent) * 0.43).toInt(), (Color.green(accent) * 0.43).toInt(),
        (Color.blue(accent) * 0.43).toInt())
    val accentText get(): Int {
        val brightness = Color.red(accent) * 0.299 + Color.green(accent) * 0.587 + Color.blue(accent) * 0.114
        return if (brightness > 150) Color.rgb(14, 18, 24) else Color.WHITE
    }
    fun font(bold: Boolean = false): Typeface = Typeface.create(
        prefs.getString("font", "sans-serif"), if (bold) Typeface.BOLD else Typeface.NORMAL)
}