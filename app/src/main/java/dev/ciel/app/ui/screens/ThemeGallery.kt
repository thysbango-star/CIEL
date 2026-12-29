@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.ciel.app.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ciel.app.CielApplication
import dev.ciel.app.R
import dev.ciel.app.design.Appearance
import dev.ciel.app.design.CrystalTint
import dev.ciel.app.design.DesignPalette
import dev.ciel.app.design.ThemeStyle
import dev.ciel.app.ui.components.CielPanel
import dev.ciel.app.ui.theme.AvatarStore
import dev.ciel.app.ui.theme.CielColors
import dev.ciel.app.ui.theme.CielLook
import dev.ciel.app.ui.theme.CielTheme
import dev.ciel.app.ui.theme.rememberEffects
import dev.ciel.app.ui.theme.themePalette
import dev.ciel.core.theme.AnimationQuality
import dev.ciel.core.theme.AvatarStyle
import dev.ciel.core.theme.CornerStyle
import dev.ciel.core.theme.MotionPreference
import dev.ciel.core.theme.PerformancePreset
import dev.ciel.core.theme.SceneState
import dev.ciel.core.theme.ThemeConfig
import dev.ciel.core.theme.ThemeConfigCodec
import dev.ciel.core.theme.ThemePrefs
import dev.ciel.core.theme.ThemeRegistry
import dev.ciel.ui.scene.SceneInput
import dev.ciel.ui.scene.drawAvatarFx
import dev.ciel.ui.scene.drawBackdrop
import dev.ciel.ui.scene.rememberSceneTime
import kotlinx.coroutines.launch

/**
 * A theme world in miniature: environment, the theme's state animation and Ciel's avatar (the
 * user's own art for that theme, or the crystal core). Static when [animate] is false.
 */
@Composable
fun ThemeStage(appearance: Appearance, state: SceneState, modifier: Modifier = Modifier, animate: Boolean = true, stateAge: Float = 10f) {
    val look = CielLook(appearance, DesignPalette.resolve(appearance))
    val fx = rememberEffects(look)
    val run = animate && fx.animate
    val t = rememberSceneTime(run, fx.fps, fx.speed)
    val start = remember(state) { System.nanoTime() }
    val ctx = LocalContext.current
    val version by AvatarStore.version.collectAsState()
    val art = remember(appearance.theme, version) { AvatarStore.load(ctx, appearance.theme.name) }
    val core = ImageBitmap.imageResource(R.drawable.ciel_core)
    val filter = remember(appearance.theme) { ColorFilter.colorMatrix(ColorMatrix(CrystalTint.matrix(appearance.theme))) }
    val palette = look.themePalette()
    Canvas(modifier.semantics { contentDescription = "${appearance.theme.title} preview, ${state.name.lowercase()}" }) {
        val age = if (run) (System.nanoTime() - start) / 1e9f + 0f * t else stateAge
        val input = SceneInput(appearance.theme.spec, palette, state, age, if (run) t else 3.7f, fx.particleScale.coerceAtLeast(0.3f), maxOf(0.6f, fx.intensity), null, if (state == SceneState.TASK) 0.6f else null)
        drawBackdrop(input)
        val r = size.minDimension * 0.30f
        val cc = Offset(size.width / 2, size.height * 0.45f)
        drawAvatarFx(input, cc, r)
        val img = art ?: core
        val s = (r * (if (art != null) 1.5f else 1.1f))
        val sc = minOf(s / img.width, s / img.height)
        val w = (img.width * sc).toInt().coerceAtLeast(1); val h = (img.height * sc).toInt().coerceAtLeast(1)
        drawImage(img, IntOffset.Zero, IntSize(img.width, img.height), IntOffset((cc.x - w / 2f).toInt(), (cc.y - h / 2f).toInt()), IntSize(w, h),
            colorFilter = if (art == null) filter else null)
    }
}

