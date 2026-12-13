package com.krabz.rallyrun

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioManager
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.net.Uri
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.*
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

data class PreparedRingMedia(val bytes: ByteArray,val mime: String) {
    val digest by lazy { MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } }
}

object RingMediaPreparation {
    fun read(context: Context,choice: RingMediaChoice): PreparedRingMedia {
        val uri=Uri.parse(choice.uri)
        require(uri.scheme=="content") { "Choose an existing local photo/video." }
        // Photos may be larger locally; only a sampled, EXIF-free <=6 MiB JPEG is uploaded.
        val sourceLimit=if(choice.mime=="video/mp4") RingMediaRules.MAX_BYTES else 32*1024*1024
        val raw=context.contentResolver.openInputStream(uri)?.use { input ->
            val out=ByteArrayOutputStream();val buffer=ByteArray(8192)
            while(true) { val n=input.read(buffer);if(n<0) break
                require(out.size()+n<=sourceLimit) { "Source photo limit is 32 MiB; original MP4 limit is 6 MiB. Nothing was silently omitted." }
                out.write(buffer,0,n)
            };out.toByteArray()
        } ?: error("This local media link is no longer readable. Relink it in Profile/Trips first.")
        require(raw.isNotEmpty()) { "The selected file is empty." }
        if (choice.mime=="video/mp4") {
            require(raw.size>=12 && String(raw,4,4,Charsets.US_ASCII)=="ftyp") { "This is not a supported MP4 container." }
            return PreparedRingMedia(raw,"video/mp4")
        }
        require(choice.mime.startsWith("image/")) { "Only photos and MP4 videos are supported." }
        val options=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        BitmapFactory.decodeByteArray(raw,0,raw.size,options)
        require(options.outWidth in 1..32000 && options.outHeight in 1..32000) { "Unsupported or excessively large photo." }
        var sample=1
        while(options.outWidth/sample>2048 || options.outHeight/sample>2048) sample*=2
        options.inJustDecodeBounds=false;options.inSampleSize=sample
        val bitmap=BitmapFactory.decodeByteArray(raw,0,raw.size,options) ?: error("This photo cannot be decoded.")
        val orientation=runCatching { ExifInterface(ByteArrayInputStream(raw)).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL) }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix=Matrix().apply {
            when(orientation) {
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f,1f)
                ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f,-1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> { setRotate(90f);postScale(-1f,1f) }
                ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
                ExifInterface.ORIENTATION_TRANSVERSE -> { setRotate(-90f);postScale(-1f,1f) }
                ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(-90f)
            }
        }
        val rotated=Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true)
        try {
            val out=ByteArrayOutputStream()
            check(rotated.compress(Bitmap.CompressFormat.JPEG,88,out)) { "Could not prepare photo." }
            val bytes=out.toByteArray();require(RingMediaRules.validSize(bytes.size.toLong())) { "Prepared photo is too large." }
            // Re-encoding pixels into a fresh JPEG deliberately omits EXIF/GPS/name metadata.
            return PreparedRingMedia(bytes,"image/jpeg")
        } finally { if(rotated!==bitmap) rotated.recycle();bitmap.recycle() }
    }
}

/** Memory-only authenticated downloads; no public URLs, external viewer grants or disk cache. */
class RingMediaViewer(private val host: Activity,private val media: PreparedRingMedia,private val upload: (() -> Unit)?=null): Dialog(host) {
    private var player: MediaPlayer?=null
    private var bitmap: Bitmap?=null
    private val audio=host.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val focus=AudioManager.OnAudioFocusChangeListener { change -> if(change<=0) runCatching { player?.pause() } }
    private var released=false
    override fun onCreate(saved: android.os.Bundle?) {
        super.onCreate(saved)
        val root=LinearLayout(host).apply { orientation=LinearLayout.VERTICAL;setPadding(16,16,16,16) }
        root.addView(TextView(host).apply { text="Shared media · copies cannot be recalled" })
        if(media.mime=="image/jpeg") {
            val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeByteArray(media.bytes,0,media.bytes.size,opts)
            require(opts.outWidth in 1..32000 && opts.outHeight in 1..32000)
            var sample=1;while(opts.outWidth/sample>2048 || opts.outHeight/sample>2048) sample*=2
            opts.inJustDecodeBounds=false;opts.inSampleSize=sample
            bitmap=BitmapFactory.decodeByteArray(media.bytes,0,media.bytes.size,opts)
            root.addView(ImageView(host).apply { contentDescription="Shared photo";adjustViewBounds=true;setImageBitmap(bitmap) },LinearLayout.LayoutParams(-1,0,1f))
        } else {
            val surface=SurfaceView(host)
            root.addView(surface,LinearLayout.LayoutParams(-1,0,1f))
            val play=Button(host).apply { text="Preparing video…";isEnabled=false }
            root.addView(play)
            val message=TextView(host);root.addView(message)
            surface.holder.addCallback(object: SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    if(released) return
                    try {
                        player=MediaPlayer().apply {
                            setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
                            setDataSource(object: MediaDataSource() {
                                override fun getSize()=media.bytes.size.toLong()
                                override fun close() { }
                                override fun readAt(position: Long,buffer: ByteArray,offset: Int,size: Int): Int {
                                    if(position<0 || position>=media.bytes.size) return -1
                                    val count=minOf(size,(media.bytes.size-position).toInt())
                                    System.arraycopy(media.bytes,position.toInt(),buffer,offset,count);return count
                                }
                            })
                            setDisplay(holder)
                            setOnPreparedListener { if(!released) { play.text="Play / pause";play.isEnabled=true } }
                            setOnErrorListener { _,_,_ -> message.text="This phone cannot play this video.";play.isEnabled=false;true }
                            prepareAsync()
                        }
                        play.setOnClickListener {
                            runCatching {
                                player?.let { p ->
                                    if(p.isPlaying) p.pause() else if(audio.requestAudioFocus(focus,AudioManager.STREAM_MUSIC,AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED) p.start()
                                }
                            }.onFailure { message.text="Video playback unavailable." }
                        }
                    } catch (_: Exception) { message.text="This phone cannot play this video." }
                }
                override fun surfaceChanged(holder: SurfaceHolder,format: Int,width: Int,height: Int) { }
                override fun surfaceDestroyed(holder: SurfaceHolder) { release() }
            })
        }
        upload?.let { action -> root.addView(Button(host).apply { text="Share this selected media…";setOnClickListener { dismiss();action() } }) }
        root.addView(Button(host).apply { text="Close";setOnClickListener { dismiss() } })
        setContentView(root);window?.setLayout(-1,(host.resources.displayMetrics.heightPixels*.8).toInt())
    }
    private fun release() { if(released) return;released=true;runCatching { player?.release() };player=null;audio.abandonAudioFocus(focus);bitmap?.recycle();bitmap=null }
    override fun dismiss() { release();super.dismiss() }
    override fun onStop() { release();super.onStop() }
}