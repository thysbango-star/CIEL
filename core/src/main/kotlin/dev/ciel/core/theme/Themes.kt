package dev.ciel.core.theme

import dev.ciel.core.json.Json
import dev.ciel.core.json.json

/**
 * Ciel's visual theme system, shared by Android and Windows. A theme is a whole art direction:
 * palette tokens, surface material, corner and type treatment, a decorative motif that the scene
 * renderer draws and animates per state, and its motion character. Code never branches on a theme
 * name — everything reads these tokens.
 */
enum class Motif { CONSTELLATION, CRYSTALS, MOON, LEAVES, HOLOGRID, NEON_RAIN, RINGS, ORBITS, CREST, CANDLES, FEATHERS, LOTUS, MINIMAL,
    PASTEL_CLOUDS, GLASS, MONO_GRID, BOOKS, PIXELS, BUBBLES, GEARS }

enum class SurfaceStyle(val label: String) { PEARL_GLASS("Pearl glass"), FACETED_GLASS("Faceted glass"), SILVER("Silver"), BOTANICAL("Botanical"),
    HOLOGRAPHIC("Holographic"), NEON("Neon"), METAL("Brushed metal"), STARMAP("Star map"), MARBLE("Marble & gold"), DARK_GLASS("Dark glass"),
    LUMINOUS("Luminous"), SCROLL("Scroll"), PLAIN("Plain"), SOFT("Soft"), FROSTED("Frosted glass"), STARK("Stark"), PARCHMENT("Parchment"),
    PIXEL("Pixel"), FLUID("Fluid glass"), ENGRAVED("Engraved") }

enum class CornerStyle(val radiusDp: Int) { SHARP(4), SOFT(12), ROUND(20), PILL(28) }
enum class FontStyle { SANS, LIGHT, SERIF, MONO }

/** Colour tokens as ARGB. Panels and borders carry their own alpha. */
data class ThemePalette(
    val background: Long, val background2: Long, val surface: Long, val panel: Long, val border: Long,
    val accent: Long, val accent2: Long, val text: Long, val muted: Long,
    val success: Long = 0xFF3FBF7F, val warning: Long = 0xFFE89A2E, val danger: Long = 0xFFD8364E,
    val isLight: Boolean = false,
)

data class ThemeSpec(
    val id: String,
    val number: Int,
    val title: String,
    val tagline: String,
    val description: String,
    val tags: List<String>,
    val palette: ThemePalette,
    val motif: Motif,
    val surface: SurfaceStyle,
    val corners: CornerStyle,
    val font: FontStyle,
    /** Ambient motion speed multiplier (1 = normal). */
    val motionSpeed: Float = 1f,
    /** Default decoration density 0..1 (kept sparse behind text). */
    val density: Float = 0.5f,
    /** The lowest-motion preset (Pure Minimalism). */
    val lowMotion: Boolean = false,
    /** Crystal core tint for the default avatar: hue rotation (deg) and saturation. */
    val crystalHue: Float = 0f,
    val crystalSaturation: Float = 1f,
    /** What original character art for this theme should show (see docs/THEME_ASSETS.md). */
    val avatarBrief: String = "",
)

object ThemeRegistry {
    private fun p(bg: Long, bg2: Long, surface: Long, panel: Long, border: Long, accent: Long, accent2: Long, text: Long, muted: Long, light: Boolean = false) =
        ThemePalette(bg, bg2, surface, panel, border, accent, accent2, text, muted, isLight = light)

