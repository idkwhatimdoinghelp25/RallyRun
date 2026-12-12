package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.content.Intent
import android.widget.*
import java.util.Locale

object VoiceOptions {
    fun apply(tts: TextToSpeech, host: Activity): Boolean {
        val prefs = host.getSharedPreferences("rallyrun", Activity.MODE_PRIVATE)
        val name = prefs.getString("voice_name", null)
        val selected = tts.voices?.firstOrNull { it.name == name }
        val result = if (selected != null) tts.setVoice(selected) else tts.setLanguage(Locale.getDefault())
        tts.setSpeechRate(prefs.getFloat("voice_rate", 1.0f))
        tts.setPitch(prefs.getFloat("voice_pitch", 1.0f))
        return result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED && result != TextToSpeech.ERROR
    }
}

class VoiceScreen(private val host: Activity) : Dialog(host, android.R.style.Theme_Material_NoActionBar) {
    private val prefs = host.getSharedPreferences("rallyrun", Activity.MODE_PRIVATE)
    private val look = Appearance(host)
    private var tts: TextToSpeech? = null
    private var voices = listOf<Voice>()
    private var ready = false
    private lateinit var spinner: Spinner
    private lateinit var status: TextView
    private var rate = prefs.getFloat("voice_rate", 1f)
    private var pitch = prefs.getFloat("voice_pitch", 1f)
    private fun dp(n: Int) = (host.resources.displayMetrics.density * n).toInt()
    private fun label(value: String, size: Float = 15f) = TextView(host).apply {
        text = value; textSize = size; setTextColor(look.text); typeface = look.font(); setPadding(0, dp(8), 0, dp(8))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22),dp(22),dp(22),dp(24)); setBackgroundColor(look.background)
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(dp(22),dp(22)+insets.systemWindowInsetTop,dp(22),dp(24)+insets.systemWindowInsetBottom); insets
            }
        }
        content.addView(label("Co-driver voice", 26f))
        status = label("Loading voices from Android's speech engine…", 13f)
        content.addView(status)
        spinner = Spinner(host)
        content.addView(spinner, LinearLayout.LayoutParams(-1, dp(56)))
        fun slider(title: String, initial: Float, change: (Float) -> Unit) {
            val caption = label("$title: ${String.format(Locale.getDefault(), "%.2f", initial)}×")
            content.addView(caption)
            content.addView(SeekBar(host).apply {
                max = 100; progress = ((initial-0.5f)*100).toInt(); contentDescription = title
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                        if (fromUser) { val amount = 0.5f+value/100f; change(amount); caption.text = "$title: ${String.format(Locale.getDefault(), "%.2f", amount)}×" }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
            })
        }
        slider("Speech rate", rate) { rate = it }
        slider("Pitch", pitch) { pitch = it }
        fun action(title: String, callback: () -> Unit) {
            content.addView(Button(host).apply {
                text = title; isAllCaps = false; setTextColor(look.accentText)
                backgroundTintList = android.content.res.ColorStateList.valueOf(look.accent)
                setOnClickListener { callback() }
            }, LinearLayout.LayoutParams(-1, dp(54)))
        }
        fun selected() = voices.getOrNull(spinner.selectedItemPosition)
        action("Preview voice") {
            val engine = tts
            if (ready && engine != null) {
                selected()?.let { engine.setVoice(it) }
                engine.setSpeechRate(rate); engine.setPitch(pitch)
                engine.speak("Easy left, into right bend. Roundabout, take the third exit.", TextToSpeech.QUEUE_FLUSH, null, "voice-preview")
            }
        }
        action("Use this voice") {
            if (ready) {
                val voice = selected()
                prefs.edit().putString("voice_name", voice?.name).putString("voice_engine", tts?.defaultEngine)
                    .putFloat("voice_rate",rate).putFloat("voice_pitch",pitch).apply()
                dismiss()
            }
        }
        action("Android voice settings / more voices") {
            tts?.stop()
            try { host.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
            catch (_: android.content.ActivityNotFoundException) { host.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        action("Back") { dismiss() }
        content.addView(label("Offline/online labels come from your speech engine. More voices depend on the voices installed on your phone. No voice sample is recorded or uploaded.", 13f))
        setContentView(ScrollView(host).apply { addView(content); isFillViewport = true })
        window?.setLayout(-1,-1); content.requestApplyInsets()
        tts = TextToSpeech(host, { result ->
            if (isShowing) {
                ready = result == TextToSpeech.SUCCESS
                if (ready) {
                    voices = tts?.voices.orEmpty().filter { !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
                        .sortedWith(compareBy<Voice> { it.locale.language != Locale.getDefault().language }.thenBy { it.isNetworkConnectionRequired }.thenBy { it.name })
                    val names = voices.map { "${it.locale.displayName} · ${it.name} · ${if (it.isNetworkConnectionRequired) "online" else "offline"}" }
                    spinner.adapter = ArrayAdapter(host, android.R.layout.simple_spinner_dropdown_item, names.ifEmpty { listOf("System default") })
                    spinner.setSelection(voices.indexOfFirst { it.name == prefs.getString("voice_name", null) }.coerceAtLeast(0))
                    status.text = "${voices.size} voices available. Preview while parked. Reopen after installing more voices."
                } else status.text = "Speech engine unavailable. Install/enable one in Android settings."
            }
        }, prefs.getString("voice_engine", null))
    }
    override fun onStop() { tts?.stop(); super.onStop() }
    override fun dismiss() { tts?.stop(); tts?.shutdown(); tts = null; super.dismiss() }
}