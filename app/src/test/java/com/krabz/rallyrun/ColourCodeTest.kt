package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class ColourCodeTest {
    @Test fun supportsExactRgbCodes() {
        assertEquals("#12ABEF", ColourCode.normalize(" #12abef "))
        assertEquals("#00FF77", ColourCode.normalize("00ff77"))
        assertEquals("#367DFF", ColourCode.normalize("0x367dff"))
    }
    @Test fun androidAlphaFirstRequiresExplicitChoice() {
        assertEquals("#123456", ColourCode.normalize("#FF123456",ColourCode.Order.ARGB))
        assertEquals("#123456", ColourCode.normalize("#00123456",ColourCode.Order.ARGB))
        assertEquals("#FF1234", ColourCode.normalize("#FF123456"))
    }
    @Test fun rejectsMalformedColoursAndGameSuffixTricks() {
        assertNull(ColourCode.normalize("#fff"))
        assertNull(ColourCode.normalize("#zzzzzz"))
        assertNull(ColourCode.normalize(""))
        assertNull(ColourCode.normalize("#692500A"))
        assertNull(ColourCode.normalize("#692500F"))
        assertNull(ColourCode.normalize("##692500"))
        assertNull(ColourCode.normalize("0x#692500"))
        assertNull(ColourCode.normalize("#5E03 03AA"))
        assertNull(ColourCode.normalize("#FF0000GG"))
    }
    @Test fun userRedExamplesDefaultToAlphaLastNotAndroidBlue() {
        assertEquals("#150D15",ColourCode.normalize("#150D15AA"))
        assertEquals("#5E0303",ColourCode.normalize("#5E0303AA"))
        assertEquals("#FF0000",ColourCode.normalize("#FF0000AA"))
        assertEquals("#692500",ColourCode.normalize("#692500"))
        assertEquals("#0000AA",ColourCode.normalize("#FF0000AA",ColourCode.Order.ARGB))
    }
    @Test fun alphaIsReportedButNeverSavedAsTransparency() {
        assertEquals(170,ColourCode.parse("#5E0303AA")!!.ignoredAlpha)
        assertEquals(0,ColourCode.parse("#FF000000")!!.ignoredAlpha)
        assertEquals(255,ColourCode.parse("#FF0000FF")!!.ignoredAlpha)
        assertEquals("#FF0000",ColourCode.normalize("#FF000000"))
        assertNull(ColourCode.parse("#FF0000")!!.ignoredAlpha)
    }
    @Test fun acceptsBothPrefixesAndCaseInBothOrders() {
        assertEquals("#5E0303",ColourCode.normalize(" 0X5e0303aa "))
        assertEquals("#5E0303",ColourCode.normalize("0xaa5e0303",ColourCode.Order.ARGB))
        assertEquals("#12ABEF",ColourCode.normalize("#12abef",ColourCode.Order.ARGB))
    }
    @Test fun allAlphaBytesLeaveChosenRgbUnchanged() {
        for (a in 0..255) {
            val suffix=String.format(java.util.Locale.ROOT,"%02X",a)
            assertEquals("#5E0303",ColourCode.normalize("#5E0303$suffix"))
            assertEquals("#5E0303",ColourCode.normalize("#$suffix"+"5E0303",ColourCode.Order.ARGB))
        }
    }
}