    val all: List<ThemeSpec> = listOf(
        ThemeSpec("CELESTIAL_GODDESS", 1, "Celestial Goddess", "Ethereal. Starlit. Serene.", "Pearl-glass panels with constellation lines under a deep night sky.",
            listOf("celestial", "night", "stars", "elegant"), p(0xFF0A1330, 0xFF1C2A5C, 0xFF111C40, 0xB3162250, 0x80E8ECF5, 0xFFDDE6F7, 0xFFE7C77A, 0xFFF3F6FC, 0xFF9AA7C7),
            Motif.CONSTELLATION, SurfaceStyle.PEARL_GLASS, CornerStyle.ROUND, FontStyle.LIGHT, 0.8f, 0.5f, crystalHue = 10f, crystalSaturation = 0.6f,
            avatarBrief = "Silver-white flowing hair, delicate star ornaments, constellation halo, pearl and pale-gold dress."),
        ThemeSpec("CRYSTAL_SPIRIT", 2, "Crystal Spirit", "Clear. Faceted. Luminous.", "Floating translucent crystals in a quiet crystalline chamber.",
            listOf("crystal", "ice", "blue", "fantasy"), p(0xFF061633, 0xFF0E3270, 0xFF0A1F45, 0xB30A2350, 0x8C7FD3FF, 0xFF7FD3FF, 0xFFCFEAFF, 0xFFE6F4FF, 0xFF8FB0D0),
            Motif.CRYSTALS, SurfaceStyle.FACETED_GLASS, CornerStyle.SOFT, FontStyle.SANS, 1f, 0.5f,
            avatarBrief = "Ice-blue crystal hair ornaments, translucent crystal shards orbiting, silver and white outfit."),
        ThemeSpec("LUNAR_ELEGANCE", 3, "Lunar Elegance", "Quiet. Moonlit. Graceful.", "A moonlit terrace with crescent motifs and silver borders.",
            listOf("moon", "night", "lavender", "calm"), p(0xFF0B1026, 0xFF1E2246, 0xFF141938, 0xB31A2044, 0x80C9CCE8, 0xFFC9CDEB, 0xFFB7A6E0, 0xFFEEF0FA, 0xFF9497B8),
            Motif.MOON, SurfaceStyle.SILVER, CornerStyle.ROUND, FontStyle.LIGHT, 0.7f, 0.4f, crystalHue = 40f, crystalSaturation = 0.5f,
            avatarBrief = "Moonlit Ciel, crescent hair ornament, flowing navy and silver robes, serene expression."),
        ThemeSpec("ANCIENT_ELVEN", 4, "Ancient Elven", "Ancient. Living. Gentle.", "A forest sanctuary with luminous leaves and golden runes.",
            listOf("nature", "forest", "green", "gold", "fantasy"), p(0xFF0B1F15, 0xFF1E3B22, 0xFF12291B, 0xB3163322, 0x80D9B65E, 0xFF7FD9A0, 0xFFE3C477, 0xFFF4F0E2, 0xFFA8B89E),
            Motif.LEAVES, SurfaceStyle.BOTANICAL, CornerStyle.ROUND, FontStyle.SERIF, 0.8f, 0.45f, crystalHue = -60f, crystalSaturation = 0.9f,
            avatarBrief = "Elven-inspired leaf and vine accessories, ivory and emerald outfit with warm gold details."),
        ThemeSpec("HOLOGRAPHIC_INTELLIGENCE", 5, "Holographic Intelligence", "Clean. Precise. Bright.", "Crisp holographic panes and grid lines in a bright digital space.",
            listOf("tech", "light", "futuristic", "clean"), p(0xFFF4F8FC, 0xFFDCEAF5, 0xFFFFFFFF, 0xCCFFFFFF, 0x6600A6D6, 0xFF006A99, 0xFF2F6BFF, 0xFF14202B, 0xFF5D6E7E, light = true),
            Motif.HOLOGRID, SurfaceStyle.HOLOGRAPHIC, CornerStyle.SOFT, FontStyle.MONO, 1f, 0.35f, crystalHue = 0f, crystalSaturation = 1.1f,
            avatarBrief = "Clean futuristic Ciel with restrained holographic accents, white and cyan."),
        ThemeSpec("CYBERPUNK", 6, "Cyberpunk", "Neon. Rain. Night city.", "Angular dark panels with neon edges over a rainy neon city.",
            listOf("neon", "city", "purple", "futuristic"), p(0xFF0D0B14, 0xFF1E1030, 0xFF161222, 0xCC1A1428, 0x99C04CFF, 0xFFD25CFF, 0xFF27E3FF, 0xFFF1E9FF, 0xFF9C8FB5),
            Motif.NEON_RAIN, SurfaceStyle.NEON, CornerStyle.SHARP, FontStyle.MONO, 1.1f, 0.5f, crystalHue = 80f, crystalSaturation = 1.3f,
            avatarBrief = "Futuristic Ciel with luminous violet and cyan accents, minimal cybernetic detail."),
        ThemeSpec("SYNTHETIC_PERFECTION", 7, "Synthetic Perfection", "Porcelain. Precise. Calm.", "Precise geometry and brushed metal in a clean synthetic lab.",
            listOf("android", "light", "silver", "minimal"), p(0xFFF2F3F5, 0xFFD9DDE3, 0xFFFFFFFF, 0xD9FFFFFF, 0x668A96A3, 0xFF0A6F87, 0xFF8A96A3, 0xFF1D232A, 0xFF5E6874, light = true),
            Motif.RINGS, SurfaceStyle.METAL, CornerStyle.SOFT, FontStyle.SANS, 0.9f, 0.3f, crystalHue = 0f, crystalSaturation = 0.25f,
            avatarBrief = "Refined android-inspired Ciel, porcelain white and brushed silver, subtle panel lines."),
        ThemeSpec("COSMIC_INTELLIGENCE", 8, "Cosmic Intelligence", "Vast. Orbital. Golden.", "Orbital rings and star-map lines against a deep-space nebula.",
            listOf("space", "galaxy", "violet", "gold"), p(0xFF05040D, 0xFF1A1240, 0xFF0D0A22, 0xB3120E30, 0x80C9A75A, 0xFFB49CFF, 0xFFD9B45E, 0xFFF2EEFF, 0xFF958CB8),
            Motif.ORBITS, SurfaceStyle.STARMAP, CornerStyle.ROUND, FontStyle.LIGHT, 0.8f, 0.4f, crystalHue = 60f, crystalSaturation = 1f,
            avatarBrief = "Cosmic Ciel framed by orbital rings, galaxy patterns on the outfit, antique gold accents."),
        ThemeSpec("IMPERIAL_ROYALTY", 9, "Imperial Royalty", "Regal. Ordered. Bright.", "Framed panels and fine gold rules in a bright marble hall.",
            listOf("royal", "gold", "light", "elegant"), p(0xFFF8F4EA, 0xFFE6DDC8, 0xFFFFFDF7, 0xD9FFFCF3, 0x99C2A04F, 0xFF24458F, 0xFFB08A35, 0xFF231E17, 0xFF766B58, light = true),
            Motif.CREST, SurfaceStyle.MARBLE, CornerStyle.SOFT, FontStyle.SERIF, 0.7f, 0.3f, crystalHue = 0f, crystalSaturation = 0.4f,
            avatarBrief = "Regal Ciel with a refined crown hair ornament, ivory and royal-blue formal attire."),
        ThemeSpec("GOTHIC_ARISTOCRAT", 10, "Gothic Aristocrat", "Dark. Ornate. Candlelit.", "Fine ornamental frames and dark glass in a candlelit hall.",
            listOf("gothic", "dark", "rose", "elegant"), p(0xFF0B090B, 0xFF231218, 0xFF151013, 0xCC1C1418, 0x80C0C0C8, 0xFFD4607A, 0xFFC8C8D0, 0xFFF3ECEE, 0xFFA0939A),
            Motif.CANDLES, SurfaceStyle.DARK_GLASS, CornerStyle.SHARP, FontStyle.SERIF, 0.6f, 0.35f, crystalHue = 150f, crystalSaturation = 0.8f,
            avatarBrief = "Elegant gothic Ciel with lace-inspired details, black and deep wine, restrained rose motifs."),
        ThemeSpec("DIVINE_SERAPH", 11, "Divine Seraph", "Radiant. Gentle. Light.", "Luminous white cards and feather curves in a bright cloudscape.",
            listOf("angelic", "light", "gold", "soft"), p(0xFFFFFCF5, 0xFFF1E6CF, 0xFFFFFFFF, 0xD9FFFFFF, 0x99D8B76A, 0xFF84601A, 0xFF5E93C4, 0xFF2A2418, 0xFF7D735E, light = true),
            Motif.FEATHERS, SurfaceStyle.LUMINOUS, CornerStyle.ROUND, FontStyle.LIGHT, 0.7f, 0.4f, crystalHue = 15f, crystalSaturation = 0.35f,
            avatarBrief = "Angelic Ciel with elegant feather motifs and soft luminous wings, warm white and pale gold."),
        ThemeSpec("CELESTIAL_IMMORTAL", 12, "Celestial Immortal", "Misty. Flowing. Jade.", "Scroll-like panels, jade borders and cloud patterns above the mist.",
            listOf("eastern", "jade", "light", "fantasy"), p(0xFFF3F5EE, 0xFFD3E3D6, 0xFFFFFFFA, 0xD9FBFCF6, 0x993D8F75, 0xFF237A5F, 0xFFB08A35, 0xFF1E2A33, 0xFF5C6965, light = true),
            Motif.LOTUS, SurfaceStyle.SCROLL, CornerStyle.ROUND, FontStyle.SERIF, 0.6f, 0.4f, crystalHue = -40f, crystalSaturation = 0.7f,
            avatarBrief = "Eastern-fantasy-inspired Ciel in flowing layered jade and ivory robes, jade accessories."),
        ThemeSpec("PURE_MINIMALISM", 13, "Pure Minimalism", "Simple. Clear. Quiet.", "Generous whitespace, simple shapes, almost no ornament. Lowest motion and battery use.",
            listOf("minimal", "light", "battery", "focus"), p(0xFFFFFFFF, 0xFFF1F3F6, 0xFFFFFFFF, 0xF2FFFFFF, 0x33202830, 0xFF2E6CC4, 0xFF9DB7DA, 0xFF15191E, 0xFF5F6773, light = true),
            Motif.MINIMAL, SurfaceStyle.PLAIN, CornerStyle.SOFT, FontStyle.SANS, 0.5f, 0.1f, lowMotion = true, crystalHue = 0f, crystalSaturation = 0.7f,
            avatarBrief = "Simple, clean Ciel portrait with minimal decoration, soft neutral lighting."),
        ThemeSpec("PASTEL_DREAM", 14, "Pastel Dream", "Soft. Dreamy. Gentle.", "Rounded translucent cards in a dreamy pastel sky.",
            listOf("pastel", "light", "cute", "soft"), p(0xFFF7F1FF, 0xFFE3EEFF, 0xFFFFFFFF, 0xCCFFFFFF, 0x80B9A2E8, 0xFF6A4CB8, 0xFFD9668F, 0xFF2A2340, 0xFF6E6790, light = true),
            Motif.PASTEL_CLOUDS, SurfaceStyle.SOFT, CornerStyle.PILL, FontStyle.SANS, 0.7f, 0.45f, crystalHue = 60f, crystalSaturation = 0.6f,
            avatarBrief = "Gentle Ciel with soft pastel accessories, lavender and blush tones."),
        ThemeSpec("GLASS_INTERFACE", 15, "Glass Interface", "Modern. Layered. Smooth.", "Frosted-glass cards and layered translucency over blurred architectural light.",
            listOf("glass", "modern", "neutral"), p(0xFF1E2833, 0xFF46596E, 0xFF2A3644, 0x40FFFFFF, 0x66FFFFFF, 0xFF9FD8FF, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFC6D2DE),
            Motif.GLASS, SurfaceStyle.FROSTED, CornerStyle.ROUND, FontStyle.SANS, 0.8f, 0.3f, crystalHue = 0f, crystalSaturation = 0.8f,
            avatarBrief = "Ciel in a clean contemporary style, neutral whites with an ice-blue accent."),
        ThemeSpec("MONOCHROME", 16, "Monochrome", "Stark. Crisp. Bold.", "Strict grid and typography-led layout in black and white.",
            listOf("black", "white", "contrast", "minimal"), p(0xFF000000, 0xFF1A1A1A, 0xFF0E0E0E, 0xE6141414, 0x99FFFFFF, 0xFFFFFFFF, 0xFFB8B8B8, 0xFFFFFFFF, 0xFFA3A3A3),
            Motif.MONO_GRID, SurfaceStyle.STARK, CornerStyle.SHARP, FontStyle.SANS, 0.6f, 0.2f, crystalHue = 0f, crystalSaturation = 0f,
            avatarBrief = "High-contrast monochrome Ciel with a crisp silhouette."),
        ThemeSpec("ARCANE_LIBRARIAN", 17, "Arcane Librarian", "Scholarly. Warm. Magical.", "Parchment cards and bookplate borders in a grand candlelit library.",
            listOf("books", "warm", "magic", "library"), p(0xFF1C140E, 0xFF3A2818, 0xFF261B12, 0xCC2E2217, 0x99C9A05A, 0xFFE7B95C, 0xFFE9DCC0, 0xFFF4EBD8, 0xFFB3A285),
            Motif.BOOKS, SurfaceStyle.PARCHMENT, CornerStyle.SOFT, FontStyle.SERIF, 0.6f, 0.4f, crystalHue = -170f, crystalSaturation = 0.7f,
            avatarBrief = "Scholarly Ciel with bookish accessories and subtle magical runes, walnut and parchment tones."),
        ThemeSpec("DIGITAL_PHANTOM", 18, "Digital Phantom", "Fragmented. Electric. Void.", "Modular panels with pixel edges in an abstract data void.",
            listOf("digital", "glitch", "dark", "pixel"), p(0xFF030308, 0xFF140B2E, 0xFF0A0816, 0xCC100C22, 0x9933E6FF, 0xFF33E6FF, 0xFF9B5CFF, 0xFFF2F0FF, 0xFF8E8AB0),
            Motif.PIXELS, SurfaceStyle.PIXEL, CornerStyle.SHARP, FontStyle.MONO, 1f, 0.4f, crystalHue = 20f, crystalSaturation = 1.2f,
            avatarBrief = "Digital Ciel with pixel-fragment accents around a stable, recognisable face."),
        ThemeSpec("ABYSSAL_DREAM", 19, "Abyssal Dream", "Deep. Fluid. Glowing.", "Fluid glass panels, light shafts and bubbles in the deep ocean.",
            listOf("ocean", "water", "teal", "calm"), p(0xFF02121F, 0xFF053845, 0xFF061E2C, 0xB3082A38, 0x8045E0D4, 0xFF45E0D4, 0xFF9BF2FF, 0xFFE6FBFF, 0xFF86AFB8),
            Motif.BUBBLES, SurfaceStyle.FLUID, CornerStyle.PILL, FontStyle.LIGHT, 0.7f, 0.45f, crystalHue = -20f, crystalSaturation = 1.1f,
            avatarBrief = "Underwater-spirit-inspired Ciel with flowing fabric and bioluminescent accents."),
        ThemeSpec("CLOCKWORK_ORACLE", 20, "Clockwork Oracle", "Precise. Brass. Timeless.", "Precision dials and engraved borders in an observatory of gears.",
            listOf("steampunk", "brass", "warm", "mechanical"), p(0xFF16110C, 0xFF2B2117, 0xFF1E1711, 0xCC271E15, 0x99C9A15E, 0xFFD8B26A, 0xFF3FA39A, 0xFFF5EDDC, 0xFFB09E80),
            Motif.GEARS, SurfaceStyle.ENGRAVED, CornerStyle.SOFT, FontStyle.SERIF, 0.6f, 0.4f, crystalHue = -165f, crystalSaturation = 0.8f,
            avatarBrief = "Mechanical-fantasy Ciel with small gear and clockwork details, brass and teal."),
    )

