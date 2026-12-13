package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

/** Idealized GPS simulations, not device/field accuracy certification. */
class WalkingStatsTest {
    private fun recorder()=TripRecorder(TripSummary("walk","A walk",1)).also { it.resume(0) }
    private fun fix(t: Long, metres: Double, speed: Double?=1.4, accuracy: Double=3.0)=
        TripFix(-27.0+metres/111195.0,152.0,t,accuracy,speed,0.3)
    @Test fun hourLongStraightWalkCountsDistanceAndElapsedTime() {
        val r=recorder()
        for(t in 0L..3_600_000L step 1000) assertTrue(r.add(fix(t,t/1000.0*1.4),t))
        val result=r.summary(3_600_000)
        assertEquals(5040.0,result.metres,6.0);assertEquals(3_600_000L,result.durationMs)
        assertEquals(1.4,result.averageMps!!,0.01)
    }
    @Test fun verySlowWalkingDoesNotNeedDrivingSpeed() {
        val r=recorder()
        for(t in 0L..60_000L step 1000) r.add(fix(t,t/1000.0*0.5,speed=0.5),t)
        assertEquals(30.0,r.summary(60_000).metres,5.1)
    }
    @Test fun distanceWorksWithoutReportedGpsSpeed() {
        val r=recorder();r.add(fix(0,0.0,speed=null),0);r.add(fix(10_000,14.0,speed=null),10_000)
        val result=r.summary(10_000)
        assertEquals(14.0,result.metres,0.1);assertNull(result.peakMps);assertEquals(1.4,result.averageMps!!,0.01)
    }
    @Test fun foregroundRestBreakIsIncludedInElapsedDuration() {
        val r=recorder();r.add(fix(0,0.0),0);r.add(fix(10_000,14.0),10_000)
        for(t in 11_000L..70_000L step 1000) r.add(fix(t,14.0,speed=0.0),t)
        val result=r.summary(70_000)
        assertEquals(14.0,result.metres,0.1);assertEquals(70_000L,result.durationMs)
    }
    @Test fun screenOffPauseCannotCountPocketWalkDistanceOrTime() {
        val r=recorder();r.add(fix(0,0.0),0);r.add(fix(10_000,14.0),10_000);r.pause(10_000)
        assertFalse(r.add(fix(60_000,84.0),60_000))
        r.resume(70_000);r.add(fix(70_000,98.0),70_000);r.add(fix(80_000,112.0),80_000)
        assertEquals(28.0,r.summary(80_000).metres,0.1);assertEquals(20_000L,r.summary(80_000).durationMs)
    }
    @Test fun shortOutAndBackBelowDriftThresholdCanBeMissed() {
        val r=recorder();r.add(fix(0,0.0),0);r.add(fix(1000,2.0),1000);r.add(fix(2000,0.0),2000)
        assertEquals(0.0,r.summary(2000).metres,0.0)
    }
    @Test fun inaccurateWalkingGpsIsRejectedNotPresentedAsExact() {
        val r=recorder();assertFalse(r.add(fix(0,0.0,accuracy=40.0),0));assertEquals(0,r.summary(1000).fixes)
    }
    @Test fun stationaryWalkingBreakDoesNotAccumulateTinyDrift() {
        val r=recorder()
        for(t in 0L..60_000L step 1000) r.add(fix(t,if(t%2000L==0L) 0.0 else 1.0,speed=0.0),t)
        assertEquals(0.0,r.summary(60_000).metres,0.0)
    }
}