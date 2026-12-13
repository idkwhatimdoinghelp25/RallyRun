package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class DrivingLogicTest {
    private fun fix(x: Double,t: Long=1_000,speed: Double?=10.0,accuracy: Double=5.0,y: Double=0.0)=
        TripFix(y/111195.0,x/111195.0,t,accuracy,speed,1.0)
    private fun guide(cue: Double=200.0)=LiveRouteGuide(ReplayPath(listOf(RoadPoint(0.0,0.0),RoadPoint(0.0,1000.0/111195))),
        listOf(BendCue(cue,"Left","Left bend")))
    private fun update(g: LiveRouteGuide,f: TripFix,now: Long=f.timeMs)=g.update(f,now,false,"minimal",true)
    @Test fun routeFreeTitleIgnoresAnyPreviouslyChosenDestination() {
        assertEquals("Just drive",TripStart.title(false,"Ipswich"))
        assertEquals("Ipswich",TripStart.title(true," Ipswich "))
        assertEquals("Planned drive",TripStart.title(true," "))
        assertEquals(120,TripStart.title(true,"x".repeat(200)).length)
    }
    @Test fun freeDriveRecordsActualGpsWithoutRouteGeometry() {
        val recorder=TripRecorder(TripSummary("free",TripStart.title(false,""),0))
        recorder.resume(0)
        assertTrue(recorder.add(fix(0.0,1_000),1_000))
        assertTrue(recorder.add(fix(20.0,3_000),3_000))
        val summary=recorder.summary(4_000)
        assertTrue(summary.metres>19);assertEquals(4_000L,summary.durationMs)
        assertNotNull(summary.peakMps);assertNotNull(summary.averageMps)
    }
    @Test fun speedUsesRealGpsSpeedNotRouteOrReplayDistance() {
        assertEquals(10.0,DrivingGps.speed(fix(50.0),1_000)!!,0.0)
        assertNull(DrivingGps.speed(fix(50.0,speed=null),1_000))
        assertNull(DrivingGps.speed(null,1_000))
    }
    @Test fun speedShowsDashForStaleFutureOrInaccurateFixes() {
        assertNull(DrivingGps.speed(fix(0.0),6_001))
        assertNull(DrivingGps.speed(fix(0.0),999))
        assertNull(DrivingGps.speed(fix(0.0,accuracy=26.0),1_000))
        assertEquals("—",DrivingGps.display(null,false))
    }
    @Test fun invalidAndUnreliableSpeedsAreUnavailableNotZero() {
        for (s in listOf(-1.0,101.0,Double.NaN,Double.POSITIVE_INFINITY)) assertNull(DrivingGps.speed(fix(0.0,speed=s),1_000))
        assertNull(DrivingGps.speed(fix(0.0).copy(speedAccuracy=4.0),1_000))
        assertEquals("0",DrivingGps.display(DrivingGps.speed(fix(0.0,speed=0.0),1_000),false))
    }
    @Test fun speedUnitsMatchKilometresAndMiles() {
        assertEquals("36",DrivingGps.display(10.0,false))
        assertEquals("22",DrivingGps.display(10.0,true))
    }
    @Test fun invalidCoordinatesAndAccuracyAreRejected() {
        assertFalse(DrivingGps.fresh(fix(0.0).copy(lat=91.0),1_000))
        assertFalse(DrivingGps.fresh(fix(0.0).copy(lon=Double.NaN),1_000))
        assertFalse(DrivingGps.fresh(fix(0.0,accuracy=Double.NaN),1_000))
    }
    @Test fun noCueOnFirstFixThenForwardMatchCanSpeak() {
        val g=guide();assertNull(update(g,fix(50.0)).speech)
        assertNull(update(g,fix(70.0,2_000)).speech)
        val result=update(g,fix(90.0,3_000))
        assertNotNull(result.speech);assertTrue(result.speech!!.contains("Left bend"))
    }
    @Test fun doesNotRepeatAnAnnouncedCue() {
        val g=guide();update(g,fix(50.0));update(g,fix(70.0,2_000));update(g,fix(90.0,3_000))
        assertNull(update(g,fix(100.0,4_000)).speech)
    }
    @Test fun doesNotSpeakAtRestEvenWithReportedSpeed() {
        val g=guide();update(g,fix(90.0))
        assertNull(update(g,fix(90.0,2_000)).speech)
        assertNull(update(g,fix(90.0,3_000)).speech)
    }
    @Test fun noSpeechWithoutReliableGpsSpeed() {
        val g=guide();update(g,fix(80.0,speed=null))
        assertNull(update(g,fix(100.0,2_000,speed=null)).speech)
    }
    @Test fun staleGpsPausesGuidance() {
        val g=guide();val r=update(g,fix(100.0),10_000)
        assertNull(r.speech);assertTrue(r.status.startsWith("Callouts paused"))
    }
    @Test fun guidanceUsesStricterFreshnessThanTheSpeedDisplay() {
        val f=fix(100.0)
        assertNotNull(DrivingGps.speed(f,3_001))
        assertFalse(DrivingGps.guidanceFresh(f,3_001))
        assertNull(update(guide(),f,3_001).speech)
    }
    @Test fun delayedFixCannotReadATurnAlreadyTooClose() {
        val g=guide();update(g,fix(120.0,speed=20.0))
        val f=fix(140.0,2_000,speed=20.0)
        val r=update(g,f,4_000)
        assertNull(r.speech);assertTrue(r.status.contains("too close"))
    }
    @Test fun offRouteIsSilentAndRequiresReacquisition() {
        val g=guide();update(g,fix(60.0))
        val result=update(g,fix(70.0,2_000,y=100.0))
        assertNull(result.speech);assertTrue(result.status.contains("off route"))
        assertNull(update(g,fix(75.0,3_000)).speech)
    }
    @Test fun backwardsTravelIsSilent() {
        val g=guide(400.0);update(g,fix(200.0))
        val r=update(g,fix(180.0,2_000));assertNull(r.speech)
        assertTrue(r.status.startsWith("Callouts paused"))
    }
    @Test fun implausibleJumpCannotSkipToFutureCue() {
        val g=guide(600.0);update(g,fix(10.0))
        val r=update(g,fix(500.0,2_000));assertNull(r.speech);assertTrue(r.status.startsWith("Callouts paused"))
    }
    @Test fun gpsGapIsSilentAndDoesNotBridgeProgress() {
        val g=guide();update(g,fix(50.0))
        val r=update(g,fix(70.0,8_000));assertNull(r.speech);assertTrue(r.status.contains("GPS gap"))
    }
    @Test fun duplicateFixDoesNotProduceSpeech() {
        val g=guide();val f=fix(90.0);update(g,f);assertNull(update(g,f).speech)
    }
    @Test fun lateCueIsDroppedInsteadOfBeingReadAtTheTurn() {
        val g=guide();update(g,fix(150.0,speed=20.0))
        val r=update(g,fix(170.0,2_000,speed=20.0));assertNull(r.speech);assertTrue(r.status.contains("too close"))
    }
    @Test fun pauseRequiresFreshConsecutiveFixesAndDirectionAgain() {
        val g=guide();update(g,fix(50.0));update(g,fix(70.0,2_000));g.pause()
        assertNull(update(g,fix(80.0,3_000)).speech)
    }
    @Test fun ambiguousNearbyReturnLegIsSilent() {
        val path=ReplayPath(listOf(RoadPoint(0.0,0.0),RoadPoint(0.0,0.01),RoadPoint(10.0/111195,0.01),RoadPoint(10.0/111195,0.0)))
        val g=LiveRouteGuide(path,listOf(BendCue(500.0,"Left")))
        val r=update(g,fix(300.0,y=5.0));assertNull(r.speech);assertTrue(r.status.contains("uncertain"))
    }
    @Test fun nearEndDoesNotPretendTripWasAutomaticallySaved() {
        val g=guide();update(g,fix(980.0));val r=update(g,fix(990.0,2_000))
        assertNull(r.speech);assertTrue(r.status.contains("end your trip"))
    }
    @Test fun personalitiesAreSelectableDistinctScriptsNotVoiceIdentities() {
        assertEquals(4,CoDriver.personalities.map { it.id }.distinct().size)
        val cue=BendCue(100.0,"Left","Left bend")
        assertEquals(4,CoDriver.personalities.map { CoDriver.phrase(cue,it.id) }.distinct().size)
    }
    @Test fun allPersonalitiesPreserveRoundaboutExitAndDirection() {
        for (p in CoDriver.personalities) {
            val phrase=CoDriver.phrase(BendCue(100.0,"Right","Roundabout: take the 3rd exit","roundabout"),p.id)
            assertTrue(phrase.contains("3rd exit"))
            assertTrue(CoDriver.phrase(BendCue(200.0,"Left","Turn left","maneuver"),p.id).contains("left"))
        }
    }
    @Test fun voiceDistanceUsesSelectedUnitsAndNeverCornerGrades() {
        assertEquals("100 metres",CoDriver.distance(100.0,false))
        assertEquals("330 feet",CoDriver.distance(100.0,true))
        for (p in CoDriver.personalities) assertFalse(CoDriver.phrase(BendCue(100.0,"Left","Left bend"),p.id).contains("flat out"))
    }
    @Test fun distantBendsAreNotCalledAsInto() {
        assertFalse(CoDriver.phrase(BendCue(100.0,"Left","Left bend"),"minimal",true,BendCue(300.0,"Right","Right bend")).contains("into"))
    }
}