    val default: ThemeSpec get() = all[1]

    private val legacy = mapOf(
        "AZURE_CALM" to "CRYSTAL_SPIRIT", "ETHEREAL_LIGHT" to "DIVINE_SERAPH", "VOID_MINIMAL" to "COSMIC_INTELLIGENCE",
        "TWILIGHT_SAGE" to "LUNAR_ELEGANCE", "NATURES_WISDOM" to "ANCIENT_ELVEN", "DIVINE_LIGHT" to "IMPERIAL_ROYALTY",
        "STARFALL" to "CELESTIAL_GODDESS", "GLASSMORPHISM" to "GLASS_INTERFACE",
    )

    /** Finds a theme by id (including the eight original theme names), else the default. */
    fun of(id: String?): ThemeSpec = find(id) ?: default
    fun find(id: String?): ThemeSpec? {
        if (id == null) return null
        val key = legacy[id] ?: id
        return all.firstOrNull { it.id == key }
    }

    /** Search by title, tagline, description or tag. */
    fun search(query: String, tag: String? = null): List<ThemeSpec> {
        val q = query.trim().lowercase()
        return all.filter { t ->
            (tag == null || tag in t.tags) &&
                (q.isEmpty() || t.title.lowercase().contains(q) || t.tagline.lowercase().contains(q) || t.description.lowercase().contains(q) || t.tags.any { it.contains(q) })
        }
    }

