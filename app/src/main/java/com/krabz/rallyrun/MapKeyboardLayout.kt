package com.krabz.rallyrun

/** Prefer actual IME visibility; old Android falls back to the visible window frame. */
object MapKeyboardLayout {
    fun keyboardVisible(explicit: Boolean?, windowHeight: Int, visibleBottom: Int, minimumGap: Int): Boolean {
        if(explicit!=null) return explicit
        if(windowHeight<=0 || visibleBottom<=0) return false
        val gap=(windowHeight-visibleBottom).coerceAtLeast(0)
        return gap>maxOf(minimumGap,(windowHeight*0.15f).toInt())
    }
}