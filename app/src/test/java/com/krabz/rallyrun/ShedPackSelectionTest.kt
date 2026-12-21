package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class ShedPackSelectionTest {
    private fun pack(id:String,model:String="VX",map:String?=null)=ShedInstalledPack(id,"Test $id",model,"pack-00000000-0000-0000-0000-000000000001",map)
    @Test fun explicitlySelectedIdentityWinsRegardlessOfListOrder() {
        val vx=pack("vx",map=ShedPackSelection.VX_MAP);val vt=pack("vt","VT")
        assertEquals(vt,ShedPackSelection.resolve("vt",listOf(vx,vt)))
        assertEquals(vx,ShedPackSelection.resolve("vx",listOf(vt,vx)))
    }
    @Test fun absentOrStaleSelectionDoesNotFallBackToVxOrFirstPack() {
        val installed=listOf(pack("vx",map=ShedPackSelection.VX_MAP))
        assertNull(ShedPackSelection.resolve(null,installed))
        assertNull(ShedPackSelection.resolve("removed-pack",installed))
    }
    @Test fun selectionHasNoOnePackPerMakeLimit() {
        val installed=(1..17).map { pack("commy-$it") }+(1..40).map { pack("falcon-$it","Falcon") }
        for(p in installed) assertEquals(p,ShedPackSelection.resolve(p.id,installed))
        assertEquals(57,installed.size)
    }
    @Test fun missingOrDifferentCodeCapabilityNeverBorrowsVxMap() {
        for(p in listOf(pack("vt","VT"),pack("vy","VY"),pack("falcon","Falcon"),pack("unknown",map="future-map"))) assertFalse(ShedPackSelection.hasCodeMap(p))
        assertFalse(ShedPackSelection.hasCodeMap(null))
        assertTrue(ShedPackSelection.hasCodeMap(pack("vx",map=ShedPackSelection.VX_MAP)))
    }
    @Test(expected=IllegalArgumentException::class) fun duplicateIdentitiesFailInsteadOfChoosingArbitrarily() {
        ShedPackSelection.resolve("vx",listOf(pack("vx"),pack("vx")))
    }
    @Test fun legacyAndFullVxAreSeparateSelections() {
        val full=pack("full",map=ShedPackSelection.VX_MAP)
        val legacy=full.copy(id="legacy",legacy=true)
        assertTrue(ShedPackSelection.canUseVxLibrary(full));assertFalse(ShedPackSelection.canUseVxLibrary(legacy))
        assertEquals(legacy,ShedPackSelection.resolve("legacy",listOf(full,legacy)))
    }
}