    val allTags: List<String> get() = all.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
}

// ------------------------------------------------------------------------------------------------
// Preferences and performance
// ------------------------------------------------------------------------------------------------

enum class PerformancePreset(val label: String, val explain: String) {
    BATTERY_SAVER("Battery saver", "Static backgrounds, 30 fps, no blur. Longest battery life."),
    BALANCED("Balanced", "Gentle motion at 30 fps with fewer particles. Good for most phones."),
    HIGH_QUALITY("High quality", "Full effects at your screen's normal frame rate. Uses more battery."),
    CUSTOM("Custom", "Your own choice for each setting below."),
}

enum class AnimationQuality { LOW, MEDIUM, HIGH }
enum class MotionPreference(val label: String) { FOLLOW_SYSTEM("Follow system"), REDUCE("Reduce motion"), FULL("Full motion") }
enum class AvatarStyle(val label: String) { STATIC("Static image"), LIGHT("Light animation"), RICH("Rich animation") }

/** Semantic states every theme animates. */
enum class SceneState { IDLE, ACTIVATION, LISTENING, PROCESSING, SPEAKING, TASK, COMPLETE, NOTIFICATION, ERROR, LOADING }

data class AutoTheme(val enabled: Boolean = false, val dayTheme: String = "CRYSTAL_SPIRIT", val nightTheme: String = "LUNAR_ELEGANCE",
                     val dayStartHour: Int = 7, val nightStartHour: Int = 19)

