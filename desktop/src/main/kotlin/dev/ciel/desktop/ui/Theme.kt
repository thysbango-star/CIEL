package dev.ciel.desktop.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.res.useResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.ciel.engine.CielState
import dev.ciel.ui.scene.drawAvatarFx
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The 20 themes from the shared registry (same as on the phone). */
enum class CielTheme {
    CELESTIAL_GODDESS, CRYSTAL_SPIRIT, LUNAR_ELEGANCE, ANCIENT_ELVEN, HOLOGRAPHIC_INTELLIGENCE, CYBERPUNK, SYNTHETIC_PERFECTION,
    COSMIC_INTELLIGENCE, IMPERIAL_ROYALTY, GOTHIC_ARISTOCRAT, DIVINE_SERAPH, CELESTIAL_IMMORTAL, PURE_MINIMALISM, PASTEL_DREAM,
    GLASS_INTERFACE, MONOCHROME, ARCANE_LIBRARIAN, DIGITAL_PHANTOM, ABYSSAL_DREAM, CLOCKWORK_ORACLE;

    val spec: dev.ciel.core.theme.ThemeSpec get() = dev.ciel.core.theme.ThemeRegistry.of(name)
    val title get() = spec.title
    val tagline get() = spec.tagline
    private val pal get() = spec.palette
    val bg get() = pal.background
    val bg2 get() = pal.background2
    val surface get() = pal.surface
    val panel get() = pal.panel
    val border get() = pal.border
    val accent get() = pal.accent
    val accent2 get() = pal.accent2
    val text get() = pal.text
    val muted get() = pal.muted
    val light get() = pal.isLight

    companion object { fun of(name: String) = dev.ciel.core.theme.ThemeRegistry.of(name).id.let { id -> values().firstOrNull { it.name == id } ?: CRYSTAL_SPIRIT } }
}

val LocalCielTheme = staticCompositionLocalOf { CielTheme.CRYSTAL_SPIRIT }

object C {
    val t: CielTheme @Composable get() = LocalCielTheme.current
    val bg @Composable get() = Color(t.bg)
    val panel @Composable get() = Color(t.panel)
    val border @Composable get() = Color(t.border)
    val accent @Composable get() = Color(t.accent)
    val accent2 @Composable get() = Color(t.accent2)
    val text @Composable get() = Color(t.text)
    val muted @Composable get() = Color(t.muted)
    val green = Color(0xFF4FD99A)
    val amber = Color(0xFFFFB347)
    val danger = Color(0xFFE0304A)
}

@Composable
fun CielDesktopTheme(theme: CielTheme, content: @Composable () -> Unit) {
    val scheme = if (theme.light) lightColorScheme(primary = Color(theme.accent), onPrimary = Color.White, background = Color(theme.bg), surface = Color(theme.surface),
        onSurface = Color(theme.text), onBackground = Color(theme.text), surfaceVariant = Color(theme.surface), onSurfaceVariant = Color(theme.muted), outline = Color(theme.border))
    else darkColorScheme(primary = Color(theme.accent), onPrimary = Color(theme.bg), background = Color(theme.bg), surface = Color(theme.surface),
        onSurface = Color(theme.text), onBackground = Color(theme.text), surfaceVariant = Color(theme.surface), onSurfaceVariant = Color(theme.muted), outline = Color(theme.border))
    CompositionLocalProvider(LocalCielTheme provides theme) { MaterialTheme(colorScheme = scheme, content = content) }
}

/** The theme's world behind the interface (shared renderer; ambient motion at 30 fps, still when reduced motion is on). */
@Composable
fun Backdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = C.t
    val still = LocalReducedMotion.current
    val time = dev.ciel.ui.scene.rememberSceneTime(!still, 30, t.spec.motionSpeed)
    val input = dev.ciel.ui.scene.SceneInput(t.spec, t.spec.palette, dev.ciel.core.theme.SceneState.IDLE, 10f, time, if (still) 0f else t.spec.density * 2f, 0.8f)
    Box(modifier) {
        dev.ciel.ui.scene.ThemeBackdrop(input, Modifier.matchParentSize())
        content()
    }
}

