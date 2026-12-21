package com.krabz.rallyrun

import org.json.JSONObject
import java.io.File

/** Reuse only byte-identical VX sources. Never borrow documents from VT/VY packs. */
class ShedDiagnosticSources(preview:JSONObject,vx:JSONObject) {
    private val mapped=linkedMapOf<String,String>()
    init {
        require(vx.getString("model")=="VX" && vx.getString("status")=="reference")
        val docs=vx.getJSONArray("documents")
        val legacy=preview.getJSONObject("documents")
        for(id in legacy.keys()) {
            val original=legacy.getJSONObject(id)
            val matches=(0 until docs.length()).map { docs.getJSONObject(it) }.filter {
                it.getString("sha256")==original.getString("sha256") &&
                it.getLong("size")==original.getLong("size") && it.getInt("pages")==original.getInt("pages")
            }
            if(matches.size==1) mapped[id]=matches.single().getString("id")
        }
    }
    fun modelDocument(id:String):String?=mapped[id]
    fun resolve(root:File,pack:ShedInstalledPack,doc:String):File {
        check(ShedPackSelection.hasCodeMap(pack)) { "The selected pack has no code-to-page map." }
        val id=if(pack.legacy) doc else {
            check(ShedPackSelection.canUseVxLibrary(pack)) { "No VX source substitution is allowed." }
            modelDocument(doc) ?: error("This PDF is not in the selected pack. Another installed pack is not substituted.")
        }
        return ShedPackImport.resolve(root,pack.folder,id)
    }
}