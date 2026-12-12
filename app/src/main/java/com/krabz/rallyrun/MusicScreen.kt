package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Window
import android.widget.*
import androidx.media3.common.Player
import androidx.media3.session.MediaController

class MusicScreen(private val host: Activity, private val player: MediaController,
    private val chooseFiles: () -> Unit) : Dialog(host) {
    private val look = Appearance(host)
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var title: TextView
    private lateinit var detail: TextView
    private lateinit var play: Button
    private lateinit var progress: SeekBar
    private val update = object : Runnable {
        override fun run() {
            if (!isShowing) return
            title.text = player.mediaMetadata.title ?: "Pick your local music"
            detail.text = player.playerError?.let { "Couldn't play this file. Select it again or skip it." }
                ?: "${player.mediaItemCount} tracks · ${if (player.isPlaying) "Playing" else "Paused"}"
            play.text = if (player.isPlaying) "Pause" else "Play"
            progress.isEnabled = player.duration > 0
            progress.progress = if (player.duration > 0) ((player.currentPosition.toDouble() / player.duration) * 1000).toInt() else 0
            handler.postDelayed(this, 500)
        }
    }
    private fun dp(n: Int) = (host.resources.displayMetrics.density * n).toInt()
    private fun button(text: String, action: () -> Unit) = Button(host).apply {
        this.text = text; isAllCaps = false; typeface = look.font()
        setTextColor(look.accentText)
        backgroundTintList = android.content.res.ColorStateList.valueOf(look.accent)
        setOnClickListener { action() }
    }
    private fun label(text: String, size: Float) = TextView(host).apply {
        this.text = text; textSize = size; setTextColor(look.text); typeface = look.font(size >= 20)
        setPadding(0, dp(6), 0, dp(6))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setBackgroundDrawableResource(android.R.color.transparent)
        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(20), dp(20), dp(20))
            background = look.backdrop(dp(24).toFloat())
        }
        content.addView(label("LOCAL MUSIC", 12f).apply { setTextColor(look.accentInk) })
        title = label("", 23f).apply { maxLines = 2 }
        detail = label("", 12f)
        content.addView(title); content.addView(detail)
        progress = SeekBar(host).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(look.accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(look.accent)
            contentDescription = "Music playback position"
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser && player.duration > 0) player.seekTo(player.duration * value / 1000)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        content.addView(progress)
        val controls = LinearLayout(host)
        controls.addView(button("Previous") { player.seekToPreviousMediaItem() }, LinearLayout.LayoutParams(0, dp(54), 1f))
        play = button("Play") {
            if (player.isPlaying) player.pause() else {
                if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition(0)
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            }
        }
        controls.addView(play, LinearLayout.LayoutParams(0, dp(54), 1f))
        controls.addView(button("Next") { player.seekToNextMediaItem() }, LinearLayout.LayoutParams(0, dp(54), 1f))
        content.addView(controls)
        val options = LinearLayout(host)
        options.addView(button("Add music") { chooseFiles() }, LinearLayout.LayoutParams(0, dp(54), 1f))
        options.addView(button("Close") { dismiss() }, LinearLayout.LayoutParams(0, dp(54), 1f))
        content.addView(options)
        content.addView(label("Choose files while parked. Background playback and media controls are handled by Android. Keeping this app open doesn't make phone interaction legal while driving.", 12f).apply { setTextColor(look.muted) })
        setContentView(content)
        window?.setLayout(-1, -2); window?.setGravity(Gravity.BOTTOM)
    }
    override fun onStart() { super.onStart(); handler.post(update) }
    override fun dismiss() { handler.removeCallbacksAndMessages(null); super.dismiss() }
}