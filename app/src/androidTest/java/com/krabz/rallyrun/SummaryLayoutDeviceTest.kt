package com.krabz.rallyrun

import android.content.res.Configuration
import android.graphics.Rect
import android.view.View
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SummaryLayoutDeviceTest {
    companion object {
        private fun shell(command: String) {
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use { fd ->
                java.io.FileInputStream(fd.fileDescriptor).use { it.readBytes() }
            }
        }
        @BeforeClass @JvmStatic fun largeTestDisplay() { shell("wm size 1600x2200");shell("wm density 160") }
        @AfterClass @JvmStatic fun restoreTestDisplay() { shell("wm size reset");shell("wm density reset") }
    }
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val detail=StatsText.detail(TripSummary("layout-fixture","Get steppin’",1L,activity="walk",carAsked=true),false)+"\n"+"Long accessibility text. ".repeat(160)
    private fun verify(width: Int,height: Int,font: Float=1f,resize: Boolean=false) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var dialog: ResponsiveSummaryDialog
            var created=false
            var original: Configuration?=null
            try {
                scenario.onActivity { activity ->
                    original=Configuration(activity.resources.configuration)
                    @Suppress("DEPRECATION")
                    activity.resources.updateConfiguration(Configuration(original!!).apply { fontScale=font },activity.resources.displayMetrics)
                    dialog=ResponsiveSummaryDialog(activity,"Walk complete",detail,"Save this summary to Profile → Trips?")
                        .action("Save to Trips",true) {}.action("Don't save") {}.action("Later") { it.dismiss() }
                    created=true;dialog.show();dialog.window!!.setLayout(width,height)
                }
                instrumentation.waitForIdleSync()
                fun checkLayout() {
                    scenario.onActivity {
                        val root=dialog.window!!.decorView.findViewWithTag<View>("summary_window")
                        val panel=root.findViewWithTag<View>("summary_panel")
                        val body=root.findViewWithTag<ScrollView>("summary_body")
                        val footer=root.findViewWithTag<ScrollView>("summary_actions")
                        val save=root.findViewWithTag<View>("summary_action_Save to Trips")
                        val bounds=Rect();assertTrue(root.getGlobalVisibleRect(bounds))
                        val button=Rect();assertTrue("Save must remain on-screen",save.getGlobalVisibleRect(button))
                        assertTrue("Save must be inside this window",bounds.contains(button))
                        assertTrue("Body must retain space",body.height>0)
                        assertTrue("Long summary must scroll",body.canScrollVertically(1))
                        assertTrue("Wide window should cap panel width",panel.width<=640)
                        assertTrue("Controls must not overlap body",body.bottom<=footer.top)
                        // fullScroll otherwise animates for several frames;
                        // waitForIdleSync does not wait for that animation.
                        body.isSmoothScrollingEnabled=false
                        footer.isSmoothScrollingEnabled=false
                        body.fullScroll(View.FOCUS_DOWN);footer.fullScroll(View.FOCUS_DOWN)
                    }
                    instrumentation.waitForIdleSync()
                    scenario.onActivity {
                        val root=dialog.window!!.decorView.findViewWithTag<View>("summary_window")
                        val body=root.findViewWithTag<ScrollView>("summary_body")
                        assertFalse("End of summary must be reachable",body.canScrollVertically(1))
                        val later=root.findViewWithTag<View>("summary_action_Later")
                        val rect=Rect();assertTrue("Later must be reachable",later.getGlobalVisibleRect(rect));assertEquals(later.height,rect.height())
                        body.fullScroll(View.FOCUS_UP)
                    }
                    instrumentation.waitForIdleSync()
                }
                checkLayout()
                if(resize) {
                    scenario.onActivity { dialog.window!!.setLayout(320,320) };instrumentation.waitForIdleSync();checkLayout()
                    scenario.onActivity { dialog.window!!.setLayout(700,900) };instrumentation.waitForIdleSync();checkLayout()
                }
            } finally {
                scenario.onActivity { activity ->
                    if(created) dialog.dismiss()
                    @Suppress("DEPRECATION")
                    original?.let { activity.resources.updateConfiguration(it,activity.resources.displayMetrics) }
                }
            }
        }
    }
    @Test fun smallPhone() { verify(320,480) }
    @Test fun shortLandscapeWindow() { verify(700,300) }
    @Test fun largeFont() { verify(360,640,2f) }
    @Test fun tabletWidthIsCapped() { verify(1100,900) }
    @Test fun resizingSameDialogReflows() { verify(420,800,resize=true) }
    @Test fun zLaterKeepsPendingSummaryAndAllowsExplicitReview() {
        val context=instrumentation.targetContext
        val walk=TripSummary("later-fixture","Unsaved test walk",1L,activity="walk",carAsked=true)
        TripStore(context).finishWalk(walk)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                instrumentation.waitForIdleSync()
                fun dialog(activity: MainActivity): android.app.Dialog? {
                    val field=MainActivity::class.java.getDeclaredField("summaryDialog");field.isAccessible=true
                    return field.get(activity) as? android.app.Dialog
                }
                scenario.onActivity { activity ->
                    val modal=dialog(activity)!!;assertTrue(modal.isShowing)
                    modal.window!!.decorView.findViewWithTag<View>("summary_action_Later").performClick()
                    assertFalse(modal.isShowing);assertEquals(walk,TripStore(context).read().pending)
                    val review=MainActivity::class.java.getDeclaredMethod("reviewTrip",Boolean::class.javaPrimitiveType);review.isAccessible=true
                    review.invoke(activity,true);assertFalse(dialog(activity)!!.isShowing)
                }
                scenario.recreate();instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    assertFalse("Later must survive activity recreation",dialog(activity)?.isShowing==true)
                    val review=MainActivity::class.java.getDeclaredMethod("reviewTrip",Boolean::class.javaPrimitiveType);review.isAccessible=true
                    review.invoke(activity,false);assertTrue(dialog(activity)!!.isShowing);dialog(activity)!!.dismiss()
                }
                assertEquals(walk,TripStore(context).read().pending)
            }
        } finally { if(TripStore(context).read().pending?.id==walk.id) TripStore(context).discardPending() }
    }
}