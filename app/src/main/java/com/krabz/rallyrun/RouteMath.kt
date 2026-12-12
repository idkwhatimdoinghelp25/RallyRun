package com.krabz.rallyrun

import kotlin.math.*

object RouteMath {
    fun distanceMetres(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
        val dLat = Math.toRadians(bLat - aLat)
        val dLon = Math.toRadians(bLon - aLon)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(aLat)) *
            cos(Math.toRadians(bLat)) * sin(dLon / 2).pow(2)
        return 6371000.0 * 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}
