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
import android.widget.VideoView
import android.net.Uri

/** Supplied GIF, transcoded locally to silent AVC with the original 5.32-second timing. */
class SplashActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var opened = false
    private val continueToMap = Runnable { openMap() }
    private lateinit var video: VideoView
    private var position = 0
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
            contentDescription = "RallyRun animated splash. Tap to open map."
        }
        val fallback = ImageView(this).apply {
            setImageResource(R.drawable.brand_splash)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "RallyRun launch artwork"
        }
        root.addView(fallback, FrameLayout.LayoutParams(-1,-1))
        video = VideoView(this).apply {
            contentDescription = "RallyRun launch animation. Tap to skip."
            setOnClickListener { openMap() }
            setOnPreparedListener { media -> media.isLooping = false; media.setVolume(0f,0f) }
            setOnInfoListener { _, what, _ ->
                if (what == android.media.MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) fallback.visibility = android.view.View.GONE
                false
            }
            setOnCompletionListener { openMap() }
            setOnErrorListener { _, _, _ -> openMap(); true }
            setVideoURI(Uri.parse("android.resource://$packageName/${R.raw.brand_splash_motion}"))
        }
        root.addView(video, FrameLayout.LayoutParams(-1,-1,Gravity.CENTER))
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
    override fun onResume() {
        super.onResume()
        video.seekTo(position); video.start()
        handler.postDelayed(continueToMap,8000) // Decoder/surface fallback; normally completion opens the map.
    }
    override fun onPause() {
        handler.removeCallbacks(continueToMap)
        position = video.currentPosition; video.pause()
        super.onPause()
    }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); video.stopPlayback(); super.onDestroy() }
}