/** Everything about themes the user chose, besides the theme itself and its accent/intensity sliders. */
data class ThemePrefs(
    val favourites: List<String> = emptyList(),
    val recents: List<String> = emptyList(),
    val preset: PerformancePreset = PerformancePreset.BALANCED,
    /** 0 = system default; else 30 or 60. */
    val fpsCap: Int = 0,
    val quality: AnimationQuality = AnimationQuality.MEDIUM,
    val motion: MotionPreference = MotionPreference.FOLLOW_SYSTEM,
    val highContrast: Boolean = false,
    /** Opaque panels instead of translucency (also the no-blur fallback). */
    val opaquePanels: Boolean = false,
    val ambientMotion: Boolean = true,
    val particlesOn: Boolean = true,
    val avatarStyle: AvatarStyle = AvatarStyle.LIGHT,
    val corner: CornerStyle? = null,
    /** Intensity per state, 0..1.5 (1 = theme default). */
    val stateIntensity: Map<SceneState, Float> = emptyMap(),
    val reduceOnBatterySaver: Boolean = true,
    val reduceOnHeat: Boolean = true,
    /** Opt-in only: switch between a day and a night theme by the clock. */
    val auto: AutoTheme = AutoTheme(),
) {
    fun withRecent(id: String) = copy(recents = (listOf(id) + recents.filter { it != id }).take(6))
    fun toggleFavourite(id: String) = copy(favourites = if (id in favourites) favourites - id else favourites + id)
}

