package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject

data class DriverProfile(val name: String = "", val tagline: String = "", val location: String = "",
    val bio: String = "", val avatar: String = "", val banner: String = "")
data class GarageCar(val id: String, val name: String = "", val fields: Map<String,String> = emptyMap(),
    val cover: String = "", val memories: List<TripMemory> = emptyList()) {
    val title get() = name.ifBlank { "Untitled car" }
}
data class PersonalState(val profile: DriverProfile = DriverProfile(), val cars: List<GarageCar> = emptyList())

/** All descriptive fields are optional free text; no VIN, year or identity validation. */
object GarageFields {
    val labels = linkedMapOf("make" to "Make", "model" to "Model", "year" to "Year",
        "submodel" to "Submodel / trim", "colour" to "Colour", "colour_code" to "Colour code",
        "vin" to "VIN", "registration" to "Registration", "engine" to "Engine",
        "transmission" to "Transmission", "wheels" to "Wheels / tyres",
        "info" to "About this car", "mods" to "Mods / build list")
    fun limit(key: String) = when (key) { "mods" -> 32000; "info" -> 16000; else -> 240 }
}

object PersonalEdits {
    const val MAX_CARS = 200
    const val MAX_MEDIA = 24
    fun image(uri: String): String {
        require(uri.isEmpty() || (uri.startsWith("content://") && uri.length <= 4096)) { "Choose a local image using the document picker." }
        return uri
    }
    fun media(items: List<TripMemory>): List<TripMemory> {
        val unique = items.distinctBy { it.uri }
        require(unique.size <= MAX_MEDIA) { "Link up to $MAX_MEDIA photos/videos per car." }
        require(unique.all { it.uri.startsWith("content://") && it.uri.length <= 4096 &&
            (it.mime.startsWith("image/") || it.mime.startsWith("video/")) && it.mime.length <= 120 && it.name.length <= 160 }) { "Choose local photos or videos." }
        return unique
    }
    fun profile(p: DriverProfile): DriverProfile {
        require(p.name.length <= 120 && p.tagline.length <= 240 && p.location.length <= 240 && p.bio.length <= 16000) { "Profile text is too long." }
        return p.copy(name=p.name.trim(),tagline=p.tagline.trim(),location=p.location.trim(),avatar=image(p.avatar),banner=image(p.banner))
    }
    fun car(c: GarageCar): GarageCar {
        require(c.id.isNotBlank() && c.id.length <= 80 && c.name.length <= 120) { "Car name is too long." }
        require(c.fields.all { (k,v) -> k in GarageFields.labels && v.length <= GarageFields.limit(k) }) { "A car detail is too long or unsupported." }
        return c.copy(name=c.name.trim(),fields=c.fields.filterValues { it.isNotBlank() }.toMap(),cover=image(c.cover),memories=media(c.memories))
    }
    fun state(s: PersonalState): PersonalState {
        require(s.cars.size <= MAX_CARS) { "Garage is full ($MAX_CARS cars). Existing entries were kept." }
        require(s.cars.map { it.id }.distinct().size == s.cars.size) { "Duplicate garage identity; existing data was kept." }
        return PersonalState(profile(s.profile),s.cars.map { car(it) })
    }
}

/** Versioned metadata only: never embeds image/video bytes, GPS tracks or credentials. */
object PersonalCodec {
    private fun string(o: JSONObject, k: String): String {
        if (!o.has(k)) return ""
        require(o.get(k) is String) { "Profile/garage data needs recovery; nothing was overwritten." }
        return o.getString(k)
    }
    fun encode(input: PersonalState): String {
        val s=PersonalEdits.state(input);val p=s.profile
        val profile=JSONObject().put("name",p.name).put("tagline",p.tagline).put("location",p.location)
            .put("bio",p.bio).put("avatar",p.avatar).put("banner",p.banner)
        val cars=JSONArray()
        for (c in s.cars) {
            val fields=JSONObject();c.fields.forEach { (k,v) -> fields.put(k,v) }
            val media=JSONArray();c.memories.forEach { media.put(JSONObject().put("uri",it.uri).put("mime",it.mime).put("name",it.name)) }
            cars.put(JSONObject().put("id",c.id).put("name",c.name).put("fields",fields).put("cover",c.cover).put("memories",media))
        }
        return JSONObject().put("version",1).put("profile",profile).put("cars",cars).toString()
    }
    fun decode(raw: String): PersonalState {
        val root=JSONObject(raw)
        require(root.get("version") is Number && root.getDouble("version") == 1.0) { "Unsupported profile/garage version; existing data was kept." }
        val p=root.getJSONObject("profile");val array=root.getJSONArray("cars")
        require(array.length() <= PersonalEdits.MAX_CARS)
        val cars=(0 until array.length()).map { i ->
            val c=array.getJSONObject(i);val f=c.getJSONObject("fields");val fields=linkedMapOf<String,String>()
            for (k in f.keys()) fields[k]=string(f,k)
            val a=c.getJSONArray("memories");require(a.length() <= PersonalEdits.MAX_MEDIA)
            val memories=(0 until a.length()).map { j -> val m=a.getJSONObject(j);TripMemory(string(m,"uri"),string(m,"mime"),string(m,"name")) }
            GarageCar(string(c,"id"),string(c,"name"),fields,string(c,"cover"),memories)
        }
        return PersonalEdits.state(PersonalState(DriverProfile(string(p,"name"),string(p,"tagline"),string(p,"location"),string(p,"bio"),string(p,"avatar"),string(p,"banner")),cars))
    }
}

object PersonalMedia {
    const val AVATAR = 63
    const val BANNER = 64
    const val CAR_COVER = 65
    const val CAR_MEMORIES = 66
    fun accepts(code: Int) = code in AVATAR..CAR_MEMORIES
}