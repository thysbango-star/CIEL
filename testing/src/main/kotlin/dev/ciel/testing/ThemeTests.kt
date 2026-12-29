package dev.ciel.testing

import dev.ciel.core.theme.AnimationQuality
import dev.ciel.core.theme.AutoTheme
import dev.ciel.core.theme.AvatarStyle
import dev.ciel.core.theme.DeviceConditions
import dev.ciel.core.theme.MotionPreference
import dev.ciel.core.theme.PaletteOps
import dev.ciel.core.theme.PerformancePreset
import dev.ciel.core.theme.PerformanceResolver
import dev.ciel.core.theme.SceneState
import dev.ciel.core.theme.ThemeConfig
import dev.ciel.core.theme.ThemeConfigCodec
import dev.ciel.core.theme.ThemePrefs
import dev.ciel.core.theme.ThemeRegistry

fun themeTests() = T.suite("themes") {
    T.test("registry: 20 distinct themes, unique ids, motifs and numbers 1–20") {
        val all = ThemeRegistry.all
        eq(20, all.size)
        eq(20, all.map { it.id }.toSet().size, "ids")
        eq(20, all.map { it.motif }.toSet().size, "motifs")
        eq((1..20).toList(), all.map { it.number })
        check(all.all { it.avatarBrief.isNotBlank() && it.tags.isNotEmpty() }) { "every theme has an avatar brief and tags" }
        eq(1, all.count { it.lowMotion }, "one lowest-motion preset")
    }

    T.test("palettes: readable text, muted text and accents in every theme") {
        for (t in ThemeRegistry.all) {
            val p = t.palette
            check(PaletteOps.contrast(p.text, p.background) >= 7.0) { "${t.id} text contrast" }
            check(PaletteOps.contrast(p.muted, p.background) >= 4.5) { "${t.id} muted contrast ${PaletteOps.contrast(p.muted, p.background)}" }
            check(PaletteOps.contrast(p.accent, p.background) >= 3.0 && PaletteOps.contrast(p.accent, p.background2) >= 3.0) { "${t.id} accent contrast" }
            check(p.isLight == (PaletteOps.luminance(p.background) > 0.5)) { "${t.id} light flag" }
        }
    }

    T.test("registry: the eight original theme names map to new themes; unknown falls back; search and tags") {
        eq("CRYSTAL_SPIRIT", ThemeRegistry.of("AZURE_CALM").id)
        eq("LUNAR_ELEGANCE", ThemeRegistry.of("TWILIGHT_SAGE").id)
        eq("CRYSTAL_SPIRIT", ThemeRegistry.of("NOPE").id)
        eq(null, ThemeRegistry.find("NOPE"))
        check(ThemeRegistry.search("moon").any { it.id == "LUNAR_ELEGANCE" })
        check(ThemeRegistry.search("", tag = "light").all { it.palette.isLight })
        check("light" in ThemeRegistry.allTags)
    }

    T.test("performance: presets, reduced motion, battery saver and heat only lower effects") {
        val t = ThemeRegistry.of("CRYSTAL_SPIRIT")
        val high = PerformanceResolver.resolve(t, ThemePrefs(preset = PerformancePreset.HIGH_QUALITY), 1f, 1f, 1f, DeviceConditions())
        check(high.animate && high.ambient && high.fps == 0 && high.quality == AnimationQuality.HIGH && high.translucent)
        val saver = PerformanceResolver.resolve(t, ThemePrefs(preset = PerformancePreset.BATTERY_SAVER), 1f, 1f, 1f, DeviceConditions())
        check(!saver.ambient && saver.fps == 30 && !saver.translucent && saver.avatar == AvatarStyle.STATIC && saver.particleScale < high.particleScale)
        val reduced = PerformanceResolver.resolve(t, ThemePrefs(preset = PerformancePreset.HIGH_QUALITY), 1f, 1f, 1f, DeviceConditions(systemReducedMotion = true))
        check(!reduced.animate && !reduced.ambient && reduced.particleScale == 0f && "Reduced motion" in reduced.reasons)
        val forced = PerformanceResolver.resolve(t, ThemePrefs(motion = MotionPreference.FULL), 1f, 1f, 1f, DeviceConditions(systemReducedMotion = true))
        check(forced.animate) { "in-app override wins" }
        val battery = PerformanceResolver.resolve(t, ThemePrefs(preset = PerformancePreset.HIGH_QUALITY), 1f, 1f, 1f, DeviceConditions(batterySaver = true))
        check(battery.fps == 30 && !battery.ambient && battery.quality == AnimationQuality.LOW)
        val ignored = PerformanceResolver.resolve(t, ThemePrefs(preset = PerformancePreset.HIGH_QUALITY, reduceOnBatterySaver = false), 1f, 1f, 1f, DeviceConditions(batterySaver = true))
        check(ignored.fps == 0) { "user said not to reduce" }
        val hot = PerformanceResolver.resolve(t, ThemePrefs(), 1f, 1f, 1f, DeviceConditions(hot = true))
        check(!hot.translucent && "Device is warm" in hot.reasons)
        val noBlur = PerformanceResolver.resolve(t, ThemePrefs(), 1f, 1f, 1f, DeviceConditions(supportsBlur = false))
        check(!noBlur.translucent)
        val minimal = PerformanceResolver.resolve(ThemeRegistry.of("PURE_MINIMALISM"), ThemePrefs(preset = PerformancePreset.HIGH_QUALITY), 1f, 1f, 1f, DeviceConditions())
        check(!minimal.ambient && minimal.particleScale <= 0.1f) { "minimalism stays lowest-motion" }
        val custom = ThemePrefs(preset = PerformancePreset.CUSTOM, fpsCap = 60, quality = AnimationQuality.LOW, stateIntensity = mapOf(SceneState.SPEAKING to 0.5f))
        val c = PerformanceResolver.resolve(t, custom, 1f, 0.8f, 1f, DeviceConditions())
        check(c.fps == 60 && c.quality == AnimationQuality.LOW)
        eq(0.4f, c.stateIntensity(custom, SceneState.SPEAKING))
    }

    T.test("auto theme: never switches unless opted in; day and night windows, wrapping midnight") {
        eq("GOTHIC_ARISTOCRAT", PerformanceResolver.activeTheme("GOTHIC_ARISTOCRAT", AutoTheme(enabled = false), 12))
        val a = AutoTheme(true, "DIVINE_SERAPH", "LUNAR_ELEGANCE", 7, 19)
        eq("DIVINE_SERAPH", PerformanceResolver.activeTheme("X", a, 12))
        eq("LUNAR_ELEGANCE", PerformanceResolver.activeTheme("X", a, 22))
        eq("LUNAR_ELEGANCE", PerformanceResolver.activeTheme("X", a, 3))
    }

    T.test("palette: custom accent, opaque fallback and high contrast") {
        val t = ThemeRegistry.of("GLASS_INTERFACE")
        val glass = PaletteOps.resolve(t, null, 1f, ThemePrefs(), translucent = true)
        check(PaletteOps.alpha(glass.panel) < 0x60)
        eq(0xF5, PaletteOps.alpha(PaletteOps.resolve(t, null, 1f, ThemePrefs(), translucent = false).panel))
        eq(0xFFFF7EA8, PaletteOps.resolve(t, 0xFFFF7EA8, 0.5f, ThemePrefs(), true).accent)
        val hc = PaletteOps.resolve(ThemeRegistry.of("PASTEL_DREAM"), null, 0.5f, ThemePrefs(highContrast = true), true)
        eq(0xFF000000, hc.text); eq(0xFFFFFFFF, hc.panel)
    }

    T.test("export/import: round trip; bad files rejected; values clamped; unknown themes refused") {
        val prefs = ThemePrefs(favourites = listOf("CYBERPUNK", "BOGUS"), preset = PerformancePreset.CUSTOM, fpsCap = 60, highContrast = true,
            stateIntensity = mapOf(SceneState.LISTENING to 1.2f), auto = AutoTheme(true, "DIVINE_SERAPH", "LUNAR_ELEGANCE", 6, 20))
        val cfg = ThemeConfig("CYBERPUNK", 0xFFFF7EA8, 0.6f, 0.3f, 0.4f, 1.5f, prefs)
        val back = (ThemeConfigCodec.decode(ThemeConfigCodec.encode(cfg)) as ThemeConfigCodec.ImportResult.Ok).config
        eq(cfg.copy(prefs = prefs.copy(favourites = listOf("CYBERPUNK"))), back)
        check(ThemeConfigCodec.decode("not json") is ThemeConfigCodec.ImportResult.Rejected)
        check(ThemeConfigCodec.decode("{\"format\":\"ciel-theme-v1\",\"theme\":\"UNKNOWN\"}") is ThemeConfigCodec.ImportResult.Rejected)
        check(ThemeConfigCodec.decode("x".repeat(70_000)) is ThemeConfigCodec.ImportResult.Rejected)
        val clamped = (ThemeConfigCodec.decode("{\"format\":\"ciel-theme-v1\",\"theme\":\"MONOCHROME\",\"speed\":99,\"particles\":-3,\"prefs\":{\"fps\":144}}") as ThemeConfigCodec.ImportResult.Ok).config
        eq(2f, clamped.speed); eq(0f, clamped.particles); eq(0, clamped.prefs.fpsCap)
    }
}
