package com.dotroo.delete.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dotroo.delete.domain.QueueIcon
import com.dotroo.delete.ui.theme.Dotroo

// ---------------------------------------------------------------------------------------------------------------
// Surfaces
// ---------------------------------------------------------------------------------------------------------------

/**
 * The app's card: white on the pale canvas with a wide, very soft shadow. In dark mode the shadow is invisible, so a
 * hairline border does the separating instead.
 */
@Composable
fun Modifier.softCard(radius: Dp = 28.dp, elevation: Dp = 16.dp, color: Color = Dotroo.colors.surface): Modifier {
    val c = Dotroo.colors
    val shape = RoundedCornerShape(radius)
    return this
        .then(
            if (c.isDark) Modifier
            else Modifier.shadow(elevation, shape, clip = false, ambientColor = Color(0x14101024), spotColor = Color(0x24101024)),
        )
        .clip(shape)
        .background(color)
        .then(if (c.isDark) Modifier.border(1.dp, c.outline, shape) else Modifier)
}

/** Icon-tile gradients, taken from the reference's green / orange / blue squircles. */
object TileColors {
    val Green = Color(0xFFA5E04A) to Color(0xFF2BC24D)
    val Orange = Color(0xFFFFB02E) to Color(0xFFFF5F2E)
    val Blue = Color(0xFF4CD3FF) to Color(0xFF2F7BFF)
    val Purple = Color(0xFFB8A2FF) to Color(0xFF6C5CE7)
    val Pink = Color(0xFFFF8EBB) to Color(0xFFEF3F7E)
    val Teal = Color(0xFF55E6C4) to Color(0xFF12A6C9)
    val Slate = Color(0xFF8C97B2) to Color(0xFF515C78)
}

fun QueueIcon.tile(): Pair<Color, Color> = when (this) {
    QueueIcon.SCREENSHOT -> TileColors.Green
    QueueIcon.VIDEO -> TileColors.Orange
    QueueIcon.WHATSAPP -> TileColors.Teal
    QueueIcon.CHAT -> TileColors.Blue
    QueueIcon.DOWNLOAD -> TileColors.Purple
    QueueIcon.SIMILAR -> TileColors.Pink
    QueueIcon.SHUFFLE -> TileColors.Orange
    QueueIcon.CALENDAR -> TileColors.Pink
    QueueIcon.FOLDER -> TileColors.Slate
    QueueIcon.MONTH -> TileColors.Blue
    QueueIcon.ALL -> TileColors.Purple
}

fun QueueIcon.vector(): ImageVector = when (this) {
    QueueIcon.ALL -> Icons.Rounded.PhotoLibrary
    QueueIcon.MONTH -> Icons.Rounded.CalendarMonth
    QueueIcon.SCREENSHOT -> Icons.Rounded.Smartphone
    QueueIcon.VIDEO -> Icons.Rounded.Videocam
    QueueIcon.WHATSAPP, QueueIcon.CHAT -> Icons.Rounded.Chat
    QueueIcon.DOWNLOAD -> Icons.Rounded.Download
    QueueIcon.SHUFFLE -> Icons.Rounded.Shuffle
    QueueIcon.SIMILAR -> Icons.Rounded.ContentCopy
    QueueIcon.CALENDAR -> Icons.Rounded.Collections
    QueueIcon.FOLDER -> Icons.Rounded.Folder
}

/** A glossy gradient squircle with a white glyph and a tinted glow, like the reference's Ride / Food / Package tiles. */
@Composable
fun GradientTile(icon: ImageVector, colors: Pair<Color, Color>, modifier: Modifier = Modifier, size: Dp = 64.dp) {
    val shape = RoundedCornerShape(size * 0.34f)
    Box(
        modifier
            .size(size)
            .shadow(14.dp, shape, clip = false, ambientColor = colors.second.copy(alpha = 0.22f), spotColor = colors.second.copy(alpha = 0.40f))
            .clip(shape)
            .background(Brush.linearGradient(listOf(colors.first, colors.second)))
            // A faint sheen along the top edge for the glossy look.
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent), endY = 80f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.46f))
    }
}

