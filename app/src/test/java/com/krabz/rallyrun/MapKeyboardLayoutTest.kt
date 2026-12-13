package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test

class MapKeyboardLayoutTest {
    @Test fun nativeImeVisibilityHidesPanelEvenWithoutWindowResize() {
        assertTrue(MapKeyboardLayout.keyboardVisible(true,1200,1200,100))
    }
    @Test fun nativeDismissRestoresPanelEvenIfOldFrameStillLooksShort() {
        assertFalse(MapKeyboardLayout.keyboardVisible(false,1200,700,100))
    }
    @Test fun legacyResizedWindowDetectsKeyboard() {
        assertTrue(MapKeyboardLayout.keyboardVisible(null,1152,690,150))
    }
    @Test fun legacyDismissRestoresPanelWithoutNeedingFocusChange() {
        assertFalse(MapKeyboardLayout.keyboardVisible(null,1152,1100,150))
    }
    @Test fun statusAndNavigationBarsAreNotAKeyboard() {
        assertFalse(MapKeyboardLayout.keyboardVisible(null,1200,1120,100))
    }
    @Test fun landscapeKeyboardIsDetected() {
        assertTrue(MapKeyboardLayout.keyboardVisible(null,600,330,100))
    }
    @Test fun invalidUnmeasuredFramesDoNotHideControls() {
        assertFalse(MapKeyboardLayout.keyboardVisible(null,0,0,100))
        assertFalse(MapKeyboardLayout.keyboardVisible(null,1200,0,100))
    }
    @Test fun frameLargerThanWindowDoesNotHideControls() {
        assertFalse(MapKeyboardLayout.keyboardVisible(null,1000,1100,100))
    }
}