/** Gallery: search, tags, favourites, recents, preview without applying, apply / cancel / reset. */
@Composable
fun ThemeGalleryScreen(onCustomise: () -> Unit) {
    val graph = CielApplication.graph
    val scope = rememberCoroutineScope()
    val settings by graph.settings.flow.collectAsStateWithLifecycle()
    val a = settings.appearance
    var query by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf<String?>(null) }
    var previewing by remember { mutableStateOf<ThemeStyle?>(null) }
    fun update(t: (Appearance) -> Appearance) = scope.launch { graph.settings.update { it.copy(appearance = t(it.appearance)) } }
    val found = ThemeRegistry.search(query, tag).map { ThemeStyle.fromId(it.id) }
    val favs = a.prefs.favourites.map { ThemeStyle.fromId(it) }.filter { it in found }
    val recents = a.prefs.recents.map { ThemeStyle.fromId(it) }.filter { it in found && it !in favs }
    // Thumbnails stay still unless the user chose high quality (20 live scenes would cost battery).
    val liveThumbs = a.prefs.preset == PerformancePreset.HIGH_QUALITY

    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Theme gallery", style = MaterialTheme.typography.titleLarge, color = CielColors.Text)
                Text("20 worlds for Ciel. Tap one to preview its animations — nothing changes until you press Apply.", color = CielColors.Muted)
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search themes, e.g. moon, neon, light") })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = tag == null, onClick = { tag = null }, label = { Text("All") })
                    ThemeRegistry.allTags.take(14).forEach { tg -> FilterChip(selected = tag == tg, onClick = { tag = if (tag == tg) null else tg }, label = { Text(tg) }) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onCustomise) { Text("Customise & performance") }
                    TextButton(onClick = { update { it.copy(accent = null, customAccent = null, glow = 0.7f, particles = 0.5f, transparency = 0.5f, ringSpeed = 1f,
                        prefs = ThemePrefs(favourites = it.prefs.favourites, recents = it.prefs.recents)) } }) { Text("Reset look") }
                }
            }
        }
        fun section(title: String, list: List<ThemeStyle>) {
            if (list.isEmpty()) return
            item(span = { GridItemSpan(maxLineSpan) }) { Text(title, style = MaterialTheme.typography.titleMedium, color = CielColors.Cyan) }
            items(list, key = { title + it.name }) { t -> ThemeCard(a, t, t == a.theme, t.name in a.prefs.favourites, liveThumbs, onOpen = { previewing = t }) }
        }
        section("Favourites", favs)
        section("Recently used", recents)
        section(if (query.isBlank() && tag == null) "All themes" else "Results (${found.size})", found)
        if (found.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("No theme matches \"$query\".", color = CielColors.Muted) }
    }

    previewing?.let { t ->
        ThemePreview(a, t,
            onApply = { update { it.copy(theme = t, prefs = it.prefs.withRecent(it.theme.name).withRecent(t.name)) }; previewing = null },
            onFavourite = { update { it.copy(prefs = it.prefs.toggleFavourite(t.name)) } },
            onDismiss = { previewing = null })
    }
}