/** Device conditions that may lower effects (only when the user allows it). */
data class DeviceConditions(val systemReducedMotion: Boolean = false, val batterySaver: Boolean = false, val hot: Boolean = false, val supportsBlur: Boolean = true)

/** What the renderer should actually do right now. */
data class EffectiveEffects(
    val animate: Boolean,
    val ambient: Boolean,
    val particleScale: Float,
    val intensity: Float,
    val speed: Float,
    val fps: Int,
    val quality: AnimationQuality,
    val translucent: Boolean,
    val avatar: AvatarStyle,
    val reasons: List<String>,
) {
    fun stateIntensity(prefs: ThemePrefs, s: SceneState) = intensity * (prefs.stateIntensity[s] ?: 1f)
}

object PerformanceResolver {
    /**
     * [particles], [intensity] and [speed] are the user's sliders (0..1, 0..1, 0.25..2). The preset sets
     * sensible defaults; Custom uses the explicit preferences; device conditions only lower things.
     */
    fun resolve(theme: ThemeSpec, prefs: ThemePrefs, particles: Float, intensity: Float, speed: Float, device: DeviceConditions): EffectiveEffects {
        val reasons = mutableListOf<String>()
        var quality = when (prefs.preset) {
            PerformancePreset.BATTERY_SAVER -> AnimationQuality.LOW
            PerformancePreset.BALANCED -> AnimationQuality.MEDIUM
            PerformancePreset.HIGH_QUALITY -> AnimationQuality.HIGH
            PerformancePreset.CUSTOM -> prefs.quality
        }
        var fps = when (prefs.preset) {
            PerformancePreset.BATTERY_SAVER, PerformancePreset.BALANCED -> 30
            PerformancePreset.HIGH_QUALITY -> 0
            PerformancePreset.CUSTOM -> prefs.fpsCap
        }
        var ambient = prefs.ambientMotion && prefs.preset != PerformancePreset.BATTERY_SAVER
        var particleScale = if (prefs.particlesOn) particles.coerceIn(0f, 1f) * when (quality) { AnimationQuality.LOW -> 0.35f; AnimationQuality.MEDIUM -> 0.7f; AnimationQuality.HIGH -> 1f } else 0f
        var translucent = !prefs.opaquePanels && device.supportsBlur
        if (prefs.preset == PerformancePreset.BATTERY_SAVER) translucent = false
        var avatar = prefs.avatarStyle
        if (prefs.preset == PerformancePreset.BATTERY_SAVER) avatar = AvatarStyle.STATIC

        val reduce = when (prefs.motion) { MotionPreference.REDUCE -> true; MotionPreference.FULL -> false; MotionPreference.FOLLOW_SYSTEM -> device.systemReducedMotion }
        if (reduce) { ambient = false; particleScale = 0f; avatar = AvatarStyle.STATIC; reasons += "Reduced motion" }
        if (device.batterySaver && prefs.reduceOnBatterySaver) { ambient = false; particleScale *= 0.3f; fps = if (fps == 0) 30 else minOf(fps, 30); quality = AnimationQuality.LOW; reasons += "Battery saver is on" }
        if (device.hot && prefs.reduceOnHeat) { particleScale *= 0.4f; fps = if (fps == 0) 30 else minOf(fps, 30); quality = AnimationQuality.LOW; translucent = false; reasons += "Device is warm" }
        if (theme.lowMotion) { ambient = false; particleScale = minOf(particleScale, 0.1f) }
        if (prefs.highContrast) translucent = false
        return EffectiveEffects(
            animate = !reduce, ambient = ambient, particleScale = particleScale * theme.density * 2f,
            intensity = intensity.coerceIn(0f, 1f), speed = speed.coerceIn(0.25f, 2f) * theme.motionSpeed, fps = fps,
            quality = quality, translucent = translucent, avatar = avatar, reasons = reasons,
        )
    }

