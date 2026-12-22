package com.krabz.rallyrun

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.Spinner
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
class ShedSessionDeviceTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun seed():Pair<ShedStore,GarageCar> {
        val store=ShedStore(context);store.markPrompted()
        val car=GarageCar("sessions-"+UUID.randomUUID(),"Private VX",mapOf("make" to "Holden","model" to "VX"))
        PersonalStore(context).add(car);store.selectCar(car.id)
        store.installModel("VX","pack-"+UUID.randomUUID());store.selectActivePack(ShedPackSelection.modelId("VX"))
        store.selectEngine(car.id,"VX",ShedEngineScope.NA)
        return store to car
    }
    private fun root(activity:ShedActivity)=activity.findViewById<View>(android.R.id.content)
    private fun lookup(activity:ShedActivity) {
        root(activity).findViewWithTag<EditText>("shed_codes").setText("P0117")
        root(activity).findViewWithTag<View>("shed_find_codes").performClick()
    }
    private fun session()=ShedSession(title="Cold start",model="VX",packId=ShedPackSelection.modelId("VX"),engine=ShedEngineScope.NA,
        system=ShedSystemScope.ALL,codes="P0117",observations="Original private note")
    @Test fun privateSessionSavesFromLookupAndReopensWithoutChangingGarage() {
        val (_,car)=seed();val before=PersonalStore(context).read();val sessions=ShedSessionStore(context)
        var id=""
        ActivityScenario.launch(ShedActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                lookup(activity)
                root(activity).findViewWithTag<View>("lookup_save_session").performClick()
                root(activity).findViewWithTag<EditText>("session_title").setText("Cold morning")
                root(activity).findViewWithTag<EditText>("session_notes").setText("Only cold. Nothing replaced.")
                root(activity).findViewWithTag<View>("session_save").performClick()
                val value=sessions.read(car.id).single();id=value.id
                assertEquals("Only cold. Nothing replaced.",value.observations);assertEquals("P0117",value.codes)
                assertNotNull(root(activity).findViewWithTag<View>("lookup_bookmarks"))
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                root(activity).findViewWithTag<View>("shed_sessions").performClick()
                root(activity).findViewWithTag<View>("session_open_$id").performClick()
                root(activity).findViewWithTag<View>("lookup_save_session").performClick()
                assertEquals("Only cold. Nothing replaced.",root(activity).findViewWithTag<EditText>("session_notes").text.toString())
            }
        }
        assertEquals(before,PersonalStore(context).read())
    }
    @Test fun systemChoicePersistsAndCannotUseEngineRowsForAbsSelection() {
        val (store,car)=seed()
        ActivityScenario.launch(ShedActivity::class.java).use { scenario -> scenario.onActivity { activity ->
            assertNotNull(root(activity).findViewWithTag<View>("shed_reference_strip"))
            root(activity).findViewWithTag<View>("shed_reference_strip").performClick()
            root(activity).findViewWithTag<Spinner>("shed_system_selector").setSelection(ShedSystemScope.choices.indexOfFirst { it.first==ShedSystemScope.BRAKES })
            root(activity).findViewWithTag<View>("shed_system_apply").performClick()
            assertEquals(ShedSystemScope.BRAKES,store.system(car.id,"VX"))
            lookup(activity)
            assertTrue(root(activity).findViewWithTag<TextView>("code_meaning_P0117").text.contains("Not found in"))
            assertNull(root(activity).findViewWithTag<View>("reviewed_code_P0117"))
            assertNull(root(activity).findViewWithTag<View>("manual_entries_P0117"))
        } }
        assertEquals(ShedSystemScope.BRAKES,ShedStore(context).system(car.id,"VX"))
    }
    @Test fun sessionsAndSystemChoicesArePerCarAndDoNotPublishThroughRing() {
        val (store,car)=seed();val sessions=ShedSessionStore(context);val value=session()
        val garage=PersonalStore(context).read();val publication=RingPublications.car(car)
        sessions.save(car.id,value);store.selectSystem(car.id,"VX",ShedSystemScope.BODY)
        assertTrue(sessions.read("other-"+car.id).isEmpty())
        assertEquals(ShedSystemScope.ALL,store.system("other-"+car.id,"VX"))
        assertEquals(ShedSystemScope.ALL,store.system(car.id,"VT"))
        assertEquals(garage,PersonalStore(context).read());assertEquals(publication,RingPublications.car(car))
        try { sessions.save(car.id,value.copy(engine=ShedEngineScope.V8));fail("Must not relabel session") } catch(expected:IllegalArgumentException) {}
        assertEquals(value,sessions.get(car.id,value.id))
    }
    @Test fun unreadableSavedDataIsNotReplacedByAnEmptySessionStore() {
        val (_,car)=seed();val prefs=context.getSharedPreferences("rallyrun_shed_sessions_private",Context.MODE_PRIVATE)
        val original="{unreadable-but-retained";prefs.edit().putString("sessions:${car.id}",original).commit()
        try { ShedSessionStore(context).save(car.id,session());fail("Must reject corrupted prior data") } catch(expected:Exception) {}
        assertEquals(original,prefs.getString("sessions:${car.id}",null))
    }
    @Test fun exactBookmarkSurvivesRecreationAndChangedSourceIdentityFailsClosed() {
        val (store,car)=seed();val catalog=context.assets.open("shed/model-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val register=context.assets.open("shed/dtc-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val row=ShedManualRegister(catalog,register).entries("P0012").single()
        val docs=catalog.getJSONArray("documents");val doc=(0 until docs.length()).map { docs.getJSONObject(it) }.single { it.getString("id")==row.document }
        val mark=ShedBookmark(document=row.document,page=row.tablePage,sha256=doc.getString("sha256"),label="Source table")
        val value=session().copy(bookmarks=listOf(mark));val sessions=ShedSessionStore(context);sessions.save(car.id,value)
        fun link()=Intent(context,ShedModelActivity::class.java).putExtra("car_id",car.id).putExtra("pack_model","VX")
            .putExtra("source_pack_id",store.activePackId()).putExtra("source_engine",ShedEngineScope.NA)
            .putExtra("source_system",ShedSystemScope.ALL).putExtra("source_kind","bookmark")
            .putExtra("source_document",row.document).putExtra("source_page",row.tablePage)
            .putExtra("diagnostic_session",value.id).putExtra("bookmark_id",mark.id)
        val tag="factory_pdf_${row.document}_${row.tablePage}"
        ActivityScenario.launch<ShedModelActivity>(link()).use { scenario ->
            scenario.onActivity { assertNotNull(it.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag)) }
            scenario.recreate()
            scenario.onActivity { assertNotNull(it.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag)) }
        }
        val changed=value.copy(bookmarks=listOf(mark.copy(sha256="0".repeat(64))))
        sessions.save(car.id,changed)
        ActivityScenario.launch<ShedModelActivity>(link()).use { scenario -> scenario.onActivity {
            assertNull(it.findViewById<View>(android.R.id.content).findViewWithTag<View>(tag))
        } }
        assertEquals(changed,sessions.get(car.id,value.id))
    }
    @Test fun garageVinShortcutOpensDecoderWithoutSavingOrSharing() {
        val (_,car)=seed();val instrumentation=InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            var profile:ProfileScreen?=null;val before=PersonalStore(context).read()
            scenario.onActivity { activity ->
                profile=ProfileScreen(activity,{}, { _,_ -> },car.id).apply { show() }
                profile!!.window!!.decorView.findViewWithTag<View>("garage_decode_vin").performClick()
            }
            instrumentation.waitForIdleSync()
            try {
                var found=false
                repeat(20) {
                    val window=instrumentation.uiAutomation.rootInActiveWindow
                    if(window?.findAccessibilityNodeInfosByText("Decode VIN · offline")?.isNotEmpty()==true) {
                        found=true
                        return@repeat
                    }
                    instrumentation.waitForIdleSync()
                    Thread.sleep(100)
                }
                assertTrue("VIN decoder window did not open",found)
                assertEquals(before,PersonalStore(context).read())
            } finally { scenario.onActivity { profile?.dismiss() } }
        }
    }
}