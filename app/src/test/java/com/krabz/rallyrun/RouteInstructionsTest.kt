package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RouteInstructionsTest {
    @Test fun straightOnlyWhenTheRouterActuallySaysSo() {
        assertEquals("Stay straight",RouteInstructions.describe("continue","straight"))
        assertEquals("Stay straight at the fork",RouteInstructions.describe("fork","straight"))
        assertEquals("Stay straight at the junction",RouteInstructions.describe("turn","straight"))
        assertNull(RouteInstructions.describe("new name","straight"))
        assertNull(RouteInstructions.describe("continue",""))
    }
    @Test fun slightVeersAndForksHaveDistinctWording() {
        assertEquals("Veer slightly left",RouteInstructions.describe("continue","slight left"))
        assertEquals("Veer slightly right",RouteInstructions.describe("new name","slight right"))
        assertEquals("Veer slightly left at the junction",RouteInstructions.describe("turn","slight left"))
        assertEquals("Keep left at the fork",RouteInstructions.describe("fork","slight left"))
    }
    @Test fun keepsMergeAndExitDirections() {
        assertEquals("Merge left",RouteInstructions.describe("merge","slight left"))
        assertEquals("Take the exit on the right",RouteInstructions.describe("off ramp","right"))
        assertEquals("Take the ramp on the left",RouteInstructions.describe("on ramp","left"))
        assertEquals("Merge ahead",RouteInstructions.describe("merge",""))
    }
    @Test fun uTurnIsNotAHairpinOrARightTurn() {
        assertEquals("Make a U-turn",RouteInstructions.describe("turn","uturn"))
        val json = JSONObject("""{"distance":100,"legs":[{"steps":[{"distance":100,"maneuver":{"type":"turn","modifier":"uturn"}}]}]}""")
        val path = ReplayPath(listOf(RoadPoint(0.0,0.0),RoadPoint(0.001,0.0)))
        assertEquals("Back",RouteInstructions.parse(json,path).single().direction)
    }
    @Test fun unknownTerrainAndDirectionDoNotInventNotes() {
        assertNull(RouteInstructions.describe("crest","straight"))
        assertNull(RouteInstructions.describe("dip","left"))
        assertEquals("Junction ahead",RouteInstructions.describe("turn","unexpected"))
        assertEquals("Fork ahead",RouteInstructions.describe("fork",""))
    }
    @Test fun parsesStraightWithoutDefaultingToRight() {
        val json = JSONObject("""{"distance":100,"legs":[{"steps":[{"distance":100,"maneuver":{"type":"continue","modifier":"straight"}}]}]}""")
        val path = ReplayPath(listOf(RoadPoint(0.0,0.0),RoadPoint(0.001,0.0)))
        val cue = RouteInstructions.parse(json,path).single()
        assertEquals("Stay straight",cue.message)
        assertEquals("Straight",cue.direction)
    }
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