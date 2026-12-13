package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject

data class RingCardSource(val role: String,val choice: RingMediaChoice)
data class PreparedRingCardMedia(val source: RingCardSource,val media: PreparedRingMedia)

/** Display data only: never serialize local URIs, stores or route geometry. */
object RingCards {
    fun category(kind: String)=when(kind) { "trip" -> "Trips";"car" -> "Garage";"profile" -> "Profile";else -> "Other" }
    fun decode(body: String,kind: String): JSONObject?=runCatching {
        require(body.length<=20000)
        JSONObject(body).also {
            require(it.getString("format")=="rallyrun-card" && it.getInt("version")==1 && it.getString("kind")==kind)
            require(it.getString("title").length<=120)
            it.getJSONObject("details")
            val media=it.getJSONArray("media");require(media.length()<=10)
            for(i in 0 until media.length()) {
                val ref=media.getJSONObject(i);val id=ref.getString("id")
                require(RingInvites.normalize(id)!=null && id!="1")
                require(ref.getString("role") in listOf("cover","banner","avatar","memory"))
                require(ref.getString("label").length<=160)
            }
            when(kind) {
                "trip" -> trip(it,"").also { t -> require(t.metres.isFinite() && t.metres>=0 && t.durationMs>=0 && t.fixes>=0);require(t.peakMps==null || (t.peakMps.isFinite() && t.peakMps>=0)) }
                "car" -> car(it,"")
                "profile" -> { val d=it.getJSONObject("details");listOf("name","tagline","location","bio").forEach { k -> d.getString(k) } }
                else -> error("Unknown card kind")
            }
        }
    }.getOrNull()
    fun publication(p: RingPublication,s: PersonalState,trips: List<TripSummary>): RingPublication {
        val d=when(p.kind) {
            "trip" -> {
                val t=trips.firstOrNull { it.id==p.sourceId } ?: error("This trip is not on this phone. Its existing shared copy was kept.")
                JSONObject().put("started_at",t.startedAt).put("metres",t.metres).put("duration_ms",t.durationMs)
                    .put("peak_mps",t.peakMps ?: JSONObject.NULL).put("fixes",t.fixes).put("rejected",t.rejected)
                    .put("gaps",t.gaps).put("pauses",t.pauses).put("car",t.car).put("notes",t.notes)
                    .put("memory_count",t.memories.size)
                    .put("activity",t.activity).put("steps",t.steps ?: JSONObject.NULL)
            }
            "car" -> {
                val c=s.cars.firstOrNull { it.id==p.sourceId } ?: error("This car is not on this phone. Its existing shared copy was kept.")
                JSONObject().put("fields",JSONObject().apply { GarageFields.labels.keys.forEach { k -> c.fields[k]?.takeIf { it.isNotBlank() }?.let { put(k,it) } } })
                    .put("memory_count",c.memories.size)
            }
            "profile" -> s.profile.let { JSONObject().put("name",it.name).put("tagline",it.tagline).put("location",it.location).put("bio",it.bio) }
            else -> error("Unsupported shared item.")
        }
        val title=when(p.kind) {
            "trip" -> trips.first { it.id==p.sourceId }.title
            "car" -> s.cars.first { it.id==p.sourceId }.title
            else -> s.profile.name.ifBlank { "My profile" }
        }
        val body=JSONObject().put("format","rallyrun-card").put("version",1).put("kind",p.kind)
            .put("title",title).put("details",d).put("media",JSONArray()).toString()
        require(body.length<=20000) { "This item's details exceed the existing cloud text limit. Nothing was truncated or uploaded." }
        return RingPublication(p.kind,p.sourceId,title,body)
    }
    fun sources(p: RingPublication,s: PersonalState,trips: List<TripSummary>): List<RingCardSource> {
        fun photo(uri: String,role: String,label: String)=RingCardSource(role,RingMediaChoice(uri,"image/*",label))
        fun memories(items: List<TripMemory>)=items.mapIndexed { i,m -> RingCardSource("memory",RingMediaChoice(m.uri,m.mime,m.name.ifBlank { "Memory ${i+1}" })) }
        val all=when(p.kind) {
            "trip" -> trips.firstOrNull { it.id==p.sourceId }?.let { listOf(photo(it.coverUri,"cover","Trip cover"))+memories(it.memories) }.orEmpty()
            "car" -> s.cars.firstOrNull { it.id==p.sourceId }?.let { listOf(photo(it.cover,"cover","Car cover"))+memories(it.memories) }.orEmpty()
            "profile" -> listOf(photo(s.profile.banner,"banner","Profile banner"),photo(s.profile.avatar,"avatar","Profile picture"))
            else -> emptyList()
        }.filter { it.choice.uri.isNotBlank() }
        require(all.all { it.choice.uri.startsWith("content://") && (it.choice.mime.startsWith("image/") || it.choice.mime=="video/mp4") }) {
            "This item has an unavailable/unsupported media link. Full-card sharing supports local photos and MP4s only; nothing was silently omitted."
        }
        // One cloud object may serve multiple roles (for example cover and memory).
        require(all.distinctBy { it.choice.uri }.size<=RingMediaRules.MAX_PER_POST) { "This item needs more than eight cloud media slots. Nothing was uploaded or silently omitted." }
        return all
    }
    fun trip(card: JSONObject,source: String): TripSummary {
        val d=card.getJSONObject("details")
        return TripSummary(source,card.getString("title"),d.getLong("started_at"),d.getDouble("metres"),d.getLong("duration_ms"),
            if(d.isNull("peak_mps")) null else d.getDouble("peak_mps"),d.getInt("fixes"),d.getInt("rejected"),d.getInt("gaps"),d.getInt("pauses"),
            car=d.optString("car"),notes=d.optString("notes"),
            activity=d.optString("activity","drive").also { require(it in listOf("drive","walk")) },
            steps=if(!d.has("steps") || d.isNull("steps")) null else d.getInt("steps").also { require(it>=0) })
    }
    fun car(card: JSONObject,source: String): GarageCar {
        val f=card.getJSONObject("details").getJSONObject("fields")
        return GarageCar(source,card.getString("title"),GarageFields.labels.keys.mapNotNull { k -> if(f.has(k)) k to f.getString(k) else null }.toMap())
    }
    fun media(card: JSONObject)=card.getJSONArray("media").let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    fun cover(card: JSONObject)=media(card).firstOrNull { it.optString("role") in listOf("cover","banner") }?.optString("id")
    fun preview(p: RingPublication): String {
        val card=decode(p.body,p.kind) ?: return p.body
        return when(p.kind) {
            "trip" -> trip(card,p.sourceId).let { t ->
                "${StatsText.date(t)}\n${if(t.activity=="walk") "Walk · ${t.steps?.let { "$it steps" } ?: "Steps unavailable"}" else "Car: ${t.car.ifBlank { "Not specified" }}"}\nDuration: ${StatsText.duration(t.durationMs)} · ${StatsText.distance(t.metres,false)}\nAVG ${StatsText.speed(t.averageMps,false)} · PEAK ${StatsText.speed(t.peakMps,false)}\n\n${t.notes}"
            }
            "car" -> car(card,p.sourceId).fields.entries.joinToString("\n\n") { "${GarageFields.labels[it.key]}: ${it.value}" }
            else -> card.getJSONObject("details").let { listOf(it.optString("name"),it.optString("tagline"),it.optString("location"),it.optString("bio")).filter { v -> v.isNotBlank() }.joinToString("\n\n") }
        }
    }
}