/** True when the user chose reduced motion in Settings. */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** Translucent panel used throughout (Ciel's "system window"). */
@Composable
fun Panel(modifier: Modifier = Modifier, title: String? = null, accent: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(modifier.fillMaxWidth().background(C.panel, shape).border(1.dp, accent ?: C.border, shape).padding(16.dp)) {
        if (title != null) Text(title, color = C.accent, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
        content()
    }
}

private var coreImage: ImageBitmap? = null
private fun core(): ImageBitmap? = coreImage ?: runCatching { useResource("ciel_core.webp") { loadImageBitmap(it) } }.getOrNull()?.also { coreImage = it }

/** Ciel's crystal with orbital rings; motion loops seamlessly (see MotionClock). */
@Composable
fun Crystal(state: CielState, modifier: Modifier = Modifier, animate: Boolean = true) {
    val accent = C.accent
    val clock = remember { MotionClock() }
    var frame by remember { mutableLongStateOf(0L) }
    val ringTarget by rememberUpdatedState(0.04 * when (state) {
        CielState.PROCESSING, CielState.ANALYSING -> 3.5; CielState.RESEARCHING, CielState.EXECUTING -> 2.5; CielState.LISTENING -> 1.6; else -> 1.0
    })
    val pulseTarget by rememberUpdatedState(if (state == CielState.SPEAKING) 1.4 else if (state == CielState.PROCESSING) 0.8 else 0.19)
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        var last = 0L
        while (true) withFrameNanos { now -> if (last != 0L) clock.advance((now - last) / 1e9, ringTarget, pulseTarget); last = now; frame = now }
    }
    val img = remember { core() }
    val theme = C.t
    val stateStart = remember(state) { System.nanoTime() }
    Canvas(modifier) {
        frame
        val c = center; val r = size.minDimension / 2f
        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.3f), Color.Transparent), c, r), r, c)
        val age = (System.nanoTime() - stateStart) / 1e9f
        drawAvatarFx(dev.ciel.ui.scene.SceneInput(theme.spec, theme.spec.palette, sceneOf(state, age), age, clock.time.toFloat(), theme.spec.density * 2f, 0.9f), c, r * 0.62f)
        val rings = listOf(Triple(-18f, 0.96f, 0.30f), Triple(14f, 0.84f, 0.24f), Triple(62f, 0.74f, 0.20f))
        rings.forEachIndexed { i, (tilt, rx, ry) ->
            val w = r * rx; val h = r * ry
            rotate(tilt + MotionClock.wave(clock.drift * (i + 2) + i / 3.0) * 6f, c) {
                drawOval(accent.copy(alpha = 0.55f), Offset(c.x - w, c.y - h), Size(w * 2, h * 2), style = Stroke(1.2.dp.toPx()))
                val ang = (MotionClock.degrees(clock.ring, 3 + i) * (if (i % 2 == 0) 1 else -1)) * (PI.toFloat() / 180f)
                drawCircle(Color.White.copy(alpha = 0.9f), 2.6f * density, Offset(c.x + w * cos(ang), c.y + h * sin(ang)))
            }
        }
        val pulse = 1f + 0.02f * MotionClock.wave(clock.pulse)
        val s = (r * 0.95f * pulse).toInt().coerceAtLeast(1)
        if (img != null) withTransform({ rotate(MotionClock.degrees(clock.drift), c); translate(0f, r * 0.025f * sin((clock.time / 7.0 * MotionClock.TAU).toFloat())) }) {
            drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset((c.x - s / 2f).toInt(), (c.y - s / 2f).toInt()), IntSize(s, s))
        } else drawCircle(Brush.radialGradient(listOf(Color.White, accent, Color.Transparent), c, r * 0.5f), r * 0.5f, c)
    }
}

fun stateLabel(s: CielState) = when (s) {
    CielState.IDLE -> "Standing by"; CielState.LISTENING -> "Listening"; CielState.PROCESSING -> "Thinking"; CielState.ANALYSING -> "Analysing"
    CielState.RESEARCHING -> "Researching"; CielState.SPEAKING -> "Speaking"; CielState.EXECUTING -> "Working"; CielState.COMPLETED -> "Complete"
    CielState.WARNING -> "Notice"; CielState.ERROR -> "Error"
}


fun sceneOf(s: CielState, age: Float): dev.ciel.core.theme.SceneState = when (s) {
    CielState.IDLE -> dev.ciel.core.theme.SceneState.IDLE
    CielState.LISTENING -> if (age < 0.7f) dev.ciel.core.theme.SceneState.ACTIVATION else dev.ciel.core.theme.SceneState.LISTENING
    CielState.PROCESSING, CielState.ANALYSING, CielState.RESEARCHING, CielState.EXECUTING -> dev.ciel.core.theme.SceneState.PROCESSING
    CielState.SPEAKING -> dev.ciel.core.theme.SceneState.SPEAKING
    CielState.COMPLETED -> dev.ciel.core.theme.SceneState.COMPLETE
    CielState.WARNING, CielState.ERROR -> dev.ciel.core.theme.SceneState.ERROR
}
