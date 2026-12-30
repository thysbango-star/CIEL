package dev.ciel.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import dev.ciel.app.design.AnimationLevel
import dev.ciel.app.design.CielDesign
import dev.ciel.app.ui.theme.CielColors
import dev.ciel.app.ui.theme.LocalLook
import dev.ciel.engine.CielState
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The central visualisation: Ciel's crystal, with rings matching the active layout. */
@Composable
fun CielVisual(state: CielState, level: Float, modifier: Modifier = Modifier, offline: Boolean = false, progress: Float? = null) {
    CrystalCore(state, level, modifier, offline = offline, progress = progress)
}

/** Panel shape per design: soft for Ciel/Sage, cut corners for Raphael. */
@Composable
fun panelShape(): Shape = when (LocalLook.current.design) {
    CielDesign.RAPHAEL -> CutCornerShape(topStart = 10.dp, bottomEnd = 10.dp)
    CielDesign.MODERN -> LocalLook.current.appearance.prefs.corner?.let { RoundedCornerShape(maxOf(it.radiusDp, 8).dp) } ?: RoundedCornerShape(24.dp)
    else -> LocalLook.current.appearance.let { a -> RoundedCornerShape((a.prefs.corner ?: a.theme.spec.corners).radiusDp.dp) }
}

/** Translucent "system window" panel used throughout the interface. */
@Composable
fun CielPanel(modifier: Modifier = Modifier, title: String? = null, accent: Color = CielColors.PanelBorder, content: @Composable ColumnScope.() -> Unit) {
    val design = LocalLook.current.design
    val shape = panelShape()
    if (design == CielDesign.MODERN) {
        // Modern card: soft solid surface, hairline edge, generous padding, quiet heading.
        Column(
            modifier.fillMaxWidth().background(modernCard(), shape).border(0.5.dp, CielColors.PanelBorder.copy(alpha = 0.45f), shape).padding(18.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        ) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, color = CielColors.Text, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
        return
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(CielColors.Panel, shape)
            .border(if (design == CielDesign.GREAT_SAGE) 0.5.dp else 1.dp, accent, shape)
            .padding(14.dp)
    ) {
        if (title != null) {
            val label = when (design) {
                CielDesign.RAPHAEL -> "▸ ${title.uppercase()}"
                CielDesign.GREAT_SAGE -> title
                else -> "« $title »"
            }
            Text(label, style = if (design == CielDesign.GREAT_SAGE) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelSmall,
                color = CielColors.Cyan, modifier = Modifier.padding(bottom = 6.dp))
        }
        content()
    }
}

/** Anime-style system notification line, e.g. «Notice» Skill Research activated. */
@Composable
fun SystemNotice(kind: String, text: String, color: Color = CielColors.Cyan, modifier: Modifier = Modifier) {
    val design = LocalLook.current.design
    if (design == CielDesign.MODERN) {
        Row(modifier.fillMaxWidth().background(modernCard(), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(color, androidx.compose.foundation.shape.CircleShape))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = CielColors.Text, modifier = Modifier.padding(start = 10.dp))
        }
        return
    }
    val label = when (design) {
        CielDesign.RAPHAEL -> "[$kind] $text"
        CielDesign.GREAT_SAGE, CielDesign.MODERN -> text
        else -> "«$kind» $text"
    }
    Box(modifier.fillMaxWidth().background(color.copy(alpha = 0.08f), RoundedCornerShape(8.dp)).border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}


/** Card colour for the modern layout: the theme's panel made nearly solid so text always reads well. */
@Composable
fun modernCard(): Color {
    val p = LocalLook.current.palette
    val base = Color(p.surface)
    return if (p.isLight) Color.White.copy(alpha = 0.78f) else androidx.compose.ui.graphics.lerp(base, Color(p.accent), 0.06f).copy(alpha = 0.86f)
}
