package com.krabz.rallyrun

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/** Static artwork placeholder; no video generation or forced video download. */
class SplashActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var opened = false
    private val continueToMap = Runnable { openMap() }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(14,18,24)
        window.navigationBarColor = Color.rgb(14,18,24)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(14,18,24))
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom); insets
            }
            setOnClickListener { openMap() }
            contentDescription = "RallyRun splash artwork. Tap to open map."
        }
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.brand_splash)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "RallyRun launch artwork"
        }, FrameLayout.LayoutParams(-1,-1))
        root.addView(TextView(this).apply {
            text = "Tap to explore"; textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(16,24,16,36)
        }, FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
        setContentView(root); root.requestApplyInsets()
    }
    private fun openMap() {
        if (opened || isFinishing) return
        opened = true
        handler.removeCallbacks(continueToMap)
        startActivity(Intent(this, MainActivity::class.java)); finish()
    }
    override fun onResume() { super.onResume(); handler.postDelayed(continueToMap, 1200) }
    override fun onPause() { handler.removeCallbacks(continueToMap); super.onPause() }
}