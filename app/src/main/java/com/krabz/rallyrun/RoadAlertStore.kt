package com.krabz.rallyrun

import android.content.Context
import java.util.UUID

class RoadAlertStore(context: Context) {
    private val prefs = context.getSharedPreferences("rallyrun",Context.MODE_PRIVATE)
    fun all(): List<RoadAlert> = try { RoadAlerts.decode(prefs.getString("road_alert_points","[]") ?: "[]") } catch (_: org.json.JSONException) { emptyList() }
    fun add(lat: Double, lon: Double, label: String, temporary: Boolean): Boolean {
        require(RoadAlerts.validPoint(lat,lon))
        val now = System.currentTimeMillis()
        return merge(listOf(RoadAlert(UUID.randomUUID().toString(),lat,lon,
            label.ifBlank { if (temporary) "Roadside check note" else "Saved camera" }.take(80),
            if (temporary) "temporary" else "camera",now,if (temporary) now+2*60*60*1000 else 0))) == 1
    }
    fun merge(incoming: List<RoadAlert>): Int {
        val existing = all()
        val ids = existing.map { it.id }.toHashSet()
        val additions = incoming.filter { ids.add(it.id) }
        require(existing.size+additions.size <= RoadAlerts.LIMIT) { "Library limit: ${RoadAlerts.LIMIT} notes. Remove unwanted notes before importing." }
        if (additions.isNotEmpty()) prefs.edit().putString("road_alert_points",RoadAlerts.encode(existing+additions)).apply()
        return additions.size
    }
    // Called only after the user confirms removal in the UI.
    fun remove(id: String) { prefs.edit().putString("road_alert_points",RoadAlerts.encode(all().filterNot { it.id == id })).apply() }
}