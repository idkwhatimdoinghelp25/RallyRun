package com.krabz.rallyrun

import android.content.res.Configuration
import android.view.View
import android.widget.LinearLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FriendCardDeviceTest {
    @Test fun separateCardsKeepLongNamesAndOptionsApartAtLargeFont() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val original=Configuration(activity.resources.configuration)
                try {
                    @Suppress("DEPRECATION")
                    activity.resources.updateConfiguration(Configuration(original).apply { fontScale=2f },activity.resources.displayMetrics)
                    val views=RingFriendViews(activity)
                    var opened=0;var menus=0
                    val first=views.card("james09999999".repeat(3),"Friend · tap to view profile",{ opened++ },null,{ menus++ })
                    val second=views.card("115","Friend · tap to view profile",{},null,{})
                    val list=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL;addView(first);addView(second) }
                    val density=activity.resources.displayMetrics.density
                    val width=(288*density).toInt()
                    list.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
                    list.layout(0,0,width,list.measuredHeight)
                    assertTrue("Distinct cards must have a visible gap",second.top>first.bottom)
                    val options=first.findViewWithTag<View>("friend_options")
                    val identity=first.findViewWithTag<View>("friend_identity")
                    assertTrue("Name must not overlap options",identity.right<=options.left)
                    assertTrue(options.width>=(48*density).toInt())
                    assertTrue(identity.height>options.height)
                    options.performClick();assertEquals(1,menus);assertEquals(0,opened)
                    identity.performClick();assertEquals(1,opened)
                    assertEquals("More options for ${"james09999999".repeat(3)}",options.contentDescription)
                } finally {
                    @Suppress("DEPRECATION")
                    activity.resources.updateConfiguration(original,activity.resources.displayMetrics)
                }
            }
        }
    }
    @Test fun requestsKeepAcceptSeparateAndBlockedCardsHaveNoActions() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val views=RingFriendViews(activity)
                var accepted=0;var menus=0
                val request=views.card("Incoming mate","Incoming request",null,{ accepted++ },{ menus++ })
                assertFalse(request.findViewWithTag<View>("friend_identity").isClickable)
                request.findViewWithTag<View>("friend_options").performClick()
                assertEquals(0,accepted);assertEquals(1,menus)
                request.findViewWithTag<View>("friend_accept").performClick();assertEquals(1,accepted)
                val blocked=views.card("Blocked mate","Blocked",null,null,null)
                assertNull(blocked.findViewWithTag<View>("friend_options"))
                assertNull(blocked.findViewWithTag<View>("friend_accept"))
                assertFalse(blocked.findViewWithTag<View>("friend_identity").isClickable)
            }
        }
    }
}