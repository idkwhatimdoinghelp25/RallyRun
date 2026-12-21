package com.krabz.rallyrun

import android.content.Intent
import android.view.View
import android.widget.CheckBox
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
class ShedEngineDeviceTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun seed():Pair<ShedStore,GarageCar> {
        val store=ShedStore(context);store.markPrompted()
        val car=GarageCar("engine-"+UUID.randomUUID(),"Synthetic VX",mapOf("make" to "Holden","model" to "VX"))
        PersonalStore(context).add(car);store.selectCar(car.id)
        store.installModel("VX","pack-"+UUID.randomUUID());store.selectActivePack(ShedPackSelection.modelId("VX"))
        return store to car
    }
    private fun lookup(activity:ShedActivity,code:String):View {
        val content=activity.findViewById<View>(android.R.id.content)
        content.findViewWithTag<EditText>("shed_codes").setText(code)
        content.findViewWithTag<View>("shed_find_codes").performClick()
        return activity.findViewById(android.R.id.content)
    }
    @Test fun modelPacksEngineChoicePersistsWithoutRedownloadingOrChangingGarage() {
        val (store,car)=seed();val folder=store.modelFolder("VX");val before=PersonalStore(context).read()
        val intent=Intent(context,ShedModelActivity::class.java).putExtra("car_id",car.id).putExtra("pack_model","VX")
        ActivityScenario.launch<ShedModelActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                fun root()=activity.findViewById<View>(android.R.id.content)
                for(choice in ShedEngineScope.choices("VX")) assertNotNull(root().findViewWithTag<View>("pack_engine_${choice.id}"))
                root().findViewWithTag<View>("pack_engine_${ShedEngineScope.NA}").performClick()
                assertEquals(ShedEngineScope.NA,store.engine(car.id,"VX"))
                assertTrue(root().findViewWithTag<TextView>("pack_engine_heading").text.contains("Naturally aspirated"))
                root().findViewWithTag<View>("pack_change_engine").performClick()
                root().findViewWithTag<View>("pack_engine_${ShedEngineScope.SC}").performClick()
                assertEquals(ShedEngineScope.SC,store.engine(car.id,"VX"))
            }
            scenario.recreate()
            scenario.onActivity { activity ->
                val root=activity.findViewById<View>(android.R.id.content)
                assertTrue(root.findViewWithTag<TextView>("pack_engine_heading").text.contains("Supercharged"))
                assertEquals(ShedEngineScope.SC,store.engine(car.id,"VX"))
            }
        }
        assertEquals(folder,store.modelFolder("VX"));assertEquals(before,PersonalStore(context).read())
    }
    @Test fun engineChoicesStayPrivateAndSeparateForEachGarageCarAndModel() {
        val (store,car)=seed();val other=car.copy(id="engine-other-"+UUID.randomUUID())
        PersonalStore(context).add(other)
        store.write(car.id,ShedDetails(notes=mapOf("P0101" to "Keep this private observation")))
        val garageBefore=PersonalStore(context).read();val privateBefore=store.read(car.id)
        val sharedBefore=RingPublications.car(car)
        store.selectEngine(car.id,"VX",ShedEngineScope.NA)
        store.selectEngine(other.id,"VX",ShedEngineScope.V8)
        store.selectEngine(car.id,"VT",ShedEngineScope.SC)
        assertEquals(ShedEngineScope.NA,store.engine(car.id,"VX"))
        assertEquals(ShedEngineScope.V8,store.engine(other.id,"VX"))
        assertEquals(ShedEngineScope.SC,store.engine(car.id,"VT"));assertNull(store.engine(car.id,"VY"))
        assertEquals(garageBefore,PersonalStore(context).read());assertEquals(privateBefore,store.read(car.id))
        assertEquals(sharedBefore,RingPublications.car(car))
    }
    @Test fun unsetEngineNeverShowsCrossEngineCodeMeaningsOrProcedureLinks() {
        val (store,car)=seed();assertNull(store.engine(car.id,"VX"))
        ActivityScenario.launch(ShedActivity::class.java).use { scenario -> scenario.onActivity { activity ->
            val root=lookup(activity,"P0117")
            assertTrue(root.findViewWithTag<TextView>("code_meaning_P0117").text.contains("Not found in this selected manual register"))
            assertNotNull(root.findViewWithTag<View>("lookup_change_engine"))
            assertNull(root.findViewWithTag<View>("manual_entries_P0117"))
            assertNull(root.findViewWithTag<View>("reviewed_code_P0117"))
            assertNull(root.findViewWithTag<View>("code_sources_P0117"))
        } }
    }
    @Test fun naSuperchargedAndV8LookupsStaySeparateWithSecondaryDetailsCollapsed() {
        val (store,car)=seed()
        for(engine in listOf(ShedEngineScope.NA,ShedEngineScope.SC,ShedEngineScope.V8)) {
            store.selectEngine(car.id,"VX",engine)
            ActivityScenario.launch(ShedActivity::class.java).use { scenario -> scenario.onActivity { activity ->
                val root=lookup(activity,"P0117, DTC 31")
                val meaning=root.findViewWithTag<TextView>("code_meaning_P0117").text.toString()
                val numeric=root.findViewWithTag<TextView>("code_meaning_31").text.toString()
                when(engine) {
                    ShedEngineScope.NA -> {
                        assertEquals("Engine Coolant Temperature Signal Voltage Low",meaning)
                        assertTrue(numeric.contains("Not found in this selected manual register"))
                        assertNotNull(root.findViewWithTag<View>("reviewed_code_P0117"))
                    }
                    ShedEngineScope.SC -> {
                        assertTrue(meaning.contains("Not found in this selected manual register"))
                        assertEquals("Theft Deterrent Signal Missing",numeric)
                        assertNull(root.findViewWithTag<View>("reviewed_code_P0117"))
                    }
                    else -> {
                        assertTrue(meaning.contains("ECT Sensor Circuit Low Voltage"))
                        assertFalse(meaning.contains("Engine Coolant Temperature Signal Voltage Low"))
                        assertTrue(numeric.contains("Not found in this selected manual register"))
                        assertNull(root.findViewWithTag<View>("reviewed_code_P0117"))
                    }
                }
                val details=root.findViewWithTag<CheckBox>("code_details_P0117")
                assertFalse(details.isChecked)
                val mentions=root.findViewWithTag<View>("factory_matches_P0117")
                assertEquals(View.GONE,(mentions.parent as View).visibility)
                details.performClick();assertEquals(View.VISIBLE,(mentions.parent as View).visibility)
            } }
        }
    }
    @Test fun staleEngineReaderLinkCannotOpenAnotherEngineAfterASelectionChange() {
        val (store,car)=seed();store.selectEngine(car.id,"VX",ShedEngineScope.V8)
        val cat=context.assets.open("shed/model-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val data=context.assets.open("shed/dtc-vx.json").bufferedReader().use { JSONObject(it.readText()) }
        val row=ShedManualRegister(cat,data).entries("P0012").single()
        val intent=Intent(context,ShedModelActivity::class.java).putExtra("car_id",car.id)
            .putExtra("pack_model","VX").putExtra("source_pack_id",store.activePackId())
            .putExtra("source_engine",ShedEngineScope.NA).putExtra("source_kind","manual_entry")
            .putExtra("source_document",row.document).putExtra("source_page",row.tablePage)
        ActivityScenario.launch<ShedModelActivity>(intent).use { scenario -> scenario.onActivity { activity ->
            assertNull(activity.findViewById<View>(android.R.id.content).findViewWithTag<View>("factory_pdf_${row.document}_${row.tablePage}"))
            assertEquals(ShedEngineScope.V8,store.engine(car.id,"VX"))
        } }
    }
}