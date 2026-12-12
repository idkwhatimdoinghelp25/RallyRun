package com.krabz.rallyrun

import android.content.Context
import org.json.JSONObject
import org.json.JSONArray

data class TripState(val active: TripSummary?, val pending: TripSummary?, val saved: List<TripSummary>)

/** One local atomic preference update per transition; no uploaded route or coordinates. */
class TripStore(context: Context) {
    private val prefs = context.getSharedPreferences("rallyrun",Context.MODE_PRIVATE)
    fun read(): TripState {
        val root = JSONObject(prefs.getString("trip_stats_state","{}") ?: "{}")
        val active = root.optJSONObject("active")?.let { TripCodec.decode(it) }
        val pending = root.optJSONObject("pending")?.let { TripCodec.decode(it) }
        require(active == null || pending == null) { "Trip state needs recovery; existing data was left untouched." }
        return TripState(active,pending,TripCodec.decodeList(root.optJSONArray("saved")?.toString() ?: "[]"))
    }
    private fun write(active: TripSummary?, pending: TripSummary?, saved: List<TripSummary>) {
        val root = JSONObject().put("active",active?.let { TripCodec.encode(it) } ?: JSONObject.NULL)
            .put("pending",pending?.let { TripCodec.encode(it) } ?: JSONObject.NULL)
            .put("saved",JSONArray(TripCodec.encodeList(saved)))
        check(prefs.edit().putString("trip_stats_state",root.toString()).commit()) { "Couldn't save trip data. Please retry; don't close the summary." }
    }
    fun checkpoint(trip: TripSummary) { val s = read(); require(s.pending == null); write(trip,null,s.saved) }
    fun finish(trip: TripSummary) { val s = read(); write(null,trip,s.saved) }
    fun savePending() {
        val s = read(); val trip = s.pending ?: return
        require(s.saved.size < 1000 || s.saved.any { it.id == trip.id }) { "Stats is full (1,000 trips). Your pending trip was kept; no saved trips were removed." }
        write(null,null,if (s.saved.any { it.id == trip.id }) s.saved else s.saved+trip)
    }
    /** Only called after the user explicitly chooses Don't save for the pending trip. */
    fun discardPending() { val s = read(); write(s.active,null,s.saved) }
}