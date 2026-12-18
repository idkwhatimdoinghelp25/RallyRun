package com.krabz.rallyrun

import android.graphics.Rect
import android.view.View
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TripMapLayoutDeviceTest {
    companion object {
        private fun shell(command: String) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { fd ->
                java.io.FileInputStream(fd.fileDescriptor).use { it.readBytes() }
            }
        }
        @BeforeClass @JvmStatic fun testDisplay() { shell("wm size 1600x2200");shell("wm density 160") }
        @AfterClass @JvmStatic fun restoreDisplay() { shell("wm size reset");shell("wm density reset") }
    }
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private fun field(name: String)=MainActivity::class.java.getDeclaredField(name).apply { isAccessible=true }
    private fun refresh(activity: MainActivity) {
        MainActivity::class.java.getDeclaredMethod("updateTripUi").apply { isAccessible=true }.invoke(activity)
    }
    private fun verify(width: Int,height: Int) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            try {
                scenario.onActivity { activity ->
                    activity.window.setLayout(width,height)
                    field("routeDistance").set(activity,1234.0)
                    field("destinationText").get(activity).let { (it as android.widget.TextView).text="Preserved destination" }
                    field("activeTrip").set(activity,TripRecorder(TripSummary("chrome-fixture","Fixture",1L)))
                    field("plannedTrip").setBoolean(activity,true)
                    refresh(activity)
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val root=activity.window.decorView
                    val bottom=root.findViewWithTag<View>("trip_bottom_panel")
                    val top=root.findViewWithTag<View>("trip_top_panel")
                    assertEquals(View.GONE,root.findViewWithTag<View>("trip_search").visibility)
                    assertEquals(View.GONE,root.findViewWithTag<View>("trip_navigation").visibility)
                    listOf("routeButton","replayButton","destinationText","status","justDriveButton","walkingButton").forEach {
                        assertEquals("Hide $it while recording",View.GONE,(field(it).get(activity) as View).visibility)
                    }
                    assertEquals(View.VISIBLE,(field("liveCueText").get(activity) as View).visibility)
                    assertEquals(View.VISIBLE,root.findViewWithTag<View>("trip_music").visibility)
                    val end=field("recordTripButton").get(activity) as Button
                    assertTrue(end.text.startsWith("End trip"))
                    val rect=Rect();assertTrue(end.getGlobalVisibleRect(rect));assertEquals(end.height,rect.height())
                    end.performClick()
                    val confirmation=field("tripActionDialog").get(activity) as android.app.AlertDialog
                    assertTrue("End must open its confirmation",confirmation.isShowing)
                    confirmation.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick()
                    assertNotNull("Keep recording must retain the recorder",field("activeTrip").get(activity))
                    assertTrue("Recording footer must stay compact",bottom.height<root.height/2)
                    val topRect=Rect();val bottomRect=Rect()
                    assertTrue(top.getGlobalVisibleRect(topRect));assertTrue(bottom.getGlobalVisibleRect(bottomRect))
                    assertTrue("Map must remain usable between overlays",bottomRect.top-topRect.bottom>root.height/4)
                    // Re-centre and Follow remain visible, with separate full-size targets.
                    val follow=field("followButton").get(activity) as View
                    assertTrue(follow.getGlobalVisibleRect(rect));assertEquals(follow.height,rect.height())
                    field("plannedTrip").setBoolean(activity,false)
                    refresh(activity)
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEquals(View.GONE,(field("liveCueText").get(activity) as View).visibility)
                    assertEquals(View.GONE,activity.window.decorView.findViewWithTag<View>("trip_top_panel").visibility)
                    val warning=field("roadBanner").get(activity) as android.widget.TextView
                    warning.text="Saved camera nearby · fixture"
                    warning.visibility=View.VISIBLE
                    refresh(activity)
                    assertEquals("Nearby warnings must survive compact mode",View.VISIBLE,activity.window.decorView.findViewWithTag<View>("trip_top_panel").visibility)
                    warning.visibility=View.GONE
                    field("activeTrip").set(activity,null)
                    refresh(activity)
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val root=activity.window.decorView
                    assertEquals(View.VISIBLE,root.findViewWithTag<View>("trip_search").visibility)
                    assertEquals(View.VISIBLE,root.findViewWithTag<View>("trip_navigation").visibility)
                    assertEquals(View.VISIBLE,(field("routeButton").get(activity) as View).visibility)
                    assertEquals(View.VISIBLE,(field("replayButton").get(activity) as View).visibility)
                    assertEquals("Preserved destination",(field("destinationText").get(activity) as android.widget.TextView).text.toString())
                    assertEquals(View.GONE,root.findViewWithTag<View>("trip_music").visibility)
                }
            } finally {
                // In-memory fixture only: never let Activity.onStop checkpoint a fake trip.
                scenario.onActivity { activity ->
                    field("activeTrip").set(activity,null)
                    field("plannedTrip").setBoolean(activity,false)
                }
            }
        }
    }
    @Test fun portraitRecordingHidesPlanningAndRestoresItAfterEnd() { verify(420,800) }
    @Test fun landscapeRecordingLeavesMapAndEndTripReachable() { verify(900,420) }
}