package com.krabz.rallyrun

import java.net.URI

data class ShedDownload(val model:String,val bytes:Long,val sha256:String)

/** App-pinned ZIPs for the recovered release; per-PDF verification remains independent. */
object ShedDownloadRules {
    fun failureMessage(message:String?):String = when(message) {
        "Private downloads are not enabled. Use your existing offline pack." ->
            "Model-pack downloads are switched off on the server. The server administrator needs to enable delivery. Changing your sign-in or importing another ZIP will not fix this setting. Existing installed packs are unchanged."
        null -> "Private download failed. Existing packs were kept."
        else -> message
    }
    private val packs=mapOf(
        "VT" to ShedDownload("VT",169347233L,"966a76ed672bcbf3d82c260f4c0ce89986038b4b67402735bccc7d7fc37c5f8d"),
        "VX" to ShedDownload("VX",85461111L,"79d9bf551bd359bc44c01d1775a81ca4363fd258b7059198820b6f2e55968bb0"),
        "VY" to ShedDownload("VY",247600836L,"4c9d81c3c1728e25db03ff2995662c20371c96879ac9277f6e98cdc28fdeac50")
    )
    fun trusted(model:String)=packs[model] ?: error("This pack is coming soon.")
    fun signedUrl(value:String):URI {
        require(value.length in 1..16384) { "Invalid private download address." }
        val uri=try { URI(value) } catch (_:Exception) { error("Invalid private download address.") }
        require(uri.scheme=="https" && uri.host=="release-assets.githubusercontent.com" &&
            uri.rawUserInfo==null && uri.port == -1 && uri.rawFragment==null &&
            !uri.rawQuery.isNullOrBlank() && !uri.rawPath.isNullOrBlank() && uri.rawPath!="/") { "Untrusted private download destination." }
        return uri
    }
    fun verifyTicket(model:String,ticketModel:String,version:Int,bytes:Long,sha256:String):ShedDownload {
        val expected=trusted(model)
        require(ticketModel==model && version==1 && bytes==expected.bytes && sha256==expected.sha256) { "Download does not match this app's approved pack. Existing packs were kept." }
        return expected
    }
}