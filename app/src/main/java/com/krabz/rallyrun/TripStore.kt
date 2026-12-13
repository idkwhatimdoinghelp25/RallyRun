package com.krabz.rallyrun

import android.content.Context
import org.json.JSONObject
import org.json.JSONArray

data class TripState(val active: TripSummary?, val pending: TripSummary?, val saved: List<TripSummary>)

/** One local atomic preference update per transition; no uploaded route or coordinates. */
class TripStore(context: Context) {
    private val prefs = context.getSharedPreferences("rallyrun",Context.MODE_PRIVATE)
    private fun history() = JSONObject(prefs.getString("trip_stats_state","{}") ?: "{}")
    private fun runtime(): Pair<TripSummary?,TripSummary?> {
        val root = prefs.getString("trip_runtime_state",null)?.let { JSONObject(it) } ?: history()
        for (key in listOf("active","pending")) require(!root.has(key) || root.isNull(key) || root.optJSONObject(key) != null)
        val active = root.optJSONObject("active")?.let { TripCodec.decode(it) }
        val pending = root.optJSONObject("pending")?.let { TripCodec.decode(it) }
        require(active == null || pending == null) { "Trip state needs recovery; existing data was left untouched." }
        return active to pending
    }
    fun read(): TripState {
        val root=history();require(!root.has("saved") || root.optJSONArray("saved") != null)
        val (active,pending)=runtime()
        return TripState(active,pending,TripCodec.decodeList(root.optJSONArray("saved")?.toString() ?: "[]"))
    }
    fun pendingSummary(): TripSummary?=runtime().second
    private fun write(active: TripSummary?, pending: TripSummary?, saved: List<TripSummary>? = null) {
        val root = JSONObject().put("active",active?.let { TripCodec.encode(it) } ?: JSONObject.NULL)
            .put("pending",pending?.let { TripCodec.encode(it) } ?: JSONObject.NULL)
        val priorRuntime=prefs.getString("trip_runtime_state",null)
        val edit=prefs.edit().putString("trip_runtime_state",root.toString())
        val historyChanged=saved != null || priorRuntime == null
        val priorHistory=if (historyChanged) prefs.getString("trip_stats_state","{}") ?: "{}" else null
        if (historyChanged) {
            // Migrate old drafts atomically. Checkpoints avoid re-parsing saved notes/media.
            val old=JSONObject(priorHistory!!)
            require(!old.has("saved") || old.optJSONArray("saved") != null)
            val entries=if (saved != null) JSONArray(TripCodec.encodeList(saved)) else old.optJSONArray("saved") ?: JSONArray()
            edit.putString("trip_stats_state",JSONObject().put("saved",entries).toString())
        }
        if (!edit.commit()) {
            // SharedPreferences changes memory even when disk commit fails. Restore the prior view too.
            val rollback=prefs.edit().putString("trip_runtime_state",priorRuntime)
            if (historyChanged) rollback.putString("trip_stats_state",priorHistory)
            rollback.commit()
            error("Couldn't save trip data. Please retry; don't close the summary.")
        }
    }
    fun checkpoint(trip: TripSummary) { val (_,pending)=runtime();require(pending == null);write(trip,null) }
    fun finish(trip: TripSummary) { val (_,pending)=runtime();require(pending == null || pending.id==trip.id);write(null,trip) }
    /** Two-phase walk handoff: never replace a drive or an unrelated pending summary. */
    fun finishWalk(trip: TripSummary) {
        require(trip.activity=="walk")
        val state=read()
        val changed=WalkingHandoff.finish(state,trip)
        if(changed!=state) write(changed.active,changed.pending)
        val confirmed=read()
        check(confirmed.pending?.id==trip.id || confirmed.saved.any { it.id==trip.id }) { "Could not verify walk handoff; walking checkpoint kept." }
    }
    fun pendingCar(id: String, car: String): TripSummary {
        val (active,pending)=runtime();val trip=pending ?: error("No pending trip.")
        require(trip.id == id)
        val changed = TripEdits.apply(trip,car=car,carAsked=true)
        write(active,changed);return changed
    }
    fun updateSaved(id: String, change: (TripSummary) -> TripSummary): TripSummary {
        val s = read(); val old = s.saved.firstOrNull { it.id == id } ?: error("Saved drive not found.")
        val edited = change(old)
        // Edits can change presentation, never the recorded measurements, identity or date.
        val changed = TripEdits.apply(old,edited.title,edited.car,edited.coverUri,edited.notes,edited.memories,edited.carAsked)
        write(s.active,s.pending,s.saved.map { if (it.id == id) changed else it });return changed
    }
    /** Only after explicit confirmation; preserves active/pending trips and original media. */
    fun removeSaved(id: String) {
        val changed=CollectionActions.removeTrip(read(),id)
        write(changed.active,changed.pending,changed.saved)
        check(read().saved.none { it.id==id }) { "Could not verify drive deletion. Refresh and retry." }
    }
    fun savePending() {
        val s = read(); val trip = s.pending ?: return
        require(s.saved.size < 1000 || s.saved.any { it.id == trip.id }) { "Stats is full (1,000 trips). Your pending trip was kept; no saved trips were removed." }
        write(null,null,if (s.saved.any { it.id == trip.id }) s.saved else s.saved+trip)
    }
    /** Only called after the user explicitly chooses Don't save for the pending trip. */
    fun discardPending() { val (active,_)=runtime();write(active,null) }
}