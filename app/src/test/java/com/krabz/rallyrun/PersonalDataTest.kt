package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PersonalDataTest {
    private fun media(i: Int=1)=TripMemory("content://photos/$i","image/jpeg","Photo $i")
    @Test fun newProfileAndGarageAreEmptyNotInvented() {
        val s=PersonalState();assertEquals("",s.profile.name);assertEquals("",s.profile.bio);assertTrue(s.cars.isEmpty())
        assertEquals(s,PersonalCodec.decode(PersonalCodec.encode(s)))
    }
    @Test fun absolutelyNoCarDescriptionIsRequired() {
        val c=PersonalEdits.car(GarageCar("car1"));assertEquals("Untitled car",c.title);assertTrue(c.fields.isEmpty())
    }
    @Test fun vxCommyAndTwoLinesIsACompleteValidEntry() {
        val c=PersonalEdits.car(GarageCar("car1","vx commy",mapOf("info" to "My daily\nStill going strong", "vin" to "", "year" to "   ")))
        assertEquals("vx commy",c.name);assertEquals(setOf("info"),c.fields.keys);assertFalse(c.fields.containsKey("vin"))
    }
    @Test fun detailedCivicWithLongModsAndAllSpecsRoundTrips() {
        val fields=GarageFields.labels.keys.associateWith { if (it=="mods") "Suspension\nIntake\n".repeat(500) else "User supplied $it" }
        val c=GarageCar("civic","Jarrod's Civic",fields,"content://cover/1",listOf(media(),TripMemory("content://video/2","video/mp4","Exhaust.mp4")))
        val s=PersonalState(cars=listOf(c));assertEquals(s,PersonalCodec.decode(PersonalCodec.encode(s)))
    }
    @Test fun yearAndVinAreOptionalFreeTextNotValidatedFormats() {
        val c=PersonalEdits.car(GarageCar("1",fields=mapOf("year" to "early nineties?", "vin" to "my own note")))
        assertEquals("early nineties?",c.fields["year"]);assertEquals("my own note",c.fields["vin"])
    }
    @Test fun fullyCustomProfileRoundTrips() {
        val p=DriverProfile("Hoss","Built not bought","Kingaroy","My story\nMy words","content://avatar/1","content://banner/2")
        val s=PersonalState(p);assertEquals(s,PersonalCodec.decode(PersonalCodec.encode(s)))
    }
    @Test fun blankProfileAndClearedFieldsAreAllowed() {
        assertEquals(DriverProfile(),PersonalEdits.profile(DriverProfile("   ")))
    }
    @Test fun mediaUrisDeduplicateWithoutDroppingDistinctFiles() {
        assertEquals(listOf(media(1),media(2)),PersonalEdits.media(listOf(media(1),media(1),media(2))))
    }
    @Test fun mediaIsOnlyMetadataNoFileBytesOrGps() {
        val json=PersonalCodec.encode(PersonalState(cars=listOf(GarageCar("1",memories=listOf(media())))))
        assertTrue(json.length<1500);assertFalse(json.contains("base64"));assertFalse(json.contains("latitude"));assertFalse(json.contains("recording"))
    }
    @Test fun editingOneCarDoesNotChangeOtherCarsOrTheProfile() {
        val first=GarageCar("one","vx commy");val second=GarageCar("two","Civic")
        val original=PersonalState(DriverProfile("Hoss"),listOf(first,second))
        val changed=original.copy(cars=original.cars.map { if (it.id=="one") PersonalEdits.car(it.copy(fields=mapOf("mods" to "New wheels"))) else it })
        val reloaded=PersonalCodec.decode(PersonalCodec.encode(changed))
        assertEquals(second,reloaded.cars[1]);assertEquals(original.profile,reloaded.profile);assertTrue(original.cars[0].fields.isEmpty())
    }
    @Test fun unlinkingOnlyChangesTheSelectedReference() {
        val original=GarageCar("1",cover="content://photos/1",memories=listOf(media(1),media(2)))
        val c=PersonalEdits.car(original.copy(cover="",memories=original.memories.filter { it.uri!=media(1).uri }))
        assertEquals(listOf(media(2)),c.memories);assertEquals(2,original.memories.size);assertEquals("content://photos/1",original.cover)
    }
    @Test fun duplicateCarNamesAreFineBecauseIdsDiffer() {
        assertEquals(2,PersonalEdits.state(PersonalState(cars=listOf(GarageCar("1","Civic"),GarageCar("2","Civic")))).cars.size)
    }
    @Test(expected=IllegalArgumentException::class) fun duplicateIdsAreRejectedNotOverwritten() {
        PersonalEdits.state(PersonalState(cars=listOf(GarageCar("1"),GarageCar("1"))))
    }
    @Test(expected=IllegalArgumentException::class) fun remoteProfileImageIsRejected() {
        PersonalEdits.profile(DriverProfile(avatar="https://example.com/tracker.jpg"))
    }
    @Test(expected=IllegalArgumentException::class) fun rawFilePathIsRejected() {
        PersonalEdits.car(GarageCar("1",cover="file:///private/photo.jpg"))
    }
    @Test(expected=IllegalArgumentException::class) fun documentIsNotAnImageOrVideo() {
        PersonalEdits.media(listOf(TripMemory("content://doc/1","application/pdf","Doc")))
    }
    @Test(expected=IllegalArgumentException::class) fun mediaLinksAreBounded() {
        PersonalEdits.media((1..25).map { media(it) })
    }
    @Test(expected=IllegalArgumentException::class) fun modsHaveAGenerousButBoundedSize() {
        PersonalEdits.car(GarageCar("1",fields=mapOf("mods" to "x".repeat(32001))))
    }
    @Test(expected=IllegalArgumentException::class) fun biographySizeIsBounded() {
        PersonalEdits.profile(DriverProfile(bio="x".repeat(16001)))
    }
    @Test(expected=IllegalArgumentException::class) fun carCountIsBoundedWithoutPruning() {
        PersonalEdits.state(PersonalState(cars=(1..201).map { GarageCar("$it") }))
    }
    @Test(expected=IllegalArgumentException::class) fun unknownSchemaVersionIsRejected() {
        val root=JSONObject(PersonalCodec.encode(PersonalState()));root.put("version",2);PersonalCodec.decode(root.toString())
    }
    @Test(expected=IllegalArgumentException::class) fun nonStringCarDetailIsNotSilentlyCoerced() {
        val root=JSONObject(PersonalCodec.encode(PersonalState(cars=listOf(GarageCar("1")))))
        root.getJSONArray("cars").getJSONObject(0).getJSONObject("fields").put("vin",123)
        PersonalCodec.decode(root.toString())
    }
    @Test(expected=Exception::class) fun damagedSavedMetadataIsNotAnEmptyGarage() { PersonalCodec.decode("broken json") }
    @Test(expected=Exception::class) fun malformedCarArrayIsNotSilentlyDropped() {
        val root=JSONObject(PersonalCodec.encode(PersonalState()));root.put("cars",false);PersonalCodec.decode(root.toString())
    }
    @Test fun oldTripMetadataAndMeasurementsRemainUnchanged() {
        val trip=TripSummary("old","Ipswich",1234,15000.0,3600000,20.0,100,car="Forester",notes="My drive")
        PersonalCodec.decode(PersonalCodec.encode(PersonalState(cars=listOf(GarageCar("new","vx commy")))))
        assertEquals(trip,TripCodec.decode(TripCodec.encode(trip)))
    }
    @Test fun newMediaRequestCodesDoNotOverlapTripsOrMusic() {
        for (code in listOf(50,51,52,61,62)) assertFalse(PersonalMedia.accepts(code))
        for (code in 63..66) assertTrue(PersonalMedia.accepts(code))
    }
}