/** A round white button with a soft shadow, optionally with a red count badge. */
@Composable
fun CircleButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp, badge: Int = 0) {
    val c = Dotroo.colors
    Box(modifier.size(size)) {
        Box(
            Modifier.size(size).softCard(size / 2, elevation = 12.dp).clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, description, tint = c.text, modifier = Modifier.size(size * 0.46f)) }
        if (badge > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape).background(c.delete),
                contentAlignment = Alignment.Center,
            ) { FixedSpaceText(1f) { Text(if (badge > 99) "99+" else "$badge", style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp), color = Color.White) } }
        }
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Text and layout helpers
// ---------------------------------------------------------------------------------------------------------------

/**
 * Limits how far large system text grows, for the few labels that live in a fixed-size shape (a ring, a badge, a
 * navigation tab) and would otherwise be cut off. Everything else should wrap instead.
 */
@Composable
fun FixedSpaceText(maxScale: Float = 1.3f, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    if (d.fontScale <= maxScale) content()
    else CompositionLocalProvider(LocalDensity provides Density(d.density, maxScale), content = content)
}

/** Small overline above a large title, as in "October 27, 2025 / Welcome Back". */
@Composable
fun PageHeader(overline: String, title: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    val c = Dotroo.colors
    Row(modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(overline, style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Text(title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = c.text)
        }
        trailing()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Dotroo.colors.text, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodySmall, color = Dotroo.colors.muted)
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, textColor: Color = Color.White) {
    Box(modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = textColor, maxLines = 1)
    }
}

/** Filter-style chip, like the reference's "1d 1w 1m" row: dark when selected, quiet when not. */
@Composable
fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Dotroo.colors
    Box(
        modifier.clip(RoundedCornerShape(50)).background(if (selected) c.accent else c.surfaceHigh).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge, color = if (selected) c.onAccent else c.muted, maxLines = 1) }
}

/** Primary action: a black pill (white in dark mode), like "Get in touch" and "Checkout" in the reference. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = Dotroo.colors.accent,
    content: Color = Dotroo.colors.onAccent,
    icon: ImageVector? = null,
    trailingArrow: Boolean = false,
) {
    val c = Dotroo.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp) // grows when large system text needs a second line
            .clip(RoundedCornerShape(28.dp))
            .background(if (enabled) container else c.surfaceHigh)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (enabled) content else c.muted
        if (icon != null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, color = tint, textAlign = TextAlign.Center)
        if (trailingArrow) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = tint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Dotroo.colors.text) {
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.titleMedium, color = color, textAlign = TextAlign.Center) }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Dotroo.colors.text) {
    Column(
        modifier.softCard(24.dp, elevation = 12.dp).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = valueColor, maxLines = 1)
        Text(label, style = MaterialTheme.typography.bodySmall, color = Dotroo.colors.muted)
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Motion helpers
// ---------------------------------------------------------------------------------------------------------------

/** Text whose characters roll like an odometer whenever they change. */
@Composable
fun RollingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, animate: Boolean = true) {
    Row(modifier) {
        val n = text.length
        text.forEachIndexed { i, ch ->
            // Keyed from the right so a growing number keeps its existing digits in place.
            key(n - 1 - i) {
                if (animate) {
                    AnimatedContent(
                        targetState = ch,
                        transitionSpec = {
                            (slideInVertically(tween(320, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200))) togetherWith
                                (slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(160)))
                        },
                        label = "digit",
                    ) { c -> Text(c.toString(), style = style, color = color, maxLines = 1) }
                } else {
                    Text(ch.toString(), style = style, color = color, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    size: Dp,
    stroke: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    track: Color = Dotroo.colors.surfaceHigh,
    content: @Composable () -> Unit = {},
) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "ring")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val s = stroke.toPx()
            val inset = s / 2
            val arc = Size(this.size.width - s, this.size.height - s)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = Stroke(s, cap = StrokeCap.Round))
            if (p > 0.001f) drawArc(color, -90f, 360f * p, false, Offset(inset, inset), arc, style = Stroke(s, cap = StrokeCap.Round))
        }
        FixedSpaceText(content = content)
    }
}

/** Counts up from zero once, used for the end-of-session payoff. */
@Composable
fun rememberCountUp(target: Long, durationMs: Int = 900): Long {
    val anim = remember { Animatable(0f) }
    LaunchedEffect(target) { anim.animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing)) }
    return (target * anim.value).toLong()
}
