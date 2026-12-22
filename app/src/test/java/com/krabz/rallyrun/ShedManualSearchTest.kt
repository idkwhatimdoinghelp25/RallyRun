package com.krabz.rallyrun

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

class ShedManualSearchTest {
    private fun assetFolder()=File("src/main/assets/shed").takeIf { it.isDirectory } ?: File("app/src/main/assets/shed")
    private fun catalog(model:String="VX")=JSONObject(File(assetFolder(),"model-${model.lowercase()}.json").readText())
    private fun data(model:String="VX")=File(assetFolder(),"search-${model.lowercase()}.json.gz").inputStream().use { stream ->
        GZIPInputStream(stream).bufferedReader().use { JSONObject(it.readText()) }
    }
    private fun rejected(action:()->Unit) { try { action();fail("Must fail closed") } catch(expected:IllegalArgumentException) {} }
    @Test fun sparkPlugGapFindsOriginalSpecificationPageRatherThanGeneratingAnAnswer() {
        val index=ShedManualSearch(catalog(),data())
        val results=index.search("spark plug gap",ShedEngineScope.NA,ShedSystemScope.ALL)
        val doc=catalog().getJSONArray("documents").let { rows -> (0 until rows.length()).map { rows.getJSONObject(it) }.single { it.getString("source")=="vxcomm/sect6v6/6d1-3.pdf" }.getString("id") }
        assertTrue(results.any { it.document==doc && it.page==2 && it.specificationText })
        assertTrue(results.none { it.source.contains("sect6v8/") || it.source.contains("sect6sc/") })
        assertTrue(index.search("spark plug gap",ShedEngineScope.NA,ShedSystemScope.BRAKES).isEmpty())
    }
    @Test fun radioHarnessSearchFindsOriginalWiringLibraryPagesWithUnconfirmedEquipment() {
        val index=ShedManualSearch(catalog(),data())
        val results=index.search("radio harness wiring diagram",ShedEngineScope.NA,ShedSystemScope.ALL)
        assertTrue(results.isNotEmpty());assertTrue(results.any { it.diagramDirectory && it.source.startsWith("wiadiag/") })
        assertTrue(results.none { it.source.contains("sect6v8/") })
    }
    @Test fun everyModelValidatesAndUnknownEngineOrUnknownQueryCannotBorrowOtherSources() {
        for(model in listOf("VT","VX","VY")) {
            val index=ShedManualSearch(catalog(model),data(model))
            assertTrue(index.pageCount>0)
            assertTrue(index.search("spark plug gap",null,ShedSystemScope.ALL).isEmpty())
            assertTrue(index.search("spark plug gap","guess",ShedSystemScope.ALL).isEmpty())
            assertTrue(index.search("zzqnevermentionedcomponent",ShedEngineScope.NA,ShedSystemScope.ALL).isEmpty())
        }
    }
    @Test fun studsAreNeverExpandedIntoBoltsAndWordExpansionIsRetrievalOnly() {
        assertEquals(listOf(setOf("stud","studs")),ShedManualSearchQuery.groups("stud specs"))
        assertFalse(ShedManualSearchQuery.groups("studs").single().contains("bolt"))
        assertTrue(ShedManualSearchQuery.groups("indicator bulb type").any { it.contains("turn") })
        rejected { ShedManualSearchQuery.groups("what are the specs") }
        rejected { ShedManualSearchQuery.groups("x".repeat(181)) }
        rejected { ShedManualSearchQuery.groups("one two three four five six seven eight nine ten eleven") }
    }
    @Test fun wrongModelOrChangedSourceIdentityCannotLoadSearch() {
        rejected { ShedManualSearch(catalog("VT"),data("VX")) }
        val changed=catalog();changed.getJSONArray("documents").getJSONObject(0).put("sha256","0".repeat(64))
        rejected { ShedManualSearch(changed,data()) }
        rejected { ShedManualSearch(catalog(),data().put("status","verified_answers")) }
    }
    @Test fun invalidPagesNegativeDeltaAndRepeatedPostingFailClosed() {
        val badPage=data();badPage.getJSONArray("pages").getJSONArray(0).put(1,0)
        rejected { ShedManualSearch(catalog(),badPage) }
        val negative=data();negative.getJSONObject("terms").put("invalidword","-1")
        rejected { ShedManualSearch(catalog(),negative) }
        val duplicate=data();duplicate.getJSONObject("terms").put("invalidword","1,0")
        rejected { ShedManualSearch(catalog(),duplicate) }
    }
    @Test fun readerLinksMustMatchPackQueryEngineSystemAndExactPage() {
        val index=ShedManualSearch(catalog(),data())
        val pack=ShedInstalledPack(id=ShedPackSelection.modelId("VX"),title="Holden VX",model="VX",folder="folder")
        val hit=index.search("spark plug gap",ShedEngineScope.NA,ShedSystemScope.ALL).first()
        index.requirePage(pack,"spark plug gap",ShedEngineScope.NA,ShedSystemScope.ALL,hit.document,hit.page)
        rejected { index.requirePage(pack,"zzqnevermentionedcomponent",ShedEngineScope.NA,ShedSystemScope.ALL,hit.document,hit.page) }
        rejected { index.requirePage(pack,"spark plug gap",ShedEngineScope.NA,ShedSystemScope.BRAKES,hit.document,hit.page) }
        rejected { index.requirePage(pack,"spark plug gap",ShedEngineScope.NA,ShedSystemScope.ALL,hit.document,0) }
        rejected { index.requirePage(pack.copy(id=ShedPackSelection.modelId("VT")),"spark plug gap",ShedEngineScope.NA,ShedSystemScope.ALL,hit.document,hit.page) }
    }
}