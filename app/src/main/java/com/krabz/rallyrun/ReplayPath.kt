package com.krabz.rallyrun

import kotlin.math.*

data class RoadPoint(val latitude: Double, val longitude: Double)
data class BendCue(val distance: Double, val direction: String)

/** Geometry-only replay cues; never a safe-speed or visibility assessment. */
class ReplayPath(val points: List<RoadPoint>) {
    val distances = DoubleArray(points.size)
    val length: Double
    init {
        require(points.size >= 2)
        for (i in 1 until points.size) {
            distances[i] = distances[i - 1] + RouteMath.distanceMetres(
                points[i - 1].latitude, points[i - 1].longitude,
                points[i].latitude, points[i].longitude)
        }
        length = distances.last()
    }

    fun position(distance: Double): RoadPoint {
        val clamped = distance.coerceIn(0.0, length)
        val match = distances.binarySearch(clamped)
        if (match >= 0) return points[match]
        val right = (-match - 1).coerceIn(1, points.lastIndex)
        val left = right - 1
        val span = distances[right] - distances[left]
        val ratio = if (span <= 0.0) 0.0 else (clamped - distances[left]) / span
        val a = points[left]
        val b = points[right]
        val deltaLon = signedAngle(b.longitude - a.longitude)
        return RoadPoint(a.latitude + (b.latitude - a.latitude) * ratio,
            signedAngle(a.longitude + deltaLon * ratio))
    }

    fun cues(): List<BendCue> {
        val output = mutableListOf<BendCue>()
        var cursor = 60.0
        var lastCue = -200.0
        // Fixed distance sampling avoids dependence on raw vertex density.
        while (cursor < length - 60.0) {
            val before = position(cursor - 50)
            val here = position(cursor)
            val after = position(cursor + 50)
            val delta = signedAngle(bearing(here, after) - bearing(before, here))
            if (abs(delta) >= 28 && cursor - lastCue >= 150) {
                output.add(BendCue(cursor, if (delta < 0) "Left" else "Right"))
                lastCue = cursor
            }
            cursor += 25
        }
        return output
    }

    companion object {
        fun signedAngle(value: Double): Double = ((value + 180) % 360 + 360) % 360 - 180
        fun bearing(a: RoadPoint, b: RoadPoint): Double {
            val lat1 = Math.toRadians(a.latitude)
            val lat2 = Math.toRadians(b.latitude)
            val lon = Math.toRadians(signedAngle(b.longitude - a.longitude))
            return Math.toDegrees(atan2(sin(lon) * cos(lat2),
                cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(lon)))
        }
    }
}