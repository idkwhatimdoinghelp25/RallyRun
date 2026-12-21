package com.krabz.rallyrun

import org.json.JSONObject
import java.util.Locale

/** General meanings and selected-library occurrences are deliberately separate evidence. */
object ShedCodeQuery {
    private val tokens=Regex("(?i)\\b[PBCU][0-9A-F]{4}\\b|\\b(?:DTC|DIAGNOSTIC\\s+TROUBLE\\s+CODE)\\s*[:#-]?\\s*\\(?([0-9]{1,3})\\)?\\b")
    fun codes(input:String):List<String> {
        if(Regex("\\s*[0-9]{1,3}(?:[\\s,;]+[0-9]{1,3})*\\s*").matches(input))
            return Regex("[0-9]{1,3}").findAll(input).map { it.value }.distinct().take(100).toList()
        return tokens.findAll(input).map { (it.groups[1]?.value ?: it.value).uppercase(Locale.ROOT) }
            .distinct().take(100).toList()
    }
}

class ShedGeneralCodes(data:JSONObject) {
    val source=data.getString("source")
    val revision=data.getString("revision")
    private val meanings=linkedMapOf<String,String>()
    init {
        require(data.getInt("schema")==1 && source=="fabiovila/OBDIICodes")
        require(Regex("[0-9a-f]{40}").matches(revision))
        val codes=data.getJSONObject("codes")
        for(code in codes.keys()) {
            // No unscoped manufacturer-specific meanings or inferred B/C/U definitions.
            require(Regex("P[02][0-9A-F]{3}").matches(code))
            val description=codes.getString(code).trim()
            require(description.isNotEmpty() && description.length<=500)
            require(!description.contains("reserved",true))
            meanings[code]=description
        }
    }
    val size get()=meanings.size
    fun meaning(code:String):String?=meanings[code.uppercase(Locale.ROOT)]
}

data class ShedCodePage(val document:String,val title:String,val source:String,val group:String,
    val page:Int,val labelled:Boolean)

/** Validates the whole bundled index before exposing any document/page link. No cross-pack lookup. */
class ShedCodeIndex(catalog:JSONObject,data:JSONObject) {
    val model=catalog.getString("model")
    val packId=catalog.getString("id")
    val documentsScanned=data.getInt("documents_scanned")
    val pagesScanned=data.getInt("pages_scanned")
    val textPages=data.getInt("text_pages")
    private val matches=linkedMapOf<String,List<ShedCodePage>>()
    init {
        ShedModelRules.requireAvailable(model)
        require(catalog.getInt("schema_version")==1 && catalog.getString("status")=="reference")
        require(packId==ShedPackSelection.modelId(model))
        require(data.getInt("schema")==1 && data.getString("pack_id")==packId && data.getString("model")==model)
        val rows=catalog.getJSONArray("documents")
        val docs=(0 until rows.length()).map { rows.getJSONObject(it) }.associateBy { it.getString("id") }
        require(docs.size==rows.length() && docs.size==documentsScanned)
        val identity=(0 until rows.length()).joinToString("\n") { rows.getJSONObject(it).let { d -> d.getString("id")+":"+d.getString("sha256") } }
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        require(data.getString("documents_sha256")==digest) { "Code index does not match these source PDFs." }
        require(docs.values.sumOf { it.getInt("pages") }==pagesScanned && textPages in 0..pagesScanned)
        val groups=catalog.getJSONArray("groups")
        val titles=(0 until groups.length()).map { groups.getJSONObject(it) }.associate { it.getInt("id") to it.getString("title") }
        val codes=data.getJSONObject("codes")
        for(code in codes.keys()) {
            require(Regex("(?:[PBCU][0-9A-F]{4}|[0-9]{1,3})").matches(code))
            val hits=codes.getJSONArray(code);val seen=mutableSetOf<String>();val pages=mutableListOf<ShedCodePage>()
            require(hits.length()>0)
            for(i in 0 until hits.length()) {
                val hit=hits.getJSONObject(i);val id=hit.getString("doc")
                require(seen.add(id))
                val doc=requireNotNull(docs[id]) { "Code index references an unknown chapter." }
                val list=hit.getJSONArray("pages");val labelled=hit.getJSONArray("labelled")
                val numbers=(0 until list.length()).map { list.getInt(it) }
                val labels=(0 until labelled.length()).map { labelled.getInt(it) }.toSet()
                require(numbers.isNotEmpty() && numbers==numbers.distinct().sorted())
                require(numbers.all { it in 1..doc.getInt("pages") } && numbers.containsAll(labels))
                val group=requireNotNull(titles[doc.getInt("group")]) { "Unknown chapter group." }
                pages+=numbers.map { ShedCodePage(id,doc.getString("title"),doc.getString("source"),group,it,it in labels) }
            }
            matches[code]=pages.sortedWith(compareBy<ShedCodePage> { it.source.contains("/Index/",true) }
                .thenByDescending { it.labelled }.thenBy { it.source }.thenBy { it.page })
        }
    }
    val size get()=matches.size
    fun pages(code:String):List<ShedCodePage> = matches[code.uppercase(Locale.ROOT)].orEmpty()
    fun accepts(pack:ShedInstalledPack)=!pack.legacy && pack.id==packId && pack.model==model
    fun requirePage(pack:ShedInstalledPack,doc:String,page:Int) {
        require(accepts(pack)) { "This link belongs to a different source pack." }
        require(matches.values.any { hits -> hits.any { it.document==doc && it.page==page } }) { "Not an indexed source page." }
    }
}