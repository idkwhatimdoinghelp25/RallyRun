package com.krabz.rallyrun

import org.json.JSONObject

data class RingProfileHeader(
    val name: String,val tagline: String="",val location: String="",val bio: String="",
    val avatarId: String?=null,val bannerId: String?=null,val postId: String?=null,
    val hidden: Boolean=false,val legacy: Boolean=false
)

/** A friend's name opens their profile. Only explicitly shared profile data may fill it. */
object RingProfilePage {
    val collections=listOf("car","trip")
    fun post(owner: String,own: Boolean,posts: List<JSONObject>): JSONObject? = posts
        .filter { it.optString("owner_id")==owner && it.optString("kind")=="profile" && (own || it.optBoolean("is_shared",false)) }
        .sortedWith(compareByDescending<JSONObject> { it.optBoolean("is_shared",false) }
            .thenByDescending { it.optString("updated_at") }.thenBy { it.optString("id") })
        .firstOrNull()

    fun header(owner: String,own: Boolean,nickname: String,posts: List<JSONObject>,media: List<JSONObject>): RingProfileHeader {
        val fallback=nickname.ifBlank { "Friend" }
        val p=post(owner,own,posts) ?: return RingProfileHeader(fallback)
        val document=RingCards.decode(p.optString("body"),"profile")
        if(document==null) return RingProfileHeader(
            p.optString("title").takeUnless { it.isBlank() || it=="My profile" } ?: fallback,
            bio=p.optString("body").takeUnless { it.trimStart().startsWith("{") }.orEmpty(),
            postId=p.optString("id"),hidden=!p.optBoolean("is_shared"),legacy=true
        )
        val details=document.getJSONObject("details")
        val allowed=media.filter {
            it.optString("owner_id")==owner && it.optString("post_id")==p.optString("id") &&
                it.optBoolean("is_shared",false) && it.optString("mime")=="image/jpeg"
        }.map { it.optString("id") }.toSet()
        fun photo(role: String)=RingCards.media(document).firstOrNull {
            it.optString("role")==role && it.optString("id") in allowed
        }?.optString("id")
        return RingProfileHeader(details.optString("name").ifBlank { fallback },
            details.optString("tagline"),details.optString("location"),details.optString("bio"),
            photo("avatar"),photo("banner"),p.optString("id"),!p.optBoolean("is_shared"))
    }
}