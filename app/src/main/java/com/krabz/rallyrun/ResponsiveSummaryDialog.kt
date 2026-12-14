package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Bounded by this window, not the physical display or measured text height.
 * Body scrolls independently of controls. On exceptionally short windows or
 * large fonts the controls also scroll, instead of displacing the body offscreen.
 */
class ResponsiveSummaryDialog(
    private val host: Activity,
    private val heading: String,
    private val detail: String,
    private val introduction: String=""
): Dialog(host) {
    private data class Action(val label: String,val primary: Boolean,val click: (ResponsiveSummaryDialog) -> Unit)
    private val actions=mutableListOf<Action>()
    private fun dp(value: Int)=(value*context.resources.displayMetrics.density).toInt()
    fun action(label: String,primary: Boolean=false,click: (ResponsiveSummaryDialog) -> Unit): ResponsiveSummaryDialog {
        check(!isShowing) { "Add summary actions before showing the dialog." }
        actions.add(Action(label,primary,click));return this
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        require(actions.size in 1..3 && actions.count { it.primary }==1)
        val look=Appearance(host)
        val root=FrameLayout(context).apply { tag="summary_window" }
        val panel=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL;tag="summary_panel"
            background=GradientDrawable().apply { setColor(look.background);cornerRadius=dp(16).toFloat();setStroke(dp(1),look.border) }
        }
        val body=ScrollView(context).apply {
            tag="summary_body";isFillViewport=false;isVerticalScrollBarEnabled=true
            addView(LinearLayout(context).apply {
                orientation=LinearLayout.VERTICAL;setPadding(dp(20),dp(18),dp(20),dp(16))
                fun label(value: String,size: Float,bold: Boolean=false) {
                    addView(TextView(context).apply {
                        text=value;textSize=size;setTextColor(look.text);typeface=look.font(bold)
                        setPadding(0,0,0,dp(12));importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    },LinearLayout.LayoutParams(-1,-2))
                }
                label(heading,22f,true)
                if(introduction.isNotBlank()) label(introduction,16f)
                label(detail,16f)
            },FrameLayout.LayoutParams(-1,-2))
        }
        panel.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        panel.addView(View(context).apply { setBackgroundColor(look.border) },LinearLayout.LayoutParams(-1,dp(1)))
        val footer=object: ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
                val available=View.MeasureSpec.getSize(heightMeasureSpec)
                val cap=(available*0.60f).toInt().coerceAtLeast(1)
                super.onMeasure(widthMeasureSpec,View.MeasureSpec.makeMeasureSpec(cap,View.MeasureSpec.AT_MOST))
            }
        }.apply { tag="summary_actions";isFillViewport=false;isVerticalScrollBarEnabled=true }
        val controls=LinearLayout(context).apply { orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(8),dp(12),dp(8)) }
        fun button(action: Action)=Button(context).apply {
            text=action.label;tag="summary_action_${action.label}";isAllCaps=false;textSize=16f
            setSingleLine(false);maxLines=Int.MAX_VALUE;ellipsize=null;typeface=look.font(true)
            minWidth=0;minimumWidth=0;minHeight=dp(48);minimumHeight=dp(48)
            setPadding(dp(10),dp(8),dp(10),dp(8))
            setTextColor(if(action.primary) look.accentText else look.text)
            backgroundTintList=android.content.res.ColorStateList.valueOf(if(action.primary) look.accent else look.button)
            setOnClickListener { action.click(this@ResponsiveSummaryDialog) }
        }
        controls.addView(button(actions.single { it.primary }),LinearLayout.LayoutParams(-1,-2))
        val secondary=actions.filterNot { it.primary }
        if(secondary.isNotEmpty()) controls.addView(LinearLayout(context).apply {
            gravity=Gravity.CENTER_VERTICAL
            secondary.forEachIndexed { index,action ->
                addView(button(action),LinearLayout.LayoutParams(0,-2,1f).apply { if(index>0) marginStart=dp(8) })
            }
        },LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(6) })
        footer.addView(controls,FrameLayout.LayoutParams(-1,-2))
        panel.addView(footer,LinearLayout.LayoutParams(-1,-2))
        root.addView(panel,FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
        fun fitPanel() {
            val available=(root.width-root.paddingLeft-root.paddingRight).coerceAtLeast(1)
            val width=minOf(available,dp(640))
            if(panel.layoutParams.width!=width) panel.layoutParams=FrameLayout.LayoutParams(width,-1,Gravity.CENTER)
        }
        root.setPadding(dp(8),dp(8),dp(8),dp(8))
        root.addOnLayoutChangeListener { _,_,_,_,_,_,_,_,_ -> fitPanel() }
        root.setOnApplyWindowInsetsListener { _,insets ->
            if(Build.VERSION.SDK_INT>=30) {
                val safe=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                root.setPadding(safe.left+dp(8),safe.top+dp(8),safe.right+dp(8),safe.bottom+dp(8))
            } else {
                @Suppress("DEPRECATION")
                root.setPadding(insets.systemWindowInsetLeft+dp(8),insets.systemWindowInsetTop+dp(8),insets.systemWindowInsetRight+dp(8),insets.systemWindowInsetBottom+dp(8))
            }
            fitPanel();insets
        }
        setContentView(root)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            attributes=attributes.apply { dimAmount=0.65f }
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            if(Build.VERSION.SDK_INT>=30) setDecorFitsSystemWindows(false)
            else {
                @Suppress("DEPRECATION")
                decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            }
        }
        setCanceledOnTouchOutside(false)
        root.requestApplyInsets()
    }
    override fun onStart() {
        super.onStart()
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
    }
}