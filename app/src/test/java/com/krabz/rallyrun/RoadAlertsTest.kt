package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class RoadAlertsTest {
    private fun camera(lat: Double = -27.0, lon: Double = 152.0, expires: Long = 0) =
        RoadAlert("a",lat,lon,"Test note","camera",100,expires)
    private fun collection(properties: String, coordinates: String = "[152,-27]", geometry: String = "Point") =
        """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"$geometry","coordinates":$coordinates},"properties":$properties}]}"""
    @Test fun validatesCoordinates() {
        assertTrue(RoadAlerts.validPoint(-27.0,152.0))
        assertFalse(RoadAlerts.validPoint(-91.0,0.0))
        assertFalse(RoadAlerts.validPoint(0.0,181.0))
        assertFalse(RoadAlerts.validPoint(Double.NaN,0.0))
        assertFalse(RoadAlerts.validPoint(0.0,Double.POSITIVE_INFINITY))
    }
    @Test fun requiresFreshAccurateFix() {
        assertTrue(RoadAlerts.eligibleFix(1000,20f))
        assertTrue(RoadAlerts.eligibleFix(15000,75f))
        assertFalse(RoadAlerts.eligibleFix(15001,20f))
        assertFalse(RoadAlerts.eligibleFix(-1,20f))
        assertFalse(RoadAlerts.eligibleFix(0,76f))
        assertFalse(RoadAlerts.eligibleFix(0,Float.NaN))
        assertFalse(RoadAlerts.eligibleFix(0,Float.POSITIVE_INFINITY))
    }
    @Test fun temporaryNotesExpireExactlyAtDeadline() {
        assertTrue(camera(expires=1000).active(999))
        assertFalse(camera(expires=1000).active(1000))
        assertFalse(camera(expires=1000).active(2000))
        assertTrue(camera().active(Long.MAX_VALUE))
    }
    @Test fun nearbyUsesFiveHundredMetresNotKilometres() {
        assertEquals(1,RoadAlerts.nearby(listOf(camera()),-27.001,152.0,500).size)
        assertTrue(RoadAlerts.nearby(listOf(camera()),-27.01,152.0,500).isEmpty())
    }
    @Test fun expiredNotesNeverAlert() {
        assertTrue(RoadAlerts.nearby(listOf(camera(expires=500)),-27.0,152.0,500).isEmpty())
    }
    @Test fun nearerNotesAreListedFirst() {
        val far = camera(-27.003).copy(id="far")
        val near = camera(-27.001).copy(id="near")
        assertEquals(listOf("near","far"),RoadAlerts.nearby(listOf(far,near),-27.0,152.0,500).map { it.first.id })
    }
    @Test fun roundTripsSavedNotesWithoutDroppingSourceOrExpiry() {
        val notes = listOf(camera(),camera(expires=2000).copy(id="b",source="Imported file · unverified"))
        assertEquals(notes,RoadAlerts.decode(RoadAlerts.encode(notes)))
    }
    @Test fun importsExplicitCameraWithGeoJsonLongitudeFirst() {
        val note = RoadAlerts.importGeoJson(collection("""{"alert_type":"camera","name":"Named camera"}"""),500).single()
        assertEquals(-27.0,note.latitude,0.0); assertEquals(152.0,note.longitude,0.0)
        assertEquals("Named camera",note.label)
        assertTrue(note.source.contains("unverified")); assertEquals(0L,note.expiresAt)
    }
    @Test fun acceptsExplicitOsmCameraTags() {
        assertEquals(1,RoadAlerts.importGeoJson(collection("""{"highway":"speed_camera"}"""),500).size)
        assertEquals(1,RoadAlerts.importGeoJson(collection("""{"enforcement":"maxspeed"}"""),500).size)
    }
    @Test(expected=IllegalArgumentException::class) fun arbitraryPointsAreNotCameras() {
        RoadAlerts.importGeoJson(collection("""{"name":"Not evidence of a camera"}"""),500)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsInvalidCoordinates() {
        RoadAlerts.importGeoJson(collection("""{"alert_type":"camera"}""","[999,-27]"),500)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsNonPointGeometry() {
        RoadAlerts.importGeoJson(collection("""{"alert_type":"camera"}""","[[152,-27],[153,-28]]","LineString"),500)
    }
    @Test(expected=IllegalArgumentException::class) fun requiresFeatureCollection() {
        RoadAlerts.importGeoJson("""{"type":"Point","coordinates":[152,-27]}""",500)
    }
    @Test fun repeatedFileCoordinatesHaveStableIdsForDeduplication() {
        val file = collection("""{"alert_type":"speed_camera"}""")
        assertEquals(RoadAlerts.importGeoJson(file,500).single().id,RoadAlerts.importGeoJson(file,1000).single().id)
    }
    @Test(expected=IllegalArgumentException::class) fun doesNotImportAllegedLivePoliceReportsAsFixedCameras() {
        RoadAlerts.importGeoJson(collection("""{"alert_type":"police"}"""),500)
    }
    @Test fun noNotesDoesNotProduceWarnings() {
        assertTrue(RoadAlerts.nearby(emptyList(),-27.0,152.0,500).isEmpty())
    }
}