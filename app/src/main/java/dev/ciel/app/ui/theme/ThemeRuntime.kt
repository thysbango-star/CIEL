package dev.ciel.app.ui.theme

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import dev.ciel.core.theme.DeviceConditions
import dev.ciel.core.theme.EffectiveEffects
import dev.ciel.core.theme.PerformanceResolver
import dev.ciel.core.theme.SceneState
import dev.ciel.core.theme.ThemePalette
import dev.ciel.engine.CielState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** What the phone says right now: system "remove animations", battery saver, thermal pressure. Re-read every 30 s. */
@Composable
fun rememberDeviceConditions(): DeviceConditions {
    val context = LocalContext.current
    var c by remember { mutableStateOf(readConditions(context)) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); c = readConditions(context) } }
    return c
}

fun readConditions(context: Context): DeviceConditions {
    val pm = context.getSystemService(PowerManager::class.java)
    val scale = runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f)
    val hot = Build.VERSION.SDK_INT >= 29 && (pm?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_MODERATE
    return DeviceConditions(systemReducedMotion = scale == 0f, batterySaver = pm?.isPowerSaveMode == true, hot = hot, supportsBlur = true)
}

/** The effects the renderer should use for the current look, after performance settings and device conditions. */
@Composable
fun rememberEffects(look: CielLook = LocalLook.current): EffectiveEffects {
    val device = rememberDeviceConditions()
    val a = look.appearance
    return remember(a, device) { PerformanceResolver.resolve(a.theme.spec, a.prefs, a.particles, a.glow, a.ringSpeed, device) }
}

fun CielLook.themePalette(): ThemePalette = palette.let { p ->
    ThemePalette(p.background.toLong() and 0xFFFFFFFFL, p.background2.toLong() and 0xFFFFFFFFL, p.surface.toLong() and 0xFFFFFFFFL, p.panel.toLong() and 0xFFFFFFFFL,
        p.border.toLong() and 0xFFFFFFFFL, p.accent.toLong() and 0xFFFFFFFFL, p.accent2.toLong() and 0xFFFFFFFFL, p.text.toLong() and 0xFFFFFFFFL,
        p.muted.toLong() and 0xFFFFFFFFL, p.success.toLong() and 0xFFFFFFFFL, p.warning.toLong() and 0xFFFFFFFFL, p.danger.toLong() and 0xFFFFFFFFL, p.isLight)
}

/** Ciel's engine state → the scene's semantic state. [listeningAge] < 0.7 s shows the activation entrance. */
fun CielState.toScene(listeningAge: Float = 10f, hasProgress: Boolean = false): SceneState = when (this) {
    CielState.IDLE -> SceneState.IDLE
    CielState.LISTENING -> if (listeningAge < 0.7f) SceneState.ACTIVATION else SceneState.LISTENING
    CielState.PROCESSING, CielState.ANALYSING, CielState.RESEARCHING -> SceneState.PROCESSING
    CielState.EXECUTING -> if (hasProgress) SceneState.TASK else SceneState.PROCESSING
    CielState.SPEAKING -> SceneState.SPEAKING
    CielState.COMPLETED -> SceneState.COMPLETE
    CielState.WARNING, CielState.ERROR -> SceneState.ERROR
}

/**
 * The user's own character art per theme (files/avatars/<THEME>.png). Ciel does not generate or
 * ship character artwork; when none is set, the crystal core is the avatar.
 */
object AvatarStore {
    val version = MutableStateFlow(0)
    fun file(context: Context, themeId: String) = File(context.filesDir, "avatars/$themeId.png")
    fun has(context: Context, themeId: String) = file(context, themeId).exists()

    fun save(context: Context, themeId: String, uri: android.net.Uri): Boolean = runCatching {
        val bmp = if (Build.VERSION.SDK_INT >= 28) android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val max = maxOf(info.size.width, info.size.height)
            if (max > 1024) { val s = 1024f / max; d.setTargetSize((info.size.width * s).toInt(), (info.size.height * s).toInt()) }
        } else @Suppress("DEPRECATION") android.provider.MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        val f = file(context, themeId).apply { parentFile?.mkdirs() }
        f.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        version.value++
        true
    }.getOrDefault(false)

    fun remove(context: Context, themeId: String) { file(context, themeId).delete(); version.value++ }

    /** Loads the image, or null (missing or unreadable → the crystal core is used). */
    fun load(context: Context, themeId: String): ImageBitmap? = runCatching {
        val f = file(context, themeId)
        if (!f.exists()) null else android.graphics.BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
    }.getOrNull()
}
