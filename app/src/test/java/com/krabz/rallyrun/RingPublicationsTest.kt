package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class RingPublicationsTest {
    @Test fun garageSharingExcludesVinRegistrationAndMedia() {
        val car=GarageCar("car1","Daily",mapOf("make" to "Holden","vin" to "SECRET_VIN","registration" to "SECRET_PLATE","mods" to "New wheels"),
            "content://private/cover",listOf(TripMemory("content://private/video","video/mp4","SECRET_FILENAME")))
        val p=RingPublications.car(car)
        assertTrue(p.body.contains("Holden"));assertTrue(p.body.contains("New wheels"))
        assertFalse(p.body.contains("SECRET"));assertFalse(p.body.contains("content://"))
        assertEquals("car",p.kind);assertEquals("car1",p.sourceId)
    }
    @Test fun profileOnlySharesExplicitTextNotPictures() {
        val p=RingPublications.profile(DriverProfile("Hoss","Hello","Kingaroy","A story","content://avatar","content://banner"))
        assertEquals("Hoss",p.title);assertEquals("Hello\n\nKingaroy\n\nA story",p.body)
        assertFalse(p.body.contains("content://"))
    }
    @Test fun tripSharingExcludesDateSpeedDiagnosticsAndMedia() {
        val trip=TripSummary("t1","Sunday",1234567890123,12500.0,600000,42.123,
            fixes=99,rejected=4,coverUri="content://cover",notes="Great drive",
            memories=listOf(TripMemory("content://private","image/jpeg","SECRET_FILENAME")))
        val p=RingPublications.trip(trip)
        assertEquals("Distance: 12.5 km\n\nDuration: 10 minutes\n\nGreat drive",p.body)
        assertFalse(p.body.contains("1234567890123"));assertFalse(p.body.contains("42.123"))
        assertFalse(p.body.contains("content://"));assertFalse(p.body.contains("SECRET_FILENAME"))
    }
    @Test fun sharingDoesNotMutateLocalModels() {
        val original=GarageCar("c","Car",mapOf("vin" to "keep locally"),"content://photo")
        RingPublications.car(original)
        assertEquals("keep locally",original.fields["vin"]);assertEquals("content://photo",original.cover)
    }
    @Test fun publicationBodiesAreBoundedWithoutDroppingLocalText() {
        val c=GarageCar("c",fields=mapOf("mods" to "x".repeat(32000)))
        assertEquals(20000,RingPublications.car(c).body.length)
        assertEquals(32000,c.fields.getValue("mods").length)
    }
}