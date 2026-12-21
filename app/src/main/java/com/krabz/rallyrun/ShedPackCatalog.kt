package com.krabz.rallyrun

/** Manufacturer-first presentation. Future brands never inherit Holden packs. */
object ShedPackCatalog {
    data class Manufacturer(val id:String,val name:String,val models:List<String>)
    val manufacturers=listOf(
        Manufacturer("holden","Holden",ShedModelRules.models),
        Manufacturer("ford","Ford",emptyList()),
        Manufacturer("toyota","Toyota",emptyList())
    )
    fun manufacturer(id:String):Manufacturer = manufacturers.singleOrNull { it.id==id }
        ?: throw IllegalArgumentException("Unknown manufacturer.")
    fun availableModels(id:String):List<String> = manufacturer(id).models.filter { it in ShedModelRules.available }
    fun requireAvailable(id:String,model:String) {
        require(model in availableModels(id)) { "This manufacturer/model pack is not available yet." }
    }
}