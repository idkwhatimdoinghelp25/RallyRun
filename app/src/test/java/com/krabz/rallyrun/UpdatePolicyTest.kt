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

    private fun debugRelease(code: Int): JSONObject {
        val q=UpdatePolicy.pointer("debug-v0.$code.0")!!
        return JSONObject().put("tag_name",q.tag).put("draft",false).put("prerelease",true)
            .put("assets",JSONArray().put(JSONObject().put("name","update.json"))
                .put(JSONObject().put("name",q.apkName)))
    }
    private fun debugManifest(q: UpdatePointer,code: Long=q.version.split(".")[1].toLong()): String =
        manifest().put("release_tag",q.tag).put("version_name",q.version).put("version_code",code)
            .put("apk_name",q.apkName).put("apk_url",q.apkUrl).toString()
    private fun newest(releases: JSONArray,installed: Long=16,load: (UpdatePointer) -> String={ debugManifest(it) }) =
        UpdatePolicy.newest(releases,load,installed,UpdatePolicy.PACKAGE,setOf(cert),35)

    @Test fun oldInstallSkipsIntermediateVersions() {
        assertEquals(20L,newest(JSONArray().put(debugRelease(17)).put(debugRelease(18)).put(debugRelease(20)))!!.code)
    }
    @Test fun newestOutsideFirstFourIsNotMissed() {
        val releases=JSONArray();for (code in 17..23) releases.put(debugRelease(code))
        assertEquals(23L,newest(releases)!!.code)
    }
    @Test fun feedOrderDoesNotControlUpdateChoice() {
        assertEquals(21L,newest(JSONArray().put(debugRelease(19)).put(debugRelease(21)).put(debugRelease(18)))!!.code)
    }
    @Test fun duplicateFeedEntriesLoadOnlyOnce() {
        var loads=0
        val offer=newest(JSONArray().put(debugRelease(20)).put(debugRelease(20))) { loads++;debugManifest(it) }
        assertEquals(20L,offer!!.code);assertEquals(1,loads)
    }
    @Test fun emptyAndAlreadyCurrentFeedsHaveNoOffer() {
        assertNull(newest(JSONArray()));assertNull(newest(JSONArray().put(debugRelease(20)),installed=20))
    }
    @Test fun invalidHigherManifestDoesNotOverrideCompatibleOffer() {
        assertEquals(19L,newest(JSONArray().put(debugRelease(19)).put(debugRelease(20))) {
            if (it.version=="0.20.0") JSONObject(debugManifest(it)).put("signing_cert_sha256","c".repeat(64)).toString()
            else debugManifest(it)
        }!!.code)
    }
    @Test fun incompleteReleaseNeverDownloadsAManifest() {
        var loads=0
        val incomplete=debugRelease(21).put("assets",JSONArray())
        assertEquals(20L,newest(JSONArray().put(incomplete).put(debugRelease(20))) { loads++;debugManifest(it) }!!.code)
        assertEquals(1,loads)
    }
    @Test fun draftAndStableAreNotUpgradeCandidates() {
        val draft=debugRelease(22).put("draft",true)
        val stable=debugRelease(23).put("prerelease",false)
        assertEquals(20L,newest(JSONArray().put(draft).put(stable).put(debugRelease(20)))!!.code)
    }
    @Test fun fetchFailureDoesNotSilentlyRecommendAnOlderRelease() {
        var failed=false
        try { newest(JSONArray().put(debugRelease(19)).put(debugRelease(20))) {
            if (it.version=="0.20.0") error("offline") else debugManifest(it)
        } } catch (_: IllegalStateException) { failed=true }
        assertTrue(failed)
    }
    @Test fun realVersionCodeWinsOverTheVersionLabel() {
        val offers=JSONArray().put(debugRelease(19)).put(debugRelease(20))
        val best=newest(offers) { debugManifest(it,if (it.version=="0.19.0") 22 else 21) }!!
        assertEquals(22L,best.code);assertEquals("0.19.0",best.pointer.version)
    }
}