package com.krabz.rallyrun

/** Pack identity, not Garage car or manufacturer, selects all downstream capabilities. */
data class ShedInstalledPack(val id:String,val title:String,val model:String,val folder:String,
    val diagnosticMap:String?=null,val legacy:Boolean=false)

object ShedPackSelection {
    const val VX_MAP="holden-vx-na-v6-code-map-v1"
    fun modelId(model:String)="holden-${model.lowercase(java.util.Locale.ROOT)}-reference-v1"
    fun resolve(id:String?,installed:List<ShedInstalledPack>):ShedInstalledPack? {
        require(installed.map { it.id }.distinct().size==installed.size) { "Duplicate installed pack identity." }
        return installed.singleOrNull { it.id==id }
    }
    fun hasCodeMap(pack:ShedInstalledPack?)=pack?.diagnosticMap==VX_MAP
    fun canUseVxLibrary(pack:ShedInstalledPack?)=pack!=null && hasCodeMap(pack) && pack.model=="VX" && !pack.legacy
}