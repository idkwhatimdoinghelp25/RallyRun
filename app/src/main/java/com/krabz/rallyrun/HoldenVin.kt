package com.krabz.rallyrun

import java.util.Locale

data class VinSuggestion(val key: String, val value: String, val evidence: String)
data class VinReading(val era: String, val suggestions: List<VinSuggestion> = emptyList(),
    val facts: List<String> = emptyList(), val notes: List<String> = emptyList())

/** Offline factory-table lookup, not vehicle authentication or proof of present equipment.
 * Sources and deliberately unsupported rules: docs/VIN_DECODER.md.
 * No engine/restraint code is used to infer a marketing badge.
 */
object HoldenVin {
    private val legacy = Regex("6H8(VT|VX)([KLX])(69|35)([A-HJ-NPR-Z0-9])([A-HJ-NPR-Z0-9])L[0-9]{6}")
    private val vy = Regex("6G1Y([KLX])([58])([1-4])([ARF])([0-9X])([34])L[0-9]{6}")
    private val plate = Regex("(VT|VX|VY)8V([KLX])(69|35)(?:-([0-9]{3}))?")
    fun normalize(raw: String) = raw.trim().uppercase(Locale.ROOT).replace(Regex("[ \\t\\r\\n]"), "")
    fun era(raw: String): String {
        val v=normalize(raw)
        return when {
            v.isEmpty() -> "No VIN entered"
            v.length<17 -> "Short identifier / body plate (not a 17-character VIN)"
            v.startsWith("6H8VT") -> "Holden VT"
            v.startsWith("6H8VX") -> "Holden VX"
            v.startsWith("6H8") -> "Earlier Holden 6H8 format — series not supported"
            v.startsWith("6G1Y") -> "Holden VY"
            v.startsWith("6G1Z") -> "Holden VZ — not supported yet"
            v.startsWith("6G1E") -> "Holden VE — not supported yet"
            v.startsWith("6G1F") -> "Holden VF — not supported yet"
            v.startsWith("W0V") -> "Opel-built / ZB-era prefix — not supported yet"
            else -> "Unrecognised format"
        }
    }
    fun decode(raw: String, rawPlate: String=""): VinReading {
        val v=normalize(raw);val era=era(v)
        fun stop(message: String)=VinReading(era,notes=listOf(message,"No Garage fields will be suggested. Manual entry remains available."))
        if(v.length!=17 || !Regex("[A-HJ-NPR-Z0-9]{17}").matches(v))
            return stop("Enter a complete 17-character VIN using letters/numbers, without I, O or Q. Short early body/model plates need their own verified tables; they are not decoded as VINs.")
        val old=legacy.matchEntire(v);val newer=vy.matchEntire(v)
        if(old==null && newer==null) return stop("This exact series/body/year/plant format is outside the verified VT/VX/VY sedan/wagon tables. No prefix-only trim guess is made.")
        val model=if(old!=null) old.groupValues[1] else "VY"
        val luxury=if(old!=null) old.groupValues[2] else newer!!.groupValues[1]
        val body=if(old!=null) old.groupValues[3] else if(newer!!.groupValues[2]=="5") "69" else "35"
        val engine=if(old!=null) old.groupValues[4] else newer!!.groupValues[4]
        val yearCode=if(old!=null) old.groupValues[5] else newer!!.groupValues[6]
        val years=when(model) {
            "VT" -> mapOf("V" to "1997","W" to "1998","X" to "1999","Y" to "2000")
            "VX" -> mapOf("Y" to "2000","1" to "2001","2" to "2002")
            else -> mapOf("3" to "2003","4" to "2004")
        }
        val year=years[yearCode] ?: return stop("The model-year code is outside this series' supported range. Check the VIN; a build date is not the model year.")
        val engines=when(model) {
            "VT" -> mapOf("H" to "3.8 L V6","S" to "3.8 L supercharged V6","M" to "5.0 L V8","F" to "5.7 L Gen III V8")
            else -> mapOf("A" to "3.8 L V6","R" to "3.8 L supercharged V6","F" to "5.7 L Gen III V8")
        }
        val engineName=engines[engine] ?: return stop("Unknown engine code for this series. The decoder does not substitute another era's engine table.")
        if(model=="VT" && ((engine=="F" && year.toInt()<1999) || (engine=="M" && year.toInt()>1999)))
            return stop("The VT engine/model-year combination is outside the verified Series I/II ranges.")
        if(luxury=="X" && body!="69") return stop("This luxury/body combination is not in the verified sedan/wagon tables.")
        val notes=mutableListOf("Factory VIN specification only: not proof of authenticity, current engine, modifications, options or service applicability. Model year is not the compliance/build date.",
            "Paint, transmission and option packs are not inferred. No Garage car, reference pack or shared card is changed by decoding.")
        var evidence="Inferred from VIN · $model factory Section 0A"
        val p=normalize(rawPlate)
        if(p.isNotEmpty()) {
            val m=plate.matchEntire(p) ?: return stop("The optional MODEL entry must be a supported full VT/VX/VY model code, e.g. VX8VK69-714. A suffix alone cannot establish trim.")
            if(m.groupValues[1]!=model || m.groupValues[2]!=luxury || m.groupValues[3]!=body)
                return stop("VIN and build-plate MODEL disagree on series, luxury level or body. Check both entries; nothing will be applied.")
            evidence="Inferred from VIN · matching build-plate model family"
            notes.add("Build-plate series/body/luxury family matches. The three-digit mechanical/smart-pack suffix is NOT decoded: model-specific parts tables are still needed. This does not confirm an exact K-family trim.")
        }
        val suggestions=mutableListOf(VinSuggestion("make","Holden",evidence),
            VinSuggestion("model","Commodore $model",evidence),VinSuggestion("year",year,"Inferred from VIN · model year, NOT build date"),
            VinSuggestion("engine",engineName,"Inferred from VIN · factory engine specification, not inspected"),
            VinSuggestion("vin",v,"Your entered VIN · not authenticated"))
        if(luxury=="L") suggestions.add(VinSuggestion("submodel","Berlina",evidence))
        else if(luxury=="X") suggestions.add(VinSuggestion("submodel","Calais",evidence))
        else notes.add("K is a shared model/luxury family. Exact trim stays unknown: no Executive, Acclaim, S, SS or SV8 autofill. An engine or restraint code is not proof of a badge.")
        val facts=mutableListOf("Series: $model", "Body: ${if(body=="69") "4-door sedan" else "5-door wagon"}",
            "Luxury family: $luxury${if(luxury=="K") " (exact trim unresolved)" else ""}","Assembly plant: Adelaide (Elizabeth)")
        if(newer!=null) {
            facts.add("Restraint code: ${newer.groupValues[3]} (not used to select trim)")
            notes.add("VY check-digit character is present but its calculation is not validated by this lookup. Export variants, utes and Monaro/V2 are not supported.")
        }
        return VinReading(era,suggestions,facts,notes)
    }
}

/** Only reviewed suggestions may change an editor draft. No persistence or sharing here. */
object VinAutofill {
    fun defaultKeys(current: Map<String,String>, reading: VinReading): Set<String> =
        reading.suggestions.filter { current[it.key].isNullOrBlank() }.map { it.key }.toSet()
    fun apply(current: Map<String,String>, reading: VinReading, selected: Set<String>): Map<String,String> {
        val allowed=reading.suggestions.associate { it.key to it.value }
        require(selected.all { it in allowed }) { "Review only supported decoder suggestions." }
        return current + allowed.filterKeys { it in selected }
    }
}