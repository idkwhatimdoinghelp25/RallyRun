package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class TripStatsTest {
    private fun trip() = TripRecorder(TripSummary("trip-id","Test route",1234)).also { it.resume(0) }
    private fun fix(t: Long, metres: Double = 0.0, speed: Double? = null, accuracy: Double = 3.0, speedAccuracy: Double? = null) =
        TripFix(-27.0+metres/111195.0,152.0,t,accuracy,speed,speedAccuracy)
    @Test fun actualGpsDistanceNotPlannedDistance() {
        val r=trip();r.add(fix(0),0);r.add(fix(10_000,100.0),10_000)
        assertEquals(100.0,r.summary(10_000).metres,0.1)
        assertEquals(10.0,r.summary(10_000).averageMps!!,0.02)
    }
    @Test fun elapsedDurationIncludesForegroundStops() {
        val r=trip();r.add(fix(0),0);r.add(fix(5000,50.0),5000)
        assertEquals(20_000L,r.summary(20_000).durationMs)
        assertEquals(2.5,r.summary(20_000).averageMps!!,0.02)
    }
    @Test fun backgroundTimeAndDistanceAreExcluded() {
        val r=trip();r.add(fix(0),0);r.add(fix(5000,50.0),5000);r.pause(10_000)
        assertFalse(r.add(fix(20_000,5000.0),20_000))
        r.resume(100_000);r.add(fix(100_000,5000.0),100_000);r.add(fix(105_000,5050.0),105_000)
        assertEquals(15_000L,r.summary(105_000).durationMs)
        assertEquals(100.0,r.summary(105_000).metres,0.2)
        assertEquals(1,r.summary(105_000).pauses)
    }
    @Test fun rejectsOldCachedFixAtRecordingStart() {
        val r=TripRecorder(TripSummary("id","route",1));r.resume(10_000)
        assertFalse(r.add(fix(9000),10_000));assertEquals(0,r.summary(10_000).fixes)
    }
    @Test fun rejectsStaleFutureAndInaccurateLocations() {
        val r=trip()
        assertFalse(r.add(fix(0),10_001));assertFalse(r.add(fix(12_000),11_000))
        assertFalse(r.add(fix(12_000,accuracy=26.0),12_000))
        assertFalse(r.add(fix(12_000,accuracy=Double.NaN),12_000))
        assertEquals(4,r.summary(12_000).rejected)
    }
    @Test fun rejectsInvalidCoordinates() {
        val r=trip();assertFalse(r.add(TripFix(99.0,0.0,1000,2.0),1000))
    }
    @Test fun duplicateAndOutOfOrderFixesDoNotInflateDistanceOrCount() {
        val r=trip();r.add(fix(1000),1000)
        assertFalse(r.add(fix(1000,50.0),1000));assertFalse(r.add(fix(500,40.0),1000))
        assertEquals(1,r.summary(1000).fixes);assertEquals(0.0,r.summary(1000).metres,0.0)
    }
    @Test fun stationaryDriftIsNotAccumulatedAndIsNotAGpsGap() {
        val r=trip()
        for (t in 0L..30_000L step 1000) r.add(fix(t,if (t%2000L==0L) 1.0 else -1.0),t)
        assertEquals(0.0,r.summary(30_000).metres,0.0);assertEquals(0,r.summary(30_000).gaps)
    }
    @Test fun gpsGapDoesNotDrawStraightLineAcrossMissingRoute() {
        val r=trip();r.add(fix(0),0);r.add(fix(20_000,1000.0),20_000);r.add(fix(25_000,1050.0),25_000)
        assertEquals(50.0,r.summary(25_000).metres,0.1);assertEquals(1,r.summary(25_000).gaps)
    }
    @Test fun impossibleJumpIsRejectedWithoutPoisoningAnchor() {
        val r=trip();r.add(fix(0),0);assertFalse(r.add(fix(1000,10_000.0),1000))
        r.add(fix(2000,20.0),2000)
        assertEquals(20.0,r.summary(2000).metres,0.1);assertEquals(1,r.summary(2000).rejected)
    }
    @Test fun singleSpeedSpikeCannotBecomePeak() {
        val r=trip();r.add(fix(0,speed=20.0),0);r.add(fix(1000,20.0,100.0),1000);r.add(fix(2000,40.0,20.0),2000)
        assertEquals(20.0,r.summary(2000).peakMps!!,0.0)
    }
    @Test fun twoSpeedFixesConfirmConservativePeak() {
        val r=trip();r.add(fix(0,speed=20.0),0);r.add(fix(1000,20.0,21.0),1000)
        assertEquals(20.0,r.summary(1000).peakMps!!,0.0)
    }
    @Test fun noInventedSpeedWhenGpsDoesNotProvideIt() {
        val r=trip();r.add(fix(0),0);r.add(fix(1000,20.0),1000)
        assertNull(r.summary(1000).peakMps)
    }
    @Test fun inaccurateSpeedIsNotUsed() {
        val r=trip();r.add(fix(0,speed=30.0,speedAccuracy=4.0),0);r.add(fix(1000,20.0,31.0),1000)
        assertNull(r.summary(1000).peakMps)
    }
    @Test fun gapCannotConfirmPeakFromOldSpeed() {
        val r=trip();r.add(fix(0,speed=30.0),0);r.add(fix(20_000,200.0,31.0),20_000)
        assertNull(r.summary(20_000).peakMps)
    }
    @Test fun insufficientGpsDoesNotInventAverage() {
        val r=trip();assertNull(r.summary(5000).averageMps);r.add(fix(5000),5000);assertNull(r.summary(5000).averageMps)
    }
    @Test fun summaryCheckpointRoundTripsWithoutCoordinates() {
        val t=TripSummary("id","route",1000,123.4,2000,20.0,5,2,1,3)
        val json=TripCodec.encode(t)
        assertEquals(t,TripCodec.decode(json));assertFalse(json.has("lat"));assertFalse(json.has("lon"))
        assertEquals(listOf(t),TripCodec.decodeList(TripCodec.encodeList(listOf(t))))
    }
    @Test fun resumedCheckpointDoesNotCountProcessDowntime() {
        val saved=TripSummary("id","route",1000,100.0,10_000,20.0,5)
        val r=TripRecorder(saved);r.resume(999_000);r.add(fix(999_000,100_000.0),999_000)
        assertEquals(11_000L,r.summary(1_000_000).durationMs);assertEquals(100.0,r.summary(1_000_000).metres,0.0)
    }
    @Test(expected=IllegalArgumentException::class) fun corruptSummaryDoesNotSilentlyBecomeAnEmptyTrip() {
        TripCodec.decode(TripCodec.encode(TripSummary("id","route",1)).put("metres",-1))
    }
    @Test fun nullPeakRoundTrips() {
        val t=TripSummary("id","route",1)
        assertEquals(t,TripCodec.decode(TripCodec.encode(t)))
    }
    @Test fun statsFormattingSupportsUnitsAndLongDuration() {
        assertTrue(StatsText.distance(1609.344,true).contains("mi"))
        assertTrue(StatsText.speed(10.0,false).contains("km/h"))
        assertEquals("25:01:02",StatsText.duration((25*3600L+62)*1000))
    }
}