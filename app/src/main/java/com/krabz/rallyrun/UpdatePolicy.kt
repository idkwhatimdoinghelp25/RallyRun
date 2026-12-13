package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject

data class UpdatePointer(val tag: String,val version: String) {
    val manifestUrl get()="https://github.com/idkwhatimdoinghelp25/RallyRun/releases/download/$tag/update.json"
    val apkName get()="RallyRun-Next-$tag.apk"
    val apkUrl get()="https://github.com/idkwhatimdoinghelp25/RallyRun/releases/download/$tag/$apkName"
}
data class UpdateOffer(val pointer: UpdatePointer,val code: Long,val sha256: String,val raw: String)

/** Strict, independent of Android: never infer upgrades from an arbitrary release title. */
object UpdatePolicy {
    const val PACKAGE="com.krabz.rallyrun.next"
    private val version=Regex("[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}")
    fun pointer(tag: String): UpdatePointer? {
        if (!tag.startsWith("debug-v")) return null
        val name=tag.removePrefix("debug-v")
        return if (version.matches(name)) UpdatePointer(tag,name) else null
    }
    fun pointers(releases: JSONArray): List<UpdatePointer> = (0 until releases.length()).mapNotNull { i ->
        val r=releases.optJSONObject(i) ?: return@mapNotNull null
        if (r.optBoolean("draft",true) || !r.optBoolean("prerelease",false)) return@mapNotNull null
        val p=pointer(r.optString("tag_name")) ?: return@mapNotNull null
        val assets=r.optJSONArray("assets") ?: return@mapNotNull null
        val names=(0 until assets.length()).mapNotNull { assets.optJSONObject(it)?.optString("name") }
        if ("update.json" in names && p.apkName in names) p else null
    }.distinctBy { it.tag }

    /** Compare every complete release in the bounded feed, not just its first four entries.
     * Failed fetches deliberately propagate: an older cached offer is not proof of latest.
     */
    fun newest(releases: JSONArray,load: (UpdatePointer) -> String,installedCode: Long,
               packageName: String,certificates: Set<String>,sdk: Int): UpdateOffer? =
        pointers(releases).mapNotNull { p -> offer(load(p),p,installedCode,packageName,certificates,sdk) }
            .maxByOrNull { it.code }

    fun offer(raw: String,p: UpdatePointer,installedCode: Long,packageName: String,certificates: Set<String>,sdk: Int): UpdateOffer? = try {
        val m=JSONObject(raw);val code=m.getLong("version_code")
        val digest=m.getString("apk_sha256").lowercase()
        val signer=m.getString("signing_cert_sha256").lowercase()
        if (m.getInt("schema")!=1 || m.getString("channel")!="debug" || packageName!=PACKAGE || m.getString("application_id")!=packageName ||
            m.getString("release_tag")!=p.tag || m.getString("version_name")!=p.version ||
            m.getString("apk_name")!=p.apkName || m.getString("apk_url")!=p.apkUrl ||
            code<=installedCode || code>Int.MAX_VALUE || m.getInt("minimum_sdk") !in 23..sdk ||
            !Regex("[0-9a-f]{64}").matches(digest) || !Regex("[0-9a-f]{64}").matches(signer) ||
            certificates.map { it.lowercase() }.toSet()!=setOf(signer)) null
        else UpdateOffer(p,code,digest,raw)
    } catch (_: Exception) { null }

    fun due(now: Long,last: Long): Boolean=last<=0 || now<last || now-last>=15*60*1000L
}