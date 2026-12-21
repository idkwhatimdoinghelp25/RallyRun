package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ShedEngineScopeTest {
    private fun asset(name:String):JSONObject {
        val folder=File("src/main/assets/shed").takeIf { it.isDirectory } ?: File("app/src/main/assets/shed")
        return JSONObject(File(folder,name).readText())
    }
    private fun catalog(model:String)=asset("model-${model.lowercase()}.json")
    private fun register(model:String)=ShedManualRegister(catalog(model),asset("dtc-${model.lowercase()}.json"))
    @Test fun vxP0117KeepsEachEngineFamilySeparateWithoutDeletingAnyEvidence() {
        val register=register("VX");val scope=ShedEngineScope(catalog("VX"))
        val rows=register.entries("P0117")
        assertEquals(3,rows.size)
        assertEquals(1,rows.count { scope.allows(it,ShedEngineScope.NA) })
        assertEquals(2,rows.count { scope.allows(it,ShedEngineScope.V8) })
        assertEquals(0,rows.count { scope.allows(it,ShedEngineScope.SC) })
        assertTrue(rows.filter { scope.allows(it,ShedEngineScope.NA) }.all { it.source.contains("sect6v6/") })
    }
    @Test fun numericSuperchargedCodesNeverSupplyNaturallyAspiratedMeanings() {
        val scope=ShedEngineScope(catalog("VX"));val rows=register("VX").entries("31")
        assertEquals(1,rows.count { scope.allows(it,ShedEngineScope.SC) })
        assertFalse(rows.any { scope.allows(it,ShedEngineScope.NA) })
        assertFalse(rows.any { scope.allows(it,ShedEngineScope.V8) })
    }
    @Test fun unsetUnknownAndUnsupportedEngineSelectionsFailClosed() {
        for(model in listOf("VT","VX","VY")) {
            val scope=ShedEngineScope(catalog(model));val row=register(model).entries("12").first()
            assertFalse(scope.allows(row,null));assertFalse(scope.allows(row,"guess"))
            assertFalse(scope.allows("missing-document",ShedEngineScope.NA))
        }
        assertFalse(ShedEngineScope.choices("VX").any { it.id==ShedEngineScope.EARLY_V8 })
    }
    @Test fun sharedBodySystemsRemainAvailableButUnresolvedRowsAreNotConfirmedMatches() {
        val cat=catalog("VY");val docs=cat.getJSONArray("documents");val scope=ShedEngineScope(cat)
        val body=(0 until docs.length()).map { docs.getJSONObject(it) }.first { it.getString("source")=="VY COMMODORE/SECTION 1/VY1A1.pdf" }
        for(choice in ShedEngineScope.choices("VY")) assertTrue(scope.allows(body.getString("id"),choice.id))
        val unresolved=register("VY").entries("73").filter { it.contextWarning.isNotBlank() }
        assertTrue(unresolved.isNotEmpty())
        for(choice in ShedEngineScope.choices("VY")) assertFalse(unresolved.any { scope.allows(it,choice.id) })
        assertTrue(ShedEngineScope.families("VX","unreviewed.pdf","ENGINE WIRING").isEmpty())
        assertTrue(ShedEngineScope.families("VX","mixed.pdf","V6 AND V8 POWERTRAIN").isEmpty())
    }
    @Test fun vtOriginalAndGenIiiV8DoNotSharePowertrainCodeRows() {
        val scope=ShedEngineScope(catalog("VT"));val rows=register("VT")
        val original=rows.codes.flatMap { rows.entries(it) }.first { it.source=="vtcomm1/sect-6c22a.pdf" }
        val gen3=rows.codes.flatMap { rows.entries(it) }.first { it.source=="vtcomm2/engine/sect6c32a1.pdf" }
        assertTrue(scope.allows(original,ShedEngineScope.EARLY_V8));assertFalse(scope.allows(original,ShedEngineScope.V8))
        assertTrue(scope.allows(gen3,ShedEngineScope.V8));assertFalse(scope.allows(gen3,ShedEngineScope.EARLY_V8))
    }
}