    /** The theme to show: the user's choice, or the opted-in day/night theme. Never switches without opt-in. */
    fun activeTheme(selected: String, auto: AutoTheme, hour: Int): String {
        if (!auto.enabled) return selected
        val day = if (auto.dayStartHour <= auto.nightStartHour) hour in auto.dayStartHour until auto.nightStartHour
            else hour >= auto.dayStartHour || hour < auto.nightStartHour
        return ThemeRegistry.of(if (day) auto.dayTheme else auto.nightTheme).id
    }
}

// ------------------------------------------------------------------------------------------------
// Palette helpers
// ------------------------------------------------------------------------------------------------

object PaletteOps {
    fun alpha(argb: Long) = ((argb shr 24) and 0xFF).toInt()
    fun withAlpha(argb: Long, a: Int): Long = (a.coerceIn(0, 255).toLong() shl 24) or (argb and 0xFFFFFF)

    /** Relative luminance (WCAG). */
    fun luminance(argb: Long): Double {
        fun ch(v: Long): Double { val c = v / 255.0; return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4) }
        return 0.2126 * ch((argb shr 16) and 0xFF) + 0.7152 * ch((argb shr 8) and 0xFF) + 0.0722 * ch(argb and 0xFF)
    }

    fun contrast(a: Long, b: Long): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Final palette: optional custom accent, panel transparency, high contrast and opaque fallback. */
    fun resolve(t: ThemeSpec, accent: Long?, transparency: Float, prefs: ThemePrefs, translucent: Boolean): ThemePalette {
        var p = t.palette
        if (accent != null) p = p.copy(accent = accent, border = withAlpha(accent, if (p.isLight) 0x66 else 0x8C))
        val base = alpha(p.panel)
        val panelAlpha = if (!translucent) 0xF5 else (base * (1.3f - transparency.coerceIn(0f, 1f) * 0.9f)).toInt().coerceIn(0x22, 0xF2)
        p = p.copy(panel = withAlpha(p.panel, panelAlpha))
        if (prefs.highContrast) p = p.copy(
            panel = if (p.isLight) 0xFFFFFFFF else 0xFF000000, surface = if (p.isLight) 0xFFFFFFFF else 0xFF000000,
            text = if (p.isLight) 0xFF000000 else 0xFFFFFFFF, muted = if (p.isLight) 0xFF2A2A2A else 0xFFDADADA,
            border = if (p.isLight) 0xFF000000 else 0xFFFFFFFF)
        return p
    }
}

// ------------------------------------------------------------------------------------------------
// Export / import of a user's theme configuration (plain data, validated, nothing executable)
// ------------------------------------------------------------------------------------------------

data class ThemeConfig(val theme: String, val accent: Long?, val intensity: Float, val particles: Float, val transparency: Float, val speed: Float, val prefs: ThemePrefs)

object ThemeConfigCodec {
    const val FORMAT = "ciel-theme-v1"

    fun encode(c: ThemeConfig): String = json {
        "format" to FORMAT; "theme" to c.theme; opt("accent", c.accent?.let { "#%08X".format(it) })
        "intensity" to c.intensity; "particles" to c.particles; "transparency" to c.transparency; "speed" to c.speed
        "prefs" to prefsJson(c.prefs)
    }.toString()

