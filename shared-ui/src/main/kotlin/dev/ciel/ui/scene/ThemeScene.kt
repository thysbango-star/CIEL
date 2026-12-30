package dev.ciel.ui.scene

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import dev.ciel.core.theme.Motif
import dev.ciel.core.theme.SceneState
import dev.ciel.core.theme.ThemePalette
import dev.ciel.core.theme.ThemeSpec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The theme scene renderer shared by the phone and Windows apps. Each theme's world is drawn in
 * code: an environment layer behind the interface, and an effects layer around Ciel's avatar that
 * animates the semantic states (idle, activation, listening, processing, speaking, task, complete,
 * notification, error, loading). All motion is a continuous function of time, so loops never jump;
 * one-time effects (complete, error, notification) play once and settle into a static state.
 * Nothing here uses the microphone or any sensor: speaking uses the amplitude the app already has,
 * or a gentle timed pulse.
 */
class SceneInput(
    val theme: ThemeSpec,
    val palette: ThemePalette,
    val state: SceneState,
    /** Seconds since [state] began. */
    val stateAge: Float,
    /** Seconds of ambient time (frozen when ambient motion is off). */
    val time: Float,
    /** 0..2 decoration density after performance settings. */
    val particles: Float,
    /** 0..1.5 effect strength. */
    val intensity: Float,
    /** 0..1 speech amplitude when known. */
    val amplitude: Float? = null,
    /** 0..1 task progress when known. */
    val progress: Float? = null,
)

private val TAU = (PI * 2).toFloat()
private fun c(argb: Long) = Color(argb.toInt())
private fun h(i: Int, salt: Int = 0): Float { var x = i * 374761393 + salt * 668265263; x = (x xor (x ushr 13)) * 1274126177; return ((x xor (x ushr 16)) and 0xFFFF) / 65535f }
private fun wave(t: Float, period: Float, phase: Float = 0f) = sin((t / period + phase) * TAU)
private fun ease(x: Float) = (1 - cos(x.coerceIn(0f, 1f) * PI.toFloat())) / 2

// ------------------------------------------------------------------------------------------------
// Composables
// ------------------------------------------------------------------------------------------------

/** Runs a frame clock limited to [fps] (0 = display rate); stops entirely when [animate] is false. */
@Composable
fun rememberSceneTime(animate: Boolean, fps: Int, speed: Float): Float {
    var t by remember { mutableFloatStateOf(0f) }
    val sp by rememberUpdatedState(speed)
    LaunchedEffect(animate, fps) {
        if (!animate) return@LaunchedEffect
        // Low frame rates sleep between frames instead of waking on every display refresh.
        if (fps in 1..30) {
            var prev = System.nanoTime()
            while (true) {
                kotlinx.coroutines.delay(1000L / fps)
                val now = System.nanoTime(); t += (now - prev) / 1e9f * sp; prev = now
            }
        }
        var last = 0L; var acc = 0L
        val frame = if (fps > 0) 1_000_000_000L / fps else 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) {
                acc += now - last
                if (acc >= frame) { t += acc / 1e9f * sp; acc = 0 }
            }
            last = now
        }
    }
    return t
}

/** Tracks how long the current state has lasted (for one-time effects). */
@Composable
fun rememberStateAge(state: SceneState, time: Float, animate: Boolean): Float {
    val startAt = remember(state) { System.nanoTime() }
    // Reading [time] ties this to the frame clock. Without animation, one-time effects show their settled state at once.
    return if (!animate || time < 0f) 10f else (System.nanoTime() - startAt) / 1e9f
}

/** Full-screen environment for a theme. */
@Composable
fun ThemeBackdrop(input: SceneInput, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawBackdrop(input) }
}

/** State effects around Ciel's avatar (drawn behind and around the avatar image). */
@Composable
fun ThemeAvatarFx(input: SceneInput, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawAvatarFx(input, center, size.minDimension / 2f) }
}

// ------------------------------------------------------------------------------------------------
// Environment layer
// ------------------------------------------------------------------------------------------------

