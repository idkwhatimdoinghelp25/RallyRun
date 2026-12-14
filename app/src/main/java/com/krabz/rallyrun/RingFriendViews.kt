package com.krabz.rallyrun

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Presentation only: connection changes are still confirmed by MyRingScreen. */
class RingFriendViews(private val host: Activity) {
    private val look get()=Appearance(host)
    private fun dp(n: Int)=(n*host.resources.displayMetrics.density).toInt()

    fun overflow(name: String,open: (View) -> Unit)=Button(host).apply {
        text="⋮";textSize=24f;isAllCaps=false;tag="friend_options"
        contentDescription="More options for $name"
        setTextColor(look.text);backgroundTintList=ColorStateList.valueOf(look.button)
        minWidth=dp(48);minimumWidth=dp(48);minHeight=dp(48);minimumHeight=dp(48)
        setPadding(0,0,0,0)
        setOnClickListener { open(it) }
    }

    fun card(name: String,state: String,onOpen: (() -> Unit)?,onAccept: (() -> Unit)?,onMore: ((View) -> Unit)?): LinearLayout = LinearLayout(host).apply {
        orientation=LinearLayout.VERTICAL;tag="friend_card"
        background=GradientDrawable().apply { setColor(look.surface);cornerRadius=dp(18).toFloat();setStroke(dp(1),look.border) }
        setPadding(dp(14),dp(12),dp(14),dp(12))
        layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(6);bottomMargin=dp(12) }
        addView(LinearLayout(host).apply {
            gravity=Gravity.CENTER_VERTICAL
            addView(LinearLayout(host).apply {
                orientation=LinearLayout.VERTICAL;tag="friend_identity";setPadding(0,0,dp(10),0);minimumHeight=dp(56)
                addView(TextView(host).apply {
                    text=name;textSize=20f;setTextColor(look.text);typeface=look.font(true)
                    setPadding(0,dp(4),0,dp(4))
                },LinearLayout.LayoutParams(-1,-2))
                addView(TextView(host).apply { text=state;textSize=13f;setTextColor(look.muted) },LinearLayout.LayoutParams(-1,-2))
                if(onOpen!=null) {
                    contentDescription="Open shared profile for $name"
                    isFocusable=true;setOnClickListener { onOpen() }
                    val value=android.util.TypedValue()
                    if(host.theme.resolveAttribute(android.R.attr.selectableItemBackground,value,true)) setBackgroundResource(value.resourceId)
                }
            },LinearLayout.LayoutParams(0,-2,1f))
            if(onMore!=null) addView(overflow(name,onMore),LinearLayout.LayoutParams(dp(48),dp(48)))
        },LinearLayout.LayoutParams(-1,-2))
        if(onAccept!=null) addView(Button(host).apply {
            text="Accept request";tag="friend_accept";isAllCaps=false;setTextColor(look.accentText)
            backgroundTintList=ColorStateList.valueOf(look.accent)
            setOnClickListener { onAccept() }
        },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(8) })
    }
}