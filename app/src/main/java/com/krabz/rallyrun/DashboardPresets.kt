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
    val textures = listOf(
        DashboardPreset("Carbon ice", "#0C1118", "#1E2936", "#80DFFF", "carbon"),
        DashboardPreset("Candy crimson carbon", "#5E0303", "#280C10", "#FFB2BA", "carbon"),
        DashboardPreset("Brushed titanium", "#111820", "#293443", "#DCEBFF", "brushed"),
        DashboardPreset("Brushed copper", "#24150F", "#493025", "#FFC18A", "brushed"),
        DashboardPreset("Night grid mint", "#081821", "#153743", "#83FFD4", "grid"),
        DashboardPreset("Night grid violet", "#190E26", "#382047", "#D8B4FF", "grid"),
        DashboardPreset("Wine-cut prism", "#150D15", "#2B1627", "#F4B4CD", "prism"),
        DashboardPreset("Glacier prism", "#111C27", "#263D50", "#B5E4FF", "prism")
    )
    val all = classic + extraWaves + textures
}