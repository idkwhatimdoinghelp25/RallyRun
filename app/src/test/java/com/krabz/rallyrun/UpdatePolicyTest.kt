package com.krabz.rallyrun

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class UpdatePolicyTest {
    private val p=UpdatePolicy.pointer("debug-v0.16.0")!!
    private val cert="a".repeat(64)
    private fun manifest()=JSONObject().put("schema",1).put("channel","debug").put("release_tag",p.tag)
        .put("application_id",UpdatePolicy.PACKAGE).put("version_code",16).put("version_name",p.version)
        .put("minimum_sdk",23).put("signing_cert_sha256",cert).put("apk_sha256","b".repeat(64))
        .put("apk_name",p.apkName).put("apk_url",p.apkUrl)
    private fun offer(m: JSONObject=manifest(),code: Long=15,sdk: Int=35)=UpdatePolicy.offer(m.toString(),p,code,UpdatePolicy.PACKAGE,setOf(cert),sdk)
    @Test fun newerCompatibleDebugIsOffered() { assertEquals(16L,offer()!!.code) }
    @Test fun sameVersionIsNotOffered() { assertNull(offer(code=16)) }
    @Test fun downgradeIsNotOffered() { assertNull(offer(code=17)) }
    @Test fun signerMismatchIsRejected() { assertNull(offer(manifest().put("signing_cert_sha256","c".repeat(64)))) }
    @Test fun previewPackageIsRejected() { assertNull(offer(manifest().put("application_id","com.krabz.rallyrun"))) }
    @Test fun anotherInstalledPackageIsRejected() {
        assertNull(UpdatePolicy.offer(manifest().toString(),p,15,"com.krabz.rallyrun",setOf(cert),35))
    }
    @Test fun unsupportedAndroidIsRejected() { assertNull(offer(manifest().put("minimum_sdk",36))) }
    @Test fun sdk23RemainsSupported() { assertNotNull(offer(sdk=23)) }
    @Test fun arbitraryDownloadHostIsRejected() { assertNull(offer(manifest().put("apk_url","https://evil.example/app.apk"))) }
    @Test fun anotherRepositoryIsRejected() {
        assertNull(offer(manifest().put("apk_url",p.apkUrl.replace("idkwhatimdoinghelp25","somebody"))))
    }
    @Test fun httpIsRejected() { assertNull(offer(manifest().put("apk_url",p.apkUrl.replace("https:","http:")))) }
    @Test fun mainChannelAndTagAreRejected() {
        assertNull(UpdatePolicy.pointer("v0.17.0"));assertNull(offer(manifest().put("channel","main")))
    }
    @Test fun pathTraversalAndQueryTagsAreRejected() {
        assertNull(UpdatePolicy.pointer("debug-v../../download"));assertNull(UpdatePolicy.pointer("debug-v0.16.0?other=1"))
    }
    @Test fun corruptJsonAndDigestsAreRejected() {
        assertNull(UpdatePolicy.offer("not json",p,15,UpdatePolicy.PACKAGE,setOf(cert),35))
        assertNull(offer(manifest().put("apk_sha256","bad digest")))
    }
    @Test fun manifestVersionMustMatchItsRelease() { assertNull(offer(manifest().put("version_name","9.0.0"))) }
    @Test fun multipleSignersAreNotSilentlyReducedToOne() {
        assertNull(UpdatePolicy.offer(manifest().toString(),p,15,UpdatePolicy.PACKAGE,setOf(cert,"c".repeat(64)),35))
    }
    private fun release(tag: String=p.tag,draft: Boolean=false,pre: Boolean=true,apk: Boolean=true): JSONObject =
        JSONObject().put("tag_name",tag).put("draft",draft).put("prerelease",pre)
            .put("assets",JSONArray().put(JSONObject().put("name","update.json")).apply {
                if (apk) put(JSONObject().put("name",p.apkName))
            })
    @Test fun onlyCompletePublishedDebugReleasesAreCandidates() {
        val releases=JSONArray().put(release()).put(release(draft=true)).put(release(pre=false))
            .put(release(apk=false)).put(release(tag="v0.16.0"))
        assertEquals(listOf(p),UpdatePolicy.pointers(releases))
    }
    @Test fun automaticChecksAreThrottledAndClockRollbackRecovers() {
        assertTrue(UpdatePolicy.due(1000,0));assertFalse(UpdatePolicy.due(2000,1000))
        assertTrue(UpdatePolicy.due(901000,1000));assertTrue(UpdatePolicy.due(1000,2000))
    }
}