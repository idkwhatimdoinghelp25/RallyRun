package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RingProfilePageTest {
    private val avatar="00000000-0000-4000-8000-000000000001"
    private val banner="00000000-0000-4000-8000-000000000002"
    private fun document(name: String="Krabz",tag: String="Driver",location: String="Town",bio: String="My story"): JSONObject {
        val p=DriverProfile(name,tag,location,bio,"","")
        return JSONObject(RingCards.publication(RingPublications.profile(p),PersonalState(p,emptyList()),emptyList()).body)
            .put("media",JSONArray().put(ref(banner,"banner")).put(ref(avatar,"avatar")))
    }
    private fun ref(id: String,role: String)=JSONObject().put("id",id).put("role",role).put("label",role)
    private fun post(body: String=document().toString(),shared: Boolean=true,id: String="post")=JSONObject()
        .put("id",id).put("owner_id","owner").put("kind","profile").put("title","Krabz")
        .put("is_shared",shared).put("body",body).put("updated_at","2026-12-13T08:00:00Z")
    private fun media(id: String,shared: Boolean=true)=JSONObject().put("id",id).put("owner_id","owner")
        .put("post_id","post").put("is_shared",shared).put("mime","image/jpeg")
    private fun header(posts: List<JSONObject> = listOf(post()),photos: List<JSONObject> = listOf(media(avatar),media(banner)),own: Boolean=false,nickname: String="Ring nickname") =
        RingProfilePage.header("owner",own,nickname,posts,photos)

    @Test fun onlyGarageAndTripsAreCollectionButtons() { assertEquals(listOf("car","trip"),RingProfilePage.collections) }
    @Test fun profileHeaderShowsSharedNameAndAllOptionalInfo() {
        val h=header();assertEquals("Krabz",h.name);assertEquals("Driver",h.tagline);assertEquals("Town",h.location);assertEquals("My story",h.bio)
    }
    @Test fun avatarAndBannerKeepTheirExplicitRoles() {
        val h=header();assertEquals(avatar,h.avatarId);assertEquals(banner,h.bannerId)
    }
    @Test fun noSharedProfileUsesNicknameAndEmptyPlaceholders() {
        val h=header(emptyList());assertEquals("Ring nickname",h.name);assertNull(h.postId);assertNull(h.avatarId);assertNull(h.bannerId);assertEquals("",h.bio)
    }
    @Test fun blankSharedNameFallsBackToNickname() { assertEquals("Ring nickname",header(listOf(post(document(name="").toString()))).name) }
    @Test fun absentNicknameHasSafeFallback() { assertEquals("Friend",header(emptyList(),nickname="").name) }
    @Test fun emptyOptionalInfoStaysEmpty() {
        val h=header(listOf(post(document(tag="",location="",bio="").toString())))
        assertEquals("",h.tagline);assertEquals("",h.location);assertEquals("",h.bio)
    }
    @Test fun friendCannotRenderHiddenProfileEvenIfReturned() {
        val h=header(listOf(post(shared=false)));assertNull(h.postId);assertEquals("Ring nickname",h.name);assertNull(h.avatarId)
    }
    @Test fun ownerCanPreviewHiddenProfileWithPrivateMarker() {
        val h=header(listOf(post(shared=false)),own=true);assertEquals("post",h.postId);assertTrue(h.hidden)
    }
    @Test fun anotherOwnersProfileIsNeverUsed() { assertNull(header(listOf(post().put("owner_id","someone-else"))).postId) }
    @Test fun tripIsNotUsedAsProfile() { assertNull(header(listOf(post().put("kind","trip"))).postId) }
    @Test fun hiddenOrMissingPhotosAreNotLoaded() {
        val h=header(photos=listOf(media(avatar,false)));assertNull(h.avatarId);assertNull(h.bannerId)
    }
    @Test fun anotherPostsMediaReferencesAreRejected() {
        val h=header(photos=listOf(media(avatar).put("post_id","other"),media(banner)))
        assertNull(h.avatarId);assertEquals(banner,h.bannerId)
    }
    @Test fun anotherOwnersMediaReferencesAreRejected() {
        val h=header(photos=listOf(media(avatar).put("owner_id","other")));assertNull(h.avatarId)
    }
    @Test fun videoCannotBeUsedAsProfilePhoto() { assertNull(header(photos=listOf(media(avatar).put("mime","video/mp4"))).avatarId) }
    @Test fun olderPlainTextProfileRemainsReadable() {
        val h=header(listOf(post("Old bio")));assertTrue(h.legacy);assertEquals("Old bio",h.bio);assertNull(h.avatarId)
    }
    @Test fun unsupportedStructuredProfileIsNotDumpedAsRawJson() {
        val h=header(listOf(post(document().put("version",99).toString())))
        assertTrue(h.legacy);assertEquals("",h.bio);assertNull(h.avatarId)
    }
    @Test fun sharedProfileWinsOverNewerHiddenCopyInOwnerPreview() {
        val hidden=post(shared=false,id="hidden").put("updated_at","2026-12-14T08:00:00Z")
        assertEquals("post",header(listOf(hidden,post()),own=true).postId)
    }
    @Test fun latestSharedProfileWinsDeterministically() {
        val newer=post(id="newer").put("updated_at","2026-12-14T08:00:00Z")
        assertEquals("newer",header(listOf(post(),newer)).postId)
    }
    @Test fun viewingDoesNotModifyRemoteSnapshot() {
        val p=post();val before=p.toString();header(listOf(p));assertEquals(before,p.toString())
    }
}