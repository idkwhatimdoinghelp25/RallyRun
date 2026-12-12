package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test
import org.json.JSONArray
import org.json.JSONObject

class AustraliaCamerasTest {
    private fun node(id: Int = 42, tags: String = "\"highway\":\"speed_camera\"") =
        """{"type":"node","id":$id,"lat":-27.0,"lon":152.0,"tags":{$tags}}"""
    private fun response(nodes: String = node()) =
        """{"osm3s":{"timestamp_osm_base":"2026-12-12T00:00:00Z"},"elements":[$nodes]}"""
    @Test fun parsesCoordinatesWithOsmIdentityAndAttribution() {
        val snapshot = AustraliaCameras.parse(response(),100)
        val note = snapshot.points.single()
        assertEquals("osm:node:42",note.id)
        assertEquals(-27.0,note.latitude,0.0); assertEquals(152.0,note.longitude,0.0)
        assertTrue(note.source.contains("OpenStreetMap")); assertTrue(note.source.contains("ODbL"))
        assertEquals("camera",note.kind); assertEquals(0L,note.expiresAt)
        assertEquals(100L,snapshot.downloadedAt)
        assertEquals("2026-12-12T00:00:00Z",snapshot.osmTimestamp)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsHttp200ErrorPages() {
        AustraliaCameras.parse("<html>Database unavailable</html>",100)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsPartialOverpassTimeoutEvenWithCameraPoints() {
        val text = JSONObject(response()).put("remark","runtime error: Query timed out").toString()
        AustraliaCameras.parse(text,100)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsEmptyDatasetInsteadOfClearingCache() {
        AustraliaCameras.parse(response(""),100)
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsMissingDataset() {
        AustraliaCameras.parse("{}",100)
    }
    @Test(expected=IllegalArgumentException::class) fun arbitraryCameraOrPoliceTagsAreNotFixedCameraEvidence() {
        AustraliaCameras.parse(response(node(tags="\"police\":\"yes\"")),100)
    }
    @Test(expected=IllegalArgumentException::class) fun invalidCoordinatesCannotBecomeWarnings() {
        AustraliaCameras.parse(response().replace("-27.0","-999.0"),100)
    }
    @Test fun deduplicatesByOsmNodeIdNotDisplayName() {
        val snapshot = AustraliaCameras.parse(response(node()+","+node()+","+node(43)),100)
        assertEquals(2,snapshot.points.size)
    }
    @Test fun namedCameraAndRefHaveUsefulLabels() {
        assertEquals("Named camera",AustraliaCameras.parse(response(node(tags="\"highway\":\"speed_camera\",\"name\":\"Named camera\"")),100).points.single().label)
        assertEquals("ABC",AustraliaCameras.parse(response(node(tags="\"highway\":\"speed_camera\",\"ref\":\"ABC\"")),100).points.single().label)
    }
    @Test fun boundsLongLabels() {
        val tags = "\"highway\":\"speed_camera\",\"name\":\""+"a".repeat(100)+"\""
        assertEquals(80,AustraliaCameras.parse(response(node(tags=tags)),100).points.single().label.length)
    }
    @Test(expected=IllegalArgumentException::class) fun oversizedDatasetIsRejectedNotTruncated() {
        val elements = JSONArray()
        repeat(AustraliaCameras.LIMIT+1) { elements.put(JSONObject(node(it+1))) }
        AustraliaCameras.parse(JSONObject().put("elements",elements).toString(),100)
    }
    @Test fun downloadedCacheCanRoundTripBeyondPersonalNoteLimit() {
        val snapshot = AustraliaCameras.parse(response((1..2001).joinToString(",") { node(it) }),100)
        assertEquals(2001,snapshot.points.size)
        assertEquals(snapshot.points,RoadAlerts.decode(RoadAlerts.encode(snapshot.points),AustraliaCameras.LIMIT))
        assertEquals(RoadAlerts.LIMIT,RoadAlerts.decode(RoadAlerts.encode(snapshot.points)).size)
    }
}