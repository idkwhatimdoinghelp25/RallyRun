package com.krabz.rallyrun

import android.content.Context
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/** Local, lossless A/V remux. Never uploads, modifies the source, or falls back to raw bytes. */
object RingVideoPreparation {
    private class MemorySource(private val bytes: ByteArray): MediaDataSource() {
        override fun getSize()=bytes.size.toLong()
        override fun close() {}
        override fun readAt(position: Long,buffer: ByteArray,offset: Int,size: Int): Int {
            if(size==0) return 0
            if(position<0 || position>=bytes.size) return -1
            val count=minOf(size,bytes.size-position.toInt())
            bytes.copyInto(buffer,offset,position.toInt(),position.toInt()+count);return count
        }
    }

    // A new format, not the extractor's potentially metadata-bearing format.
    private fun formatForMuxer(input: MediaFormat): MediaFormat {
        val mime=input.getString(MediaFormat.KEY_MIME) ?: error("Missing video/audio format.")
        val output=when(mime) {
            "video/avc","video/hevc" -> {
                val width=input.getInteger(MediaFormat.KEY_WIDTH);val height=input.getInteger(MediaFormat.KEY_HEIGHT)
                require(width in 1..8192 && height in 1..8192) { "Unsupported MP4 dimensions." }
                MediaFormat.createVideoFormat(mime,width,height)
            }
            "audio/mp4a-latm" -> {
                val rate=input.getInteger(MediaFormat.KEY_SAMPLE_RATE);val channels=input.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                require(rate in 8000..192000 && channels in 1..8) { "Unsupported MP4 audio." }
                MediaFormat.createAudioFormat(mime,rate,channels)
            }
            else -> error("This MP4 codec cannot be safely prepared. Use an H.264/H.265 video with optional AAC audio.")
        }
        for(i in 0..2) {
            val key="csd-$i"
            if(input.containsKey(key)) {
                val source=input.getByteBuffer(key)?.duplicate() ?: error("Missing codec configuration.")
                require(source.remaining() in 1..(256*1024)) { "Unsupported codec configuration." }
                val copy=ByteArray(source.remaining());source.get(copy);output.setByteBuffer(key,ByteBuffer.wrap(copy))
            }
        }
        return output
    }

    fun scrub(context: Context,raw: ByteArray): ByteArray {
        require(RingMediaRules.validSize(raw.size.toLong())) { "Original MP4 limit is still 6 MiB. No compression or trimming is performed." }
        require(raw.size>=12 && String(raw,4,4,Charsets.US_ASCII)=="ftyp") { "This is not a supported MP4 container." }
        val extractor=MediaExtractor();val source=MemorySource(raw)
        var output: File?=null;var muxer: MediaMuxer?=null
        try {
            extractor.setDataSource(source)
            require(extractor.trackCount in 1..16) { "Unsupported MP4 tracks." }
            val selected=mutableListOf<Int>();var videos=0;var audios=0
            for(i in 0 until extractor.trackCount) {
                val format=extractor.getTrackFormat(i);val mime=format.getString(MediaFormat.KEY_MIME).orEmpty()
                if(mime.startsWith("video/") || mime.startsWith("audio/")) {
                    if(mime.startsWith("video/")) {
                        videos++
                    } else audios++
                    selected.add(i)
                } // timed GPS, subtitles, thumbnails and other data tracks are deliberately not copied
            }
            require(videos==1 && audios<=1) { "Choose a single-video MP4 with at most one audio track." }
            // Extractor formats do not consistently expose the container display matrix.
            // Read ONLY geometry through the retriever; never copy its other metadata.
            val retriever=MediaMetadataRetriever()
            val rotation=try {
                retriever.setDataSource(source)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                    ?: 0
            } finally { retriever.release() }
            require(rotation in listOf(0,90,180,270)) { "Unsupported video rotation." }
            // MediaMuxer requires a seekable output. Only a new app-private cache file is used.
            val file=File.createTempFile("ring-scrub-",".mp4",context.cacheDir);output=file
            val writer=MediaMuxer(file.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);muxer=writer
            if(rotation!=0) writer.setOrientationHint(rotation) // display geometry, not GPS/origin metadata
            val tracks=selected.associateWith { writer.addTrack(formatForMuxer(extractor.getTrackFormat(it))) }
            selected.forEach { extractor.selectTrack(it) }
            writer.start()
            val buffer=ByteBuffer.allocateDirect(RingMediaRules.MAX_BYTES+1)
            val info=MediaCodec.BufferInfo();val counts=selected.associateWith { 0 }.toMutableMap()
            var total=0L;var samples=0
            while(true) {
                val index=extractor.sampleTrackIndex
                if(index<0) break
                require(++samples<=400000) { "Excessive MP4 sample count." }
                require(extractor.sampleFlags and (MediaExtractor.SAMPLE_FLAG_ENCRYPTED or MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME)==0) { "Encrypted or partial MP4 samples are not supported." }
                buffer.clear();val size=extractor.readSampleData(buffer,0)
                if(size<0) break
                total+=size
                require(size>0 && total<=RingMediaRules.MAX_BYTES && extractor.sampleTime>=0) { "Unsupported or oversized MP4 samples." }
                val flags=if(extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC!=0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0,size,extractor.sampleTime,flags)
                writer.writeSampleData(tracks.getValue(index),buffer,info)
                counts[index]=counts.getValue(index)+1
                require(file.length()<=RingMediaRules.MAX_BYTES) { "Prepared MP4 exceeds the unchanged 6 MiB limit." }
                if(!extractor.advance()) break
            }
            require(counts.values.all { it>0 }) { "MP4 has an empty audio/video track." }
            writer.stop();writer.release();muxer=null
            require(RingMediaRules.validSize(file.length())) { "Prepared MP4 exceeds the unchanged 6 MiB limit. Choose a smaller clip." }
            return Mp4Privacy.cleanFreshMuxed(file.readBytes())
        } finally {
            runCatching { muxer?.release() };runCatching { extractor.release() };source.close()
            // Only this function's generated scratch copy, never the selected original.
            output?.let { file -> if(file.exists()) { runCatching { file.outputStream().use { it.channel.truncate(0) } };file.delete() } }
        }
    }
}