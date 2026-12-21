package com.krabz.rallyrun

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ShedCodeDeviceTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun seed(model:String,engine:String=ShedEngineScope.NA):ShedStore {
        val store=ShedStore(context);store.markPrompted()
        val car=GarageCar("lookup-"+UUID.randomUUID(),"Synthetic lookup car",mapOf("make" to "Holden","model" to model))
        PersonalStore(context).add(car);store.selectCar(car.id)
        store.selectEngine(car.id,model,engine)
        store.installModel(model,"pack-"+UUID.randomUUID());store.selectActivePack(ShedPackSelection.modelId(model))
        return store
    }
    private fun lookup(activity:ShedActivity,codes:String):View {
        val content=activity.findViewById<View>(android.R.id.content)
        content.findViewWithTag<EditText>("shed_codes").setText(codes)
        content.findViewWithTag<View>("shed_find_codes").performClick()
        return activity.findViewById(android.R.id.content)
    }
    @Test fun p0300DoesNotFallBackToOutsideDefinitionsInAnyPack() {
        for(model in listOf("VT","VX","VY")) {
            val store=seed(model);val before=PersonalStore(context).read()
            ActivityScenario.launch(ShedActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val result=lookup(activity,"P0300")
                    assertTrue(result.findViewWithTag<TextView>("code_meaning_P0300").text.contains("Not found in this selected manual register"))
                    assertTrue(result.findViewWithTag<TextView>("manual_code_scope").text.contains("MANUALS ONLY"))
                    assertNull(result.findViewWithTag<View>("manual_entries_P0300"))
                    assertTrue(result.findViewWithTag<TextView>("factory_matches_P0300").text.contains("No exact P0300"))
                    assertNull(result.findViewWithTag<View>("code_sources_P0300"))
                    assertNull(result.findViewWithTag<View>("reviewed_code_P0300"))
                    assertEquals(ShedPackSelection.modelId(model),store.activePackId())
                    assertEquals(before,PersonalStore(context).read())
                }
            }
        }
    }
    @Test fun sourceMatchesArePaginatedAndBackReturnsToTheLookup() {
        seed("VX",ShedEngineScope.V8)
        ActivityScenario.launch(ShedActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                lookup(activity,"P0101").findViewWithTag<View>("code_sources_P0101").performClick()
                fun root()=activity.findViewById<View>(android.R.id.content)
                assertTrue(root().findViewWithTag<View>("code_matches_next").isEnabled)
                assertFalse(root().findViewWithTag<View>("code_matches_previous").isEnabled)
                root().findViewWithTag<View>("code_matches_next").performClick()
                assertTrue(root().findViewWithTag<View>("code_matches_previous").isEnabled)
                root().findViewWithTag<View>("code_matches_previous").performClick()
                assertFalse(root().findViewWithTag<View>("code_matches_previous").isEnabled)
                @Suppress("DEPRECATION")
                activity.onBackPressed()
                assertNotNull(root().findViewWithTag<View>("code_meaning_P0101"))
                assertNull(root().findViewWithTag<View>("reviewed_code_P0101"))
                assertNotNull(root().findViewWithTag<View>("manual_entries_P0101"))
            }
        }
    }
    @Test fun numericDtcLookupUsesItsOwnManualDescriptionWithoutInventingMissingMeanings() {
        seed("VX",ShedEngineScope.SC)
        ActivityScenario.launch(ShedActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val result=lookup(activity,"DTC 31, P1100")
                assertTrue(result.findViewWithTag<TextView>("code_meaning_31").text.contains("Theft Deterrent Signal Missing"))
                assertTrue(result.findViewWithTag<TextView>("code_meaning_P1100").text.contains("Not found in this selected manual register"))
                assertNotNull(result.findViewWithTag<View>("code_sources_31"))
                assertNull(result.findViewWithTag<View>("reviewed_code_31"))
            }
        }
    }
    @Test fun staleSelectionDoesNotSupplyAnOutsideDefinitionOrChooseAnotherPack() {
        val store=seed("VX")
        // Disposable instrumentation data only; simulates a stale stored pack identity.
        val prefs=context.getSharedPreferences("rallyrun_shed_private",Context.MODE_PRIVATE)
        prefs.edit().putString("active_pack_id","missing-test-pack").commit()
        try {
            ActivityScenario.launch(ShedActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val result=lookup(activity,"P0300")
                    assertTrue(result.findViewWithTag<TextView>("code_meaning_P0300").text.contains("Not found in this selected manual register"))
                    assertTrue(result.findViewWithTag<TextView>("pack_code_coverage").text.contains("No factory pack selected"))
                    assertEquals("missing-test-pack",store.activePackId())
                    assertNull(result.findViewWithTag<View>("code_sources_P0300"))
                }
            }
        } finally { store.selectActivePack(ShedPackSelection.modelId("VX")) }
    }
    @Test fun indexedPdfLinksValidatePackAndPageAndSurviveRecreationWithoutSwitchingPacks() {
        val store=seed("VX")
        val catalog=context.assets.open("shed/model-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val data=context.assets.open("shed/codes-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val hit=ShedCodeIndex(catalog,data).pages("P0101").first()
        fun intent(pack:String,page:Int)=Intent(context,ShedModelActivity::class.java)
            .putExtra("pack_model","VX").putExtra("source_pack_id",pack)
            .putExtra("source_document",hit.document).putExtra("source_page",page)
        val tag="factory_pdf_${hit.document}_${hit.page}"
        ActivityScenario.launch<ShedModelActivity>(intent(store.activePackId()!!,hit.page)).use { scenario ->
            scenario.onActivity { activity -> assertNotNull(activity.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag)) }
            scenario.recreate()
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag))
                assertEquals(ShedPackSelection.modelId("VX"),store.activePackId())
            }
        }
        for((pack,page) in listOf(ShedPackSelection.modelId("VT") to hit.page,store.activePackId()!! to 0)) {
            ActivityScenario.launch<ShedModelActivity>(intent(pack,page)).use { scenario ->
                scenario.onActivity { activity -> assertNull(activity.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag)) }
            }
        }
    }
    @Test fun manualRegisterShowsActualP0012AndCanBrowseFirstAndLastRows() {
        val store=seed("VX")
        ActivityScenario.launch(ShedActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val result=lookup(activity,"P0012, P0101")
                assertTrue(result.findViewWithTag<TextView>("code_meaning_P0012").text.contains("normal when engine is not running"))
                assertFalse(result.findViewWithTag<TextView>("code_meaning_P0012").text.contains("Camshaft"))
                assertTrue(result.findViewWithTag<TextView>("code_meaning_P0101").text.contains("Mass Air Flow (MAF) Sensor Out of Range"))
                assertFalse(result.findViewWithTag<TextView>("code_meaning_P0101").text.contains("MAF Sensor Performance"))
                result.findViewWithTag<View>("manual_register_open").performClick()
                fun root()=activity.findViewById<View>(android.R.id.content)
                assertTrue(root().findViewWithTag<TextView>("manual_audit_status").text.contains("AUDIT INCOMPLETE"))
                assertFalse(root().findViewWithTag<View>("manual_register_previous").isEnabled)
                root().findViewWithTag<View>("manual_register_last").performClick()
                assertFalse(root().findViewWithTag<View>("manual_register_next").isEnabled)
                assertNotNull(root().findViewWithTag<View>("register_code_P1870"))
                root().findViewWithTag<View>("manual_register_first").performClick()
                assertNotNull(root().findViewWithTag<View>("register_code_17"))
                root().findViewWithTag<View>("manual_tables_open").performClick()
                assertNull(root().findViewWithTag<View>("manual_table_0"))
                root().findViewWithTag<View>("manual_table_2").performClick()
                assertNotNull(root().findViewWithTag<View>("register_code_P0012"))
                root().findViewWithTag<View>("manual_register_last").performClick()
                assertNotNull(root().findViewWithTag<View>("register_code_P0601"))
                assertEquals(ShedPackSelection.modelId("VX"),store.activePackId())
            }
        }
    }
    @Test fun manualTableLinksRequireTheSelectedPackAndSurviveReaderRecreation() {
        val store=seed("VX")
        val catalog=context.assets.open("shed/model-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val data=context.assets.open("shed/dtc-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val row=ShedManualRegister(catalog,data).entries("P0012").single()
        fun intent(page:Int)=Intent(context,ShedModelActivity::class.java)
            .putExtra("pack_model","VX").putExtra("source_pack_id",store.activePackId())
            .putExtra("source_kind","manual_entry").putExtra("source_document",row.document).putExtra("source_page",page)
        val tag="factory_pdf_${row.document}_${row.tablePage}"
        ActivityScenario.launch<ShedModelActivity>(intent(row.tablePage)).use { scenario ->
            scenario.onActivity { activity -> assertNotNull(activity.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag)) }
            scenario.recreate()
            scenario.onActivity { activity ->
                assertNotNull(activity.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag))
                assertEquals(ShedPackSelection.modelId("VX"),store.activePackId())
            }
        }
        ActivityScenario.launch<ShedModelActivity>(intent(0)).use { scenario ->
            scenario.onActivity { activity -> assertNull(activity.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag)) }
        }
    }
}