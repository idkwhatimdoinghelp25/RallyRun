package com.krabz.rallyrun

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Private thumbnails only; re-check RLS through RingClient on every page generation. */
class RingImages(private val host: Activity,private val client: RingClient) {
    private val main=Handler(Looper.getMainLooper())
    private val worker=ThreadPoolExecutor(1,1,10,TimeUnit.SECONDS,ArrayBlockingQueue<Runnable>(24),ThreadPoolExecutor.DiscardOldestPolicy())
    private val cache=object: LruCache<String,Bitmap>(8*1024*1024) { override fun sizeOf(key: String,value: Bitmap)=value.byteCount }
    @Volatile private var generation=0
    @Volatile private var closed=false
    fun nextPage() { generation++;worker.queue.clear();cache.evictAll();main.removeCallbacksAndMessages(null) }
    fun load(view: ImageView,id: String) {
        val page=generation;view.tag=id
        cache.get(id)?.let { view.setImageBitmap(it);return }
        worker.execute {
            if(closed || page!=generation) return@execute
            val bitmap=try {
                val media=client.downloadMedia(id)
                check(media.mime=="image/jpeg")
                val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                BitmapFactory.decodeByteArray(media.bytes,0,media.bytes.size,opts)
                require(opts.outWidth in 1..32000 && opts.outHeight in 1..32000)
                var sample=1;while(maxOf(opts.outWidth,opts.outHeight)/sample>700) sample*=2
                opts.inJustDecodeBounds=false;opts.inSampleSize=sample
                BitmapFactory.decodeByteArray(media.bytes,0,media.bytes.size,opts)
            } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
            if(!closed && page==generation) {
                if(bitmap!=null) cache.put(id,bitmap)
                main.post {
                    if(!closed && page==generation && view.tag==id && !host.isFinishing) {
                        if(bitmap!=null) { view.setImageBitmap(bitmap);view.contentDescription="Shared cover" }
                        else {
                            view.contentDescription="Cover unavailable; refresh to retry"
                            (((view.parent as? android.widget.FrameLayout)?.getChildAt(0)) as? android.widget.TextView)?.text="Cover unavailable · refresh to retry"
                        }
                    }
                }
            }
        }
    }
    fun close() { closed=true;nextPage();worker.shutdownNow() }
}