    fun prefsJson(p: ThemePrefs) = json {
        "favourites" to p.favourites; "recents" to p.recents; "preset" to p.preset.name; "fps" to p.fpsCap; "quality" to p.quality.name
        "motion" to p.motion.name; "highContrast" to p.highContrast; "opaque" to p.opaquePanels; "ambient" to p.ambientMotion
        "particlesOn" to p.particlesOn; "avatar" to p.avatarStyle.name; opt("corner", p.corner?.name)
        "states" to json { p.stateIntensity.forEach { (k, v) -> k.name to v } }
        "batterySaver" to p.reduceOnBatterySaver; "heat" to p.reduceOnHeat
        "auto" to json { "on" to p.auto.enabled; "day" to p.auto.dayTheme; "night" to p.auto.nightTheme; "dayStart" to p.auto.dayStartHour; "nightStart" to p.auto.nightStartHour }
    }

    fun prefsFrom(o: dev.ciel.core.json.JsonValue?): ThemePrefs {
        if (o == null) return ThemePrefs()
        val d = ThemePrefs()
        fun <E : Enum<E>> en(v: String?, values: Array<E>, def: E) = values.firstOrNull { it.name == v } ?: def
        val ids = ThemeRegistry.all.map { it.id }.toSet()
        return ThemePrefs(
            favourites = o["favourites"]?.array.orEmpty().mapNotNull { it.string }.filter { it in ids }.distinct(),
            recents = o["recents"]?.array.orEmpty().mapNotNull { it.string }.filter { it in ids }.distinct().take(6),
            preset = en(o["preset"]?.string, PerformancePreset.values(), d.preset),
            fpsCap = (o["fps"]?.int ?: 0).let { if (it == 30 || it == 60) it else 0 },
            quality = en(o["quality"]?.string, AnimationQuality.values(), d.quality),
            motion = en(o["motion"]?.string, MotionPreference.values(), d.motion),
            highContrast = o["highContrast"]?.bool ?: false, opaquePanels = o["opaque"]?.bool ?: false,
            ambientMotion = o["ambient"]?.bool ?: true, particlesOn = o["particlesOn"]?.bool ?: true,
            avatarStyle = en(o["avatar"]?.string, AvatarStyle.values(), d.avatarStyle),
            corner = CornerStyle.values().firstOrNull { it.name == o["corner"]?.string },
            stateIntensity = SceneState.values().mapNotNull { s -> o["states"]?.get(s.name)?.number?.toFloat()?.coerceIn(0f, 1.5f)?.let { s to it } }.toMap(),
            reduceOnBatterySaver = o["batterySaver"]?.bool ?: true, reduceOnHeat = o["heat"]?.bool ?: true,
            auto = o["auto"]?.let { a -> AutoTheme(a["on"]?.bool ?: false, ThemeRegistry.of(a["day"]?.string).id, ThemeRegistry.of(a["night"]?.string).id,
                (a["dayStart"]?.int ?: 7).coerceIn(0, 23), (a["nightStart"]?.int ?: 19).coerceIn(0, 23)) } ?: AutoTheme(),
        )
    }

    sealed class ImportResult {
        data class Ok(val config: ThemeConfig) : ImportResult()
        data class Rejected(val reason: String) : ImportResult()
    }

    /** Validates an imported file: size limit, known format and theme, values clamped. */
    fun decode(text: String): ImportResult {
        if (text.length > 64_000) return ImportResult.Rejected("That file is too large to be a Ciel theme.")
        val o = Json.parseOrNull(text) ?: return ImportResult.Rejected("That isn't a Ciel theme file.")
        if (o["format"]?.string != FORMAT) return ImportResult.Rejected("That isn't a Ciel theme file.")
        val theme = ThemeRegistry.find(o["theme"]?.string) ?: return ImportResult.Rejected("It uses a theme this version of Ciel doesn't have.")
        val accent = o["accent"]?.string?.let { Regex("^#([0-9A-Fa-f]{8})$").find(it)?.groupValues?.get(1)?.toLong(16) }
        fun f(k: String, def: Float, lo: Float, hi: Float) = o[k]?.number?.toFloat()?.takeIf { !it.isNaN() }?.coerceIn(lo, hi) ?: def
        return ImportResult.Ok(ThemeConfig(theme.id, accent, f("intensity", 0.7f, 0f, 1f), f("particles", 0.5f, 0f, 1f), f("transparency", 0.5f, 0f, 1f),
            f("speed", 1f, 0.25f, 2f), prefsFrom(o["prefs"])))
    }
}