fun DrawScope.drawBackdrop(i: SceneInput) {
    val p = i.palette
    val w = size.width; val hgt = size.height; val t = i.time
    drawRect(Brush.verticalGradient(listOf(c(p.background), c(p.background2))))
    val acc = c(p.accent); val acc2 = c(p.accent2)
    val light = p.isLight
    val soft = if (light) 0.16f else 0.22f
    val n = (i.particles * 40).toInt().coerceIn(0, 90)
    when (i.theme.motif) {
        Motif.CONSTELLATION -> {
            for (k in 0 until n * 2) drawCircle(Color.White.copy(alpha = 0.25f + 0.5f * h(k) * (0.7f + 0.3f * wave(t, 4f + h(k, 3) * 5, h(k, 9)))), 0.6f + h(k, 1) * 1.4f, Offset(h(k, 2) * w, h(k, 4) * hgt))
            drawCircle(Brush.radialGradient(listOf(acc2.copy(alpha = 0.10f), Color.Transparent), Offset(w * 0.75f, hgt * 0.2f), w * 0.6f), w * 0.6f, Offset(w * 0.75f, hgt * 0.2f))
            val pts = (0 until 6).map { k -> Offset(w * (0.1f + 0.15f * k), hgt * (0.12f + 0.08f * h(k, 7))) }
            for (k in 0 until pts.size - 1) drawLine(acc.copy(alpha = 0.18f), pts[k], pts[k + 1], 1f)
        }
        Motif.CRYSTALS -> {
            for (k in 0 until maxOf(4, n / 3)) {
                val x = h(k) * w; val y = (h(k, 1) * hgt + t * 6 * (0.3f + h(k, 2))) % (hgt + 40) - 20
                drawDiamond(Offset(x + 10 * wave(t, 9f, h(k, 3)), y), 6f + h(k, 4) * 14f, acc.copy(alpha = 0.10f + 0.12f * h(k, 5)), h(k, 6) * 40f)
            }
            for (k in 0 until 3) drawRect(Brush.verticalGradient(listOf(acc2.copy(alpha = 0.08f), Color.Transparent)), Offset(w * (0.2f + 0.3f * k), 0f), Size(w * 0.06f, hgt * 0.7f))
        }
        Motif.MOON -> {
            for (k in 0 until n) drawCircle(Color.White.copy(alpha = 0.2f + 0.4f * h(k)), 0.5f + h(k, 1), Offset(h(k, 2) * w, h(k, 3) * hgt * 0.6f))
            val mc = Offset(w * 0.8f, hgt * 0.14f); val mr = min(w, hgt) * 0.07f
            drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.25f), Color.Transparent), mc, mr * 4), mr * 4, mc)
            drawCrescent(mc, mr, acc.copy(alpha = 0.85f), c(p.background), 0.35f)
            for (k in 0 until 3) { val cy = hgt * (0.18f + 0.05f * k); val cx = (w * h(k, 8) + t * 8 * (k + 1)) % (w * 1.4f) - w * 0.2f
                drawOval(Color.White.copy(alpha = 0.05f), Offset(cx, cy), Size(w * 0.35f, hgt * 0.03f)) }
        }
        Motif.LEAVES -> {
            for (k in 0 until maxOf(6, n / 2)) {
                val y = (h(k) * hgt + t * 10 * (0.4f + h(k, 1))) % (hgt + 30) - 15; val x = h(k, 2) * w + 20 * wave(t, 6f + h(k, 3) * 4, h(k, 4))
                drawLeaf(Offset(x, y), 7f + h(k, 5) * 8f, acc.copy(alpha = 0.18f + 0.2f * h(k, 6)), h(k, 7) * 360f + t * 20)
            }
            for (k in 0 until 5) drawCircle(acc2.copy(alpha = 0.25f * (0.5f + 0.5f * wave(t, 5f, h(k)))), 2.5f, Offset(w * h(k, 11), hgt * (0.3f + 0.5f * h(k, 12))))
        }
        Motif.HOLOGRID -> {
            val step = min(w, hgt) / 12f
            var x = 0f; while (x < w) { drawLine(acc.copy(alpha = 0.07f), Offset(x, 0f), Offset(x, hgt), 1f); x += step }
            var y = 0f; while (y < hgt) { drawLine(acc.copy(alpha = 0.07f), Offset(0f, y), Offset(w, y), 1f); y += step }
            val sy = (t * 30 % (hgt + 60)) - 30
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, acc.copy(alpha = 0.10f), Color.Transparent), sy - 30, sy + 30), Offset(0f, sy - 30), Size(w, 60f))
        }
        Motif.NEON_RAIN -> {
            for (k in 0 until 7) { val bw = w * (0.08f + 0.06f * h(k)); val bh = hgt * (0.2f + 0.3f * h(k, 1)); val bx = w * (k / 7f)
                drawRect(Color.Black.copy(alpha = 0.35f), Offset(bx, hgt - bh), Size(bw, bh))
                val flick = if (h((t * 2).toInt() + k, 3) > 0.92f) 0.25f else 0.7f
                drawRect((if (k % 2 == 0) acc else acc2).copy(alpha = 0.35f * flick), Offset(bx + bw * 0.2f, hgt - bh + 12), Size(bw * 0.6f, 4f)) }
            for (k in 0 until n * 2) { val x = h(k) * w; val y = (h(k, 1) * hgt + t * 180 * (0.6f + h(k, 2))) % hgt
                drawLine(acc2.copy(alpha = 0.18f), Offset(x, y), Offset(x - 2, y + 14), 1f) }
        }
        Motif.RINGS -> {
            val cc = Offset(w * 0.5f, hgt * 0.35f)
            for (k in 1..3) drawCircle(acc.copy(alpha = 0.06f), min(w, hgt) * 0.2f * k, cc, style = Stroke(1f))
            drawLine(acc.copy(alpha = 0.10f), Offset(0f, hgt * 0.72f), Offset(w, hgt * 0.72f), 1f)
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.25f), Color.Transparent)), Offset((t * 20) % (w * 1.5f) - w * 0.25f, 0f), Size(w * 0.25f, hgt))
        }
        Motif.ORBITS -> {
            for (k in 0 until n * 2) drawCircle(Color.White.copy(alpha = 0.15f + 0.5f * h(k)), 0.5f + h(k, 1) * 1.2f, Offset(h(k, 2) * w, h(k, 3) * hgt))
            for (k in 0 until 3) { val cc = Offset(w * (0.2f + 0.3f * k), hgt * (0.2f + 0.25f * h(k, 5))); val r = min(w, hgt) * (0.25f + 0.1f * h(k, 6))
                drawCircle(Brush.radialGradient(listOf((if (k == 1) acc2 else acc).copy(alpha = 0.08f), Color.Transparent), cc, r), r, cc) }
            drawOval(acc2.copy(alpha = 0.10f), Offset(w * 0.05f, hgt * 0.25f), Size(w * 0.9f, hgt * 0.2f), style = Stroke(1f))
        }
        Motif.CREST -> {
            for (k in 0 until 5) { val x = w * (0.1f + 0.2f * k); drawRect(Brush.verticalGradient(listOf(acc2.copy(alpha = 0.10f), Color.Transparent)), Offset(x, 0f), Size(w * 0.05f, hgt)) }
            drawLine(acc2.copy(alpha = 0.35f), Offset(w * 0.1f, hgt * 0.06f), Offset(w * 0.9f, hgt * 0.06f), 1.2f)
            drawLine(acc2.copy(alpha = 0.35f), Offset(w * 0.1f, hgt * 0.94f), Offset(w * 0.9f, hgt * 0.94f), 1.2f)
            val gx = (t * 25) % (w * 1.6f) - w * 0.3f
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.18f), Color.Transparent), gx, gx + w * 0.2f), Offset(gx, 0f), Size(w * 0.2f, hgt))
        }
        Motif.CANDLES -> {
            for (k in 0 until 4) { val x = w * (0.12f + 0.25f * k); val y = hgt * 0.85f
                val f = 1f + 0.08f * wave(t, 0.9f + h(k) * 0.6f, h(k, 2)) * i.intensity
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFC870).copy(alpha = 0.18f * f), Color.Transparent), Offset(x, y - 20), 70f * f), 70f * f, Offset(x, y - 20))
                drawRect(Color(0xFFE9E0D0).copy(alpha = 0.25f), Offset(x - 3, y - 12), Size(6f, 30f))
                drawOval(Color(0xFFFFD58A).copy(alpha = 0.7f), Offset(x - 3, y - 24 * f), Size(6f, 12f * f)) }
            for (k in 0 until maxOf(2, n / 8)) { val y = (h(k) * hgt + t * 7) % hgt; drawLeaf(Offset(h(k, 1) * w + 15 * wave(t, 7f, h(k, 2)), y), 6f, acc.copy(alpha = 0.3f), t * 15 + k * 50) }
        }
        Motif.FEATHERS -> {
            for (k in 0 until 6) drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent)), Offset(w * (0.05f + 0.16f * k), 0f), Size(w * 0.06f, hgt * 0.8f))
            for (k in 0 until maxOf(4, n / 3)) { val y = (h(k) * hgt - t * 8 * (0.3f + h(k, 1))).mod(hgt); drawFeather(Offset(h(k, 2) * w + 12 * wave(t, 8f, h(k, 3)), y), 9f + h(k, 4) * 6f, acc.copy(alpha = 0.18f), 20f * wave(t, 6f, h(k, 5))) }
        }
        Motif.LOTUS -> {
            for (k in 0 until 3) { val y = hgt * (0.55f + 0.12f * k); val x = (t * 6 * (k + 1) + w * h(k)) % (w * 1.5f) - w * 0.3f
                drawOval(Color.White.copy(alpha = 0.35f), Offset(x, y), Size(w * 0.6f, hgt * 0.06f)) }
            val path = Path().apply { moveTo(0f, hgt * 0.7f); lineTo(w * 0.25f, hgt * 0.45f); lineTo(w * 0.45f, hgt * 0.62f); lineTo(w * 0.7f, hgt * 0.4f); lineTo(w, hgt * 0.6f); lineTo(w, hgt); lineTo(0f, hgt); close() }
            drawPath(path, acc.copy(alpha = 0.08f))
            drawLotus(Offset(w * 0.85f, hgt * 0.88f), 22f, acc2.copy(alpha = 0.5f), 0.5f + 0.5f * wave(t, 12f))
        }
        Motif.MINIMAL -> drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.05f), Color.Transparent), Offset(w / 2, hgt * 0.3f), w * 0.7f), w * 0.7f, Offset(w / 2, hgt * 0.3f))
        Motif.PASTEL_CLOUDS -> {
            for (k in 0 until 6) { val y = hgt * (0.1f + 0.15f * k); val x = (w * h(k) + t * 5 * (0.5f + h(k, 1))) % (w * 1.4f) - w * 0.2f
                drawCloud(Offset(x, y), w * (0.12f + 0.08f * h(k, 2)), Color.White.copy(alpha = 0.55f)) }
            for (k in 0 until maxOf(3, n / 4)) drawSparkle(Offset(h(k, 3) * w, h(k, 4) * hgt), 5f + 4f * h(k, 5), acc2.copy(alpha = 0.35f * (0.5f + 0.5f * wave(t, 3f + h(k, 6) * 3, h(k, 7)))))
        }
        Motif.GLASS -> {
            for (k in 0 until 4) { val cc = Offset(w * h(k), hgt * h(k, 1)); val r = min(w, hgt) * (0.3f + 0.2f * h(k, 2))
                drawCircle(Brush.radialGradient(listOf((if (k % 2 == 0) acc else Color.White).copy(alpha = 0.14f), Color.Transparent), cc, r), r, cc) }
            val rx = (t * 18) % (w * 1.5f) - w * 0.25f
            rotate(20f) { drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.08f), Color.Transparent), rx, rx + w * 0.15f), Offset(rx, -hgt), Size(w * 0.15f, hgt * 3)) }
        }
        Motif.MONO_GRID -> {
            val step = min(w, hgt) / 8f
            var x = 0f; while (x < w) { drawLine(Color.White.copy(alpha = 0.06f), Offset(x, 0f), Offset(x, hgt), 1f); x += step }
            drawRect(Color.White.copy(alpha = 0.04f), Offset(0f, hgt * 0.6f), Size(w, hgt * 0.4f))
        }
        Motif.BOOKS -> {
            val shelfH = hgt / 6f
            for (row in 0 until 6) { val y = row * shelfH
                drawLine(c(p.accent2).copy(alpha = 0.10f), Offset(0f, y + shelfH), Offset(w, y + shelfH), 2f)
                var x = 0f; var k = row * 31
                while (x < w) { val bw = 6f + h(k) * 10f; val bh = shelfH * (0.55f + 0.35f * h(k, 1))
                    drawRect((if (k % 3 == 0) acc else c(p.accent2)).copy(alpha = 0.07f + 0.05f * h(k, 2)), Offset(x, y + shelfH - bh), Size(bw - 1, bh)); x += bw; k++ } }
            for (k in 0 until maxOf(4, n / 3)) drawCircle(acc.copy(alpha = 0.35f * (0.5f + 0.5f * wave(t, 5f, h(k)))), 1.2f, Offset(h(k, 1) * w + 10 * wave(t, 11f, h(k, 2)), (h(k, 3) * hgt - t * 4).mod(hgt)))
        }
        Motif.PIXELS -> {
            for (k in 0 until n) { val s = 2f + h(k) * 4f; val x = (h(k, 1) * w + t * 10 * (h(k, 2) - 0.5f)).mod(w); val y = (h(k, 3) * hgt + t * 6 * (h(k, 4) - 0.5f)).mod(hgt)
                drawRect((if (k % 3 == 0) acc2 else acc).copy(alpha = 0.18f + 0.25f * h(k, 5)), Offset(x, y), Size(s, s)) }
        }
        Motif.BUBBLES -> {
            for (k in 0 until 4) rotate(-12f) { drawRect(Brush.verticalGradient(listOf(acc2.copy(alpha = 0.10f), Color.Transparent)), Offset(w * (0.1f + 0.25f * k) + 20 * wave(t, 14f, h(k)), -hgt * 0.1f), Size(w * 0.07f, hgt)) }
            for (k in 0 until maxOf(6, n / 2)) { val y = (h(k) * hgt - t * 20 * (0.4f + h(k, 1))).mod(hgt + 20); val x = h(k, 2) * w + 8 * wave(t, 4f + h(k, 3) * 3, h(k, 4))
                drawCircle(acc2.copy(alpha = 0.22f), 2f + h(k, 5) * 5f, Offset(x, y), style = Stroke(1f)) }
            val path = Path().apply { moveTo(0f, hgt); for (k in 0..8) lineTo(w * k / 8f, hgt * (0.86f + 0.06f * h(k, 9))); lineTo(w, hgt); close() }
            drawPath(path, Color.Black.copy(alpha = 0.25f))
        }
        Motif.GEARS -> {
            for (k in 0 until 4) { val cc = Offset(w * (0.1f + 0.28f * k), hgt * (0.15f + 0.65f * h(k))); val r = min(w, hgt) * (0.06f + 0.06f * h(k, 1))
                drawGear(cc, r, acc.copy(alpha = 0.10f), t * 6 * (if (k % 2 == 0) 1 else -1) / (r / 40f)) }
            drawCircle(acc.copy(alpha = 0.08f), min(w, hgt) * 0.3f, Offset(w * 0.85f, hgt * 0.1f), style = Stroke(1.5f))
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Avatar effects layer
// ------------------------------------------------------------------------------------------------

fun DrawScope.drawAvatarFx(i: SceneInput, center: Offset, radius: Float) {
    val p = i.palette
    val acc = c(p.accent); val acc2 = c(p.accent2)
    val warn = c(p.warning); val ok = c(p.success)
    val t = i.time; val age = i.stateAge; val k = i.intensity.coerceIn(0f, 1.5f)
    val m = i.theme.motif
    val r = radius * 0.86f
    // Soft aura common to every theme, scaled by intensity.
    drawCircle(Brush.radialGradient(listOf(acc.copy(alpha = 0.16f * k), Color.Transparent), center, radius), radius, center)

    // Idle ambient detail, per theme.
    idleDetail(m, center, r, t, acc, acc2, k)

    when (i.state) {
        SceneState.IDLE -> Unit
        SceneState.ACTIVATION -> {
            // Theme glyphs gather inward over ~0.7 s, then hand over to listening.
            val g = ease(age / 0.7f)
            for (j in 0 until 8) { val a = j / 8f * TAU + t * 0.4f; val d = r * (1.5f - 0.5f * g)
                glyph(m, Offset(center.x + cos(a) * d, center.y + sin(a) * d), radius * 0.06f, acc.copy(alpha = g * k), a * 57f) }
        }
        SceneState.LISTENING -> listening(m, center, r, t, acc, acc2, k)
        SceneState.PROCESSING -> processing(m, center, r, t, acc, acc2, k, null)
        SceneState.TASK -> processing(m, center, r, t, acc, acc2, k, i.progress)
        SceneState.LOADING -> loading(m, center, r, t, acc, k)
        SceneState.SPEAKING -> {
            val amp = (i.amplitude ?: (0.45f + 0.35f * sin(t * 7f) * sin(t * 2.3f + 1f))).coerceIn(0f, 1f)
            speaking(m, center, r, t, amp, acc, acc2, k)
        }
        SceneState.COMPLETE -> {
            val burst = (age / 0.9f).coerceIn(0f, 1f)
            if (burst < 1f) for (j in 0 until 10) { val a = j / 10f * TAU; val d = r * (0.6f + 0.7f * ease(burst))
                glyph(m, Offset(center.x + cos(a) * d, center.y + sin(a) * d), radius * 0.05f * (1 - burst), acc.copy(alpha = (1 - burst) * k), a * 57f) }
            drawCircle(ok.copy(alpha = 0.9f), r * 1.02f, center, style = Stroke(radius * 0.035f))
            drawCheck(center + Offset(r * 0.78f, r * 0.78f), radius * 0.16f, ok, ease(age / 0.5f))
        }
        SceneState.ERROR -> {
            // A short theme-specific disturbance, then a calm, static amber marker.
            val d = (age / 0.8f).coerceIn(0f, 1f)
            if (d < 1f) for (j in 0 until 6) { val a = j / 6f * TAU + h(j) * 0.8f; val off = r * 0.15f * (1 - d) * sin(age * 30 + j)
                glyph(m, Offset(center.x + cos(a) * (r + off), center.y + sin(a) * (r + off)), radius * 0.05f, acc.copy(alpha = (1 - d)), a * 57f) }
            drawCircle(warn, r * 1.02f, center, style = Stroke(radius * 0.035f))
            drawWarning(center + Offset(r * 0.78f, r * 0.78f), radius * 0.17f, warn)
        }
        SceneState.NOTIFICATION -> {
            val ping = (age / 0.8f).coerceIn(0f, 1f)
            if (ping < 1f) drawCircle(acc.copy(alpha = (1 - ping) * 0.8f), r * (0.2f + 0.3f * ping), center + Offset(r * 0.75f, -r * 0.75f), style = Stroke(3f))
            drawCircle(acc, radius * 0.07f, center + Offset(r * 0.75f, -r * 0.75f))
        }
    }
}

private fun DrawScope.idleDetail(m: Motif, cc: Offset, r: Float, t: Float, acc: Color, acc2: Color, k: Float) {
    when (m) {
        Motif.CONSTELLATION -> { val pts = (0 until 7).map { j -> val a = j / 7f * TAU + t * 0.05f; Offset(cc.x + cos(a) * r * (1.05f + 0.08f * h(j)), cc.y + sin(a) * r * (1.05f + 0.08f * h(j))) }
            pts.forEachIndexed { j, pt -> drawCircle(Color.White.copy(alpha = 0.6f * k), 1.6f + h(j, 2), pt); if (j > 0) drawLine(acc.copy(alpha = 0.18f * k), pts[j - 1], pt, 0.8f) } }
        Motif.CRYSTALS -> for (j in 0 until 5) { val a = j / 5f * TAU + t * 0.25f; drawDiamond(Offset(cc.x + cos(a) * r * 1.12f, cc.y + sin(a) * r * 0.5f * 1.12f), r * 0.07f, acc.copy(alpha = 0.55f * k), a * 30f) }
        Motif.MOON -> { val ph = (t / 20f) % 1f; drawCrescent(Offset(cc.x + r * 0.95f, cc.y - r * 0.9f), r * 0.13f, acc.copy(alpha = 0.8f * k), Color.Black.copy(alpha = 0.0f), 0.2f + 0.6f * abs(ph - 0.5f) * 2) }
        Motif.LEAVES -> for (j in 0 until 4) { val a = j / 4f * TAU + 0.4f; drawLeaf(Offset(cc.x + cos(a) * r * 1.08f, cc.y + sin(a) * r * 1.08f), r * 0.07f, acc.copy(alpha = 0.5f * k), a * 57f + 10 * wave(t, 5f, j / 4f)) }
        Motif.HOLOGRID -> drawArc(acc.copy(alpha = 0.35f * k), t * 40f, 60f, false, Offset(cc.x - r * 1.1f, cc.y - r * 1.1f), Size(r * 2.2f, r * 2.2f), style = Stroke(1.2f))
        Motif.NEON_RAIN -> drawCircle(acc.copy(alpha = 0.25f * k * (0.85f + 0.15f * if (h((t * 3).toInt(), 5) > 0.95f) 0f else 1f)), r * 1.08f, cc, style = Stroke(1.5f))
        Motif.RINGS -> { val b = 0.5f + 0.5f * wave(t, 4f); drawCircle(acc.copy(alpha = (0.15f + 0.25f * b) * k), r * 1.08f, cc, style = Stroke(1f)) }
        Motif.ORBITS -> for (j in 0 until 3) { val a = t * (0.3f + 0.15f * j) + j * 2f; val rr = r * (1.05f + 0.12f * j)
            drawCircle(acc.copy(alpha = 0.12f * k), rr, cc, style = Stroke(0.8f)); drawCircle(acc2.copy(alpha = 0.9f * k), 2.5f, Offset(cc.x + cos(a) * rr, cc.y + sin(a) * rr)) }
        Motif.CREST -> { val gx = ((t / 6f) % 1f); if (gx < 0.25f) drawCircle(Color.White.copy(alpha = 0.6f * (1 - abs(gx - 0.125f) * 8) * k), 3f, Offset(cc.x - r * 0.3f + r * 2.4f * gx, cc.y - r * 1.05f)) }
        Motif.CANDLES -> drawCircle(Color(0xFFFFC870).copy(alpha = (0.08f + 0.03f * wave(t, 1.1f)) * k), r * 1.15f, cc)
        Motif.FEATHERS -> for (j in 0 until 4) { val y = cc.y + r * (1.1f - ((t * 0.08f + h(j)) % 1f) * 2.2f); drawFeather(Offset(cc.x + r * (h(j, 2) * 2.2f - 1.1f), y), r * 0.06f, acc.copy(alpha = 0.35f * k), 10f) }
        Motif.LOTUS -> drawLotus(Offset(cc.x, cc.y + r * 1.05f), r * 0.14f, acc.copy(alpha = 0.6f * k), 0.4f + 0.3f * (0.5f + 0.5f * wave(t, 10f)))
        Motif.MINIMAL -> Unit
        Motif.PASTEL_CLOUDS -> if (((t / 4f) % 1f) < 0.2f) drawSparkle(Offset(cc.x + r * 0.9f, cc.y - r * 0.8f), r * 0.08f, acc2.copy(alpha = 0.8f * k))
        Motif.GLASS -> { val x = ((t / 7f) % 1f) * r * 3 - r * 1.5f; drawLine(Color.White.copy(alpha = 0.25f * k), Offset(cc.x + x - r * 0.3f, cc.y - r), Offset(cc.x + x + r * 0.3f, cc.y + r), r * 0.08f) }
        Motif.MONO_GRID -> Unit
        Motif.BOOKS -> for (j in 0 until 4) drawCircle(acc.copy(alpha = 0.4f * k * (0.5f + 0.5f * wave(t, 4f, h(j)))), 1.5f, Offset(cc.x + r * (h(j) * 2.4f - 1.2f), cc.y - r * ((t * 0.05f + h(j, 1)) % 1f) * 1.2f))
        Motif.PIXELS -> for (j in 0 until 6) { val a = j / 6f * TAU + t * 0.2f; val d = r * (1.05f + 0.1f * wave(t, 3f, h(j))); drawRect(acc.copy(alpha = 0.6f * k), Offset(cc.x + cos(a) * d, cc.y + sin(a) * d), Size(4f, 4f)) }
        Motif.BUBBLES -> for (j in 0 until 4) { val y = cc.y + r * (1f - ((t * 0.12f + h(j)) % 1f) * 2.1f); drawCircle(acc2.copy(alpha = 0.35f * k), 2f + 3f * h(j, 1), Offset(cc.x + r * (h(j, 2) * 2f - 1f), y), style = Stroke(1f)) }
        Motif.GEARS -> { drawGear(Offset(cc.x + r * 0.95f, cc.y + r * 0.9f), r * 0.16f, acc.copy(alpha = 0.5f * k), t * 12f); drawGear(Offset(cc.x + r * 1.18f, cc.y + r * 0.62f), r * 0.1f, acc.copy(alpha = 0.5f * k), -t * 19f) }
    }
}

private fun DrawScope.listening(m: Motif, cc: Offset, r: Float, t: Float, acc: Color, acc2: Color, k: Float) {
    when (m) {
        Motif.CRYSTALS, Motif.BUBBLES, Motif.PASTEL_CLOUDS -> for (j in 0 until 3) { val ph = ((t * 0.6f + j / 3f) % 1f)
            drawCircle(acc.copy(alpha = (1 - ph) * 0.6f * k), r * (1f + 0.35f * ph), cc, style = Stroke(2f)) }
        Motif.MOON, Motif.LOTUS, Motif.CANDLES -> drawCircle(acc.copy(alpha = 0.7f * k), r * 1.06f, cc, style = Stroke(1.5f))
        Motif.LEAVES -> for (j in 0 until 6) { val a = j / 6f * TAU; drawLeaf(Offset(cc.x + cos(a) * r * 1.1f, cc.y + sin(a) * r * 1.1f), r * 0.07f, acc.copy(alpha = 0.6f * k), a * 57f + 180f) }
        Motif.CREST -> glyph(m, Offset(cc.x, cc.y - r * 1.2f), r * 0.12f, acc2.copy(alpha = k), 0f)
        Motif.BOOKS -> { drawRect(c(0xFFF4EBD8).copy(alpha = 0.8f * k), Offset(cc.x - r * 0.35f, cc.y - r * 1.35f), Size(r * 0.33f, r * 0.24f)); drawRect(c(0xFFF4EBD8).copy(alpha = 0.8f * k), Offset(cc.x + r * 0.02f, cc.y - r * 1.35f), Size(r * 0.33f, r * 0.24f)) }
        Motif.GEARS -> drawDial(Offset(cc.x, cc.y - r * 1.2f), r * 0.14f, acc.copy(alpha = k), -0.25f)
        Motif.PIXELS -> for (j in 0 until 8) { val a = j / 8f * TAU; drawRect(acc.copy(alpha = 0.8f * k), Offset(cc.x + cos(a) * r * 1.08f - 2, cc.y + sin(a) * r * 1.08f - 2), Size(5f, 5f)) }
        else -> { drawCircle(acc.copy(alpha = 0.75f * k), r * 1.06f, cc, style = Stroke(2f)); drawCircle(acc.copy(alpha = 0.25f * k * (0.5f + 0.5f * wave(t, 1.4f))), r * 1.14f, cc, style = Stroke(1f)) }
    }
}

private fun DrawScope.processing(m: Motif, cc: Offset, r: Float, t: Float, acc: Color, acc2: Color, k: Float, progress: Float?) {
    val box = Offset(cc.x - r * 1.12f, cc.y - r * 1.12f); val sz = Size(r * 2.24f, r * 2.24f)
    if (progress != null) {
        drawArc(acc.copy(alpha = 0.2f * k), -90f, 360f, false, box, sz, style = Stroke(r * 0.05f))
        drawArc(acc.copy(alpha = k), -90f, 360f * progress.coerceIn(0f, 1f), false, box, sz, style = Stroke(r * 0.05f, cap = StrokeCap.Round))
    }
    val stepN = 6; val step = ((t * 1.5f) % stepN).toInt()
    when (m) {
        Motif.CONSTELLATION, Motif.ORBITS -> { val pts = (0 until stepN).map { j -> val a = j / stepN.toFloat() * TAU - PI.toFloat() / 2; Offset(cc.x + cos(a) * r * 1.12f, cc.y + sin(a) * r * 1.12f) }
            pts.forEachIndexed { j, pt -> drawCircle((if (j <= step) acc2 else acc).copy(alpha = (if (j <= step) 1f else 0.3f) * k), 3f, pt); if (j in 1..step) drawLine(acc.copy(alpha = 0.6f * k), pts[j - 1], pt, 1.2f) } }
        Motif.CRYSTALS -> for (j in 0 until stepN) { val a = j / stepN.toFloat() * TAU; drawDiamond(Offset(cc.x + cos(a) * r * 1.12f, cc.y + sin(a) * r * 1.12f), r * 0.07f, acc.copy(alpha = (if (j == step) 1f else 0.3f) * k), a * 57f) }
        Motif.MOON -> drawCrescent(Offset(cc.x, cc.y - r * 1.2f), r * 0.14f, acc.copy(alpha = k), Color.Transparent, ((t * 0.3f) % 1f))
        Motif.LEAVES, Motif.BOOKS -> for (j in 0 until 10) { val a = -PI.toFloat() / 2 + (j / 10f) * TAU * ((t * 0.25f) % 1f); drawRune(Offset(cc.x + cos(a) * r * 1.12f, cc.y + sin(a) * r * 1.12f), r * 0.05f, acc2.copy(alpha = 0.8f * k), j) }
        Motif.HOLOGRID, Motif.GLASS -> for (j in 0 until 4) { val off = (1 - ease(((t * 0.8f + j * 0.25f) % 1f))) * r * 0.4f
            drawRoundRectOutline(Offset(cc.x - r * 1.1f + off, cc.y - r * 1.1f + j * 3f), Size(r * 2.2f, r * 2.2f), acc.copy(alpha = 0.25f * k)) }
        Motif.NEON_RAIN, Motif.PIXELS -> for (j in 0 until 3) { val a = (t * 1.6f + j * 2.1f) % TAU; drawArc((if (j == 1) acc2 else acc).copy(alpha = 0.9f * k), a * 57f, 40f, false, box, sz, style = Stroke(2.5f, cap = StrokeCap.Round)) }
        Motif.RINGS, Motif.MONO_GRID -> for (j in 0 until 12) { val on = j == ((t * 4) % 12).toInt(); drawArc(acc.copy(alpha = (if (on) 1f else 0.25f) * k), j * 30f + 3, 24f, false, box, sz, style = Stroke(r * 0.04f)) }
        Motif.CREST -> drawArc(acc2.copy(alpha = k), -90f, 360f * ((t * 0.3f) % 1f), false, box, sz, style = Stroke(1.8f))
        Motif.CANDLES -> drawArc(acc2.copy(alpha = 0.8f * k), -90f + t * 30, 120f, false, box, sz, style = Stroke(1.2f))
        Motif.FEATHERS -> for (j in 0 until 3) { val ph = ((t * 0.5f + j / 3f) % 1f); drawArc(acc.copy(alpha = (1 - ph) * 0.7f * k), -160f, 140f, false, Offset(cc.x - r * (1 + ph * 0.4f), cc.y - r * (1 + ph * 0.4f)), Size(r * 2 * (1 + ph * 0.4f), r * 2 * (1 + ph * 0.4f)), style = Stroke(1.5f)) }
        Motif.LOTUS, Motif.BUBBLES -> { val a = (t * 1.2f) % TAU; drawArc(Brush.sweepGradient(listOf(Color.Transparent, acc2.copy(alpha = k), Color.Transparent), cc), a * 57f, 90f, false, box, sz, style = Stroke(3f)) }
        Motif.MINIMAL -> for (j in 0 until 3) drawCircle(acc.copy(alpha = (0.3f + 0.7f * (0.5f + 0.5f * wave(t, 1.2f, j / 3f))) * k), r * 0.04f, Offset(cc.x - r * 0.15f + r * 0.15f * j, cc.y + r * 1.2f))
        Motif.PASTEL_CLOUDS -> for (j in 0 until 5) { val ph = ((t * 0.5f + j / 5f) % 1f); val a = j / 5f * TAU; drawSparkle(Offset(cc.x + cos(a) * r * (1.4f - 0.4f * ph), cc.y + sin(a) * r * (1.4f - 0.4f * ph)), r * 0.05f, acc2.copy(alpha = (1 - ph) * k)) }
        Motif.GEARS -> { drawGear(Offset(cc.x - r * 0.9f, cc.y + r * 0.95f), r * 0.16f, acc.copy(alpha = k), step * 30f); drawGear(Offset(cc.x - r * 0.58f, cc.y + r * 1.13f), r * 0.11f, acc.copy(alpha = k), -step * 45f) }
        else -> Unit
    }
}

private fun DrawScope.loading(m: Motif, cc: Offset, r: Float, t: Float, acc: Color, k: Float) {
    val box = Offset(cc.x - r * 1.12f, cc.y - r * 1.12f); val sz = Size(r * 2.24f, r * 2.24f)
    if (m == Motif.MINIMAL || m == Motif.MONO_GRID) drawArc(acc.copy(alpha = k), t * 200f, 90f, false, box, sz, style = Stroke(2f, cap = StrokeCap.Round))
    else for (j in 0 until 3) { val a = t * (1.2f + 0.4f * j) + j * 2f; glyph(m, Offset(cc.x + cos(a) * r * 1.12f, cc.y + sin(a) * r * 1.12f), r * 0.06f, acc.copy(alpha = k), a * 57f) }
}

private fun DrawScope.speaking(m: Motif, cc: Offset, r: Float, t: Float, amp: Float, acc: Color, acc2: Color, k: Float) {
    val bars = 24
    when (m) {
        Motif.CONSTELLATION, Motif.CRYSTALS, Motif.CREST, Motif.FEATHERS -> { val rr = r * (1.04f + 0.12f * amp * k); drawCircle(acc.copy(alpha = (0.35f + 0.5f * amp) * k), rr, cc, style = Stroke(2f + 3f * amp)) }
        Motif.GEARS, Motif.RINGS, Motif.MONO_GRID -> drawArc(acc.copy(alpha = k), -90f, 360f * amp, false, Offset(cc.x - r * 1.1f, cc.y - r * 1.1f), Size(r * 2.2f, r * 2.2f), style = Stroke(r * 0.05f))
        else -> for (j in 0 until bars) {
            val a = j / bars.toFloat() * TAU
            val v = amp * (0.4f + 0.6f * (0.5f + 0.5f * sin(t * 9f + j * 1.7f)))
            val inner = r * 1.04f; val outer = inner + r * 0.22f * v * k
            drawLine((if (j % 2 == 0) acc else acc2).copy(alpha = 0.85f * k), Offset(cc.x + cos(a) * inner, cc.y + sin(a) * inner), Offset(cc.x + cos(a) * outer, cc.y + sin(a) * outer), 2.5f, cap = StrokeCap.Round)
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Theme glyphs and shapes
// ------------------------------------------------------------------------------------------------

fun DrawScope.glyph(m: Motif, at: Offset, s: Float, color: Color, rot: Float) {
    when (m) {
        Motif.CONSTELLATION, Motif.ORBITS -> drawSparkle(at, s, color)
        Motif.CRYSTALS -> drawDiamond(at, s, color, rot)
        Motif.MOON -> drawCrescent(at, s, color, Color.Transparent, 0.3f)
        Motif.LEAVES -> drawLeaf(at, s, color, rot)
        Motif.HOLOGRID, Motif.GLASS -> drawRoundRectOutline(Offset(at.x - s, at.y - s), Size(s * 2, s * 2), color)
        Motif.NEON_RAIN -> drawDiamond(at, s, color, 45f)
        Motif.RINGS, Motif.MINIMAL, Motif.MONO_GRID -> drawCircle(color, s * 0.6f, at)
        Motif.CREST -> { drawPath(Path().apply { moveTo(at.x - s, at.y - s * 0.6f); lineTo(at.x - s * 0.5f, at.y); lineTo(at.x, at.y - s); lineTo(at.x + s * 0.5f, at.y); lineTo(at.x + s, at.y - s * 0.6f); lineTo(at.x + s * 0.8f, at.y + s * 0.6f); lineTo(at.x - s * 0.8f, at.y + s * 0.6f); close() }, color) }
        Motif.CANDLES -> drawPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(at.x - s * 0.5f, at.y - s, at.x + s * 0.5f, at.y + s * 0.4f)) }, color)
        Motif.FEATHERS -> drawFeather(at, s, color, rot)
        Motif.LOTUS -> drawLotus(at, s, color, 0.7f)
        Motif.PASTEL_CLOUDS -> drawSparkle(at, s, color)
        Motif.BOOKS -> drawRune(at, s, color, (rot.toInt() / 10))
        Motif.PIXELS -> drawRect(color, Offset(at.x - s / 2, at.y - s / 2), Size(s, s))
        Motif.BUBBLES -> drawCircle(color, s * 0.7f, at, style = Stroke(1.2f))
        Motif.GEARS -> drawGear(at, s, color, rot)
    }
}

fun DrawScope.drawDiamond(at: Offset, s: Float, color: Color, rot: Float) = rotate(rot, at) {
    drawPath(Path().apply { moveTo(at.x, at.y - s); lineTo(at.x + s * 0.55f, at.y); lineTo(at.x, at.y + s); lineTo(at.x - s * 0.55f, at.y); close() }, color)
}

fun DrawScope.drawSparkle(at: Offset, s: Float, color: Color) {
    drawPath(Path().apply { moveTo(at.x, at.y - s); lineTo(at.x + s * 0.22f, at.y - s * 0.22f); lineTo(at.x + s, at.y); lineTo(at.x + s * 0.22f, at.y + s * 0.22f)
        lineTo(at.x, at.y + s); lineTo(at.x - s * 0.22f, at.y + s * 0.22f); lineTo(at.x - s, at.y); lineTo(at.x - s * 0.22f, at.y - s * 0.22f); close() }, color)
}

/** [fill] 0..1: how much of the moon is lit (0.5 ≈ half). Drawn as a lit disc minus a shifted shadow. */
fun DrawScope.drawCrescent(at: Offset, s: Float, color: Color, shadow: Color, fill: Float) {
    drawCircle(color, s, at)
    val off = s * 2f * fill.coerceIn(0.05f, 0.95f)
    val sh = if (shadow.alpha > 0f) shadow else Color.Black.copy(alpha = 0.55f)
    drawCircle(sh, s * 0.98f, Offset(at.x - off, at.y - s * 0.12f))
}

fun DrawScope.drawLeaf(at: Offset, s: Float, color: Color, rot: Float) = rotate(rot, at) {
    drawPath(Path().apply { moveTo(at.x - s, at.y); quadraticBezierTo(at.x, at.y - s * 0.7f, at.x + s, at.y); quadraticBezierTo(at.x, at.y + s * 0.7f, at.x - s, at.y); close() }, color)
}

fun DrawScope.drawFeather(at: Offset, s: Float, color: Color, rot: Float) = rotate(rot, at) {
    drawPath(Path().apply { moveTo(at.x, at.y - s * 1.4f); quadraticBezierTo(at.x + s * 0.7f, at.y, at.x, at.y + s * 1.4f); quadraticBezierTo(at.x - s * 0.5f, at.y, at.x, at.y - s * 1.4f); close() }, color)
    drawLine(color.copy(alpha = color.alpha * 0.8f), Offset(at.x, at.y - s * 1.3f), Offset(at.x, at.y + s * 1.6f), 0.8f)
}

fun DrawScope.drawLotus(at: Offset, s: Float, color: Color, open: Float) {
    for (j in -2..2) rotate(j * 18f * (0.4f + open), Offset(at.x, at.y)) {
        drawPath(Path().apply { moveTo(at.x, at.y); quadraticBezierTo(at.x + s * 0.35f, at.y - s * 0.6f, at.x, at.y - s * 1.1f); quadraticBezierTo(at.x - s * 0.35f, at.y - s * 0.6f, at.x, at.y); close() }, color.copy(alpha = color.alpha * (1f - abs(j) * 0.15f)))
    }
}

fun DrawScope.drawCloud(at: Offset, s: Float, color: Color) {
    drawCircle(color, s * 0.5f, at); drawCircle(color, s * 0.38f, Offset(at.x + s * 0.5f, at.y + s * 0.08f)); drawCircle(color, s * 0.34f, Offset(at.x - s * 0.48f, at.y + s * 0.1f))
}

fun DrawScope.drawGear(at: Offset, s: Float, color: Color, rot: Float) = rotate(rot, at) {
    val teeth = 10
    val path = Path()
    for (j in 0 until teeth * 2) { val a = j / (teeth * 2f) * TAU; val rr = if (j % 2 == 0) s else s * 0.8f
        val pt = Offset(at.x + cos(a) * rr, at.y + sin(a) * rr); if (j == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y) }
    path.close()
    drawPath(path, color, style = Stroke(maxOf(1f, s * 0.08f)))
    drawCircle(color, s * 0.28f, at, style = Stroke(maxOf(1f, s * 0.08f)))
}

fun DrawScope.drawDial(at: Offset, s: Float, color: Color, turn: Float) {
    drawCircle(color, s, at, style = Stroke(1.5f))
    val a = turn * TAU
    drawLine(color, at, Offset(at.x + cos(a) * s * 0.85f, at.y + sin(a) * s * 0.85f), 2f, cap = StrokeCap.Round)
}

fun DrawScope.drawRune(at: Offset, s: Float, color: Color, seed: Int) {
    val a = Offset(at.x - s * (0.3f + h(seed) * 0.5f), at.y - s); val b = Offset(at.x + s * (0.3f + h(seed, 1) * 0.5f), at.y - s * h(seed, 2))
    drawLine(color, a, Offset(at.x, at.y + s), 1.2f); drawLine(color, b, Offset(at.x, at.y + s), 1.2f)
    if (h(seed, 3) > 0.5f) drawLine(color, Offset(at.x - s * 0.5f, at.y), Offset(at.x + s * 0.5f, at.y), 1.2f)
}

fun DrawScope.drawRoundRectOutline(topLeft: Offset, size: Size, color: Color) =
    drawRoundRect(color, topLeft, size, androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.18f), style = Stroke(1.2f))

