package com.krabz.rallyrun

import org.json.JSONObject
import java.util.Locale

data class ShedEngineChoice(val id:String,val title:String)

/** Reference-family filtering, never a claim of exact vehicle/procedure applicability. */
class ShedEngineScope(catalog:JSONObject) {
    val model=catalog.getString("model")
    private val documents=catalog.getJSONArray("documents").let { rows ->
        (0 until rows.length()).map { rows.getJSONObject(it) }.associateBy { it.getString("id") }
    }
    init { ShedModelRules.requireAvailable(model) }
    fun allowsSystem(document:String,system:String)=documents[document]?.let { ShedSystemScope.allows(system,it.getString("title")) } ?: false
    fun allows(document:String,engine:String?):Boolean {
        if(engine !in choices(model).map { it.id }) return false
        val doc=documents[document] ?: return false
        return engine in families(model,doc.getString("source"),doc.getString("title"))
    }
    fun unresolved(document:String):Boolean {
        val doc=documents[document] ?: return true
        return families(model,doc.getString("source"),doc.getString("title")).isEmpty()
    }
    fun allows(row:ShedManualDtc,engine:String?):Boolean {
        if(!allows(row.document,engine) || row.contextWarning.isNotBlank()) return false
        // Mixed module tables may explicitly limit an individual row to one engine.
        val context=header(row.description+" "+row.context)
        if(Regex("\\bV6\\b").containsMatchIn(context) && Regex("\\bV8\\b").containsMatchIn(context)) return false
        val specific=explicitFamilies(model,context)
        return specific.isEmpty() || engine in specific
    }
    companion object {
        const val NA="v6_na"
        const val SC="v6_sc"
        const val V8="v8_gen3"
        const val EARLY_V8="v8_original"
        fun choices(model:String):List<ShedEngineChoice> {
            ShedModelRules.requireAvailable(model)
            return listOf(ShedEngineChoice(NA,"V6 · Naturally aspirated (N/A)"),
                ShedEngineChoice(SC,"V6 · Supercharged"))+
                (if(model=="VT") listOf(ShedEngineChoice(EARLY_V8,"V8 · Original VT / non-Gen III")) else emptyList())+
                ShedEngineChoice(V8,"V8 · Gen III")
        }
        fun title(model:String,id:String?)=choices(model).firstOrNull { it.id==id }?.title
        private fun header(title:String)=title.uppercase(Locale.ROOT)
            .split(Regex("\\b(?:CAUTION|IMPORTANT|ATTENTION|CONTENTS)\\b"),limit=2).first()
        private fun explicitFamilies(model:String,title:String):Set<String> {
            val text=header(title)
            val v6=Regex("\\bV6\\b").containsMatchIn(text)
            val v8=Regex("\\bV8\\b").containsMatchIn(text)
            if(v6 && v8) return emptySet()
            if(v8) return setOf(if(text.contains("GEN III") || model!="VT") V8 else EARLY_V8)
            if(v6) return if(text.contains("SUPERCHARG")) setOf(SC) else if(model=="VT") setOf(NA,SC) else setOf(NA)
            return emptySet()
        }
        internal fun families(model:String,source:String,title:String):Set<String> {
            val path=source.lowercase(Locale.ROOT)
            // These three source directories are distinct factory engine chapters, not filename guesses.
            if(model=="VX") {
                if(path.startsWith("vxcomm/sect6sc/")) return setOf(SC)
                if(path.startsWith("vxcomm/sect6v6/")) return setOf(NA)
                if(path.startsWith("vxcomm/sect6v8/")) return setOf(V8)
            }
            // VT base 6C1 is the combined V6 powertrain family, including supercharged conditions.
            if(model=="VT" && Regex("^vtcomm1/sect-6c1[^/]*\\.pdf$").matches(path)) return setOf(NA,SC)
            if(model=="VT" && Regex("^vtcomm1/sect-6c2[^/]*\\.pdf$").matches(path)) return setOf(EARLY_V8)
            if(model=="VT" && Regex("^vtcomm2/engine/sect6c3[^/]*\\.pdf$").matches(path)) return setOf(V8)
            val explicit=explicitFamilies(model,title)
            if(explicit.isNotEmpty()) return explicit
            val text=header(title)
            // No engine wording is NOT evidence of shared applicability. Only identified non-engine
            // reference headings enter this list; unknown/wiring-only captions stay unresolved.
            if(Regex("\\bV[68]\\b|SUPERCHARG").containsMatchIn(text)) return emptySet()
            if(Regex("\\b(?:6[A-F][0-9][0-9A-Z-]*|POWERTRAIN|TRANSMISSION|ENGINE)\\b").containsMatchIn(text)) return emptySet()
            val shared=listOf("CAUTIONS AND NOTES","WARNINGS, CAUTIONS", "GENERAL INFORMATION",
                "LUBRICATION AND SERVICE","BODY", "DOOR", "SEAT", "GLASS", "ROOF", "BUMPER",
                "HEATING", "AIR CONDITIONING", "HVAC", "CLIMATE CONTROL", "SUSPENSION",
                "FINAL DRIVE", "PROPELLER SHAFT", "BRAK", "STEERING", "WHEELS AND TYRES",
                "BATTERY", "LIGHTING", "AUDIO SYSTEM", "INSTRUMENT", "WIPER", "HORN", "BODY CONTROL MODULE",
                "SUPPLEMENTAL RESTRAINT", "FUSES", "WIRING HARNESSES", "TELEMATICS", "ENTERTAINMENT")
            return if(shared.any { text.contains(it) }) choices(model).map { it.id }.toSet() else emptySet()
        }
    }
}