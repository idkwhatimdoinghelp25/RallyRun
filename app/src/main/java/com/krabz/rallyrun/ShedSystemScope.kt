package com.krabz.rallyrun

import java.util.Locale

/** Module context comes from the source heading, never the DTC prefix alone. */
object ShedSystemScope {
    const val ALL="all"
    const val POWERTRAIN="powertrain"
    const val BRAKES="brakes"
    const val RESTRAINTS="restraints"
    const val BODY="body"
    val choices=listOf(ALL to "All systems · module unknown",POWERTRAIN to "Engine / transmission",
        BRAKES to "ABS / traction / brakes",RESTRAINTS to "Airbags / restraints",BODY to "Body / electrical / climate")
    fun title(id:String)=choices.single { it.first==id }.second
    fun requireValid(id:String) { require(choices.any { it.first==id }) { "Choose a known vehicle system." } }
    fun family(title:String):String? {
        val text=title.uppercase(Locale.ROOT).split(Regex("\\b(?:CAUTION|IMPORTANT|ATTENTION|CONTENTS)\\b"),limit=2).first()
        return when {
            text.contains("BRAK") || Regex("\\b(?:ABS|TRACTION)\\b").containsMatchIn(text) -> BRAKES
            listOf("SUPPLEMENTAL RESTRAINT","AIR BAG","AIRBAG","SEAT BELT").any { text.contains(it) } || Regex("\\b(?:SRS|SIR)\\b").containsMatchIn(text) -> RESTRAINTS
            listOf("POWERTRAIN","ENGINE","TRANSMISSION","CLUTCH","PCM ","PIM ","FUEL","EXHAUST").any { text.contains(it) } || Regex("\\b6[A-F][0-9A-Z-]*\\b").containsMatchIn(text) -> POWERTRAIN
            listOf("BODY","BCM","INSTRUMENT","WIPER","HORN","LIGHTING","BATTERY","FUSES","WIRING HARNESSES",
                "HEATING","AIR CONDITION","HVAC","CLIMATE","TELEMATICS","ENTERTAINMENT","AUDIO SYSTEM","DOOR","SEAT","GLASS","ROOF").any { text.contains(it) } -> BODY
            else -> null
        }
    }
    fun allows(system:String,title:String):Boolean {
        requireValid(system)
        return system==ALL || family(title)==system
    }
    fun allows(system:String,row:ShedManualDtc)=allows(system,row.context)
}