package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class ShedPackCatalogTest {
    @Test fun manufacturersAreTheTopLevelNotModelNames() {
        assertEquals(listOf("Holden","Ford","Toyota"),ShedPackCatalog.manufacturers.map { it.name })
        assertEquals(3,ShedPackCatalog.manufacturers.map { it.id }.toSet().size)
    }
    @Test fun holdenRetainsModelOrderAndComingSoonVs() {
        assertEquals(listOf("VT","VX","VY","VS"),ShedPackCatalog.manufacturer("holden").models)
        assertEquals(listOf("VT","VX","VY"),ShedPackCatalog.availableModels("holden"))
    }
    @Test fun futureBrandsNeverInheritHoldenPacks() {
        for(brand in listOf("ford","toyota")) {
            assertTrue(ShedPackCatalog.availableModels(brand).isEmpty())
            for(model in listOf("VT","VX","VY","VS")) {
                assertThrows(IllegalArgumentException::class.java) { ShedPackCatalog.requireAvailable(brand,model) }
            }
        }
    }
    @Test fun unknownBrandsAndUnavailableModelsFailClosed() {
        assertThrows(IllegalArgumentException::class.java) { ShedPackCatalog.manufacturer("unknown") }
        assertThrows(IllegalArgumentException::class.java) { ShedPackCatalog.requireAvailable("holden","VS") }
        assertThrows(IllegalArgumentException::class.java) { ShedPackCatalog.requireAvailable("holden","Falcon") }
        ShedPackCatalog.requireAvailable("holden","VX")
    }
    @Test fun disabledDeliveryErrorIdentifiesServerSettingWithoutSuggestingSignInAgain() {
        val message=ShedDownloadRules.failureMessage("Private downloads are not enabled. Use your existing offline pack.")
        assertTrue(message.contains("switched off on the server"))
        assertTrue(message.contains("Existing installed packs are unchanged"))
        assertEquals("Checksum failed",ShedDownloadRules.failureMessage("Checksum failed"))
        assertTrue(ShedDownloadRules.failureMessage(null).contains("Existing packs were kept"))
    }
}