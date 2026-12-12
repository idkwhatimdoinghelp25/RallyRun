package com.krabz.rallyrun

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Bounded, sampled in-memory thumbnails only. Never copies originals or writes a disk cache. */
class TripImages(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val executor = ThreadPoolExecutor(2,2,10,TimeUnit.SECONDS,ArrayBlockingQueue<Runnable>(32),ThreadPoolExecutor.DiscardOldestPolicy())
    private val cache = object : LruCache<String,Bitmap>(8*1024*1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    @Volatile private var closed = false
    fun load(view: ImageView, uri: String, video: Boolean = false) {
        val key = "$video:$uri";view.tag=key;view.setImageDrawable(null)
        if (uri.isBlank() || closed) return
        cache.get(key)?.let { view.setImageBitmap(it);return }
        executor.execute {
            val bitmap = try {
                if (video) {
                    if (android.os.Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(Uri.parse(uri),android.util.Size(512,288),null) else null
                } else {
                    val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    context.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it,null,bounds) }
                    require(bounds.outWidth in 1..60_000 && bounds.outHeight in 1..60_000)
                    var sample=1
                    while (maxOf(bounds.outWidth,bounds.outHeight)/sample > 700) sample*=2
                    val decoded=context.contentResolver.openInputStream(Uri.parse(uri))?.use {
                        BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample })
                    }
                    val orientation=if (android.os.Build.VERSION.SDK_INT >= 24) try {
                        context.contentResolver.openInputStream(Uri.parse(uri))?.use {
                            android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1)
                        } ?: 1
                    } catch (_: Exception) { 1 } else 1
                    if (decoded != null && orientation in 2..8) {
                        val matrix=android.graphics.Matrix()
                        when (orientation) {
                            2 -> matrix.setScale(-1f,1f)
                            3 -> matrix.setRotate(180f)
                            4 -> { matrix.setRotate(180f);matrix.postScale(-1f,1f) }
                            5 -> { matrix.setRotate(90f);matrix.postScale(-1f,1f) }
                            6 -> matrix.setRotate(90f)
                            7 -> { matrix.setRotate(-90f);matrix.postScale(-1f,1f) }
                            8 -> matrix.setRotate(-90f)
                        }
                        Bitmap.createBitmap(decoded,0,0,decoded.width,decoded.height,matrix,true)
                    } else decoded
                }
            } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
            if (bitmap != null && !closed) {
                cache.put(key,bitmap)
                main.post { if (!closed && view.tag == key) view.setImageBitmap(bitmap) }
            }
        }
    }
    fun close() { closed=true;executor.shutdownNow();main.removeCallbacksAndMessages(null) }
}