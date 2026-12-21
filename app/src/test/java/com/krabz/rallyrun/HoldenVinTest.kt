package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class HoldenVinTest {
    private fun values(v: String,p: String="")=HoldenVin.decode(v,p).suggestions.associate { it.key to it.value }
    @Test fun vxFactoryExampleDecodesWithoutInventingOtherFields() {
        val r=values("6H8VXX69A1L400016")
        assertEquals("Holden",r["make"]);assertEquals("Commodore VX",r["model"])
        assertEquals("Calais",r["submodel"]);assertEquals("2001",r["year"])
        assertEquals("3.8 L V6",r["engine"])
        for(k in listOf("colour","colour_code","transmission","registration","info","mods")) assertFalse(r.containsKey(k))
    }
    @Test fun vxV8IsNotProofOfSs() {
        val r=HoldenVin.decode("6H8VXK69F1L123456")
        assertEquals("5.7 L Gen III V8",r.suggestions.first { it.key=="engine" }.value)
        assertFalse(r.suggestions.any { it.key=="submodel" });assertTrue(r.notes.any { it.contains("shared") })
    }
    @Test fun vtSuperchargedCodeIsNotSTrim() {
        val r=values("6H8VTK69SWL123456")
        assertEquals("3.8 L supercharged V6",r["engine"]);assertNull(r["submodel"])
    }
    @Test fun vtSeriesTwoFactoryExample() {
        val r=values("6H8VTX69FXL123456")
        assertEquals("5.7 L Gen III V8",r["engine"]);assertEquals("1999",r["year"]);assertEquals("Calais",r["submodel"])
    }
    @Test fun vtSeriesOneFactoryExample() {
        val r=values("6H8VTX69HVL123456")
        assertEquals("3.8 L V6",r["engine"]);assertEquals("1997",r["year"])
    }
    @Test fun berlinaWagonHasKnownLuxuryButNotTransmission() {
        val r=HoldenVin.decode("6H8VXL35R1L123456")
        assertEquals("Berlina",r.suggestions.first { it.key=="submodel" }.value)
        assertTrue(r.facts.any { it.contains("wagon") });assertFalse(r.suggestions.any { it.key=="transmission" })
    }
    @Test fun vySuperchargedIsNotSTrimAndRestraintsDoNotSelectExecutive() {
        val r=values("6G1YK53R03L123456")
        assertEquals("3.8 L supercharged V6",r["engine"]);assertNull(r["submodel"])
        assertTrue(HoldenVin.decode("6G1YK53R03L123456").notes.any { it.contains("not validated") })
    }
    @Test fun vyUsesDifferentBodyAndEnginePositions() {
        val r=HoldenVin.decode("6G1YL84F04L123456")
        assertEquals("Berlina",r.suggestions.first { it.key=="submodel" }.value)
        assertEquals("2004",r.suggestions.first { it.key=="year" }.value)
        assertTrue(r.facts.any { it.contains("wagon") })
    }
    @Test fun normalizesOnlyCaseAndWhitespace() {
        assertEquals(values("6H8VXX69A1L400016"),values(" 6h8 vxx69a1l400016\n"))
        assertTrue(values("6H8-VXX69A1L400016").isEmpty())
    }
    @Test fun invalidLettersSerialsLengthsAndPlantsFailClosed() {
        for(v in listOf("", "6H8VXK69A1L12345", "6H8VXK69A1L1234567", "6H8VXK69A1L12345I",
            "6H8VXK69A1L12345O","6H8VXK69A1L12345Q","6H8VXK69A1LABCDEF","6H8VXK69A1X123456")) assertTrue(v,values(v).isEmpty())
    }
    @Test fun allUnsupportedEraInputsStayUnknown() {
        for(prefix in listOf("6H8VN","6H8VS","6H8VU","6G1Z","6G1E","6G1F","W0V","1HG"))
            assertTrue(prefix,values(prefix.padEnd(17,'1')).isEmpty())
        assertTrue(values("VK8VK19").isEmpty())
        assertTrue(HoldenVin.era("VK8VK19").contains("body plate"))
    }
    @Test fun wrongYearsAndCrossEraEngineCodesDoNotBorrowTables() {
        for(v in listOf("6H8VXK69S1L123456","6H8VTK69AXL123456","6H8VXK69A4L123456",
            "6H8VTK69FVL123456","6H8VTK69MYL123456","6G1YK53S03L123456")) assertTrue(v,values(v).isEmpty())
    }
    @Test fun impossibleCalaisWagonRejected() {
        assertTrue(values("6H8VXX35A1L123456").isEmpty())
        assertTrue(values("6G1YX84A03L123456").isEmpty())
    }
    @Test fun matchingPlateDoesNotTurnUnverifiedSuffixIntoConfirmedTrim() {
        for(suffix in listOf("114","115","314","315","714","715","814","815","999")) {
            val r=HoldenVin.decode("6H8VXK69F1L123456","VX8VK69-$suffix")
            assertFalse(r.suggestions.any { it.key=="submodel" })
            assertTrue(r.notes.any { it.contains("NOT decoded") })
            assertFalse(r.suggestions.any { it.evidence.contains("Confirmed") })
        }
    }
    @Test fun conflictingOrPartialPlateBlocksEverySuggestion() {
        for(p in listOf("714","-714","VX8VK69-714junk","VT8VK69-714","VX8VL69-714","VX8VK35-714"))
            assertTrue(p,values("6H8VXK69F1L123456",p).isEmpty())
    }
    @Test fun matchingPlateCanConfirmFamilyWithoutDecodingSuffix() {
        val r=values("6H8VXL69A1L123456"," vx8vl69-114 ")
        assertEquals("Berlina",r["submodel"])
    }
    @Test fun blankFieldsOnlyAreSelectedByDefault() {
        val r=HoldenVin.decode("6H8VXX69A1L400016")
        val current=mapOf("make" to "My make","submodel" to "My trim","engine" to "Swapped engine","year" to "2000","mods" to "Keep me")
        val selected=VinAutofill.defaultKeys(current,r)
        assertEquals(setOf("model","vin"),selected)
        val result=VinAutofill.apply(current,r,selected)
        current.forEach { (k,v) -> assertEquals(v,result[k]) }
        assertEquals("Commodore VX",result["model"])
    }
    @Test fun explicitSelectionReplacesOnlyThatFieldAndNeverTheInputMap() {
        val current=mapOf("make" to "Custom","submodel" to "Custom trim","info" to "Story","vin" to "Old entered VIN")
        val r=HoldenVin.decode("6H8VXX69A1L400016")
        val changed=VinAutofill.apply(current,r,setOf("make"))
        assertEquals(current+("make" to "Holden"),changed);assertEquals("Custom",current["make"])
        assertEquals(current,VinAutofill.apply(current,r,emptySet()))
    }
    @Test(expected=IllegalArgumentException::class) fun unofferedFieldCannotBeApplied() {
        VinAutofill.apply(emptyMap(),HoldenVin.decode("6H8VXK69F1L123456"),setOf("submodel"))
    }
    @Test fun rejectedDecodeCannotClearExistingData() {
        val current=mapOf("submodel" to "SS","engine" to "Modified","vin" to "Existing")
        val r=HoldenVin.decode("unsupported")
        assertEquals(emptySet<String>(),VinAutofill.defaultKeys(current,r))
        assertEquals(current,VinAutofill.apply(current,r,emptySet()))
    }
}