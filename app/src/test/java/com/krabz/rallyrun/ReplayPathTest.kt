package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class ReplayPathTest {
    @Test fun interpolationAndClamping() {
        val path = ReplayPath(listOf(RoadPoint(0.0, 0.0), RoadPoint(0.0, 0.01)))
        assertEquals(0.005, path.position(path.length / 2).longitude, 0.000001)
        assertEquals(0.0, path.position(-100.0).longitude, 0.000001)
        assertEquals(0.01, path.position(path.length + 100).longitude, 0.000001)
    }
    @Test fun straightRoadHasNoBendCues() {
        val path = ReplayPath(listOf(RoadPoint(0.0, 0.0), RoadPoint(0.01, 0.0), RoadPoint(0.02, 0.0)))
        assertTrue(path.cues().isEmpty())
    }
    @Test fun northThenEastIsRight() {
        val path = ReplayPath(listOf(RoadPoint(0.0, 0.0), RoadPoint(0.01, 0.0), RoadPoint(0.01, 0.01)))
        assertTrue(path.cues().any { it.direction == "Right" })
        assertFalse(path.cues().any { it.direction == "Left" })
    }
    @Test fun northThenWestIsLeft() {
        val path = ReplayPath(listOf(RoadPoint(0.0, 0.0), RoadPoint(0.01, 0.0), RoadPoint(0.01, -0.01)))
        assertTrue(path.cues().any { it.direction == "Left" })
    }
    @Test fun headingWrapIsNotAHairpin() {
        assertEquals(2.0, ReplayPath.signedAngle(-358.0), 0.001)
        assertEquals(-2.0, ReplayPath.signedAngle(358.0), 0.001)
    }
    @Test fun datelineUsesShortPath() {
        val path = ReplayPath(listOf(RoadPoint(0.0, 179.9), RoadPoint(0.0, -179.9)))
        assertEquals(180.0, kotlin.math.abs(path.position(path.length / 2).longitude), 0.001)
        assertTrue(path.length < 23000)
    }
    @Test fun duplicatePointsDoNotDivideByZero() {
        val path = ReplayPath(listOf(RoadPoint(0.0, 0.0), RoadPoint(0.0, 0.0), RoadPoint(0.01, 0.0)))
        assertFalse(path.position(1.0).latitude.isNaN())
    }
    @Test fun gentleKinkAppearsInDetailedMode() {
        val path = ReplayPath(listOf(RoadPoint(0.0, 0.0), RoadPoint(0.01, 0.0), RoadPoint(0.0196, 0.002756)))
        assertTrue(path.cues(true).any { it.message.startsWith("Gentle right") })
        assertTrue(path.cues(false).isEmpty())
    }
    @Test fun broadSmoothCurveAppearsInDetailedMode() {
        val radius = 600.0
        val points = (0..60).map { degrees ->
            val angle = Math.toRadians(degrees.toDouble())
            RoadPoint(radius * kotlin.math.sin(angle) / 111195.0,
                radius * (1-kotlin.math.cos(angle)) / 111195.0)
        }
        val path = ReplayPath(points)
        assertTrue(path.cues(true).any { it.direction == "Right" })
        assertTrue(path.cues(true).size > path.cues(false).size)
    }
}