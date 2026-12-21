package com.krabz.rallyrun

import java.util.Locale

/** Model packs are reference libraries, independent of the reviewed VX diagnostic map. */
object ShedModelRules {
    val models=listOf("VT","VX","VY","VS")
    val available=setOf("VT","VX","VY")
    fun model(fields: Map<String,String>): String? {
        val make=fields["make"].orEmpty().trim().lowercase(Locale.ROOT)
        if(make !in listOf("holden","gm holden")) return null
        val value=(fields["model"].orEmpty()+" "+fields["series"].orEmpty()).uppercase(Locale.ROOT)
        val matches=models.filter { Regex("\\b$it\\b").containsMatchIn(value) }
        return matches.singleOrNull()
    }
    fun requireModel(model: String) { require(model in models) { "Unknown Holden model pack." } }
    fun requireAvailable(model: String) { require(model in available) { "This model pack is coming soon." } }
    fun compatible(fields: Map<String,String>,packModel: String)=model(fields)==packModel
}