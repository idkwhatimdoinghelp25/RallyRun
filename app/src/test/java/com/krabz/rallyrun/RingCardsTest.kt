package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RingCardsTest {
    private val trip=TripSummary("trip","servo",1797141600000L,1220.0,122000,94.1/3.6,fixes=10,rejected=2,gaps=1,pauses=3,car="vx",coverUri="content://trip-cover",notes="A note")
    private val car=GarageCar("car","The rig",mapOf("make" to "holden","model" to "VX commodore","vin" to "visible VIN","registration" to "visible plate","mods" to "Mace CAI"),"content://car-cover")
    private val state=PersonalState(DriverProfile("Krabz","Tag","Town","Bio","content://avatar","content://banner"),listOf(car))
    private fun tripCard(t: TripSummary=trip)=RingCards.publication(RingPublications.trip(t),state,listOf(t))
    private fun carCard(c: GarageCar=car)=RingCards.publication(RingPublications.car(c),state.copy(cars=listOf(c)),emptyList())
    @Test fun separateCollectionButtons() { assertEquals("Trips",RingCards.category("trip"));assertEquals("Garage",RingCards.category("car"));assertEquals("Profile",RingCards.category("profile")) }
    @Test fun tripMeasurementsMatchLocalModel() {
        val p=tripCard();val restored=RingCards.trip(RingCards.decode(p.body,"trip")!!,"trip")
        assertEquals(trip.startedAt,restored.startedAt);assertEquals(122000,restored.durationMs)
        assertEquals(trip.metres,restored.metres,0.0);assertEquals(trip.peakMps!!,restored.peakMps!!,0.0)
        assertEquals(trip.averageMps!!,restored.averageMps!!,0.0);assertEquals(trip.car,restored.car);assertEquals(trip.notes,restored.notes)
        assertEquals(trip.fixes,restored.fixes);assertEquals(trip.rejected,restored.rejected);assertEquals(trip.gaps,restored.gaps);assertEquals(trip.pauses,restored.pauses)
    }
    @Test fun insufficientGpsRemainsMissingNotZero() {
        val p=tripCard(trip.copy(fixes=1,peakMps=null));val t=RingCards.trip(RingCards.decode(p.body,"trip")!!,"trip")
        assertNull(t.averageMps);assertNull(t.peakMps)
    }
    @Test fun fullGarageFieldsPreservedIncludingVisibleIdentifiers() {
        val p=carCard();assertEquals(car.fields,RingCards.car(RingCards.decode(p.body,"car")!!,"car").fields)
    }
    @Test fun unknownGarageFieldsNotSerialized() {
        val p=carCard(car.copy(fields=car.fields+("internal" to "private diagnostic")))
        assertFalse(p.body.contains("private diagnostic"))
    }
    @Test fun profileDisplayedTextPreserved() {
        val p=RingCards.publication(RingPublications.profile(state.profile),state,emptyList());val d=RingCards.decode(p.body,"profile")!!.getJSONObject("details")
        assertEquals("Krabz",d.getString("name"));assertEquals("Tag",d.getString("tagline"));assertEquals("Town",d.getString("location"));assertEquals("Bio",d.getString("bio"))
    }
    @Test fun localUrisNeverInRemoteBody() { assertFalse(tripCard().body.contains("content://"));assertFalse(carCard().body.contains("content://")) }
    @Test fun tripCoverAutomaticallyIncluded() { assertEquals("Trip cover",RingCards.sources(tripCard(),state,listOf(trip)).single().choice.label) }
    @Test fun carCoverAutomaticallyIncluded() { assertEquals("content://car-cover",RingCards.sources(carCard(),state,listOf(trip)).single().choice.uri) }
    @Test fun profileBannerAndAvatarIncluded() {
        val p=RingPublications.profile(state.profile)
        assertEquals(listOf("banner","avatar"),RingCards.sources(p,state,emptyList()).map { it.role })
    }
    @Test fun noCrossItemMedia() { assertFalse(RingCards.sources(tripCard(),state,listOf(trip)).any { it.choice.uri==car.cover }) }
    @Test fun linkedMemoriesIncludedWithNames() {
        val t=trip.copy(memories=listOf(TripMemory("content://video","video/mp4","My clip")))
        val sources=RingCards.sources(tripCard(t),state,listOf(t))
        assertEquals(2,sources.size);assertEquals("memory",sources.last().role);assertEquals("My clip",sources.last().choice.label)
    }
    @Test fun sameCoverCanAlsoBeAMemoryWithoutExtraSlot() {
        val t=trip.copy(memories=listOf(TripMemory(trip.coverUri,"image/jpeg","Cover memory")))
        val sources=RingCards.sources(tripCard(t),state,listOf(t))
        assertEquals(2,sources.size);assertEquals(1,sources.distinctBy { it.choice.uri }.size)
    }
    @Test(expected=IllegalArgumentException::class) fun unsupportedMediaNotSilentlyDropped() {
        val t=trip.copy(memories=listOf(TripMemory("content://avi","video/avi","AVI")))
        RingCards.sources(tripCard(t),state,listOf(t))
    }
    @Test(expected=IllegalArgumentException::class) fun remoteUriRejected() {
        val t=trip.copy(coverUri="https://example.invalid/private.jpg")
        RingCards.sources(tripCard(t),state,listOf(t))
    }
    @Test(expected=IllegalArgumentException::class) fun moreThanEightMediaRejected() {
        val t=trip.copy(memories=(1..8).map { TripMemory("content://$it","image/jpeg","$it") })
        RingCards.sources(tripCard(t),state,listOf(t))
    }
    @Test(expected=IllegalArgumentException::class) fun oversizedTextNotSilentlyTruncated() { carCard(car.copy(fields=mapOf("mods" to "x".repeat(32000)))) }
    @Test(expected=IllegalStateException::class) fun missingTripNeverReplacedWithEmptySnapshot() { RingCards.publication(RingPublications.trip(trip),state,emptyList()) }
    @Test fun oldPlainTextReadableAsLegacy() { assertNull(RingCards.decode("Distance: 1.2 km","trip")) }
    @Test fun wrongKindRejected() { assertNull(RingCards.decode(tripCard().body,"car")) }
    @Test fun futureVersionNotMisinterpreted() { assertNull(RingCards.decode(JSONObject(tripCard().body).put("version",99).toString(),"trip")) }
    @Test fun coverComesFromItsExplicitRoleNotFirstPhoto() {
        val d=JSONObject(tripCard().body).put("media",JSONArray().put(JSONObject().put("id","memory").put("role","memory")).put(JSONObject().put("id","cover").put("role","cover")))
        assertEquals("cover",RingCards.cover(d))
    }
    @Test fun publishingDoesNotChangeLocalCoverOrMeasurements() { tripCard();carCard();assertEquals("content://trip-cover",trip.coverUri);assertEquals("content://car-cover",car.cover);assertEquals(122000,trip.durationMs) }
}