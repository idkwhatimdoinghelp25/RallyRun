package com.krabz.rallyrun

/** Final pass over a FRESH MediaMuxer output, not a general-purpose input-file scrubber.
 * Same-sized redaction keeps every sample offset and all compressed audio/video intact.
 */
object Mp4Privacy {
    private val containers=setOf("moov","trak","mdia","minf","stbl","edts","dinf")
    private val discard=setOf("udta","meta","uuid","loci","©xyz","free","skip")
    private val leaves=setOf("ftyp","mdat","mvhd","tkhd","mdhd","hdlr","vmhd","smhd","nmhd",
        "stsd","stts","stss","ctts","stsc","stsz","stz2","stco","co64","elst","dref",
        "sdtp","sgpd","sbgp")

    fun cleanFreshMuxed(source: ByteArray): ByteArray {
        require(RingMediaRules.validSize(source.size.toLong())) { "Prepared MP4 exceeds the unchanged 6 MiB limit." }
        val bytes=source.copyOf()
        fun u32(p: Int): Long {
            require(p>=0 && p+4<=bytes.size) { "Truncated MP4." }
            return (0..3).fold(0L) { v,i -> (v shl 8) or (bytes[p+i].toLong() and 255) }
        }
        fun name(p: Int)=String(bytes,p,4,Charsets.ISO_8859_1)
        fun zero(from: Int,to: Int) { require(from in 0..to && to<=bytes.size);bytes.fill(0,from,to) }
        val top=mutableListOf<String>()
        fun visit(start: Int,end: Int,depth: Int) {
            require(depth<=12) { "Excessively nested MP4." }
            var p=start
            while(p<end) {
                require(end-p>=8) { "Truncated MP4 box." }
                val small=u32(p);var header=8
                val size=when(small) {
                    0L -> (end-p).toLong()
                    1L -> { require(end-p>=16 && u32(p+8)==0L) { "Unsupported MP4 box size." };header=16;u32(p+12) }
                    else -> small
                }
                require(size>=header && size<=end-p) { "Invalid MP4 box size." }
                val next=p+size.toInt();val payload=p+header;val kind=name(p+4)
                if(depth==0) top.add(kind)
                when {
                    kind in discard -> { "free".toByteArray(Charsets.US_ASCII).copyInto(bytes,p+4);zero(payload,next) }
                    kind in containers -> visit(payload,next,depth+1)
                    kind in setOf("mvhd","tkhd","mdhd") -> {
                        require(next-payload>=4) { "Missing MP4 clock." }
                        val version=bytes[payload].toInt() and 255
                        require(version==0 || version==1) { "Unsupported MP4 clock version." }
                        val clockBytes=if(version==1) 16 else 8
                        require(next-payload>=4+clockBytes+8) { "Truncated MP4 clock." }
                        zero(payload+4,payload+4+clockBytes) // recording/creation and modification timestamps
                    }
                    kind=="hdlr" -> { require(next-payload>=24);zero(payload+24,next) } // generated handler name
                    kind=="stsd" -> {
                        require(next-payload>=8);val count=u32(payload+4);require(count in 1..2)
                        var entry=payload+8
                        repeat(count.toInt()) {
                            require(next-entry>=8);val length=u32(entry);require(length>=8 && length<=next-entry)
                            val codec=name(entry+4)
                            require(codec in setOf("avc1","hvc1","hev1","mp4a")) { "Unsupported prepared MP4 codec." }
                            if(codec!="mp4a") { require(length>=86);zero(entry+8+42,entry+8+74) }
                            entry+=length.toInt()
                        }
                        require(entry==next)
                    }
                    kind !in leaves -> error("Unexpected MP4 box; video was not uploaded.")
                }
                p=next
            }
            require(p==end)
        }
        visit(0,bytes.size,0)
        require(top.count { it=="ftyp" }==1 && top.count { it=="moov" }==1 && top.count { it=="mdat" }>=1) { "Incomplete prepared MP4." }
        require(top.all { it in setOf("ftyp","moov","mdat","free","skip","udta","meta","uuid") })
        return bytes
    }
}