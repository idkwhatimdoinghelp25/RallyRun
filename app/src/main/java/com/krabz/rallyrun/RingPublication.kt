package com.krabz.rallyrun

/** An allowlist, never a dump of the local codecs. The preview is the exact upload. */
data class RingPublication(val kind: String, val sourceId: String, val title: String, val body: String)

object RingPublications {
    private val carFields = listOf("make","model","year","submodel","colour","colour_code","engine","transmission","wheels","info","mods")
    fun profile(p: DriverProfile) = RingPublication("profile","profile",p.name.ifBlank { "My profile" }.take(120),
        listOf(p.tagline,p.location,p.bio).filter { it.isNotBlank() }.joinToString("\n\n").take(20000))
    fun car(c: GarageCar) = RingPublication("car",c.id,c.title.take(120),
        carFields.mapNotNull { key -> c.fields[key]?.takeIf { it.isNotBlank() }?.let { "${GarageFields.labels[key]}: $it" } }.joinToString("\n\n").take(20000))
    // No exact date, speed, coordinates, media URIs or diagnostic samples.
    fun trip(t: TripSummary) = RingPublication("trip",t.id,t.title.take(120),
        listOf(if(t.activity=="walk") "Activity: Walk" else t.car.takeIf { it.isNotBlank() }?.let { "Car: $it" },
            if(t.activity=="walk") t.steps?.let { "Steps: $it" } else null,
            "Distance: ${java.lang.String.format(java.util.Locale.ROOT,"%.1f",t.metres/1000)} km",
            "Duration: ${t.durationMs/60000} minutes",t.notes.takeIf { it.isNotBlank() }).filterNotNull().joinToString("\n\n").take(20000))
}