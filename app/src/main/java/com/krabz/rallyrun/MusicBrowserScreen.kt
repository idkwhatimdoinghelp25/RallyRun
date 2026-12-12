package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import java.util.concurrent.Executors

class MusicBrowserScreen(private val host: Activity, private val player: MediaController) :
    Dialog(host, android.R.style.Theme_Material_NoActionBar) {
    private val look = Appearance(host)
    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var songs = listOf<LibrarySong>()
    private var visible = listOf<LibrarySong>()
    private var revision = 0
    private var closed = false
    private lateinit var query: EditText
    private lateinit var count: TextView
    private lateinit var list: ListView
    private val adapter = object : BaseAdapter() {
        override fun getCount() = visible.size
        override fun getItem(position: Int) = visible[position]
        override fun getItemId(position: Int) = visible[position].queueIndex.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val song = visible[position]
            val current = song.mediaId == player.currentMediaItem?.mediaId
            return ((convertView as? TextView) ?: TextView(host)).apply {
                text = (if (current) "♫  " else "") + song.title
                textSize = 16f; typeface = look.font(current)
                setTextColor(if (current) look.accentInk else look.text)
                setPadding(dp(16),dp(15),dp(16),dp(15)); minHeight = dp(60)
                setBackgroundColor(if (current) look.button else look.surface)
                contentDescription = "${song.title}${if (current) ", current song" else ""}. Tap to play."
            }
        }
    }
    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) { reload() }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { adapter.notifyDataSetChanged() }
    }
    private val search = Runnable { filter() }
    private fun dp(n: Int) = (host.resources.displayMetrics.density*n).toInt()
    private fun label(value: String, size: Float = 15f) = TextView(host).apply {
        text = value; textSize = size; setTextColor(look.text); typeface = look.font(size >= 20)
        setPadding(0,dp(8),0,dp(8))
    }
    private fun button(value: String, action: () -> Unit) = Button(host).apply {
        text = value; isAllCaps = false; setTextColor(look.accentText)
        backgroundTintList = ColorStateList.valueOf(look.accent)
        setOnClickListener { action() }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val content = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(look.background)
            setOnApplyWindowInsetsListener { view, insets ->
                view.setPadding(dp(18)+insets.systemWindowInsetLeft,dp(12)+insets.systemWindowInsetTop,
                    dp(18)+insets.systemWindowInsetRight,dp(12)+insets.systemWindowInsetBottom); insets
            }
            isFocusableInTouchMode = true
        }
        val heading = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }
        heading.addView(label("Your music", 25f), LinearLayout.LayoutParams(0,-2,1f))
        heading.addView(button("Back") { dismiss() },LinearLayout.LayoutParams(dp(80),dp(48)))
        content.addView(heading)
        val searchRow = LinearLayout(host).apply { gravity = Gravity.CENTER_VERTICAL }
        query = EditText(host).apply {
            hint = "Search your songs…"; isSingleLine = true; textSize = 16f
            setTextColor(look.text); setHintTextColor(look.muted)
            contentDescription = "Search scanned songs by filename or title"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    revision++
                    handler.removeCallbacks(search); handler.postDelayed(search,150)
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        searchRow.addView(query,LinearLayout.LayoutParams(0,dp(52),1f))
        searchRow.addView(button("Clear") { query.setText("") },LinearLayout.LayoutParams(dp(80),dp(48)))
        content.addView(searchRow)
        count = label("Loading library…",13f).apply { setTextColor(look.muted) }
        content.addView(count)
        content.addView(label("Tap a song to play it. Your shuffle setting stays unchanged. Browse while parked.",12f).apply { setTextColor(look.muted) })
        list = ListView(host).apply {
            adapter = this@MusicBrowserScreen.adapter
            dividerHeight = dp(4)
            setOnItemClickListener { _, _, position, _ -> play(visible[position]) }
        }
        val listContainer = FrameLayout(host)
        val empty = label("No songs found. Clear the search, or use Music → Add folder / Rescan.").apply { gravity = Gravity.CENTER }
        listContainer.addView(list,FrameLayout.LayoutParams(-1,-1))
        listContainer.addView(empty,FrameLayout.LayoutParams(-1,-1))
        list.emptyView = empty
        content.addView(listContainer,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(content)
        window?.setLayout(-1,-1)
        content.requestFocus(); content.requestApplyInsets()
        player.addListener(listener)
        reload()
    }
    private fun reload() {
        if (closed) return
        songs = (0 until player.mediaItemCount).map { index ->
            val item = player.getMediaItemAt(index)
            LibrarySong(item.mediaId,item.mediaMetadata.title?.toString() ?: "Local track",index)
        }.sortedWith(compareBy<LibrarySong> { it.searchKey }.thenBy { it.queueIndex })
        revision++; filter()
    }
    private fun filter() {
        if (closed) return
        val snapshot = songs
        val text = query.text.toString()
        val request = revision
        worker.execute {
            val matches = SongSearch.filter(snapshot,text)
            handler.post {
                if (!closed && request == revision) {
                    visible = matches
                    count.text = "${matches.size} of ${snapshot.size} songs"
                    adapter.notifyDataSetChanged()
                }
            }
        }
    }
    private fun play(song: LibrarySong) {
        val index = if (song.queueIndex < player.mediaItemCount && player.getMediaItemAt(song.queueIndex).mediaId == song.mediaId) song.queueIndex
            else (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == song.mediaId }
        if (index == null) { reload(); return }
        try {
            player.seekTo(index,0L)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
            (host.getSystemService(Activity.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(query.windowToken,0)
            query.clearFocus()
            adapter.notifyDataSetChanged()
        } catch (_: IllegalStateException) {
            Toast.makeText(host,"Music player disconnected. Close and reopen Music.",Toast.LENGTH_LONG).show()
        }
    }
    override fun dismiss() {
        if (!closed) {
            closed = true; revision++
            player.removeListener(listener)
            handler.removeCallbacksAndMessages(null); worker.shutdownNow()
        }
        super.dismiss()
    }
}