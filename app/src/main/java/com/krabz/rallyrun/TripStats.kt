package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

data class TripSummary(val id: String, val title: String, val startedAt: Long,
    val metres: Double = 0.0, val durationMs: Long = 0, val peakMps: Double? = null,
    val fixes: Int = 0, val rejected: Int = 0, val gaps: Int = 0, val pauses: Int = 0) {
    val averageMps: Double? get() = if (fixes >= 2 && durationMs > 0) metres/(durationMs/1000.0) else null
}
data class TripFix(val lat: Double, val lon: Double, val timeMs: Long, val accuracy: Double,
    val speedMps: Double? = null, val speedAccuracy: Double? = null)

/** Foreground-only estimates. No route geometry, network locations, replay or safety judgment. */
class TripRecorder(private var totals: TripSummary) {
    private var runningSince: Long? = null
    private var anchor: TripFix? = null
    private var previousSpeed: Pair<Long,Double>? = null
    private var lastFixTime: Long? = null
    val running get() = runningSince != null
    fun resume(now: Long) { if (!running) { runningSince = now; anchor = null; previousSpeed = null; lastFixTime = null } }
    fun summary(now: Long): TripSummary = totals.copy(durationMs = totals.durationMs +
        (runningSince?.let { (now-it).coerceAtLeast(0) } ?: 0))
    fun pause(now: Long) {
        if (!running) return
        totals = summary(now).copy(pauses=totals.pauses+1)
        runningSince = null; anchor = null; previousSpeed = null
    }
    fun add(fix: TripFix, now: Long): Boolean {
        val since = runningSince ?: return false
        if (fix.timeMs < since || now-fix.timeMs !in 0..10_000 || !RoadAlerts.validPoint(fix.lat,fix.lon) ||
            !fix.accuracy.isFinite() || fix.accuracy !in 0.0..25.0) {
            totals = totals.copy(rejected=totals.rejected+1); previousSpeed = null; return false
        }
        val old = anchor
        if (lastFixTime != null && fix.timeMs <= lastFixTime!!) return false
        val gap = lastFixTime?.let { fix.timeMs-it > 15_000 } ?: false
        var added = 0.0
        if (old != null) {
            val dt = (fix.timeMs-old.timeMs)/1000.0
            val distance = RouteMath.distanceMetres(old.lat,old.lon,fix.lat,fix.lon)
            if (gap) {
                totals = totals.copy(gaps=totals.gaps+1); previousSpeed = null
            } else {
                // Reject implausible jumps; a subsequent valid fix can reconnect to the old anchor.
                if (distance/dt > 100.0) {
                    totals = totals.copy(rejected=totals.rejected+1); previousSpeed = null; return false
                }
                // Avoid accumulating stationary GPS drift. Sub-threshold fixes retain the anchor.
                if (distance >= max(5.0,max(old.accuracy,fix.accuracy))) added = distance
            }
        }
        lastFixTime = fix.timeMs
        if (old == null || gap || added > 0) anchor = fix
        val speed = fix.speedMps?.takeIf { it.isFinite() && it in 0.0..100.0 &&
            (fix.speedAccuracy == null || (fix.speedAccuracy.isFinite() && fix.speedAccuracy in 0.0..3.0)) }
        if (speed != null) {
            val previous = previousSpeed
            if (previous != null && fix.timeMs > previous.first && fix.timeMs-previous.first <= 10_000) {
                // Two consecutive fixes must support a peak; a single speed spike cannot win.
                val confirmed = min(speed,previous.second)
                totals = totals.copy(peakMps=max(totals.peakMps ?: 0.0,confirmed))
            }
            previousSpeed = fix.timeMs to speed
        } else previousSpeed = null
        totals = totals.copy(metres=totals.metres+added,fixes=totals.fixes+1)
        return true
    }
}

object TripCodec {
    fun encode(t: TripSummary): JSONObject = JSONObject().put("id",t.id).put("title",t.title)
        .put("started",t.startedAt).put("metres",t.metres).put("duration",t.durationMs)
        .put("peak",t.peakMps ?: JSONObject.NULL).put("fixes",t.fixes).put("rejected",t.rejected)
        .put("gaps",t.gaps).put("pauses",t.pauses)
    fun decode(o: JSONObject): TripSummary {
        val metres = o.getDouble("metres"); val duration = o.getLong("duration")
        val peak = if (o.isNull("peak")) null else o.getDouble("peak")
        require(o.getString("id").isNotBlank() && metres.isFinite() && metres >= 0 && duration >= 0)
        require(peak == null || (peak.isFinite() && peak in 0.0..100.0))
        return TripSummary(o.getString("id"),o.optString("title","Trip").take(120),o.getLong("started"),
            metres,duration,peak,o.optInt("fixes").coerceAtLeast(0),o.optInt("rejected").coerceAtLeast(0),
            o.optInt("gaps").coerceAtLeast(0),o.optInt("pauses").coerceAtLeast(0))
    }
    fun encodeList(trips: List<TripSummary>) = JSONArray().apply { trips.forEach { put(encode(it)) } }.toString()
    fun decodeList(text: String): List<TripSummary> {
        val array = JSONArray(text)
        return (0 until array.length()).map { decode(array.getJSONObject(it)) }
    }
}