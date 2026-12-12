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
                    val direction = if ("left" in modifier) "Left" else "Right"
                    val message = when (type) {
                        "roundabout", "rotary", "roundabout turn" ->
                            RoundaboutInstruction.describe(maneuver.optInt("exit", 0).takeIf { it > 0 })
                        "turn", "end of road" -> if (modifier.isNotBlank()) "Turn $modifier" else "Turn ahead"
                        "fork" -> if (modifier.isNotBlank()) "Keep $modifier at the fork" else "Fork ahead"
                        "merge" -> "Merge ahead"
                        "on ramp", "off ramp" -> "${if (type == "off ramp") "Exit" else "Ramp"} ahead"
                        else -> null
                    }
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