@Composable
private fun ThemeCard(current: Appearance, t: ThemeStyle, selected: Boolean, favourite: Boolean, live: Boolean, onOpen: () -> Unit) {
    val spec = t.spec
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().background(CielColors.Panel, shape).border(if (selected) 2.dp else 1.dp, if (selected) CielColors.Cyan else CielColors.PanelBorder, shape)
        .clickable(onClick = onOpen).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box {
            ThemeStage(current.copy(theme = t, accent = null, customAccent = null), SceneState.IDLE, Modifier.fillMaxWidth().aspectRatio(1f).background(Color.Black, RoundedCornerShape(12.dp)), animate = live)
            if (favourite) Text("★", color = Color(0xFFFFD36A), modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Text("${spec.number}. ${spec.title}", color = CielColors.Text, style = MaterialTheme.typography.titleSmall)
        Text(spec.tagline, color = CielColors.Muted, style = MaterialTheme.typography.labelSmall)
        if (selected) Text("In use", color = CielColors.Cyan, style = MaterialTheme.typography.labelSmall)
    }
}

/** Full preview of a theme with every state, its materials, and the avatar art slot. Doesn't apply anything. */
@Composable
private fun ThemePreview(current: Appearance, t: ThemeStyle, onApply: () -> Unit, onFavourite: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val spec = t.spec
    val preview = current.copy(theme = t, accent = null, customAccent = null)
    var state by remember { mutableStateOf(SceneState.IDLE) }
    var tick by remember { mutableStateOf(0) }
    val version by AvatarStore.version.collectAsState()
    val hasArt = remember(t, version) { AvatarStore.has(context, t.name) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) AvatarStore.save(context, t.name, uri) }
    val favourite = t.name in current.prefs.favourites
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // The preview is themed like the theme itself, so panels and text show its materials too.
        CielTheme(preview) {
            Column(Modifier.fillMaxSize().background(CielColors.Void).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${spec.number}. ${spec.title}", style = MaterialTheme.typography.titleLarge, color = CielColors.Text)
                        Text(spec.tagline, color = CielColors.Muted)
                    }
                    TextButton(onClick = onFavourite) { Text(if (favourite) "★ Favourite" else "☆ Favourite", color = CielColors.Cyan) }
                }
                androidx.compose.runtime.key(tick) { ThemeStage(preview, state, Modifier.fillMaxWidth().aspectRatio(0.9f)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(SceneState.IDLE, SceneState.ACTIVATION, SceneState.LISTENING, SceneState.PROCESSING, SceneState.SPEAKING, SceneState.TASK,
                        SceneState.COMPLETE, SceneState.NOTIFICATION, SceneState.ERROR, SceneState.LOADING).forEach { s ->
                        FilterChip(selected = state == s, onClick = { state = s; tick++ }, label = { Text(s.name.lowercase().replaceFirstChar { it.uppercase() }) })
                    }
                }
                CielPanel(title = "This theme") {
                    Text(spec.description, color = CielColors.Text)
                    Text("Materials: ${spec.surface.label} · corners ${spec.corners.name.lowercase()} · ${spec.font.name.lowercase()} type", color = CielColors.Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DesignPalette.forTheme(t).let { listOf(it.background, it.background2, it.accent, it.accent2, it.text) }.forEach { c ->
                            Box(Modifier.size(22.dp).background(Color(c), CircleShape).border(1.dp, CielColors.PanelBorder, CircleShape))
                        }
                    }
                    Text("Tags: " + spec.tags.joinToString(), color = CielColors.Muted)
                }
                CielPanel(title = "Ciel's look in this theme") {
                    Text(if (hasArt) "Using your own artwork for this theme." else "Using the crystal core. Ciel doesn't come with character artwork — you can add your own original art for this theme.", color = CielColors.Text)
                    Text("Art brief: ${spec.avatarBrief}", color = CielColors.Muted)
                    Row {
                        TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (hasArt) "Replace artwork" else "Add artwork") }
                        if (hasArt) TextButton(onClick = { AvatarStore.remove(context, t.name) }) { Text("Use crystal core", color = CielColors.Muted) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onApply, modifier = Modifier.weight(1f)) { Text(if (current.theme == t) "In use" else "Apply") }
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                }
            }
        }
    }
}

