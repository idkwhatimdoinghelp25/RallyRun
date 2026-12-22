package com.krabz.rallyrun

import org.json.JSONObject
import java.util.Locale

/** Word expansion changes retrieval only. It never supplies a meaning, value or applicability. */
object ShedManualSearchQuery {
    private val words=Regex("[a-z0-9]{2,32}")
    private val ignored=setOf("the","and","for","what","where","which","is","are","my","of","to","in","on","please","show","me","find","type","spec","specs","specification","specifications")
    private val aliases=listOf(setOf("radio","stereo","audio"),setOf("harness","harnesses","connector","connectors"),
        setOf("wiring","wire","wires","circuit","circuits"),setOf("diagram","diagrams","schematic","schematics"),
        setOf("indicator","indicators","turn"),setOf("bulb","bulbs","globe","globes"),
        setOf("plug","plugs"),setOf("stud","studs"),setOf("bolt","bolts"))
    fun groups(query:String):List<Set<String>> {
        require(query.length<=180) { "Keep the search to 180 characters." }
        val terms=words.findAll(query.lowercase(Locale.ROOT)).map { it.value }.filterNot { it in ignored }.distinct().toList()
        require(terms.isNotEmpty()) { "Enter a component or topic, such as spark plug gap." }
        require(terms.size<=10) { "Use up to ten search words; add exact variant details when reading the source." }
        return terms.map { word -> aliases.firstOrNull { word in it } ?: setOf(word) }.distinct()
    }
}

data class ShedManualSearchHit(val document:String,val title:String,val source:String,val group:String,val page:Int,
    val diagramDirectory:Boolean,val contents:Boolean,val specificationText:Boolean,val score:Int)

/** A source-page retrieval index, deliberately not an answer/specification database. */
class ShedManualSearch(catalog:JSONObject,data:JSONObject) {
    val model=catalog.getString("model")
    val packId=catalog.getString("id")
    private val scope=ShedEngineScope(catalog)
    private val pages=mutableListOf<ShedManualSearchHit>()
    private val terms=mutableMapOf<String,IntArray>()
    val pageCount get()=pages.size
    init {
        ShedModelRules.requireAvailable(model)
        require(catalog.getInt("schema_version")==1 && catalog.getString("status")=="reference")
        require(data.getInt("schema")==1 && data.getString("model")==model && data.getString("pack_id")==packId && packId==ShedPackSelection.modelId(model))
        require(data.getString("status")=="source_page_matches_not_verified_answers")
        val raw=catalog.getJSONArray("documents")
        val docs=(0 until raw.length()).map { raw.getJSONObject(it) }
        require(docs.map { it.getString("id") }.distinct().size==docs.size && data.getInt("documents_scanned")==docs.size)
        val identity=docs.joinToString("\n") { it.getString("id")+":"+it.getString("sha256") }
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        require(data.getString("documents_sha256")==digest) { "Manual search does not match these source PDFs." }
        val groups=catalog.getJSONArray("groups")
        val groupNames=(0 until groups.length()).map { groups.getJSONObject(it) }.associate { it.getInt("id") to it.getString("title") }
        val rows=data.getJSONArray("pages");val expected=docs.sumOf { it.getInt("pages") }
        require(rows.length()==expected && data.getInt("pages_scanned")==expected && data.getInt("text_pages") in 0..expected)
        var position=0;var substantial=0
        for((number,doc) in docs.withIndex()) for(page in 1..doc.getInt("pages")) {
            val row=rows.getJSONArray(position++)
            require(row.length()==3 && row.getInt(0)==number && row.getInt(1)==page)
            val flags=row.getInt(2);require(flags in 0..15)
            if(flags and 1!=0) substantial++
            require((flags and 4!=0)==("/wiadiag/" in ("/"+doc.getString("source").lowercase(Locale.ROOT))))
            pages+=ShedManualSearchHit(doc.getString("id"),doc.getString("title"),doc.getString("source"),
                requireNotNull(groupNames[doc.getInt("group")]),page,flags and 4!=0,flags and 2!=0,flags and 8!=0,0)
        }
        require(substantial==data.getInt("text_pages"))
        val index=data.getJSONObject("terms")
        for(word in index.keys()) {
            require(Regex("[a-z0-9]{2,32}").matches(word))
            val deltas=index.getString(word).split(',');require(deltas.isNotEmpty() && deltas.size<=pages.size)
            var total=0
            terms[word]=deltas.mapIndexed { i,value ->
                val delta=value.toInt();require(delta>=0 && (i==0 || delta>0))
                val next=total.toLong()+delta.toLong();require(next>=0 && next<pages.size.toLong());total=next.toInt();total
            }.toIntArray()
        }
    }
    fun accepts(pack:ShedInstalledPack)=!pack.legacy && pack.id==packId && pack.model==model
    fun search(query:String,engine:String?,system:String):List<ShedManualSearchHit> {
        val groups=ShedManualSearchQuery.groups(query);ShedSystemScope.requireValid(system)
        if(engine !in ShedEngineScope.choices(model).map { it.id }) return emptyList()
        val lists=groups.map { group -> group.flatMap { terms[it]?.toList().orEmpty() }.toSet() }.sortedBy { it.size }
        var candidates=lists.first().toMutableSet()
        for(list in lists.drop(1)) candidates.retainAll(list)
        return candidates.map { pages[it] }.filter { scope.allows(it.document,engine) && scope.allowsSystem(it.document,system) }
            .map { hit -> hit.copy(score=(if(hit.contents) -100 else 0)+(if(hit.specificationText) 8 else 0)+(if(hit.diagramDirectory) 2 else 0)) }
            .sortedWith(compareByDescending<ShedManualSearchHit> { it.score }.thenBy { it.source }.thenBy { it.page })
    }
    fun requirePage(pack:ShedInstalledPack,query:String,engine:String?,system:String,document:String,page:Int) {
        require(accepts(pack)) { "This search belongs to a different source pack." }
        require(search(query,engine,system).any { it.document==document && it.page==page }) { "Not a source page for this search and selection." }
    }
}

object ShedManualSearchAssets {
    fun load(context:android.content.Context,model:String):ShedManualSearch {
        ShedModelRules.requireAvailable(model)
        val suffix=model.lowercase(Locale.ROOT)
        val catalog=context.assets.open("shed/model-$suffix.json").bufferedReader().use { JSONObject(it.readText()) }
        val data=context.assets.open("shed/search-$suffix.json.gz").use { stream ->
            java.util.zip.GZIPInputStream(stream).bufferedReader().use { JSONObject(it.readText()) }
        }
        return ShedManualSearch(catalog,data)
    }
}