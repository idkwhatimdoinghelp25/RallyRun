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

@RunWith(AndroidJUnit4::class)
class ShedDeviceTest {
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