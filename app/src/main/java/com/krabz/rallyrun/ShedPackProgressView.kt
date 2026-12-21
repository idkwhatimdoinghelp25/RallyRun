package com.krabz.rallyrun

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** Inline, persistent status; no modal spinner and no network work on the UI thread. */
class ShedPackProgressView(context:Context):LinearLayout(context) {
    private val status=TextView(context).apply {
        tag="pack_progress_status";textSize=16f;setTextColor(Appearance(context).text)
        accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val bar=ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply {
        tag="pack_progress_bar";max=100
    }
    init {
        orientation=VERTICAL;tag="pack_progress"
        addView(status,LayoutParams(-1,-2));addView(bar,LayoutParams(-1,-2))
    }
    fun update(value:ShedPackProgress) {
        status.text=value.label
        bar.isIndeterminate=value.percent==null
        value.percent?.let { bar.progress=it }
        bar.contentDescription=value.label
    }
}