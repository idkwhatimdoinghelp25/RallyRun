package com.krabz.rallyrun

data class DashboardPreset(val title: String, val primary: String, val secondary: String,
    val accent: String, val skin: String)

/** Original static console-inspired palettes. No external assets, animation or downloads. */
object DashboardPresets {
    val classic = listOf(
        DashboardPreset("Midnight wave", "#101827", "#263961", "#59dfff", "wave"),
        DashboardPreset("Purple haze wave", "#170e29", "#482c68", "#ff79c6", "wave"),
        DashboardPreset("Storm teal two-tone", "#0c2026", "#184b50", "#38efac", "two"),
        DashboardPreset("Red dirt two-tone", "#261917", "#613729", "#ffca28", "two")
    )
    val extraWaves = listOf(
        DashboardPreset("Ocean glass wave", "#071827", "#14425B", "#7FE7FF", "wave"),
        DashboardPreset("Northern lights wave", "#071D1C", "#1B453C", "#83FFD4", "wave"),
        DashboardPreset("Amethyst drift wave", "#1A102A", "#3D285C", "#D8B4FF", "wave"),
        DashboardPreset("Ember glow wave", "#24120F", "#543025", "#FFC18A", "wave"),
        DashboardPreset("Rose quartz wave", "#231322", "#4B2B42", "#FFB3DA", "wave"),
        DashboardPreset("Moonlight silver wave", "#111820", "#34414F", "#DCEBFF", "wave"),
        DashboardPreset("Neon skyline wave", "#12132C", "#302B57", "#83DFFF", "wave"),
        DashboardPreset("Solar gold wave", "#211B0B", "#4C3E1C", "#FFE29A", "wave")
    )
    val all = classic + extraWaves
}