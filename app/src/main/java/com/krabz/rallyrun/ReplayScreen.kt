package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.Window
import android.view.WindowManager
import android.widget.*
import java.util.Locale

class ReplayScreen(
    private val host: Activity,
    private val path: ReplayPath,
    private val cues: List<BendCue>,
    private val onPosition: (RoadPoint) -> Unit
) : Dialog(host) {
    private val look = Appearance(host)
    private val prefs = host.getSharedPreferences("rallyrun", Activity.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private var playing = false
    private var metres = 0.0
    private var multiplier = 5
    private var tickAt = 0L
    private var spokenCue = -1
    private var speech: TextToSpeech? = null
    private var speechReady = false
    private lateinit var cueText: TextView
    private lateinit var progress: SeekBar
    private lateinit var progressText: TextView
    private lateinit var play: Button
    private fun dp(n: Int) = (host.resources.displayMetrics.density * n).toInt()
    private fun label(value: String, size: Float) = TextView(host).apply {
        text = value; textSize = size; typeface = look.font(size >= 20); setTextColor(look.text)
        setPadding(0, dp(4), 0, dp(4))
    }
    private fun button(value: String, action: () -> Unit) = Button(host).apply {
        text = value; isAllCaps = false; typeface = look.font()
        setTextColor(look.accentText)
        backgroundTintList = android.content.res.ColorStateList.valueOf(look.accent)
        setOnClickListener { action() }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!playing || !isShowing) return
            val now = SystemClock.elapsedRealtime()
            val seconds = ((now - tickAt) / 1000.0).coerceAtMost(1.0)
            tickAt = now
            // Arbitrary virtual playback speed, not a speed recommendation.
            metres = (metres + seconds * 10 * multiplier).coerceAtMost(path.length)
            update()
            if (metres >= path.length) {
                playing = false
                play.text = "Replay again"
            } else handler.postDelayed(this, 150)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setBackgroundDrawableResource(android.R.color.transparent)
        window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        setCanceledOnTouchOutside(false)
        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(24))
            background = GradientDrawable().apply {
                setColor(look.background); cornerRadius = dp(26).toFloat()
                setStroke(dp(1), look.border)
            }
        }
        content.addView(label("ROUTE REPLAY · SIMULATION", 12f).apply { setTextColor(look.accent) })
        cueText = label("Ready to explore", 24f)
        content.addView(cueText)
        content.addView(label("Map-geometry cues only. May include junctions; not live navigation or safe-speed advice.", 12f).apply {
            setTextColor(look.muted)
        })
        progress = SeekBar(host).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(look.accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(look.accent)
            contentDescription = "Route replay progress"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) {
                        metres = path.length * value / 1000.0
                        spokenCue = -1
                        speech?.stop()
                        update()
                    }
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        content.addView(progress)
        progressText = label("", 12f)
        content.addView(progressText)
        val row = LinearLayout(host)
        play = button("Play") {
            if (metres >= path.length) { metres = 0.0; spokenCue = -1 }
            playing = !playing
            play.text = if (playing) "Pause" else "Play"
            handler.removeCallbacks(tick)
            if (playing) { tickAt = SystemClock.elapsedRealtime(); handler.post(tick) }
            else speech?.stop()
        }
        row.addView(play, LinearLayout.LayoutParams(0, dp(52), 1f))
        row.addView(button("5×") {
            multiplier = when (multiplier) { 1 -> 5; 5 -> 20; else -> 1 }
            (row.getChildAt(1) as Button).text = "$multiplier×"
        }, LinearLayout.LayoutParams(0, dp(52), 1f))
        row.addView(button("Close") { dismiss() }, LinearLayout.LayoutParams(0, dp(52), 1f))
        content.addView(row)
        setContentView(content)
        window?.setLayout(-1, -2)
        window?.setGravity(Gravity.BOTTOM)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        if (prefs.getBoolean("replay_voice", false)) {
            speech = TextToSpeech(host) { result ->
                speechReady = result == TextToSpeech.SUCCESS
                if (speechReady) {
                    val language = speech?.setLanguage(Locale.getDefault())
                    speechReady = language != TextToSpeech.LANG_MISSING_DATA && language != TextToSpeech.LANG_NOT_SUPPORTED
                }
            }
        }
        update()
    }

    private fun update() {
        onPosition(path.position(metres))
        progress.progress = if (path.length <= 0) 0 else (1000 * metres / path.length).toInt()
        val nextIndex = cues.indexOfFirst { it.distance > metres }
        val next = cues.getOrNull(nextIndex)
        val imperial = prefs.getBoolean("imperial", false)
        fun distance(value: Double) = if (imperial)
            String.format(Locale.getDefault(), "%.1f mi", value / 1609.344)
            else String.format(Locale.getDefault(), "%.1f km", value / 1000)
        progressText.text = "${distance(metres)} / ${distance(path.length)} · ${cues.size} geometry cues · $multiplier× replay"
        cueText.text = when {
            metres >= path.length -> "Replay complete"
            next == null -> "Continue to destination"
            imperial -> "${next.direction} ahead · ${((next.distance - metres) * 3.28084 / 10).toInt() * 10} ft"
            else -> "${next.direction} ahead · ${((next.distance - metres) / 10).toInt() * 10} m"
        }
        if (playing && next != null && next.distance - metres < 180 && nextIndex != spokenCue && speechReady) {
            spokenCue = nextIndex
            speech?.speak("${next.direction} ahead", TextToSpeech.QUEUE_FLUSH, null, "replay-$nextIndex")
        }
    }

    override fun dismiss() {
        playing = false
        handler.removeCallbacksAndMessages(null)
        speech?.stop(); speech?.shutdown(); speech = null
        super.dismiss()
    }
}