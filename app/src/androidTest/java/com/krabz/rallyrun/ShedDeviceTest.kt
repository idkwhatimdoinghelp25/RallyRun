package com.krabz.rallyrun

import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.zip.GZIPInputStream

@RunWith(AndroidJUnit4::class)
class ShedDeviceTest {
    @Test fun manualSearchIsScopedRevalidatesLinksAndSurvivesRecreation() {
        val instrument=InstrumentationRegistry.getInstrumentation();val context=instrument.targetContext
        val store=ShedStore(context);store.markPrompted()
        val car=GarageCar("manual-search-"+UUID.randomUUID(),"Synthetic manual-search car",mapOf("make" to "Holden","model" to "VX"))
        PersonalStore(context).add(car);store.selectCar(car.id)
        store.installModel("VX","manual-search-"+UUID.randomUUID())
        store.selectEngine(car.id,"VX",ShedEngineScope.NA)
        store.selectActivePack(ShedPackSelection.modelId("VX"))
        ActivityScenario.launch(ShedActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val content=activity.findViewById<View>(android.R.id.content)
                val input=content.findViewWithTag<android.widget.EditText>("manual_search_input")
                input.setText("spark plug gap")
                content.findViewWithTag<View>("manual_search_go").performClick()
            }
            instrument.waitForIdleSync()
            repeat(50) {
                var ready=false
                scenario.onActivity { activity ->
                    val content=activity.findViewById<View>(android.R.id.content)
                    val count=content.findViewWithTag<android.widget.TextView>("manual_search_count")
                    ready=count?.text?.contains("candidate PDF pages")==true
                }
                if(ready) return@repeat
                Thread.sleep(100)
            }
            scenario.onActivity { activity ->
                val content=activity.findViewById<View>(android.R.id.content)
                val count=content.findViewWithTag<android.widget.TextView>("manual_search_count")
                assertNotNull(count)
                assertFalse(count.text.contains("0 candidate PDF pages"))
                assertNotNull(content.findViewWithTag<View>("manual_search_notice"))
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val content=activity.findViewById<View>(android.R.id.content)
                assertEquals("spark plug gap",content.findViewWithTag<android.widget.EditText>("manual_search_input").text.toString())
                assertEquals(ShedPackSelection.modelId("VX"),store.activePackId())
            }
        }
    }
    @Test fun manualSearchRejectsUnknownEngineQueryAndStaleSelection() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val catalog=context.assets.open("shed/model-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val data=context.assets.open("shed/search-vx.json.gz").use { GZIPInputStream(it).bufferedReader().use { JSONObject(it.readText()) } }
        val index=ShedManualSearch(catalog,data)
        assertTrue(index.search("spark plug gap","guess",ShedSystemScope.ALL).isEmpty())
        assertTrue(index.search("zzqnevermentionedcomponent",ShedEngineScope.NA,ShedSystemScope.ALL).isEmpty())
        val hit=index.search("spark plug gap",ShedEngineScope.NA,ShedSystemScope.ALL).first()
        val pack=ShedInstalledPack(id=ShedPackSelection.modelId("VX"),title="Holden VX",model="VX",folder="folder")
        try {
            index.requirePage(pack,"spark plug gap",ShedEngineScope.NA,ShedSystemScope.BRAKES,hit.document,hit.page)
            fail("Stale system selection must fail closed")
        } catch (_:IllegalArgumentException) {}
    }
    @Test fun activePackSelectionPersistsAndNeverBorrowsAnotherInstalledCodeMap() {
        val instrument=InstrumentationRegistry.getInstrumentation();val context=instrument.targetContext
        val store=ShedStore(context);store.markPrompted()
        val car=GarageCar("active-pack-"+UUID.randomUUID(),"Synthetic incomplete car",mapOf("make" to "Holden","model" to "VX"))
        PersonalStore(context).add(car);store.selectCar(car.id)
        for(model in listOf("VT","VX")) store.installModel(model,"pack-"+UUID.randomUUID())
        for(model in listOf("VT","VX")) store.selectEngine(car.id,model,ShedEngineScope.NA)
        val vt=ShedPackSelection.modelId("VT");val vx=ShedPackSelection.modelId("VX")
        store.selectActivePack(vt)
        ActivityScenario.launch(ShedActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val content=activity.findViewById<View>(android.R.id.content)
                content.findViewWithTag<android.widget.EditText>("shed_codes").setText("P0101")
                content.findViewWithTag<View>("shed_find_codes").performClick()
                val result=activity.findViewById<View>(android.R.id.content)
                assertTrue(result.findViewWithTag<android.widget.TextView>("pack_code_coverage").text.contains("Holden VT"))
                assertTrue(result.findViewWithTag<android.widget.TextView>("pack_code_coverage").text.contains("No other pack"))
                assertNull(result.findViewWithTag<View>("reviewed_code_P0101"))
                assertNull(result.findViewWithTag<View>("code_sources_P0101"))
                assertTrue(result.findViewWithTag<android.widget.TextView>("code_meaning_P0101").text.contains("Not found in this selected manual register"))
                @Suppress("DEPRECATION")
                activity.onBackPressed()
                val selector=activity.findViewById<View>(android.R.id.content).findViewWithTag<android.widget.Spinner>("active_pack_selector")
                selector.setSelection(store.installedPacks().indexOfFirst { it.id==vx }+1)
            }
            instrument.waitForIdleSync()
            scenario.onActivity { activity ->
                assertEquals(vx,store.activePackId())
                val content=activity.findViewById<View>(android.R.id.content)
                content.findViewWithTag<android.widget.EditText>("shed_codes").setText("P0101")
                content.findViewWithTag<View>("shed_find_codes").performClick()
                val result=activity.findViewById<View>(android.R.id.content)
                assertTrue(result.findViewWithTag<android.widget.TextView>("active_source_heading").text.contains("Holden VX"))
                assertTrue(result.findViewWithTag<android.widget.TextView>("pack_code_coverage").text.contains("463 PDFs"))
                assertNotNull(result.findViewWithTag<View>("reviewed_code_P0101"))
                assertEquals(car,PersonalStore(context).read().cars.first { it.id==car.id })
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val selector=activity.findViewById<View>(android.R.id.content).findViewWithTag<android.widget.Spinner>("active_pack_selector")
                assertEquals(store.installedPacks().indexOfFirst { it.id==vx }+1,selector.selectedItemPosition)
                assertEquals(vx,store.activePackId())
            }
        }
    }
    @Test fun inlineProgressShowsBytesAndSeparateVerificationStage() {
        val instrument=InstrumentationRegistry.getInstrumentation()
        instrument.runOnMainSync {
            val view=ShedPackProgressView(instrument.targetContext)
            view.update(ShedPackProgress(ShedPackPhase.DOWNLOAD,25,100))
            val bar=view.findViewWithTag<android.widget.ProgressBar>("pack_progress_bar")
            assertFalse(bar.isIndeterminate);assertEquals(25,bar.progress)
            assertTrue(view.findViewWithTag<android.widget.TextView>("pack_progress_status").text.contains("25%"))
            view.update(ShedPackProgress(ShedPackPhase.ZIP_CHECK));assertTrue(bar.isIndeterminate)
            view.update(ShedPackProgress(ShedPackPhase.INSTALL,2,4));assertFalse(bar.isIndeterminate);assertEquals(50,bar.progress)
        }
    }
    @Test fun realVxLibraryMapsEightExactPreviewDocumentsAndDoesNotBorrowVtAppendix() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val preview=context.assets.open("shed/catalog.json").bufferedReader().use { JSONObject(it.readText()) }
        val vx=context.assets.open("shed/model-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val bridge=ShedDiagnosticSources(preview,vx)
        for(id in listOf("safety","diagnosis","tables","service","carryover","wiring_vx2","trans_vx","trans_unit")) assertNotNull(bridge.modelDocument(id))
        assertNull(bridge.modelDocument("trans_vt"))
    }
    @Test fun manufacturerBrowserSeparatesModelsAndReturnsToManufacturers() {
        ActivityScenario.launch(ShedModelActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                fun content()=activity.findViewById<View>(android.R.id.content)
                assertNull(content().findViewWithTag<View>("pack_model_VX"))
                assertTrue(content().findViewWithTag<View>("pack_manufacturer_holden").isEnabled)
                assertFalse(content().findViewWithTag<View>("pack_manufacturer_ford").isEnabled)
                assertFalse(content().findViewWithTag<View>("pack_manufacturer_toyota").isEnabled)
                content().findViewWithTag<View>("pack_manufacturer_holden").performClick()
                for(model in listOf("VT","VX","VY")) assertNotNull(content().findViewWithTag<View>("pack_model_$model"))
                assertNull(content().findViewWithTag<View>("pack_model_VS"))
                assertNull(content().findViewWithTag<View>("pack_manufacturer_ford"))
                @Suppress("DEPRECATION")
                activity.onBackPressed()
                assertNotNull(content().findViewWithTag<View>("pack_manufacturer_holden"))
                assertNull(content().findViewWithTag<View>("pack_model_VX"))
            }
        }
    }
    @Test fun privateSupplementsPersistWithoutChangingGarageOrSharedSnapshot() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        ShedStore(context).markPrompted()
        val id="shed-device-"+UUID.randomUUID().toString()
        val original=GarageCar(id,"Synthetic diagnostic test",mapOf("make" to "Holden","model" to "Commodore VX","vin" to "SYNTHETIC_GARAGE_VIN"))
        val garage=PersonalStore(context);garage.add(original)
        val before=RingPublications.car(original)
        ShedStore(context).write(id,ShedDetails(mapOf("vin" to "SYNTHETIC_DIAGNOSTIC_VIN","engine" to "L36 V6"),notes=mapOf("P0101" to "Synthetic private observation")))
        val reread=PersonalStore(context).read().cars.first { it.id==id }
        val privateDetails=ShedStore(context).read(id)
        assertEquals(original,reread);assertEquals(before,RingPublications.car(reread))
        assertEquals("SYNTHETIC_DIAGNOSTIC_VIN",privateDetails.fields["vin"])
        assertFalse(before.body.contains("VIN"));assertFalse(before.body.contains("Synthetic private observation"))
    }
    @Test fun installedAppHasP0101AndExplicitSourceCoverageMetadataButNoWorkshopPdfs() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val catalog=context.assets.open("shed/catalog.json").bufferedReader().use { JSONObject(it.readText()) }
        assertEquals(61,catalog.getJSONObject("procedures").length())
        val p=catalog.getJSONObject("procedures").getJSONObject("P0101")
        assertTrue(p.getBoolean("reviewed"))
        val pages=p.getJSONArray("groups").getJSONObject(1).getJSONArray("pages")
        assertEquals(listOf(105,106,107),(0 until pages.length()).map { pages.getInt(it) })
        assertFalse(context.assets.list("shed")!!.any { it.endsWith(".pdf") })
        val models=listOf("VT" to 286,"VX" to 463,"VY" to 678)
        for((model,count) in models) {
            val data=context.assets.open("shed/model-${model.lowercase(java.util.Locale.ROOT)}.json").bufferedReader().use { JSONObject(it.readText()) }
            assertEquals(model,data.getString("model"));assertEquals("reference",data.getString("status"))
            assertEquals(count,data.getJSONArray("documents").length())
            assertFalse(data.has("source_artifact_lineage"))
            assertTrue(data.getLong("archive_bytes")>0)
        }
        assertFalse("VS" in ShedModelRules.available)
        val storage=ShedStore(context)
        val oldPreview=storage.installedFolder()
        val vt="pack-"+UUID.randomUUID().toString();val vx="pack-"+UUID.randomUUID().toString()
        storage.installModel("VT",vt);storage.installModel("VX",vx)
        assertEquals(vt,storage.modelFolder("VT"));assertEquals(vx,storage.modelFolder("VX"))
        assertEquals(oldPreview,storage.installedFolder())
    }
    @Test fun nativePdfRasterAndZoomUseLocalStaticContent() {
        val instrument=InstrumentationRegistry.getInstrumentation();val context=instrument.targetContext
        val file=File(context.cacheDir,"synthetic-shed-"+UUID.randomUUID()+".pdf")
        val pdf=PdfDocument()
        try {
            val page=pdf.startPage(PdfDocument.PageInfo.Builder(300,400,1).create())
            page.canvas.drawColor(android.graphics.Color.WHITE)
            page.canvas.drawText("SYNTHETIC TEST PAGE",20f,60f,android.graphics.Paint().apply { textSize=14f })
            pdf.finishPage(page);file.outputStream().use { pdf.writeTo(it) }
        } finally { pdf.close() }
        val bitmap=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use { pdf ->
            assertEquals(1,pdf.pageCount)
            pdf.openPage(0).use { page -> Bitmap.createBitmap(600,800,Bitmap.Config.ARGB_8888).also { page.render(it,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) } }
        } }
        instrument.runOnMainSync {
            val view=ShedPageView(context)
            view.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(800,View.MeasureSpec.EXACTLY));view.layout(0,0,600,800)
            view.replace(bitmap);view.magnify(1.5f);view.fit();view.release()
        }
        assertTrue(bitmap.isRecycled)
    }
}