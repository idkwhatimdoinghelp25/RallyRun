package com.krabz.rallyrun

import org.json.JSONObject

object RoundaboutInstruction {
    fun describe(exit: Int?): String {
        if (exit == null || exit <= 0) return "Roundabout ahead; exit number unavailable"
        val suffix = if (exit % 100 in 11..13) "th" else when (exit % 10) {
            1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th"
        }
        return "Roundabout: take the $exit$suffix exit"
    }
}

object RouteInstructions {
    /** Only speak maneuvers actually reported by the router. Never infer vertical terrain or hazards. */
    fun describe(type: String, modifier: String, exit: Int? = null): String? {
        val side = when (modifier) {
            "left", "slight left", "sharp left" -> "left"
            "right", "slight right", "sharp right" -> "right"
            else -> null
        }
        return when (type) {
            "roundabout", "rotary", "roundabout turn" -> RoundaboutInstruction.describe(exit)
            "turn", "end of road" -> when (modifier) {
                "uturn" -> "Make a U-turn"
                "straight" -> "Stay straight at the junction"
                "slight left", "slight right" -> "Veer slightly $side at the junction"
                "left", "right", "sharp left", "sharp right" -> "Turn $modifier"
                else -> "Junction ahead"
            }
            "fork" -> when {
                modifier == "straight" -> "Stay straight at the fork"
                side != null -> "Keep $side at the fork"
                else -> "Fork ahead"
            }
            "continue", "new name" -> when (modifier) {
                "slight left", "slight right" -> "Veer slightly $side"
                "uturn" -> "Make a U-turn"
                "left", "right", "sharp left", "sharp right" -> "Follow the road $modifier"
                "straight" -> if (type == "continue") "Stay straight" else null
                else -> null
            }
            "merge" -> if (side != null) "Merge $side" else "Merge ahead"
            "on ramp", "off ramp" -> {
                val action = if (type == "off ramp") "exit" else "ramp"
                if (side != null) "Take the $action on the $side" else "${if (type == "off ramp") "Exit" else "Ramp"} ahead"
            }
            else -> null
        }
    }
    fun parse(route: JSONObject, path: ReplayPath): List<BendCue> {
        val output = mutableListOf<BendCue>()
        val scale = if (route.optDouble("distance", 0.0) > 0) path.length / route.getDouble("distance") else 1.0
        var distance = 0.0
        val legs = route.optJSONArray("legs") ?: return emptyList()
        for (legIndex in 0 until legs.length()) {
            val steps = legs.getJSONObject(legIndex).optJSONArray("steps") ?: continue
            for (index in 0 until steps.length()) {
                val step = steps.getJSONObject(index)
                val length = step.optDouble("distance", 0.0) * scale
                val maneuver = step.optJSONObject("maneuver")
                if (maneuver != null) {
                    val type = maneuver.optString("type")
                    val modifier = maneuver.optString("modifier")
                    val direction = when {
                        "left" in modifier -> "Left"
                        "right" in modifier -> "Right"
                        modifier == "uturn" -> "Back"
                        else -> "Straight"
                    }
                    val message = describe(type, modifier, maneuver.optInt("exit", 0).takeIf { it > 0 })
                    if (message != null) output.add(BendCue(distance, direction, message,
                        if (type in listOf("roundabout", "rotary", "roundabout turn")) "roundabout" else "maneuver",
                        distance + if (type in listOf("roundabout", "rotary", "roundabout turn")) length else 0.0))
                }
                distance += length
            }
        }
        return output
    }

    fun combine(bends: List<BendCue>, instructions: List<BendCue>): List<BendCue> =
        (instructions + bends.filter { bend -> instructions.none { instruction ->
            bend.distance >= instruction.distance - 160 && bend.distance <= instruction.exclusionEnd + 90
        } }).sortedBy { it.distance }
}