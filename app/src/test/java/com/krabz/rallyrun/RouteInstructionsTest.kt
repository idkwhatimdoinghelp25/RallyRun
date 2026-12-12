package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RouteInstructionsTest {
    @Test fun exitOrdinals() {
        assertEquals("Roundabout: take the 1st exit", RoundaboutInstruction.describe(1))
        assertEquals("Roundabout: take the 2nd exit", RoundaboutInstruction.describe(2))
        assertEquals("Roundabout: take the 3rd exit", RoundaboutInstruction.describe(3))
        assertEquals("Roundabout: take the 4th exit", RoundaboutInstruction.describe(4))
        assertEquals("Roundabout: take the 11th exit", RoundaboutInstruction.describe(11))
        assertEquals("Roundabout: take the 22nd exit", RoundaboutInstruction.describe(22))
    }
    @Test fun neverInventAnExit() {
        assertTrue(RoundaboutInstruction.describe(null).contains("unavailable"))
        assertTrue(RoundaboutInstruction.describe(0).contains("unavailable"))
    }
    @Test fun parsesRoundaboutExitNotTurnRight() {
        val json = JSONObject("""{"distance":1000,"legs":[{"steps":[
            {"distance":400,"maneuver":{"type":"depart"}},
            {"distance":100,"maneuver":{"type":"roundabout","modifier":"right","exit":3}},
            {"distance":500,"maneuver":{"type":"exit roundabout","modifier":"right"}}
        ]}]}""")
        val path = ReplayPath(listOf(RoadPoint(0.0, 0.0), RoadPoint(0.01, 0.0)))
        val cues = RouteInstructions.parse(json, path)
        assertEquals(1, cues.size)
        assertEquals("roundabout", cues.single().kind)
        assertTrue(cues.single().message.contains("3rd exit"))
        assertEquals(path.length * 0.4, cues.single().distance, 0.01)
        assertEquals(path.length * 0.5, cues.single().exclusionEnd, 0.01)
    }
    @Test fun suppressesCircleGeometryWithoutDroppingDistantBends() {
        val roundabout = BendCue(500.0, "Right", "Roundabout: take the 3rd exit", "roundabout", 650.0)
        val bends = listOf(BendCue(100.0,"Left"), BendCue(450.0,"Right"), BendCue(640.0,"Left"), BendCue(900.0,"Right"))
        val cues = RouteInstructions.combine(bends, listOf(roundabout))
        assertEquals(listOf(100.0,500.0,900.0), cues.map { it.distance })
    }
    @Test fun parsesAnOrdinaryTurn() {
        val json = JSONObject("""{"distance":1000,"legs":[{"steps":[{"distance":1000,"maneuver":{"type":"turn","modifier":"left"}}]}]}""")
        val path = ReplayPath(listOf(RoadPoint(0.0,0.0),RoadPoint(0.01,0.0)))
        assertEquals("Turn left", RouteInstructions.parse(json,path).single().message)
    }
}