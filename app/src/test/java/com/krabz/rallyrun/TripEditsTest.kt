package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class TripEditsTest {
    private val trip=TripSummary("id","Ipswich",1000,45000.0,3600000,26.0,4000,3,1,2)
    private fun memory(i: Int=1)=TripMemory("content://photos/$i","image/jpeg","Photo $i")
    @Test fun presentationEditsNeverChangeRecordedNumbersOrIdentity() {
        val t=TripEdits.apply(trip,title="  Ipswich afternoon  ",car="  Forester  ",notes="A memorable drive.",carAsked=true)
        assertEquals("Ipswich afternoon",t.title);assertEquals("Forester",t.car);assertTrue(t.carAsked)
        assertEquals(trip.id,t.id);assertEquals(trip.startedAt,t.startedAt)
        assertEquals(trip.metres,t.metres,0.0);assertEquals(trip.durationMs,t.durationMs)
        assertEquals(trip.peakMps,t.peakMps);assertEquals(trip.fixes,t.fixes)
    }
    @Test fun carCanBeSkippedWithoutPretendingItWasSpecified() {
        val t=TripEdits.apply(trip,car="",carAsked=true)
        assertTrue(t.carAsked);assertEquals("",t.car)
    }
    @Test fun metadataAndMediaLinksRoundTripWithoutFileContents() {
        val t=TripEdits.apply(trip,car="Forester",cover="content://cover/1",notes="The lookout",memories=listOf(memory(),TripMemory("content://videos/2","video/mp4","Lookout.mp4")),carAsked=true)
        val json=TripCodec.encode(t)
        assertEquals(t,TripCodec.decode(json));assertFalse(json.has("track"));assertFalse(json.has("recording"))
        assertFalse(json.has("bytes"));assertFalse(json.has("lat"));assertTrue(json.toString().length < 1500)
    }
    @Test fun legacySummariesLoadWithOptionalFieldsMissing() {
        val old=TripCodec.encode(trip)
        for (key in listOf("car","car_asked","cover","notes","memories")) old.remove(key)
        assertEquals(trip,TripCodec.decode(old))
    }
    @Test fun duplicateMemoryUrisAreDeduplicated() {
        assertEquals(1,TripEdits.apply(trip,memories=listOf(memory(),memory())).memories.size)
    }
    @Test(expected=IllegalArgumentException::class) fun coverCannotBeARemoteTrackingUrl() {
        TripEdits.apply(trip,cover="https://example.com/picture.jpg")
    }
    @Test(expected=IllegalArgumentException::class) fun memoryCannotBeAnArbitraryFilePath() {
        TripEdits.apply(trip,memories=listOf(TripMemory("file:///ungranted/photo","image/jpeg","Photo")))
    }
    @Test(expected=IllegalArgumentException::class) fun attachmentsMustBeImagesOrVideos() {
        TripEdits.apply(trip,memories=listOf(TripMemory("content://docs/1","application/pdf","Document")))
    }
    @Test(expected=IllegalArgumentException::class) fun preventsUnboundedMemoryLinks() {
        TripEdits.apply(trip,memories=(1..13).map { memory(it) })
    }
    @Test(expected=IllegalArgumentException::class) fun blankTitleIsNotSaved() { TripEdits.apply(trip,title="  ") }
    @Test(expected=IllegalArgumentException::class) fun notesHaveABoundedMetadataSize() { TripEdits.apply(trip,notes="x".repeat(8001)) }
    @Test fun unlinkingAMemoryLeavesTheOriginalObjectAndOthersUnchanged() {
        val first=memory(1);val second=memory(2)
        val t=TripEdits.apply(trip,memories=listOf(first,second))
        val changed=TripEdits.apply(t,memories=t.memories.filter { it.uri!=first.uri })
        assertEquals(listOf(second),changed.memories);assertEquals(listOf(first,second),t.memories)
    }
}