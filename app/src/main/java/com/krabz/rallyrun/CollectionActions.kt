package com.krabz.rallyrun

import org.json.JSONObject

/** Exact identities only: names, linked originals, other entries and runtime are untouched. */
object CollectionActions {
    fun shared(posts: List<JSONObject>, owner: String) = posts.filter {
        it.optString("owner_id")==owner && it.optBoolean("is_shared",false)
    }
    fun matching(posts: List<JSONObject>, owner: String, kind: String, sourceId: String): List<JSONObject> {
        require(kind in listOf("trip","car") && sourceId.isNotBlank() && owner.isNotBlank())
        return shared(posts,owner).filter { it.optString("kind")==kind && it.optString("source_id")==sourceId }
    }
    fun removeTrip(state: TripState, id: String): TripState {
        require(id.isNotBlank() && state.saved.any { it.id==id }) { "Saved drive not found. Refresh and try again." }
        require(state.active?.id!=id && state.pending?.id!=id) { "Finish reviewing this drive before deleting it." }
        return state.copy(saved=state.saved.filterNot { it.id==id })
    }
    fun removeCar(state: PersonalState, id: String): PersonalState {
        require(id.isNotBlank() && state.cars.any { it.id==id }) { "Car not found. Refresh and try again." }
        return state.copy(cars=state.cars.filterNot { it.id==id })
    }
}