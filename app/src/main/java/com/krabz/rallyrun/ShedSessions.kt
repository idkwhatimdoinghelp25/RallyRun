package com.krabz.rallyrun

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ShedBookmark(val id:String=UUID.randomUUID().toString(),val document:String,val page:Int,
    val sha256:String,val label:String)
data class ShedSession(val id:String=UUID.randomUUID().toString(),val title:String,val model:String,
    val packId:String,val engine:String,val system:String,val codes:String,val observations:String="",
    val created:Long=System.currentTimeMillis(),val updated:Long=created,val bookmarks:List<ShedBookmark> = emptyList())

/** Separate from Garage and all Ring/publication models. No automatic expiry or deletion. */
object ShedSessionRules {
    fun validate(value:ShedSession):ShedSession {
        require(value.id.matches(Regex("[a-f0-9-]{36}")) && value.title.isNotBlank() && value.title.length<=120)
        ShedModelRules.requireAvailable(value.model)
        require(value.packId==ShedPackSelection.modelId(value.model) || (value.model=="VX" && value.packId==ShedRules.PACK))
        require(ShedEngineScope.choices(value.model).any { it.id==value.engine })
        if(value.packId==ShedRules.PACK) require(value.engine==ShedEngineScope.NA)
        ShedSystemScope.requireValid(value.system)
        require(value.codes.length<=100000 && value.observations.length<=12000)
        require(value.created>0 && value.updated>=value.created && value.bookmarks.size<=100)
        require(value.bookmarks.map { it.id }.distinct().size==value.bookmarks.size)
        for(bookmark in value.bookmarks) {
            require(bookmark.id.matches(Regex("[a-f0-9-]{36}")))
            require(bookmark.document.matches(Regex("[a-z0-9_]{1,80}")) && bookmark.page in 1..20000)
            require(bookmark.sha256.matches(Regex("[a-f0-9]{64}")) && bookmark.label.length in 1..240)
        }
        return value
    }
    fun encode(values:List<ShedSession>):String {
        require(values.size<=20 && values.map { it.id }.distinct().size==values.size) { "Up to 20 sessions per car; existing sessions were kept." }
        val rows=JSONArray()
        for(raw in values) {
            val v=validate(raw);val marks=JSONArray()
            for(b in v.bookmarks) marks.put(JSONObject().put("id",b.id).put("document",b.document)
                .put("page",b.page).put("sha256",b.sha256).put("label",b.label))
            rows.put(JSONObject().put("id",v.id).put("title",v.title).put("model",v.model).put("pack",v.packId)
                .put("engine",v.engine).put("system",v.system).put("codes",v.codes).put("observations",v.observations)
                .put("created",v.created).put("updated",v.updated).put("bookmarks",marks))
        }
        return JSONObject().put("schema",1).put("sessions",rows).toString().also {
            require(it.length<=4_000_000) { "Saved-session limit reached; existing data was kept." }
        }
    }
    fun decode(raw:String):List<ShedSession> {
        require(raw.length<=4_000_000)
        val data=JSONObject(raw);require(data.get("schema") is Number && data.getDouble("schema")==1.0)
        val rows=data.getJSONArray("sessions")
        require(rows.length()<=20)
        val values=(0 until rows.length()).map { i ->
            val v=rows.getJSONObject(i);val marks=v.getJSONArray("bookmarks")
            require(marks.length()<=100)
            validate(ShedSession(v.getString("id"),v.getString("title"),v.getString("model"),v.getString("pack"),
                v.getString("engine"),v.getString("system"),v.getString("codes"),v.getString("observations"),
                v.getLong("created"),v.getLong("updated"),(0 until marks.length()).map { j -> marks.getJSONObject(j).let { b ->
                    ShedBookmark(b.getString("id"),b.getString("document"),b.getInt("page"),b.getString("sha256"),b.getString("label"))
                } }))
        }
        require(values.map { it.id }.distinct().size==values.size)
        return values
    }
}

class ShedSessionStore(context:Context) {
    private val prefs=context.getSharedPreferences("rallyrun_shed_sessions_private",Context.MODE_PRIVATE)
    private fun key(carId:String):String { require(carId.isNotBlank() && carId.length<=80);return "sessions:$carId" }
    fun read(carId:String):List<ShedSession> = prefs.getString(key(carId),null)?.let { ShedSessionRules.decode(it) } ?: emptyList()
    fun get(carId:String,id:String)=read(carId).singleOrNull { it.id==id }
    @Synchronized fun save(carId:String,value:ShedSession) {
        ShedSessionRules.validate(value)
        val prior=read(carId);val existing=prior.singleOrNull { it.id==value.id }
        if(existing!=null) require(existing.created==value.created && existing.model==value.model && existing.packId==value.packId && existing.engine==value.engine && existing.system==value.system) { "Reference changed. Save as a new session instead." }
        val encoded=ShedSessionRules.encode(prior.filterNot { it.id==value.id }+value)
        val name=key(carId);val old=prefs.getString(name,null)
        if(!prefs.edit().putString(name,encoded).commit()) {
            prefs.edit().putString(name,old).commit();error("Could not save this session. Previous sessions were kept.")
        }
        check(prefs.getString(name,null)==encoded && get(carId,value.id)==value) { "Could not verify the saved session." }
    }
}