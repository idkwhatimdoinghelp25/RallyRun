package com.krabz.rallyrun

import java.util.UUID

object RingInvites {
    private val uuid=Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    fun normalize(raw: String): String? {
        val value=raw.trim()
        return if (value=="1") value else if (uuid.matches(value)) value.lowercase() else null
    }
    fun display(original: String,alias: String?)=if (alias=="1") "1" else original
    fun endpoint(code: String)=if (code=="1") "ring_request_code" else "ring_request"
}

data class RingMediaChoice(val uri: String,val mime: String,val label: String)
object RingMediaRules {
    const val MAX_BYTES=6*1024*1024
    const val MAX_PER_POST=8
    const val BUCKET="ring-media"
    fun extension(mime: String)=when(mime) {
        "image/jpeg" -> "jpg"
        "video/mp4" -> "mp4"
        else -> throw IllegalArgumentException("Only prepared JPEG photos and MP4 videos are supported.")
    }
    fun path(owner: String,id: String,mime: String): String {
        require(RingInvites.normalize(owner)==owner.lowercase() && owner!="1")
        require(RingInvites.normalize(id)==id.lowercase() && id!="1")
        return "${UUID.fromString(owner)}/${UUID.fromString(id)}.${extension(mime)}"
    }
    fun validSize(bytes: Long)=bytes in 1..MAX_BYTES.toLong()
    fun choices(p: RingPublication,s: PersonalState,trips: List<TripSummary>): List<RingMediaChoice> {
        val choices=when(p.kind) {
            "profile" -> listOf(RingMediaChoice(s.profile.avatar,"image/*","Profile picture"),RingMediaChoice(s.profile.banner,"image/*","Profile banner"))
            "car" -> s.cars.firstOrNull { it.id==p.sourceId }?.let { c ->
                listOf(RingMediaChoice(c.cover,"image/*","Car cover"))+c.memories.mapIndexed { i,m -> RingMediaChoice(m.uri,m.mime,"Car memory ${i+1}") }
            }.orEmpty()
            "trip" -> trips.firstOrNull { it.id==p.sourceId }?.let { t ->
                listOf(RingMediaChoice(t.coverUri,"image/*","Trip cover"))+t.memories.mapIndexed { i,m -> RingMediaChoice(m.uri,m.mime,"Trip memory ${i+1}") }
            }.orEmpty()
            else -> emptyList()
        }
        return choices.filter { it.uri.startsWith("content://") && (it.mime.startsWith("image/") || it.mime=="video/mp4") }.distinctBy { it.uri }
    }
}