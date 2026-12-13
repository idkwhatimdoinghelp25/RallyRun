package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CollectionActionsTest {
    private fun trip(id: String="trip1")=TripSummary(id,"Same title",123L,metres=456.0,durationMs=1000,car="Civic",coverUri="content://photos/shared",memories=listOf(TripMemory("content://photos/shared","image/jpeg","Photo")))
    private fun car(id: String="car1")=GarageCar(id,"Same name",cover="content://photos/shared")
    private fun post(kind: String="trip",source: String="one",owner: String="me",shared: Boolean=true)=JSONObject()
        .put("id","$owner-$kind-$source").put("owner_id",owner).put("kind",kind).put("source_id",source).put("is_shared",shared)
    @Test fun removingTripIsByIdNotName() {
        val a=trip();val b=trip("trip2");val before=TripState(null,null,listOf(a,b))
        assertEquals(listOf(b),CollectionActions.removeTrip(before,a.id).saved);assertEquals(2,before.saved.size)
    }
    @Test fun removingLastTripLeavesAnEmptyRoadbook() {
        assertTrue(CollectionActions.removeTrip(TripState(null,null,listOf(trip())),"trip1").saved.isEmpty())
    }
    @Test fun removingTripPreservesActiveRecording() {
        val active=trip("active");val state=TripState(active,null,listOf(trip()))
        assertEquals(active,CollectionActions.removeTrip(state,"trip1").active)
    }
    @Test fun removingTripPreservesPendingSummary() {
        val pending=trip("pending");val state=TripState(null,pending,listOf(trip()))
        assertEquals(pending,CollectionActions.removeTrip(state,"trip1").pending)
    }
    @Test(expected=IllegalArgumentException::class) fun activeTripCannotBeRemoved() {
        CollectionActions.removeTrip(TripState(trip(),null,listOf(trip())),"trip1")
    }
    @Test(expected=IllegalArgumentException::class) fun pendingTripCannotBeRemoved() {
        CollectionActions.removeTrip(TripState(null,trip(),listOf(trip())),"trip1")
    }
    @Test(expected=IllegalArgumentException::class) fun unknownTripFailsNotDeletesSomethingElse() {
        CollectionActions.removeTrip(TripState(null,null,listOf(trip())),"missing")
    }
    @Test fun tripRemovalRoundTripsWithoutChangingOtherMeasurementsOrLinks() {
        val kept=trip("kept");val state=CollectionActions.removeTrip(TripState(null,null,listOf(trip(),kept)),"trip1")
        assertEquals(listOf(kept),TripCodec.decodeList(TripCodec.encodeList(state.saved)))
    }
    @Test fun removingCarIsByIdNotName() {
        val first=car();val second=car("car2");val before=PersonalState(cars=listOf(first,second))
        assertEquals(listOf(second),CollectionActions.removeCar(before,first.id).cars);assertEquals(2,before.cars.size)
    }
    @Test fun removingLastCarLeavesAnEmptyGarage() {
        assertTrue(CollectionActions.removeCar(PersonalState(cars=listOf(car())),"car1").cars.isEmpty())
    }
    @Test fun removingCarPreservesProfileAndOtherCarMedia() {
        val kept=car("car2");val profile=DriverProfile("Hoss",avatar="content://photos/shared")
        val changed=CollectionActions.removeCar(PersonalState(profile,listOf(car(),kept)),"car1")
        assertEquals(PersonalState(profile,listOf(kept)),PersonalCodec.decode(PersonalCodec.encode(changed)))
    }
    @Test(expected=IllegalArgumentException::class) fun unknownCarFailsWithoutReplacingGarage() {
        CollectionActions.removeCar(PersonalState(cars=listOf(car())),"unknown")
    }
    @Test fun hiddenTripsLeaveOwnersSharedCollection() {
        assertTrue(CollectionActions.shared(listOf(post(shared=false)),"me").isEmpty())
    }
    @Test fun hiddenCarsLeaveOwnersSharedCollection() {
        assertTrue(CollectionActions.shared(listOf(post(kind="car",shared=false)),"me").isEmpty())
    }
    @Test fun sharedCountsExcludeHiddenAndOtherOwners() {
        val visible=post();val hidden=post(kind="car",shared=false);val other=post(owner="friend")
        assertEquals(listOf(visible),CollectionActions.shared(listOf(visible,hidden,other),"me"))
    }
    @Test fun cloudUnshareSelectionRequiresKindSourceAndOwner() {
        val wanted=post();val candidates=listOf(wanted,post(owner="friend"),post(kind="car"),post(source="two"),post(shared=false))
        assertEquals(listOf(wanted),CollectionActions.matching(candidates,"me","trip","one"))
    }
    @Test fun unsharingCarDoesNotSelectTripWithSameSourceId() {
        val wanted=post(kind="car")
        assertEquals(listOf(wanted),CollectionActions.matching(listOf(post(),wanted),"me","car","one"))
    }
    @Test fun resharedItemReturnsOnce() {
        val p=post(shared=false);assertTrue(CollectionActions.shared(listOf(p),"me").isEmpty())
        p.put("is_shared",true);assertEquals(1,CollectionActions.shared(listOf(p),"me").size)
    }
    @Test fun missingSharedFlagDefaultsToPrivate() {
        val p=post();p.remove("is_shared");assertTrue(CollectionActions.shared(listOf(p),"me").isEmpty())
    }
    @Test(expected=IllegalArgumentException::class) fun deletionCannotTargetProfileOrAllKinds() {
        CollectionActions.matching(listOf(post()),"me","profile","one")
    }
    @Test(expected=IllegalArgumentException::class) fun blankIdCannotRemoveLocalTrip() {
        CollectionActions.removeTrip(TripState(null,null,listOf(trip())),"")
    }
    @Test(expected=IllegalArgumentException::class) fun blankIdCannotRemoveLocalCar() {
        CollectionActions.removeCar(PersonalState(cars=listOf(car())),"")
    }
}