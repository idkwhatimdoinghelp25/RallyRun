package com.krabz.rallyrun

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteMathTest {
    @Test fun identicalPointsAreZero() {
        assertEquals(0.0, RouteMath.distanceMetres(-33.0, 151.0, -33.0, 151.0), 0.001)
    }
    @Test fun equatorDegreeIsAbout111km() {
        assertEquals(111195.0, RouteMath.distanceMetres(0.0, 0.0, 0.0, 1.0), 2.0)
    }
}
