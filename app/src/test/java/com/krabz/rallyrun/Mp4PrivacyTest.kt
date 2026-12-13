package com.krabz.rallyrun

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class Mp4PrivacyTest {
    private fun box(type: String,data: ByteArray=byteArrayOf())=ByteBuffer.allocate(8+data.size)
        .putInt(8+data.size).put(type.toByteArray(Charsets.ISO_8859_1)).put(data).array()
    private fun text(value: String)=value.toByteArray(Charsets.ISO_8859_1)
    private val ftyp=box("ftyp",text("isom0000"))
    private val media=box("mdat",text("compressed samples stay exact"))
    private fun clip(vararg children: ByteArray)=ftyp+box("moov",children.fold(byteArrayOf()) { a,b -> a+b })+media
    private fun scrub(vararg children: ByteArray)=Mp4Privacy.cleanFreshMuxed(clip(*children))
    private fun clock(version: Int)=ByteArray(if(version==1) 36 else 24) { 17 }.apply { this[0]=version.toByte() }
    private fun contains(bytes: ByteArray,s: String)=String(bytes,Charsets.ISO_8859_1).contains(s)
    private fun rejected(bytes: ByteArray) { try { Mp4Privacy.cleanFreshMuxed(bytes);fail("Expected rejection") } catch(_: IllegalArgumentException) {} catch(_: IllegalStateException) {} }

    @Test fun userMetadataRemoved() { assertFalse(contains(scrub(box("udta",text("Private phone GPS"))),"Private phone GPS")) }
    @Test fun nestedMetadataRemovedWithoutParsingPayload() { assertFalse(contains(scrub(box("trak",box("udta",text("not even valid boxes")))),"not even valid boxes")) }
    @Test fun metaKeysRemoved() { assertFalse(contains(scrub(box("meta",text("com.apple.quicktime.location.ISO6709"))),"ISO6709")) }
    @Test fun uuidPayloadRemoved() { assertFalse(contains(scrub(box("uuid",text("secret device serial"))),"secret device serial")) }
    @Test fun locationBoxRemoved() { assertFalse(contains(scrub(box("loci",text("private coordinates"))),"private coordinates")) }
    @Test fun quicktimeLocationRemoved() { assertFalse(contains(scrub(box("©xyz",text("+12.34+056.78/"))),"+12.34")) }
    @Test fun freeSpaceZeroed() { assertFalse(contains(scrub(box("free",text("unused private text"))),"private text")) }
    @Test fun skipSpaceZeroed() { assertFalse(contains(scrub(box("skip",text("unused device name"))),"device name")) }
    @Test fun originalBytesUnchanged() { val input=clip(box("udta",text("private")));val saved=input.copyOf();Mp4Privacy.cleanFreshMuxed(input);assertArrayEquals(saved,input) }
    @Test fun boxOffsetsAndLengthUnchanged() { val input=clip(box("udta",ByteArray(79)));val output=Mp4Privacy.cleanFreshMuxed(input);assertEquals(input.size,output.size);assertArrayEquals(media,output.copyOfRange(output.size-media.size,output.size)) }
    @Test fun videoSamplePayloadNotAltered() { val output=scrub(box("udta",text("private")));assertTrue(contains(output,"compressed samples stay exact")) }
    @Test fun encodedStreamIsNotClaimedAnonymous() { val mdat=box("mdat",text("embedded recording info"));val input=ftyp+box("moov")+mdat;assertTrue(contains(Mp4Privacy.cleanFreshMuxed(input),"embedded recording info")) }
    @Test fun legacyClocksCleared() { for(type in listOf("mvhd","tkhd","mdhd")) { val input=clip(box(type,clock(0)));val output=Mp4Privacy.cleanFreshMuxed(input);val p=ftyp.size+8+8;assertTrue(output.copyOfRange(p+4,p+12).all { it==0.toByte() });assertEquals(17,output[p+12].toInt()) } }
    @Test fun versionOneClocksCleared() { val output=scrub(box("mvhd",clock(1)));val p=ftyp.size+16;assertTrue(output.copyOfRange(p+4,p+20).all { it==0.toByte() });assertEquals(17,output[p+20].toInt()) }
    @Test fun unknownClockVersionRejected() { rejected(clip(box("mdhd",clock(2)))) }
    @Test fun handlerNameRemoved() { val output=scrub(box("hdlr",ByteArray(24)+text("Private Phone")));assertFalse(contains(output,"Private Phone")) }
    @Test fun compressorNameRemoved() {
        val entry=ByteArray(78).apply { text("PRIVATE_ENCODER").copyInto(this,42) }
        val stsd=ByteBuffer.allocate(8).putInt(0).putInt(1).array()+box("avc1",entry)
        assertFalse(contains(scrub(box("stsd",stsd)),"PRIVATE_ENCODER"))
    }
    @Test fun unknownBoxFailsClosed() { rejected(clip(box("oops",text("private")))) }
    @Test fun sourceMetadataBearingCodecRejected() { val stsd=ByteBuffer.allocate(8).putInt(0).putInt(1).array()+box("mett",ByteArray(28));rejected(clip(box("stsd",stsd))) }
    @Test fun emptyInputRejected() { rejected(byteArrayOf()) }
    @Test fun missingMovieRejected() { rejected(ftyp+media) }
    @Test fun missingSamplesRejected() { rejected(ftyp+box("moov")) }
    @Test fun duplicateFileHeaderRejected() { rejected(ftyp+clip()) }
    @Test fun truncatedBoxRejected() { rejected(clip()+byteArrayOf(0,1,2)) }
    @Test fun boxOutsideFileRejected() { rejected(clip()+ByteBuffer.allocate(8).putInt(Int.MAX_VALUE).put(text("udta")).array()) }
    @Test fun tooSmallBoxRejected() { rejected(clip()+ByteBuffer.allocate(8).putInt(4).put(text("free")).array()) }
    @Test fun excessiveNestingRejected() { var nested=box("free");repeat(15) { nested=box("trak",nested) };rejected(clip(nested)) }
    @Test fun extendedMetadataBoxRedacted() { val data=text("private tag");val extended=ByteBuffer.allocate(16+data.size).putInt(1).put(text("uuid")).putLong((16+data.size).toLong()).put(data).array();assertFalse(contains(scrub(extended),"private tag")) }
    @Test fun oversizedOutputRejected() { rejected(ByteArray(RingMediaRules.MAX_BYTES+1)) }
    @Test fun scrubIsIdempotent() { val first=scrub(box("udta",text("GPS")),box("mdhd",clock(0)));assertArrayEquals(first,Mp4Privacy.cleanFreshMuxed(first)) }
}