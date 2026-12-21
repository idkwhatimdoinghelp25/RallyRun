package com.krabz.rallyrun

import org.json.JSONObject
import java.util.Locale

/** Diagnostic supplements are separate from GarageCar and ALL social publication models. */
data class ShedDetails(val fields: Map<String,String> = emptyMap(), val confirmed: Boolean = false,
    val pack: String = "", val notes: Map<String,String> = emptyMap())

object ShedRules {
    const val PACK = "holden-vx-v6-na-2006-library-v1"
    val labels = linkedMapOf("make" to "Make", "model" to "Model (include VX if applicable)",
        "year" to "Year", "build" to "Build month / year", "series" to "Series", "engine" to "Actual engine",
        "transmission" to "Transmission", "calibration" to "Calibration / modifications affecting applicability",
        "vin" to "VIN — optional, private on this phone")
    private fun normal(s: String) = s.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+")," ").trim()
    fun effective(car: GarageCar, details: ShedDetails) = car.fields + details.fields.filterValues { it.isNotBlank() }
    fun missing(car: GarageCar, details: ShedDetails): List<String> {
        val f=effective(car,details)
        return listOf("make","model","year","build","series","engine","transmission").filter { f[it].isNullOrBlank() || f[it]=="Unknown" }
    }
    /** Conservative source-family suggestion, never a VIN decoder or proof of calibration. */
    fun match(fields: Map<String,String>): String {
        val make=normal(fields["make"].orEmpty());val model=normal(fields["model"].orEmpty())
        val engine=normal(fields["engine"].orEmpty());val year=fields["year"]?.trim()?.toIntOrNull()
        if(make.isBlank() || model.isBlank() || engine.isBlank() || engine=="unknown") return "incomplete"
        if(make !in listOf("holden","gm holden") || !Regex("\\bvx\\b").containsMatchIn(model)) return "unsupported"
        if(listOf("supercharg","l67","v8","ls1","turbo").any { engine.contains(it) }) return "unsupported"
        val na=engine.contains("naturally aspirated") || engine.contains("ecotec") || engine.contains("l36") || Regex("\\bna\\b").containsMatchIn(engine)
        val v6=engine.contains("v6") || engine.contains("ecotec") || engine.contains("l36")
        if(!na || !v6) return "incomplete"
        if(!fields["year"].isNullOrBlank() && year==null) return "incomplete"
        if(year!=null && year !in 2000..2003) return "unsupported"
        val series=normal(fields["series"].orEmpty())
        if(series.isNotBlank() && series!="unknown" && series !in listOf("vx series i","vx series ii")) return "unsupported"
        return "candidate"
    }
    fun codes(input: String): List<String> = Regex("(?i)\\b[PBCU][0-9A-F]{4}\\b")
        .findAll(input.take(100000)).map { it.value.uppercase(Locale.ROOT) }.distinct().take(100).toList()
    fun validate(d: ShedDetails): ShedDetails {
        require(d.fields.all { (k,v) -> k in labels && v.length<=500 }) { "A private diagnostic detail is too long or unsupported." }
        require(d.pack.isEmpty() || d.pack==PACK) { "Unsupported manual pack." }
        require(d.notes.size<=100 && d.notes.all { (k,v) -> k.matches(Regex("[PBCU][0-9A-F]{4}")) && v.length<=8000 }) { "Diagnostic notes are too long." }
        return d.copy(fields=d.fields.mapValues { it.value.trim() }.filterValues { it.isNotBlank() })
    }
    fun encode(input: ShedDetails): String {
        val d=validate(input)
        return JSONObject().put("version",1).put("fields",JSONObject(d.fields)).put("confirmed",d.confirmed)
            .put("pack",d.pack).put("notes",JSONObject(d.notes)).toString()
    }
    fun decode(raw: String): ShedDetails {
        val o=JSONObject(raw)
        require(o.get("version") is Number && o.getDouble("version")==1.0) { "Unsupported private diagnostics version; nothing was overwritten." }
        fun strings(name: String): Map<String,String> {
            val values=o.getJSONObject(name);val result=linkedMapOf<String,String>()
            for(key in values.keys()) { require(values.get(key) is String);result[key]=values.getString(key) }
            return result
        }
        require(o.get("confirmed") is Boolean && o.get("pack") is String)
        return validate(ShedDetails(strings("fields"),o.getBoolean("confirmed"),o.getString("pack"),strings("notes")))
    }
}