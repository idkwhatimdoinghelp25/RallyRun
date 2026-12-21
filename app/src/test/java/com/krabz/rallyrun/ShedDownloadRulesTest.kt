package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class ShedDownloadRulesTest {
    @Test fun approvedPacksAreSeparateAndVsRemainsUnavailable() {
        assertEquals(169347233L,ShedDownloadRules.trusted("VT").bytes)
        assertEquals(85461111L,ShedDownloadRules.trusted("VX").bytes)
        assertEquals(247600836L,ShedDownloadRules.trusted("VY").bytes)
        assertEquals(3,listOf("VT","VX","VY").map { ShedDownloadRules.trusted(it).sha256 }.distinct().size)
        assertTrue(runCatching { ShedDownloadRules.trusted("VS") }.isFailure)
    }
    @Test fun ticketMustMatchTheAppPinnedArchiveNotJustTheServer() {
        val expected=ShedDownloadRules.trusted("VT")
        assertEquals(expected,ShedDownloadRules.verifyTicket("VT","VT",1,expected.bytes,expected.sha256))
        for(model in listOf("VX","VY","VS")) assertTrue(runCatching { ShedDownloadRules.verifyTicket("VT",model,1,expected.bytes,expected.sha256) }.isFailure)
        assertTrue(runCatching { ShedDownloadRules.verifyTicket("VT","VT",2,expected.bytes,expected.sha256) }.isFailure)
        assertTrue(runCatching { ShedDownloadRules.verifyTicket("VT","VT",1,expected.bytes+1,expected.sha256) }.isFailure)
        assertTrue(runCatching { ShedDownloadRules.verifyTicket("VT","VT",1,expected.bytes,"0".repeat(64)) }.isFailure)
    }
    @Test fun signedAssetHostIsExactAndCannotCarryUserinfoOrFragments() {
        val valid="https://release-assets.githubusercontent.com/asset/pack.zip?signature=synthetic"
        assertEquals(valid,ShedDownloadRules.signedUrl(valid).toString())
        for(url in listOf(
            "http://release-assets.githubusercontent.com/asset?x=1",
            "https://evil.invalid/asset?x=1",
            "https://release-assets.githubusercontent.com.evil.invalid/asset?x=1",
            "https://token@release-assets.githubusercontent.com/asset?x=1",
            "https://release-assets.githubusercontent.com:444/asset?x=1",
            "https://release-assets.githubusercontent.com/asset?x=1#fragment",
            "https://release-assets.githubusercontent.com/asset",
            "file:///private/asset.zip"
        )) assertTrue(url,runCatching { ShedDownloadRules.signedUrl(url) }.isFailure)
    }
}