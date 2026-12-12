package com.krabz.rallyrun

/** Wording only: geometry cannot establish graded pace notes, hazards or safe speeds. */
object CueLanguage {
    private fun rally(cue: BendCue): String = when {
        cue.kind == "bend" && cue.message.startsWith("Gentle", true) -> "Easy ${cue.direction.lowercase(java.util.Locale.ROOT)}"
        cue.kind == "bend" -> "${cue.direction} bend"
        cue.kind == "maneuver" && cue.message.startsWith("Turn ") -> "Junction, ${cue.message.lowercase(java.util.Locale.ROOT)}"
        else -> cue.message
    }
    fun phrase(cue: BendCue, rallyStyle: Boolean, following: BendCue? = null): String {
        if (!rallyStyle) return cue.message
        val base = rally(cue)
        return if (cue.kind == "bend" && following?.kind == "bend" && following.direction != cue.direction && following.distance-cue.distance in 30.0..250.0)
            "$base, into ${rally(following).lowercase(java.util.Locale.ROOT)}" else base
    }
}