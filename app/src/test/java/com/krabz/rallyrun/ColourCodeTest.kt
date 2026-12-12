package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class ColourCodeTest {
    @Test fun supportsExactRgbCodes() {
        assertEquals("#12ABEF", ColourCode.normalize(" #12abef "))
        assertEquals("#00FF77", ColourCode.normalize("00ff77"))
        assertEquals("#367DFF", ColourCode.normalize("0x367dff"))
    }
    @Test fun acceptsOpaqueArgbWithoutChangingRgb() {
        assertEquals("#123456", ColourCode.normalize("#FF123456"))
    }
    @Test fun rejectsTransparentOrMalformedColours() {
        assertNull(ColourCode.normalize("#00123456"))
        assertNull(ColourCode.normalize("#fff"))
        assertNull(ColourCode.normalize("#zzzzzz"))
        assertNull(ColourCode.normalize(""))
    }
}