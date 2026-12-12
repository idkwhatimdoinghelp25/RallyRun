package com.krabz.rallyrun

import kotlin.math.*

data class RoadPoint(val latitude: Double, val longitude: Double)
data class BendCue(val distance: Double, val direction: String, val message: String = "$direction ahead",
    val kind: String = "bend", val exclusionEnd: Double = distance)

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

    fun cues(detailed: Boolean = true): List<BendCue> {
        val output = mutableListOf<BendCue>()
        var cursor = 35.0
        var lastCue = -200.0
        // Fixed distance sampling avoids dependence on raw vertex density.
        while (cursor < length - 35.0) {
            val here = position(cursor)
            val near = signedAngle(bearing(here, position(cursor + 40)) - bearing(position(cursor - 40), here))
            val medium = signedAngle(bearing(here, position(cursor + 90)) - bearing(position(cursor - 90), here))
            val broad = signedAngle(bearing(here, position(cursor + 180)) - bearing(position(cursor - 180), here))
            val delta = when {
                abs(near) >= (if (detailed) 10 else 22) -> near
                abs(medium) >= (if (detailed) 14 else 28) -> medium
                abs(broad) >= (if (detailed) 16 else 36) -> broad
                else -> 0.0
            }
            if (delta != 0.0 && cursor - lastCue >= 170) {
                val direction = if (delta < 0) "Left" else "Right"
                val descriptor = if (abs(near) < 18 && abs(medium) < 30) "Gentle ${direction.lowercase()} curve"
                    else "$direction bend"
                output.add(BendCue(cursor, direction, descriptor))
                lastCue = cursor
            }
            cursor += 20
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