fun DrawScope.drawCheck(at: Offset, s: Float, color: Color, progress: Float) {
    drawCircle(color, s, at)
    val p1 = Offset(at.x - s * 0.45f, at.y); val p2 = Offset(at.x - s * 0.1f, at.y + s * 0.35f); val p3 = Offset(at.x + s * 0.5f, at.y - s * 0.35f)
    val pr = progress.coerceIn(0f, 1f)
    val first = min(1f, pr * 2); val second = ((pr - 0.5f) * 2).coerceIn(0f, 1f)
    drawLine(Color.White, p1, p1 + (p2 - p1) * first, s * 0.18f, cap = StrokeCap.Round)
    if (second > 0f) drawLine(Color.White, p2, p2 + (p3 - p2) * second, s * 0.18f, cap = StrokeCap.Round)
}

fun DrawScope.drawWarning(at: Offset, s: Float, color: Color) {
    drawPath(Path().apply { moveTo(at.x, at.y - s); lineTo(at.x + s, at.y + s * 0.8f); lineTo(at.x - s, at.y + s * 0.8f); close() }, color)
    drawLine(Color.Black, Offset(at.x, at.y - s * 0.4f), Offset(at.x, at.y + s * 0.25f), s * 0.16f, cap = StrokeCap.Round)
    drawCircle(Color.Black, s * 0.09f, Offset(at.x, at.y + s * 0.52f))
}

/** Distance helper kept for layouts that place glyphs on a ring. */
fun dist(a: Offset, b: Offset) = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y))
