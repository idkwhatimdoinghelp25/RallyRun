package com.krabz.rallyrun

import android.content.Context
import org.json.JSONObject

/** Separate runtime prevents an Activity lifecycle callback overwriting a background walk. */
class WalkingStore(context: Context) {
    private val prefs=context.getSharedPreferences("rallyrun_walk",Context.MODE_PRIVATE)
    fun read(): TripSummary?=prefs.getString("active",null)?.let { TripCodec.decode(JSONObject(it)).also { t -> require(t.activity=="walk") } }
    fun write(trip: TripSummary?) {
        require(trip==null || trip.activity=="walk")
        val before=prefs.getString("active",null)
        val encoded=trip?.let { TripCodec.encode(it).toString() }
        if(!prefs.edit().putString("active",encoded).commit()) {
            prefs.edit().putString("active",before).commit()
            error("Couldn't save walking progress. Existing checkpoint kept; retry before closing.")
        }
        check(prefs.getString("active",null)==encoded) { "Could not verify walking checkpoint." }
    }
}

/** Sensor values are boot-wide counters: count only positive deltas AFTER our first sample. */
class WalkingSteps(initial: Int?=null) {
    var total: Int?=initial;private set
    private var previous: Long?=null
    fun sample(value: Float) {
        if(!value.isFinite() || value<0) return
        val current=value.toLong();val prior=previous;previous=current
        if(total==null) total=0
        if(prior!=null && current-prior in 0L..100_000L) total=((total ?: 0).toLong()+(current-prior)).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

object WalkingHandoff {
    fun finish(state: TripState, walk: TripSummary): TripState {
        require(walk.activity=="walk")
        require(state.active==null && (state.pending==null || state.pending.id==walk.id)) { "Review the existing trip first. Your walk was kept." }
        if(state.pending!=null || state.saved.any { it.id==walk.id }) return state
        return state.copy(pending=walk)
    }
}