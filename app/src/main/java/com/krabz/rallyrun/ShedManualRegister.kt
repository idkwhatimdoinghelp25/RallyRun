package com.krabz.rallyrun

import org.json.JSONObject

data class ShedManualDtc(val code:String,val description:String,val context:String,
    val document:String,val source:String,val group:String,val tablePage:Int,
    val headingPages:List<Int>,val evidence:String,val sourceRow:Int,val contextWarning:String)

data class ShedManualTable(val document:String,val page:Int,val context:String,val codes:List<String>)

/** Manual quotations only. Table/heading extraction is not a completed procedure audit. */
class ShedManualRegister(catalog:JSONObject,data:JSONObject) {
    val model=catalog.getString("model")
    val packId=catalog.getString("id")
    private val rows=mutableListOf<ShedManualDtc>()
    private val sourceTables=mutableListOf<ShedManualTable>()
    val tables:List<ShedManualTable> get()=sourceTables.toList()
    val tablePages=data.getJSONArray("tables").length()
    init {
        ShedModelRules.requireAvailable(model)
        require(catalog.getInt("schema_version")==1 && catalog.getString("status")=="reference")
        require(packId==ShedPackSelection.modelId(model) && data.getInt("schema")==1)
        require(data.getString("pack_id")==packId && data.getString("model")==model)
        require(data.getString("audit_status")=="extracted_pending_review")
        val documents=catalog.getJSONArray("documents")
        val docs=(0 until documents.length()).map { documents.getJSONObject(it) }.associateBy { it.getString("id") }
        require(documents.length()==docs.size && docs.size==data.getInt("documents_processed"))
        val identity=(0 until documents.length()).joinToString("\n") { documents.getJSONObject(it).let { d -> d.getString("id")+":"+d.getString("sha256") } }
        val digest=java.security.MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        require(data.getString("documents_sha256")==digest)
        val groups=catalog.getJSONArray("groups")
        val titles=(0 until groups.length()).map { groups.getJSONObject(it) }.associate { it.getInt("id") to it.getString("title") }
        val entries=data.getJSONArray("entries")
        for(i in 0 until entries.length()) {
            val entry=entries.getJSONObject(i);val code=entry.getString("code")
            require(Regex("(?:[PBCU][0-3][0-9A-F]{3}|[0-9]{1,3})").matches(code))
            val description=entry.getString("description");val context=entry.getString("context")
            require(description.isNotBlank() && description.length<=400 && context.isNotBlank() && context.length<=260)
            val doc=requireNotNull(docs[entry.getString("doc")])
            val table=entry.getInt("table_page");val raw=entry.getJSONArray("heading_pages")
            val headings=(0 until raw.length()).map { raw.getInt(it) }
            require(table in 0..doc.getInt("pages") && headings==headings.distinct().sorted())
            require(headings.all { it in 1..doc.getInt("pages") })
            val evidence=entry.getString("evidence")
            val sourceRow=entry.getInt("source_row");val contextWarning=entry.getString("context_warning")
            require(evidence in listOf("table","heading"))
            require(if(evidence=="table") table>0 && sourceRow>0 else table==0 && sourceRow==0 && headings.isNotEmpty())
            require(contextWarning.length<=500)
            rows+=ShedManualDtc(code,description,context,doc.getString("id"),doc.getString("source"),
                requireNotNull(titles[doc.getInt("group")]),table,headings,evidence,sourceRow,contextWarning)
        }
        val tables=data.getJSONArray("tables")
        val expected=mutableMapOf<Triple<String,Int,String>,Int>()
        for(i in 0 until tables.length()) {
            val table=tables.getJSONObject(i);val doc=table.getString("doc");val page=table.getInt("page")
            require(page in 1..requireNotNull(docs[doc]).getInt("pages"))
            val codes=table.getJSONArray("codes")
            require(codes.length()>0)
            sourceTables+=ShedManualTable(doc,page,table.getString("context"),(0 until codes.length()).map { codes.getString(it) })
            for(j in 0 until codes.length()) {
                val key=Triple(doc,page,codes.getString(j));expected[key]=expected.getOrDefault(key,0)+1
            }
        }
        val actual=rows.filter { it.evidence=="table" }.groupingBy { Triple(it.document,it.tablePage,it.code) }.eachCount()
        require(actual==expected) { "A manual table row was skipped or duplicated." }
        for(table in sourceTables) {
            val entries=tableEntries(table)
            require(entries.map { it.sourceRow }==(1..table.codes.size).toList())
            require(entries.map { it.code }==table.codes) { "Manual table source order changed." }
        }
    }
    val codes:List<String> get()=rows.map { it.code }.distinct().sortedWith(Comparator { a,b ->
        when { a.toIntOrNull()!=null && b.toIntOrNull()!=null -> a.toInt().compareTo(b.toInt())
            a.toIntOrNull()!=null -> -1
            b.toIntOrNull()!=null -> 1
            else -> a.compareTo(b) }
    })
    val entryCount get()=rows.size
    val tableRowCount get()=rows.count { it.evidence=="table" }
    val rowsWithoutHeading get()=rows.count { it.evidence=="table" && it.headingPages.isEmpty() }
    fun entries(code:String)=rows.filter { it.code.equals(code,true) }
    fun tableEntries(table:ShedManualTable)=rows.filter { it.document==table.document && it.tablePage==table.page }.sortedBy { it.sourceRow }
    fun requirePage(pack:ShedInstalledPack,document:String,page:Int) {
        require(!pack.legacy && pack.id==packId && pack.model==model)
        require(page>0)
        require(rows.any { it.document==document && (page==it.tablePage || page in it.headingPages) }) { "Not a manual-register source page." }
    }
}