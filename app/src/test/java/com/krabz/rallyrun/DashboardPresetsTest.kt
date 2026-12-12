package com.krabz.rallyrun

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class DashboardPresetsTest {
    private fun rgb(hex: String)=listOf(1,3,5).map { hex.substring(it,it+2).toInt(16).toDouble() }
    private fun luminance(colour: List<Double>): Double = colour.map {
        val c=it/255.0;if (c<=0.04045) c/12.92 else ((c+0.055)/1.055).pow(2.4)
    }.zip(listOf(0.2126,0.7152,0.0722)).sumOf { it.first*it.second }
    private fun contrast(a: List<Double>, b: List<Double>): Double {
        val x=luminance(a);val y=luminance(b);return (maxOf(x,y)+0.05)/(minOf(x,y)+0.05)
    }
    @Test fun originalPresetsRemainExactlyAvailable() {
        assertEquals(listOf(
            DashboardPreset("Midnight wave","#101827","#263961","#59dfff","wave"),
            DashboardPreset("Purple haze wave","#170e29","#482c68","#ff79c6","wave"),
            DashboardPreset("Storm teal two-tone","#0c2026","#184b50","#38efac","two"),
            DashboardPreset("Red dirt two-tone","#261917","#613729","#ffca28","two")
        ),DashboardPresets.classic)
    }
    @Test fun addsEightStaticWaveChoicesWithoutReplacingOldOnes() {
        assertEquals(8,DashboardPresets.extraWaves.size);assertEquals(20,DashboardPresets.all.size)
        assertTrue(DashboardPresets.extraWaves.all { it.skin=="wave" })
    }
    @Test fun namesAndPalettesAreDistinct() {
        assertEquals(20,DashboardPresets.all.map { it.title }.distinct().size)
        assertEquals(20,DashboardPresets.all.map { listOf(it.primary,it.secondary,it.accent) }.distinct().size)
    }
    @Test fun paletteColoursAreOpaqueRgbHexNotExternalAssets() {
        val hex=Regex("#[0-9a-fA-F]{6}")
        for (p in DashboardPresets.all) assertTrue(listOf(p.primary,p.secondary,p.accent).all { hex.matches(it) })
    }
    @Test fun newPalettesKeepMainTextReadableAtBothGradientEndpoints() {
        for (p in DashboardPresets.extraWaves+DashboardPresets.textures) for (base in listOf(p.primary,p.secondary))
            assertTrue("${p.title} / $base",contrast(rgb("#eff4fa"),rgb(base))>=4.5)
    }
    @Test fun newPalettesKeepMutedTextReadableOnFlatPanelBackgrounds() {
        for (p in DashboardPresets.extraWaves+DashboardPresets.textures) {
            val surface=rgb(p.primary).map { (it*0.955+255*0.045).toInt().toDouble() }
            assertTrue(p.title,contrast(rgb("#aab8c7"),surface)>=4.5)
        }
    }
    @Test fun newAccentButtonsWorkWithExistingDarkButtonTextRule() {
        for (p in DashboardPresets.extraWaves+DashboardPresets.textures) {
            val c=rgb(p.accent);val brightness=c[0]*0.299+c[1]*0.587+c[2]*0.114
            assertTrue(brightness>150);assertTrue(p.title,contrast(c,rgb("#0e1218"))>=4.5)
        }
    }
    @Test fun newTexturesCoverFourNonWaveStyles() {
        assertEquals(8,DashboardPresets.textures.size)
        assertEquals(setOf("carbon","brushed","grid","prism"),DashboardPresets.textures.map { it.skin }.toSet())
        assertTrue(DashboardPresets.textures.groupBy { it.skin }.values.all { it.size==2 })
    }
    @Test fun existingWavePalettesHaveNotBeenReplacedByTextures() {
        assertEquals(10,DashboardPresets.all.count { it.skin=="wave" })
        assertTrue(DashboardPresets.textures.none { it.skin=="wave" })
        assertEquals(DashboardPresets.classic+DashboardPresets.extraWaves+DashboardPresets.textures,DashboardPresets.all)
    }
}