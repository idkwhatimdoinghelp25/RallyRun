package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ShedCodeIndexTest {
    private fun asset(name:String):JSONObject {
        val folder=File("src/main/assets/shed").takeIf { it.isDirectory } ?: File("app/src/main/assets/shed")
        return JSONObject(File(folder,name).readText())
    }
    private fun catalog(model:String)=asset("model-${model.lowercase()}.json")
    private fun data(model:String)=asset("codes-${model.lowercase()}.json")
    private fun index(model:String)=ShedCodeIndex(catalog(model),data(model))
    private fun pack(model:String)=ShedInstalledPack(ShedPackSelection.modelId(model),"Holden $model",model,"pack-test")
    private fun rejected(action:()->Unit) {
        var rejected=false
        try { action() } catch(_:IllegalArgumentException) { rejected=true }
        assertTrue("Expected an invalid index/link to be rejected",rejected)
    }
    @Test fun tokensAreBoundedDeduplicatedAndNumericReportsNeedDtcContext() {
        assertEquals(listOf("P0300","31","B1009","U0100"),ShedCodeQuery.codes("p0300, DTC (31), b1009; P0300 u0100"))
        assertEquals(listOf("12","31"),ShedCodeQuery.codes("12, 31; 12"))
        assertEquals(listOf("P0101"),ShedCodeQuery.codes("year 2002 voltage 12 mileage 31 XP0300ZZ P0101"))
        assertTrue(ShedCodeQuery.codes("No faults stated, 31 kilometres").isEmpty())
    }
    @Test fun reportsHaveAOneHundredUniqueCodeLimit() {
        assertEquals(100,ShedCodeQuery.codes((0..120).joinToString(" ") { "P%04X".format(it) }).size)
    }
    @Test fun generalReferenceIncludesP0300WithoutClaimingManufacturerOrModuleMeanings() {
        val reference=ShedGeneralCodes(asset("general-obd.json"))
        assertEquals(1970,reference.size)
        assertEquals("Random/Multiple Cylinder Misfire Detected",reference.meaning("p0300"))
        for(code in listOf("P1100","B1009","C0035","U0100","31","P0000")) assertNull(reference.meaning(code))
        assertTrue(reference.meaning("P0420")!!.contains("Catalyst"))
    }
    @Test fun allThreeIndexesMatchTheirOwnCompleteCatalogs() {
        for((model,count,pages) in listOf(Triple("VT",286,8084),Triple("VX",463,4447),Triple("VY",678,12726))) {
            val index=index(model)
            assertEquals(count,index.documentsScanned);assertEquals(pages,index.pagesScanned)
            assertTrue(index.accepts(pack(model)));assertTrue(index.pages("P0101").isNotEmpty())
        }
    }
    @Test fun p0300IsNotGivenAnInventedFactoryProcedureInAnyPack() {
        for(model in listOf("VT","VX","VY")) assertTrue(index(model).pages("P0300").isEmpty())
    }
    @Test fun vxSearchIncludesV8AndSuperchargedChaptersNotJustTheOldNaV6Map() {
        val index=index("VX")
        assertTrue(index.pages("P0101").any { it.source.contains("sect6v8/") })
        assertTrue(index.pages("31").any { it.source.contains("sect6sc/") })
        assertTrue(index.pages("P0101").size>12)
        assertFalse(index.pages("P0101").first().source.contains("/Index/"))
        assertTrue(index.pages("P0101").first().labelled)
    }
    @Test fun vyBodyReferencesAreNotBorrowedIntoVtOrVx() {
        assertTrue(index("VY").pages("B1009").isNotEmpty())
        assertTrue(index("VT").pages("B1009").isEmpty());assertTrue(index("VX").pages("B1009").isEmpty())
    }
    @Test fun linksRequireSelectedModelIdentityAndARealIndexedPage() {
        val index=index("VX");val hit=index.pages("P0101").first()
        index.requirePage(pack("VX"),hit.document,hit.page)
        rejected { index.requirePage(pack("VT"),hit.document,hit.page) }
        rejected { index.requirePage(pack("VX").copy(legacy=true),hit.document,hit.page) }
        rejected { index.requirePage(pack("VX"),"unknown",1) }
        rejected { index.requirePage(pack("VX"),hit.document,0) }
    }
    @Test fun changedSourcePdfIdentityAndWrongModelAreRejected() {
        val changed=catalog("VX")
        changed.getJSONArray("documents").getJSONObject(0).put("sha256","a".repeat(64))
        rejected { ShedCodeIndex(changed,data("VX")) }
        rejected { ShedCodeIndex(catalog("VT"),data("VX")) }
    }
    @Test fun outOfRangePagesAndUnknownDocumentsCannotCreateLinks() {
        for(page in listOf(0,999999)) {
            val data=data("VX")
            data.getJSONObject("codes").getJSONArray("P0101").getJSONObject(0).getJSONArray("pages").put(0,page)
            rejected { ShedCodeIndex(catalog("VX"),data) }
        }
        val data=data("VX")
        data.getJSONObject("codes").getJSONArray("P0101").getJSONObject(0).put("doc","unknown")
        rejected { ShedCodeIndex(catalog("VX"),data) }
    }
    @Test fun labelledPagesMustBeActualOccurrences() {
        val data=data("VX")
        data.getJSONObject("codes").getJSONArray("P0101").getJSONObject(0).getJSONArray("labelled").put(999999)
        rejected { ShedCodeIndex(catalog("VX"),data) }
    }
    @Test fun generalReferenceRejectsUnscopedManufacturerSpecificEntries() {
        val data=asset("general-obd.json")
        data.getJSONObject("codes").put("P1100","Unscoped manufacturer-specific meaning")
        rejected { ShedGeneralCodes(data) }
    }
}