package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.media.AudioManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.os.Build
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
    private val audio by lazy { host.getSystemService(Activity.AUDIO_SERVICE) as AudioManager }
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change < 0) speech?.stop()
    }
    private var focusRequest: AudioFocusRequest? = null
    private val speechAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private fun releaseFocus() {
        if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        else audio.abandonAudioFocus(focusListener)
        focusRequest = null
    }
    private fun requestFocus(): Boolean {
        val result = if (Build.VERSION.SDK_INT >= 26) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(speechAttributes).setOnAudioFocusChangeListener(focusListener).build()
            focusRequest = request
            audio.requestAudioFocus(request)
        } else audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }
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
            background = look.backdrop(dp(26).toFloat())
        }
        content.addView(label("ROUTE REPLAY · SIMULATION", 12f).apply { setTextColor(look.accent) })
        cueText = label("Ready to explore", 24f)
        content.addView(cueText)
        content.addView(label("Route instructions + estimated bends. No crest/dip, visibility or hazard detection. Simulation only; not live navigation or safe-speed advice.", 12f).apply {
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
                        releaseFocus()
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
            else { speech?.stop(); releaseFocus() }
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
            speech = TextToSpeech(host, { result ->
                speechReady = result == TextToSpeech.SUCCESS
                if (speechReady) {
                    speech?.setAudioAttributes(speechAttributes)
                    speech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(id: String?) {}
                        override fun onDone(id: String?) { handler.post { releaseFocus() } }
                        @Deprecated("Deprecated Android API")
                        override fun onError(id: String?) { handler.post { releaseFocus() } }
                    })
                    speechReady = speech?.let { VoiceOptions.apply(it, host) } ?: false
                }
            }, prefs.getString("voice_engine", null))
        }
        update()
    }

    private fun update() {
        onPosition(path.position(metres))
        progress.progress = if (path.length <= 0) 0 else (1000 * metres / path.length).toInt()
        val nextIndex = cues.indexOfFirst { it.distance > metres }
        val next = cues.getOrNull(nextIndex)
        val phrase = next?.let { CoDriver.phrase(it,prefs.getString("co_driver_personality","professional") ?: "professional",
            prefs.getString("cue_style", "rally") == "rally", cues.getOrNull(nextIndex+1)) }
        val imperial = prefs.getBoolean("imperial", false)
        fun distance(value: Double) = if (imperial)
            String.format(Locale.getDefault(), "%.1f mi", value / 1609.344)
            else String.format(Locale.getDefault(), "%.1f km", value / 1000)
        progressText.text = "${distance(metres)} / ${distance(path.length)} · ${cues.size} cues · $multiplier× replay"
        val ahead = (next?.distance ?: metres) - metres
        val aheadLabel = if (ahead >= if (imperial) 1609.344 else 1000.0) distance(ahead)
            else if (imperial) "${((ahead * 3.28084 / 10).toInt() * 10).coerceAtLeast(10)} ft"
            else "${((ahead / 10).toInt() * 10).coerceAtLeast(10)} m"
        cueText.text = when {
            metres >= path.length -> "Replay complete"
            next == null -> "Continue to destination"
            ahead > 800 -> "Road continues · next cue in $aheadLabel"
            else -> "$phrase · $aheadLabel"
        }
        if (playing && next != null && ahead < 180 && nextIndex != spokenCue && speechReady && requestFocus()) {
            spokenCue = nextIndex
            val result = speech?.speak(phrase, TextToSpeech.QUEUE_FLUSH, null, "replay-$nextIndex")
            if (result != TextToSpeech.SUCCESS) releaseFocus()
        }
    }

    override fun dismiss() {
        playing = false
        handler.removeCallbacksAndMessages(null)
        speech?.stop(); speech?.shutdown(); speech = null
        releaseFocus()
        super.dismiss()
    }
}