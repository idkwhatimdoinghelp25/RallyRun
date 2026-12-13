package com.krabz.rallyrun

import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.nio.ByteBuffer
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VideoPrivacyDeviceTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private fun fixture(name: String)=instrumentation.context.assets.open(name).use { it.readBytes() }
    private class Source(val bytes: ByteArray): MediaDataSource() {
        override fun getSize()=bytes.size.toLong()
        override fun close() {}
        override fun readAt(position: Long,buffer: ByteArray,offset: Int,size: Int): Int {
            if(size==0) return 0
            if(position<0 || position>=bytes.size) return -1
            val n=minOf(size,bytes.size-position.toInt());bytes.copyInto(buffer,offset,position.toInt(),position.toInt()+n);return n
        }
    }
    private fun packets(bytes: ByteArray): Map<String,List<String>> {
        val extractor=MediaExtractor()
        try {
            extractor.setDataSource(Source(bytes));val result=mutableMapOf<String,List<String>>()
            for(i in 0 until extractor.trackCount) {
                val mime=extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)!!
                if(!mime.startsWith("audio/") && !mime.startsWith("video/")) continue
                extractor.selectTrack(i);extractor.seekTo(0,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val hashes=mutableListOf<String>();val buffer=ByteBuffer.allocate(6*1024*1024)
                while(true) {
                    buffer.clear();val n=extractor.readSampleData(buffer,0);if(n<0) break
                    val sample=ByteArray(n);buffer.position(0);buffer.get(sample)
                    hashes.add(MessageDigest.getInstance("SHA-256").digest(sample).joinToString("") { "%02x".format(it) })
                    if(!extractor.advance()) break
                }
                extractor.unselectTrack(i);result[mime]=hashes
            }
            return result
        } finally { extractor.release() }
    }
    private fun assertPrivateTagsAbsent(bytes: ByteArray) {
        val text=String(bytes,Charsets.ISO_8859_1)
        for(tag in listOf("PRIVATE_PHONE_TITLE","PRIVATE_PHONE_MAKER","PRIVATE_PHONE_MODEL","PRIVATE_RECORDING_COMMENT","+12.3456+078.9012/","2020-02-03")) assertFalse("Leaked $tag",text.contains(tag))
        assertArrayEquals(bytes,Mp4Privacy.cleanFreshMuxed(bytes))
    }
    @Test fun taggedVideoAndAudioAreLosslesslyRemuxedWithoutSourceTags() {
        val raw=fixture("tagged.mp4");val original=raw.copyOf();val clean=RingVideoPreparation.scrub(context,raw)
        assertArrayEquals(original,raw);assertPrivateTagsAbsent(clean)
        assertEquals(packets(raw),packets(clean));assertEquals(2,packets(clean).size)
        val retriever=MediaMetadataRetriever()
        try {
            retriever.setDataSource(Source(clean))
            assertNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION))
            assertNull(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
            val bitmap=retriever.getFrameAtTime(0);assertNotNull("Prepared video must decode",bitmap);bitmap?.recycle()
            assertTrue(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() in 900..1200)
        } finally { retriever.release() }
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("ring-scrub-") })
    }
    @Test fun portraitRotationIsPreserved() {
        val raw=fixture("rotated.mp4");val clean=RingVideoPreparation.scrub(context,raw)
        fun rotation(bytes: ByteArray): String? { val r=MediaMetadataRetriever();try { r.setDataSource(Source(bytes));return r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) } finally { r.release() } }
        assertEquals("Fixture must really be portrait", "90",rotation(raw))
        assertEquals("Prepared video must keep portrait orientation", "90",rotation(clean))
        assertEquals(packets(raw),packets(clean));assertPrivateTagsAbsent(clean)
    }
    @Test fun videoWithoutAudioStillWorks() {
        val raw=fixture("silent.mp4");val clean=RingVideoPreparation.scrub(context,raw)
        assertEquals(packets(raw),packets(clean));assertEquals(setOf("video/avc"),packets(clean).keys);assertPrivateTagsAbsent(clean)
    }
    @Test fun audioOnlyFailsWithoutOriginalFallback() {
        try { RingVideoPreparation.scrub(context,fixture("audio-only.mp4"));fail("Must reject audio-only MP4") } catch(_: IllegalArgumentException) {}
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("ring-scrub-") })
    }
    @Test fun corruptVideoFailsClosed() {
        try { RingVideoPreparation.scrub(context,fixture("tagged.mp4").copyOf(28));fail("Must reject truncated video") } catch(_: Exception) {}
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("ring-scrub-") })
    }
    @Test fun sixMiBLimitUnchanged() {
        try { RingVideoPreparation.scrub(context,ByteArray(RingMediaRules.MAX_BYTES+1));fail("Must reject oversized video") } catch(_: IllegalArgumentException) {}
        assertEquals(6*1024*1024,RingMediaRules.MAX_BYTES)
    }
}