package com.krabz.rallyrun

import android.app.Activity
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/** Short-lived navigation audio; no queued backlog, retries or speech after a GPS suspension. */
class DriveSpeech(private val host: Activity) {
    private var engine: TextToSpeech?=null
    private var ready=false
    private var closed=false
    private val main=Handler(Looper.getMainLooper())
    private val audio=host.getSystemService(Activity.AUDIO_SERVICE) as AudioManager
    private var request: AudioFocusRequest?=null
    private val listener=AudioManager.OnAudioFocusChangeListener { if (it<0) stop() }
    private val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    init {
        val prefs=host.getSharedPreferences("rallyrun",Activity.MODE_PRIVATE)
        engine=TextToSpeech(host,{ result ->
            if (!closed) {
                ready=result==TextToSpeech.SUCCESS && engine?.let { VoiceOptions.apply(it,host) }==true
                engine?.setAudioAttributes(attributes)
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onDone(id: String?) { main.post { release() } }
                    @Deprecated("Deprecated Android API") override fun onError(id: String?) { main.post { release() } }
                })
            }
        },prefs.getString("voice_engine",null))
    }
    private fun release() {
        if (Build.VERSION.SDK_INT>=26) request?.let { audio.abandonAudioFocusRequest(it) }
        else audio.abandonAudioFocus(listener)
        request=null
    }
    fun say(text: String): Boolean {
        val tts=engine ?: return false
        if (!ready || closed || tts.isSpeaking) return false
        if (!VoiceOptions.apply(tts,host)) return false
        val result=if (Build.VERSION.SDK_INT>=26) {
            val focus=AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes).setOnAudioFocusChangeListener(listener).build()
            request=focus;audio.requestAudioFocus(focus)
        } else audio.requestAudioFocus(listener,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        if (result!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { release();return false }
        if (tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"live-${android.os.SystemClock.elapsedRealtime()}")!=TextToSpeech.SUCCESS) {
            release();return false
        }
        return true
    }
    fun stop() { engine?.stop();release() }
    fun close() { closed=true;stop();engine?.shutdown();engine=null;main.removeCallbacksAndMessages(null) }
}