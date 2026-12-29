# Ciel theme assets — specification and placeholders

Ciel ships **no finished character artwork**. Every theme's environment and state animations are drawn in code (`shared-ui/.../ThemeScene.kt`) from the theme's palette and motif, so all 20 themes work today with no image files.
Where the Visual Theme Bible asks for a character, each theme has an **avatar slot**. Until art is supplied the slot shows the crystal core, tinted for the theme. That is the labelled placeholder: the gallery says "Using the crystal core" and shows the art brief.

## Rules for art in these slots
- Original work only. No existing anime character, studio style, copyrighted costume, logo or another product's UI.
- PNG with transparency, at least 1024×1024, subject centred with ~10% margin; it's fitted to a circle about 1.5× the core's size.
- On the phone: Theme gallery → a theme → *Add artwork*. Stored privately at `files/avatars/<THEME_ID>.png`, never uploaded or synced.
- Avatar style *Static image* turns off float/spin for the art; Light/Rich keep gentle motion. State effects draw around the art either way.

## Layers drawn per theme (all procedural)
| Layer | What it is | Reduced-motion / battery fallback |
|---|---|---|
| Environment | Two-tone gradient plus the theme motif (stars, crystals, moon, leaves, grid, rain…) | Drawn once, still |
| Aura | Soft glow behind Ciel in the theme accent | Static glow |
| Idle detail | Small motif-specific motion near Ciel | Off |
| State effects | Activation, listening, processing, speaking, task progress, complete (✓), notification, error (⚠ + text), loading | Static symbol; colour is never the only cue |

## Per-theme art briefs
| # | Theme id | Title | Art brief (for your own original art) | Status |
|---|---|---|---|---|
| 1 | `CELESTIAL_GODDESS` | Celestial Goddess | Silver-white flowing hair, delicate star ornaments, constellation halo, pearl and pale-gold dress. | Placeholder: crystal core |
| 2 | `CRYSTAL_SPIRIT` | Crystal Spirit | Ice-blue crystal hair ornaments, translucent crystal shards orbiting, silver and white outfit. | Placeholder: crystal core |
| 3 | `LUNAR_ELEGANCE` | Lunar Elegance | Moonlit Ciel, crescent hair ornament, flowing navy and silver robes, serene expression. | Placeholder: crystal core |
| 4 | `ANCIENT_ELVEN` | Ancient Elven | Elven-inspired leaf and vine accessories, ivory and emerald outfit with warm gold details. | Placeholder: crystal core |
| 5 | `HOLOGRAPHIC_INTELLIGENCE` | Holographic Intelligence | Clean futuristic Ciel with restrained holographic accents, white and cyan. | Placeholder: crystal core |
| 6 | `CYBERPUNK` | Cyberpunk | Futuristic Ciel with luminous violet and cyan accents, minimal cybernetic detail. | Placeholder: crystal core |
| 7 | `SYNTHETIC_PERFECTION` | Synthetic Perfection | Refined android-inspired Ciel, porcelain white and brushed silver, subtle panel lines. | Placeholder: crystal core |
| 8 | `COSMIC_INTELLIGENCE` | Cosmic Intelligence | Cosmic Ciel framed by orbital rings, galaxy patterns on the outfit, antique gold accents. | Placeholder: crystal core |
| 9 | `IMPERIAL_ROYALTY` | Imperial Royalty | Regal Ciel with a refined crown hair ornament, ivory and royal-blue formal attire. | Placeholder: crystal core |
| 10 | `GOTHIC_ARISTOCRAT` | Gothic Aristocrat | Elegant gothic Ciel with lace-inspired details, black and deep wine, restrained rose motifs. | Placeholder: crystal core |
| 11 | `DIVINE_SERAPH` | Divine Seraph | Angelic Ciel with elegant feather motifs and soft luminous wings, warm white and pale gold. | Placeholder: crystal core |
| 12 | `CELESTIAL_IMMORTAL` | Celestial Immortal | Eastern-fantasy-inspired Ciel in flowing layered jade and ivory robes, jade accessories. | Placeholder: crystal core |
| 13 | `PURE_MINIMALISM` | Pure Minimalism | Simple, clean Ciel portrait with minimal decoration, soft neutral lighting. | Placeholder: crystal core |
| 14 | `PASTEL_DREAM` | Pastel Dream | Gentle Ciel with soft pastel accessories, lavender and blush tones. | Placeholder: crystal core |
| 15 | `GLASS_INTERFACE` | Glass Interface | Ciel in a clean contemporary style, neutral whites with an ice-blue accent. | Placeholder: crystal core |
| 16 | `MONOCHROME` | Monochrome | High-contrast monochrome Ciel with a crisp silhouette. | Placeholder: crystal core |
| 17 | `ARCANE_LIBRARIAN` | Arcane Librarian | Scholarly Ciel with bookish accessories and subtle magical runes, walnut and parchment tones. | Placeholder: crystal core |
| 18 | `DIGITAL_PHANTOM` | Digital Phantom | Digital Ciel with pixel-fragment accents around a stable, recognisable face. | Placeholder: crystal core |
| 19 | `ABYSSAL_DREAM` | Abyssal Dream | Underwater-spirit-inspired Ciel with flowing fabric and bioluminescent accents. | Placeholder: crystal core |
| 20 | `CLOCKWORK_ORACLE` | Clockwork Oracle | Mechanical-fantasy Ciel with small gear and clockwork details, brass and teal. | Placeholder: crystal core |

## Performance
Presets: Battery Saver (no ambient motion, 30 fps, solid panels), Balanced, High Quality, Custom (fps 30/60/system, quality, ambient, particles). Effects also step down automatically on battery saver, when the phone is warm (thermal ≥ moderate), and when system animations are off — each can be turned off in Theme settings, and the reason is shown on screen.

## Export / import
`ciel-theme-v1` JSON: theme id, accent, sliders and preferences. Import rejects unknown formats, unknown theme ids and files over 64 KB, and clamps every value. Avatar art is never included.
