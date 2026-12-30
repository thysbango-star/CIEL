package dev.ciel.app.design

import android.graphics.Color

/** Layouts: how the home screen is arranged. */
enum class CielDesign(val title: String, val tagline: String, val supportsLight: Boolean) {
    MODERN("Modern", "Clean and calm — greeting, suggestions and a simple ask bar", true),
    GREAT_SAGE("Great Sage", "Minimal — the crystal, one line of text, voice first", true),
    HYBRID("Hybrid", "Crystal + quick skills, recent tasks and conversation", true),
    CIEL("Ciel", "Immersive — large crystal with floating conversation", false),
    RAPHAEL("Raphael", "Structured — crystal with data panels and analysis log", false),
}

/**
 * The 20 themes. Each is defined once in the shared registry ([dev.ciel.core.theme.ThemeRegistry]):
 * palette, materials, motif, motion and the scene renderer's per-state animations.
 */
enum class ThemeStyle {
    CELESTIAL_GODDESS, CRYSTAL_SPIRIT, LUNAR_ELEGANCE, ANCIENT_ELVEN, HOLOGRAPHIC_INTELLIGENCE, CYBERPUNK, SYNTHETIC_PERFECTION,
    COSMIC_INTELLIGENCE, IMPERIAL_ROYALTY, GOTHIC_ARISTOCRAT, DIVINE_SERAPH, CELESTIAL_IMMORTAL, PURE_MINIMALISM, PASTEL_DREAM,
    GLASS_INTERFACE, MONOCHROME, ARCANE_LIBRARIAN, DIGITAL_PHANTOM, ABYSSAL_DREAM, CLOCKWORK_ORACLE;

    val spec: dev.ciel.core.theme.ThemeSpec get() = dev.ciel.core.theme.ThemeRegistry.of(name)
    val title: String get() = spec.title
    val tagline: String get() = spec.tagline
    val crystalHue: Float get() = spec.crystalHue
    val crystalSaturation: Float get() = spec.crystalSaturation

    companion object {
        /** Also accepts the eight original theme names from older versions. */
        fun fromId(id: String?): ThemeStyle = dev.ciel.core.theme.ThemeRegistry.of(id).id.let { key -> values().firstOrNull { it.name == key } ?: CRYSTAL_SPIRIT }
    }
}

enum class AnimationLevel(val label: String) { OFF("Off"), SUBTLE("Subtle"), FULL("Full") }

enum class ThemeMode(val label: String) { SYSTEM("System"), DARK("Dark"), LIGHT("Light") }

enum class FloatingSize(val label: String, val dp: Int) { SMALL("Small", 52), MEDIUM("Medium", 64), LARGE("Large", 80) }

/** Accent presets the user can pick in Appearance. null = the theme's own accent. */
enum class AccentColor(val label: String, val argb: Int) {
    CYAN("Cyan", 0xFF5CE1FF.toInt()),
    AZURE("Azure", 0xFF3D8BFF.toInt()),
    VIOLET("Violet", 0xFFA48CFF.toInt()),
    TEAL("Teal", 0xFF3EE6C1.toInt()),
    GOLD("Gold", 0xFFFFC85C.toInt()),
    ROSE("Rose", 0xFFFF7EA8.toInt()),
}

data class Appearance(
    val design: CielDesign = CielDesign.MODERN,
    val theme: ThemeStyle = ThemeStyle.CRYSTAL_SPIRIT,
    val accent: AccentColor? = null,
    val animation: AnimationLevel = AnimationLevel.FULL,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** 0..1 */
    val glow: Float = 0.7f,
    /** 0..1 */
    val particles: Float = 0.5f,
    /** 0..1 — how see-through panels are. */
    val transparency: Float = 0.5f,
    /** 0.25..2 — orbital ring speed multiplier. */
    val ringSpeed: Float = 1f,
    val floatingSize: FloatingSize = FloatingSize.MEDIUM,
    /** Favourites, recents, performance, accessibility, per-state intensity, auto theme. */
    val prefs: dev.ciel.core.theme.ThemePrefs = dev.ciel.core.theme.ThemePrefs(),
    /** Custom accent colour (ARGB) chosen with the colour picker; overrides [accent]. */
    val customAccent: Long? = null,
)

/** Colours as ARGB ints so both Compose and the View-based overlays can use them. */
data class DesignPalette(
    val background: Int,
    val background2: Int,
    val surface: Int,
    val panel: Int,
    val border: Int,
    val accent: Int,
    val accent2: Int,
    val text: Int,
    val muted: Int,
    val danger: Int = 0xFFE0304A.toInt(),
    val success: Int = 0xFF4FD99A.toInt(),
    val warning: Int = 0xFFFFB347.toInt(),
    val isLight: Boolean = false,
) {
    companion object {
        fun forTheme(t: ThemeStyle): DesignPalette = from(t.spec.palette)

        fun from(p: dev.ciel.core.theme.ThemePalette) = DesignPalette(p.background.toInt(), p.background2.toInt(), p.surface.toInt(), p.panel.toInt(),
            p.border.toInt(), p.accent.toInt(), p.accent2.toInt(), p.text.toInt(), p.muted.toInt(), p.danger.toInt(), p.success.toInt(), p.warning.toInt(), p.isLight)

        fun withAlpha(argb: Int, alpha: Int) = Color.argb(alpha.coerceIn(0, 255), Color.red(argb), Color.green(argb), Color.blue(argb))

        /** Palette for an appearance: theme colours, accent, panel transparency, high contrast and opaque fallback. */
        fun resolve(a: Appearance, @Suppress("UNUSED_PARAMETER") systemDark: Boolean = true): DesignPalette {
            val accent = a.customAccent ?: a.accent?.argb?.toLong()?.and(0xFFFFFFFFL)
            val translucent = !a.prefs.opaquePanels && a.prefs.preset != dev.ciel.core.theme.PerformancePreset.BATTERY_SAVER
            return from(dev.ciel.core.theme.PaletteOps.resolve(a.theme.spec, accent, a.transparency, a.prefs, translucent))
        }

        fun of(theme: ThemeStyle) = forTheme(theme)
    }
}
