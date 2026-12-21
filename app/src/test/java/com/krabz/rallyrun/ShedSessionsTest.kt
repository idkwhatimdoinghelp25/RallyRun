package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShedSessionsTest {
    private fun sample()=ShedSession(title="Cold idle",model="VX",packId=ShedPackSelection.modelId("VX"),engine=ShedEngineScope.NA,
        system=ShedSystemScope.POWERTRAIN,codes="P0117",observations="Only cold; no parts replaced",created=100,updated=101,
        bookmarks=listOf(ShedBookmark(document="doc_source",page=117,sha256="a".repeat(64),label="Factory reference")))
    private fun rejected(action:()->Unit) { try { action();fail("Must fail closed") } catch(expected:IllegalArgumentException) {} }
    @Test fun completePrivateSessionRoundTripsWithoutDroppingNotesOrSourceIdentity() {
        val original=listOf(sample(),sample().copy(id=java.util.UUID.randomUUID().toString(),title="Second visit"))
        assertEquals(original,ShedSessionRules.decode(ShedSessionRules.encode(original)))
    }
    @Test fun differentModelAndEngineReferencesCannotBeRelabelledAsOneSession() {
        rejected { ShedSessionRules.validate(sample().copy(packId=ShedPackSelection.modelId("VT"))) }
        rejected { ShedSessionRules.validate(sample().copy(engine=ShedEngineScope.EARLY_V8)) }
        rejected { ShedSessionRules.validate(sample().copy(packId=ShedRules.PACK,engine=ShedEngineScope.SC)) }
    }
    @Test fun unknownSystemAndBadPageOrHashFailClosed() {
        rejected { ShedSessionRules.validate(sample().copy(system="guess")) }
        for(mark in listOf(sample().bookmarks.single().copy(page=0),sample().bookmarks.single().copy(sha256="bad"),sample().bookmarks.single().copy(document="../../outside")))
            rejected { ShedSessionRules.validate(sample().copy(bookmarks=listOf(mark))) }
    }
    @Test fun limitsRejectInsteadOfSilentlyTrimmingExistingData() {
        rejected { ShedSessionRules.validate(sample().copy(codes="x".repeat(100001))) }
        rejected { ShedSessionRules.validate(sample().copy(observations="x".repeat(12001))) }
        rejected { ShedSessionRules.encode((0..20).map { sample().copy(id=java.util.UUID.randomUUID().toString()) }) }
        val same=sample()
        rejected { ShedSessionRules.encode(listOf(same,same)) }
        rejected { ShedSessionRules.validate(same.copy(bookmarks=same.bookmarks+same.bookmarks)) }
    }
    @Test fun unsupportedSchemaIsNotTreatedAsAnEmptySessionList() {
        val raw=JSONObject(ShedSessionRules.encode(listOf(sample()))).put("schema",2)
        rejected { ShedSessionRules.decode(raw.toString()) }
        rejected { ShedSessionRules.validate(sample().copy(updated=99)) }
    }
    @Test fun systemFamiliesComeFromManualContextNotTheCodePrefix() {
        assertEquals(ShedSystemScope.BRAKES,ShedSystemScope.family("ABS DIAGNOSTIC TROUBLE CODES"))
        assertEquals(ShedSystemScope.RESTRAINTS,ShedSystemScope.family("SUPPLEMENTAL RESTRAINT SYSTEM"))
        assertEquals(ShedSystemScope.BODY,ShedSystemScope.family("BODY CONTROL MODULE"))
        assertEquals(ShedSystemScope.POWERTRAIN,ShedSystemScope.family("SECTION 6C1-2A - DIAGNOSTIC TABLES - V6 ENGINE IMPORTANT: brake notes"))
        assertEquals(ShedSystemScope.POWERTRAIN,ShedSystemScope.family("6C1-2A DIAGNOSTIC TABLES"))
        assertEquals(ShedSystemScope.POWERTRAIN,ShedSystemScope.family("ENGINE MANIFOLD ABSOLUTE PRESSURE"))
        assertEquals(ShedSystemScope.RESTRAINTS,ShedSystemScope.family("SEAT BELT SYSTEM"))
        assertNull(ShedSystemScope.family("SHOCK ABSORBERS"))
        assertNull(ShedSystemScope.family("P0117"));assertFalse(ShedSystemScope.allows(ShedSystemScope.POWERTRAIN,"P0117"))
        assertTrue(ShedSystemScope.allows(ShedSystemScope.ALL,"Unclassified chapter"))
        assertFalse(ShedSystemScope.allows(ShedSystemScope.BODY,"V6 ENGINE"))
    }
}