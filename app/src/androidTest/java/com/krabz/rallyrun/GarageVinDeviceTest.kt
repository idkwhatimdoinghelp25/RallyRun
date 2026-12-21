package com.krabz.rallyrun

import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GarageVinDeviceTest {
    @Test fun reviewKeepsExistingFieldsUncheckedAndAppliesOnlyChosenDraftFields() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val before=PersonalStore(activity).read()
                val fields=mapOf("make" to "Existing make","submodel" to "My custom trim","engine" to "Swapped engine","info" to "Keep my story")
                var applied: Map<String,String>?=null
                val dialog=GarageVinDialog(activity,fields) { applied=it };dialog.show()
                fun root()=dialog.window!!.decorView
                try {
                    root().findViewWithTag<EditText>("vin_input").setText("6H8VXX69A1L400016")
                    root().findViewWithTag<View>("vin_decode").performClick()
                    assertNull(applied)
                    assertFalse(root().findViewWithTag<CheckBox>("vin_choose_make").isChecked)
                    assertFalse(root().findViewWithTag<CheckBox>("vin_choose_submodel").isChecked)
                    assertFalse(root().findViewWithTag<CheckBox>("vin_choose_engine").isChecked)
                    assertTrue(root().findViewWithTag<CheckBox>("vin_choose_model").isChecked)
                    root().findViewWithTag<CheckBox>("vin_choose_make").performClick()
                    root().findViewWithTag<View>("vin_apply").performClick()
                    assertFalse(dialog.isShowing)
                    assertEquals("Holden",applied!!["make"])
                    assertEquals("My custom trim",applied!!["submodel"])
                    assertEquals("Swapped engine",applied!!["engine"])
                    assertEquals("Keep my story",applied!!["info"])
                    assertEquals("Commodore VX",applied!!["model"])
                    assertEquals(before,PersonalStore(activity).read())
                } finally { dialog.dismiss() }
            }
        }
    }
    @Test fun kFamilyV8AndPackSuffixStayAmbiguousAndCancelHasNoSideEffects() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val before=PersonalStore(activity).read();var applied=false
                val dialog=GarageVinDialog(activity,emptyMap()) { applied=true };dialog.show()
                fun root()=dialog.window!!.decorView
                try {
                    root().findViewWithTag<EditText>("vin_input").setText("6H8VXK69F1L123456")
                    root().findViewWithTag<EditText>("vin_plate").setText("VX8VK69-814")
                    root().findViewWithTag<View>("vin_decode").performClick()
                    assertNull(root().findViewWithTag<View>("vin_choose_submodel"))
                    assertTrue(root().findViewWithTag<TextView>("vin_review_notes").text.contains("NOT decoded"))
                    root().findViewWithTag<View>("vin_back").performClick()
                    assertEquals("VX8VK69-814",root().findViewWithTag<EditText>("vin_plate").text.toString())
                    assertEquals("6H8VXK69F1L123456",root().findViewWithTag<EditText>("vin_input").text.toString())
                    root().findViewWithTag<View>("vin_cancel").performClick()
                    assertFalse(applied);assertEquals(before,PersonalStore(activity).read())
                } finally { dialog.dismiss() }
            }
        }
    }
    @Test fun unsupportedOrConflictingIdentifiersHaveNoApplyControl() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                var applied=false
                val dialog=GarageVinDialog(activity,emptyMap()) { applied=true };dialog.show()
                fun root()=dialog.window!!.decorView
                try {
                    root().findViewWithTag<EditText>("vin_input").setText("6G1FB5E2XFL123456")
                    root().findViewWithTag<View>("vin_decode").performClick()
                    assertNull(root().findViewWithTag<View>("vin_apply"))
                    root().findViewWithTag<View>("vin_back").performClick()
                    root().findViewWithTag<EditText>("vin_input").setText("6H8VXK69A1L123456")
                    root().findViewWithTag<EditText>("vin_plate").setText("VT8VK69-114")
                    root().findViewWithTag<View>("vin_decode").performClick()
                    assertNull(root().findViewWithTag<View>("vin_apply"))
                    assertTrue(root().findViewWithTag<TextView>("vin_review_notes").text.contains("disagree"))
                    assertFalse(applied)
                } finally { dialog.dismiss() }
            }
        }
    }
}