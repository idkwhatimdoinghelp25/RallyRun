package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WalkingModeTest {
    private fun walk()=TripSummary("walk1","Get steppin’",123,metres=1400.0,durationMs=1_000_000,carAsked=true,activity="walk",steps=2000)
    @Test fun walkModeAndStepsSurviveCodecRoundTrip() {
        val w=walk();assertEquals(w,TripCodec.decode(TripCodec.encode(w)))
    }
    @Test fun oldTripWithoutNewFieldsIsStillADrive() {
        val data=TripCodec.encode(TripSummary("old","Drive",1));data.remove("activity");data.remove("steps")
        val old=TripCodec.decode(data);assertEquals("drive",old.activity);assertNull(old.steps)
    }
    @Test fun sensorUnavailableIsNotReportedAsZeroSteps() {
        assertNull(WalkingSteps().total)
        assertNull(TripCodec.decode(TripCodec.encode(walk().copy(steps=null))).steps)
    }
    @Test fun firstBootWideCounterReadingOnlySetsBaseline() {
        val s=WalkingSteps();s.sample(50000f);assertEquals(0,s.total)
    }
    @Test fun onlySessionStepDeltasAreCounted() {
        val s=WalkingSteps();s.sample(50000f);s.sample(50025f);s.sample(50040f);assertEquals(40,s.total)
    }
    @Test fun repeatedSensorSampleDoesNotDoubleCount() {
        val s=WalkingSteps();s.sample(100f);s.sample(110f);s.sample(110f);assertEquals(10,s.total)
    }
    @Test fun invalidSensorValuesAreIgnored() {
        val s=WalkingSteps();s.sample(Float.NaN);s.sample(Float.POSITIVE_INFINITY);s.sample(-1f);assertNull(s.total)
    }
    @Test fun rebootOrCounterResetNeverSubtractsSteps() {
        val s=WalkingSteps(100);s.sample(50000f);s.sample(2f);s.sample(5f);assertEquals(103,s.total)
    }
    @Test fun restoredSessionKeepsRecordedStepsButDoesNotCountUnobservedInterval() {
        val s=WalkingSteps(300);s.sample(90000f);assertEquals(300,s.total);s.sample(90015f);assertEquals(315,s.total)
    }
    @Test fun implausibleHugeCounterJumpIsNotInventedAsSteps() {
        val s=WalkingSteps();s.sample(10f);s.sample(500000f);assertEquals(0,s.total)
    }
    @Test fun stepTotalCannotOverflowNegative() {
        val s=WalkingSteps(Int.MAX_VALUE-2);s.sample(100f);s.sample(110f);assertEquals(Int.MAX_VALUE,s.total)
    }
    @Test(expected=IllegalArgumentException::class) fun negativeStoredStepsRejected() {
        TripCodec.decode(TripCodec.encode(walk()).put("steps",-1))
    }
    @Test(expected=IllegalArgumentException::class) fun unknownActivityDoesNotSilentlyBecomeWalk() {
        TripCodec.decode(TripCodec.encode(walk()).put("activity","unknown"))
    }
    @Test fun editingWalkPresentationDoesNotChangeItsMeasurementsOrSteps() {
        val before=walk();val after=TripEdits.apply(before,title="My hike",notes="Nice trees")
        assertEquals(2000,after.steps);assertEquals("walk",after.activity);assertEquals(before.metres,after.metres,0.0)
    }
    @Test fun finishedWalkBecomesPendingWithoutAskingForCar() {
        val result=WalkingHandoff.finish(TripState(null,null,emptyList()),walk())
        assertEquals(walk(),result.pending);assertTrue(result.pending!!.carAsked);assertTrue(result.saved.isEmpty())
    }
    @Test fun repeatedHandoffDoesNotDuplicateOrOverwritePending() {
        val state=TripState(null,walk(),emptyList())
        assertEquals(state,WalkingHandoff.finish(state,walk().copy(metres=9999.0)))
    }
    @Test fun alreadySavedWalkDoesNotReappearAsPending() {
        val state=TripState(null,null,listOf(walk()));assertEquals(state,WalkingHandoff.finish(state,walk()))
    }
    @Test(expected=IllegalArgumentException::class) fun walkCannotOverwriteAnActiveDrive() {
        WalkingHandoff.finish(TripState(TripSummary("drive","Drive",1),null,emptyList()),walk())
    }
    @Test(expected=IllegalArgumentException::class) fun walkCannotOverwriteUnrelatedPendingSummary() {
        WalkingHandoff.finish(TripState(null,walk().copy(id="other"),emptyList()),walk())
    }
    @Test fun handoffPreservesSavedGarageIndependentTripHistory() {
        val old=TripSummary("drive","Drive",1);val state=TripState(null,null,listOf(old))
        assertEquals(listOf(old),WalkingHandoff.finish(state,walk()).saved)
    }
    @Test fun optInFullSharedCardPreservesWalkingFields() {
        val w=walk();val p=RingCards.publication(RingPublications.trip(w),PersonalState(),listOf(w))
        val decoded=RingCards.trip(JSONObject(p.body),w.id)
        assertEquals("walk",decoded.activity);assertEquals(2000,decoded.steps)
    }
    @Test fun oldSharedCardWithoutWalkingFieldsStillDecodes() {
        val w=walk().copy(activity="drive",steps=null);val p=RingCards.publication(RingPublications.trip(w),PersonalState(),listOf(w))
        val card=JSONObject(p.body);card.getJSONObject("details").remove("activity");card.getJSONObject("details").remove("steps")
        assertEquals("drive",RingCards.trip(card,w.id).activity);assertNull(RingCards.trip(card,w.id).steps)
    }
    @Test fun localDeletionStillPreservesOtherOutings() {
        val drive=TripSummary("drive","Drive",1)
        assertEquals(listOf(drive),CollectionActions.removeTrip(TripState(null,null,listOf(walk(),drive)),"walk1").saved)
    }
    @Test fun walkStatsTextExplainsBackgroundAndStepsNotForegroundOnlyDriving() {
        val text=StatsText.detail(walk(),false)
        assertTrue(text.contains("Steps · 2000"));assertTrue(text.contains("screen-off/background"));assertFalse(text.contains("background time is paused"))
    }
}