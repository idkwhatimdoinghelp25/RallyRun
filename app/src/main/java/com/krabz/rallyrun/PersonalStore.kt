package com.krabz.rallyrun

import android.content.Context

/** Separate from trip history/settings; a failed read never substitutes empty saved data. */
class PersonalStore(context: Context) {
    private val prefs=context.getSharedPreferences("rallyrun_personal",Context.MODE_PRIVATE)
    fun read(): PersonalState = prefs.getString("state",null)?.let { PersonalCodec.decode(it) } ?: PersonalState()
    private fun write(state: PersonalState) {
        val encoded=PersonalCodec.encode(state)
        val prior=prefs.getString("state",null)
        if (!prefs.edit().putString("state",encoded).commit()) {
            prefs.edit().putString("state",prior).commit()
            error("Couldn't save profile/garage. Please retry; existing data was kept.")
        }
    }
    fun profile(change: (DriverProfile) -> DriverProfile) {
        val state=read();write(state.copy(profile=PersonalEdits.profile(change(state.profile))))
    }
    fun add(car: GarageCar) {
        val state=read();require(state.cars.none { it.id==car.id });write(state.copy(cars=state.cars+car))
    }
    /** Only after explicit confirmation; trips retain their recorded car text. */
    fun removeCar(id: String) {
        write(CollectionActions.removeCar(read(),id))
        check(read().cars.none { it.id==id }) { "Could not verify car deletion. Refresh and retry." }
    }
    fun car(id: String, change: (GarageCar) -> GarageCar) {
        val state=read();val original=state.cars.firstOrNull { it.id==id } ?: error("Car not found. Existing entries were kept.")
        val updated=PersonalEdits.car(change(original));require(updated.id==original.id)
        write(state.copy(cars=state.cars.map { if (it.id==id) updated else it }))
    }
}