/** Colours, intensity, motion, accessibility, performance, auto theme, export/import. */
@Composable
fun ThemeSettingsScreen() {
    val graph = CielApplication.graph
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by graph.settings.flow.collectAsStateWithLifecycle()
    val a = settings.appearance
    val p = a.prefs
    val fx = rememberEffects()
    fun update(t: (Appearance) -> Appearance) = scope.launch { graph.settings.update { it.copy(appearance = t(it.appearance)) } }
    fun prefs(t: (ThemePrefs) -> ThemePrefs) = update { it.copy(prefs = t(it.prefs)) }
    var importText by remember { mutableStateOf<String?>(null) }
    var importNote by remember { mutableStateOf<String?>(null) }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importText = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().take(64_001).toByteArray().decodeToString() } }.getOrNull()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Theme settings", style = MaterialTheme.typography.titleLarge, color = CielColors.Text)
        if (fx.reasons.isNotEmpty()) Text("Effects reduced right now: " + fx.reasons.joinToString(), color = CielColors.Amber)
        CielPanel(title = "Colour") {
            Text("Accent", color = CielColors.Text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColourDot(null, a.accent == null && a.customAccent == null, "Theme's own") { update { it.copy(accent = null, customAccent = null) } }
                dev.ciel.app.design.AccentColor.values().forEach { ac -> ColourDot(ac.argb, a.accent == ac && a.customAccent == null, ac.label) { update { it.copy(accent = ac, customAccent = null) } } }
            }
            var hue by remember { mutableStateOf(200f) }
            Text("Custom colour", color = CielColors.Text)
            Slider(hue, { hue = it }, valueRange = 0f..360f, onValueChangeFinished = {
                val rgb = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.65f, if (a.theme.spec.palette.isLight) 0.55f else 0.95f))
                update { it.copy(customAccent = rgb.toLong() and 0xFFFFFFFFL) }
            })
        }
        CielPanel(title = "Effects") {
            LabeledSlider("Effects intensity", a.glow, 0f..1f) { v -> update { it.copy(glow = v) } }
            LabeledSlider("Particle density", a.particles, 0f..1f) { v -> update { it.copy(particles = v) } }
            LabeledSlider("Animation speed", a.ringSpeed, 0.25f..2f) { v -> update { it.copy(ringSpeed = v) } }
            LabeledSlider("Panel transparency", a.transparency, 0f..1f) { v -> update { it.copy(transparency = v) } }
            Text("Corners", color = CielColors.Text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = p.corner == null, onClick = { prefs { it.copy(corner = null) } }, label = { Text("Theme's own") })
                CornerStyle.values().forEach { c -> FilterChip(selected = p.corner == c, onClick = { prefs { it.copy(corner = c) } }, label = { Text(c.name.lowercase()) }) }
            }
            Text("Avatar", color = CielColors.Text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { AvatarStyle.values().forEach { s -> FilterChip(selected = p.avatarStyle == s, onClick = { prefs { it.copy(avatarStyle = s) } }, label = { Text(s.label) }) } }
            Text("Strength per state", color = CielColors.Text)
            listOf(SceneState.IDLE, SceneState.LISTENING, SceneState.PROCESSING, SceneState.SPEAKING).forEach { s ->
                LabeledSlider(s.name.lowercase().replaceFirstChar { it.uppercase() }, p.stateIntensity[s] ?: 1f, 0f..1.5f) { v -> prefs { it.copy(stateIntensity = it.stateIntensity + (s to v)) } }
            }
        }
        CielPanel(title = "Performance") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { PerformancePreset.values().forEach { pr -> FilterChip(selected = p.preset == pr, onClick = { prefs { it.copy(preset = pr) } }, label = { Text(pr.label) }) } }
            Text(p.preset.explain, color = CielColors.Muted)
            if (p.preset == PerformancePreset.CUSTOM) {
                Text("Frame rate", color = CielColors.Text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf(0 to "System", 30 to "30 fps", 60 to "60 fps").forEach { (v, l) -> FilterChip(selected = p.fpsCap == v, onClick = { prefs { it.copy(fpsCap = v) } }, label = { Text(l) }) } }
                Text("Animation quality", color = CielColors.Text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { AnimationQuality.values().forEach { q -> FilterChip(selected = p.quality == q, onClick = { prefs { it.copy(quality = q) } }, label = { Text(q.name.lowercase()) }) } }
                Toggle("Ambient background motion", p.ambientMotion) { v -> prefs { it.copy(ambientMotion = v) } }
                Toggle("Particles", p.particlesOn) { v -> prefs { it.copy(particlesOn = v) } }
            }
            Toggle("Use less when battery saver is on", p.reduceOnBatterySaver) { v -> prefs { it.copy(reduceOnBatterySaver = v) } }
            Toggle("Use less when the phone is warm", p.reduceOnHeat) { v -> prefs { it.copy(reduceOnHeat = v) } }
        }
        CielPanel(title = "Accessibility") {
            Text("Motion", color = CielColors.Text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { MotionPreference.values().forEach { m -> FilterChip(selected = p.motion == m, onClick = { prefs { it.copy(motion = m) } }, label = { Text(m.label) }) } }
            Toggle("High contrast", p.highContrast) { v -> prefs { it.copy(highContrast = v) } }
            Toggle("Solid panels (no transparency)", p.opaquePanels) { v -> prefs { it.copy(opaquePanels = v) } }
            Text("Status always shows a symbol (check, warning) as well as colour.", color = CielColors.Muted, style = MaterialTheme.typography.labelSmall)
        }
        CielPanel(title = "Day & night theme (optional)") {
            Toggle("Switch themes by time of day", p.auto.enabled) { v -> prefs { it.copy(auto = it.auto.copy(enabled = v)) } }
            if (p.auto.enabled) {
                Text("Day (from %02d:00): %s".format(p.auto.dayStartHour, ThemeRegistry.of(p.auto.dayTheme).title), color = CielColors.Text)
                ThemePickerRow(p.auto.dayTheme) { id -> prefs { it.copy(auto = it.auto.copy(dayTheme = id)) } }
                Slider(p.auto.dayStartHour.toFloat(), { v -> prefs { it.copy(auto = it.auto.copy(dayStartHour = v.toInt())) } }, valueRange = 0f..23f, steps = 22)
                Text("Night (from %02d:00): %s".format(p.auto.nightStartHour, ThemeRegistry.of(p.auto.nightTheme).title), color = CielColors.Text)
                ThemePickerRow(p.auto.nightTheme) { id -> prefs { it.copy(auto = it.auto.copy(nightTheme = id)) } }
                Slider(p.auto.nightStartHour.toFloat(), { v -> prefs { it.copy(auto = it.auto.copy(nightStartHour = v.toInt())) } }, valueRange = 0f..23f, steps = 22)
                Text("Uses only the clock — no location.", color = CielColors.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        CielPanel(title = "Share your setup") {
            Text("Export saves your theme, colours and settings as a small text file. Import checks it before using anything.", color = CielColors.Muted)
            Row {
                TextButton(onClick = {
                    val text = ThemeConfigCodec.encode(ThemeConfig(a.theme.name, a.customAccent ?: a.accent?.argb?.toLong()?.and(0xFFFFFFFFL), a.glow, a.particles, a.transparency, a.ringSpeed, p))
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        .putExtra(Intent.EXTRA_SUBJECT, "Ciel theme — ${a.theme.title}"), "Export theme").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }) { Text("Export") }
                TextButton(onClick = { openFile.launch("*/*") }) { Text("Import file") }
                TextButton(onClick = { importText = "" }) { Text("Paste") }
            }
            importNote?.let { Text(it, color = CielColors.Text) }
        }
    }

    importText?.let { initial ->
        var text by remember { mutableStateOf(initial) }
        AlertDialog(onDismissRequest = { importText = null }, title = { Text("Import a theme") },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().height(180.dp), label = { Text("Paste the exported text") }) },
            confirmButton = { TextButton(onClick = {
                when (val r = ThemeConfigCodec.decode(text)) {
                    is ThemeConfigCodec.ImportResult.Ok -> { val c = r.config
                        update { it.copy(theme = ThemeStyle.fromId(c.theme), accent = null, customAccent = c.accent, glow = c.intensity, particles = c.particles, transparency = c.transparency, ringSpeed = c.speed,
                            prefs = c.prefs.copy(favourites = (it.prefs.favourites + c.prefs.favourites).distinct(), recents = it.prefs.recents)) }
                        importNote = "Imported ${ThemeRegistry.of(c.theme).title}."; importText = null }
                    is ThemeConfigCodec.ImportResult.Rejected -> importNote = r.reason
                }
            }) { Text("Import") } },
            dismissButton = { TextButton(onClick = { importText = null }) { Text("Cancel") } })
    }
}

@Composable
private fun ColourDot(argb: Int?, selected: Boolean, label: String, onClick: () -> Unit) {
    Box(Modifier.size(34.dp).background(argb?.let { Color(it) } ?: CielColors.Cyan.copy(alpha = 0.25f), CircleShape)
        .border(if (selected) 3.dp else 1.dp, if (selected) CielColors.Text else CielColors.PanelBorder, CircleShape)
        .clickable(onClick = onClick).semantics { contentDescription = label + if (selected) ", selected" else "" })
}

@Composable
private fun ThemePickerRow(selected: String, onPick: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ThemeRegistry.all.forEach { t -> FilterChip(selected = t.id == selected, onClick = { onPick(t.id) }, label = { Text(t.title, style = MaterialTheme.typography.labelSmall) }) }
    }
}
