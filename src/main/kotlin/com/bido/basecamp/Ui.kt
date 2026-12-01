package com.bido.basecamp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.basecamp.theme.ThemeChoice
import com.bido.basecamp.theme.Themes

// The ToDo progress statuses (on track, slightly behind, behind). Status colours are semantic: they never follow the theme.
val Good = Color(0xFF2E9E6B)
val Warn = Color(0xFFD99A1E)
val Bad = Color(0xFFD64545)

/** The theme's accent: charts, links and selection (it was a fixed indigo before themes). */
val ThemePrimary: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.primary

/** The theme's second colour: ToDo's "done" series and the heatmap. */
val ThemeSecondary: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.secondary

/**
 * The whole app's theme, the same engine as the Budget phone app (theme/Themes.kt): [choice] picks light, dark or the
 * Windows setting and the colour theme (a preset or a custom accent). Every screen reads it through
 * MaterialTheme.colorScheme, [LocalBrand] (the banner gradient) and [LocalDark].
 */
@Composable
fun AppTheme(choice: ThemeChoice, dark: Boolean, content: @Composable () -> Unit) {
    val spec = remember(choice.preset, choice.accent, choice.bannerStart, choice.bannerEnd) { Themes.resolve(choice) }
    val scheme = remember(spec, dark) { spec.scheme(dark).toColorScheme(dark) }
    val brand = remember(spec, dark) { brandOf(spec, dark) }
    CompositionLocalProvider(LocalBrand provides brand, LocalDark provides dark) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes) {
            // Text without its own color takes this one; without it Compose falls back to black, unreadable in dark mode.
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
        }
    }
}

fun TrackStatus.color(): Color = when (this) {
    TrackStatus.ON_TRACK -> Good
    TrackStatus.SLIGHTLY_BEHIND -> Warn
    TrackStatus.BEHIND -> Bad
    TrackStatus.NOT_STARTED, TrackStatus.NO_PLAN -> Color(0xFF7C8294)
}

/** The same icon as the phone app: a white rounded card with a teal check on an indigo-teal gradient. */
class AppIconPainter : Painter() {
    override val intrinsicSize: Size = Size(256f, 256f)

    override fun DrawScope.onDraw() {
        val w = size.width
        drawRoundRect(
            brush = Brush.linearGradient(listOf(Color(0xFF4F5FD0), Color(0xFF00A58E)), Offset.Zero, Offset(w, w)),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.22f),
        )
        val c = w * 0.28f
        drawRoundRect(
            color = Color.White,
            topLeft = Offset(c, c),
            size = Size(w - 2 * c, w - 2 * c),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.09f),
        )
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.37f, w * 0.52f)
            lineTo(w * 0.46f, w * 0.61f)
            lineTo(w * 0.63f, w * 0.41f)
        }
        drawPath(p, Color(0xFF00897B), style = Stroke(width = w * 0.065f, cap = StrokeCap.Round))
    }
}

/**
 * The banner at the top of a page, in the theme's gradient (white text on it stays readable in every theme).
 * [BrandHeader] is the phone-style version with a title, subtitle, back arrow and actions; this one takes any content.
 */
@Composable
fun GradientHeader(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth().padding(start = Spacing.xl, end = Spacing.xl, top = 20.dp)
            .background(LocalBrand.current.gradient, RoundedCornerShape(Corners.banner))
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) { content() }
}

/** The plain card every section sits on: the phone's AppCard (20 dp corners, a hairline, no shadow) with padding. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(Corners.card),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(18.dp)) { content() }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.padding(bottom = 8.dp),
    )
}

@Composable
fun Subtle(text: String, modifier: Modifier = Modifier, size: Int = 13) {
    Text(text, fontSize = size.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** A quiet figure-over-label on the banner (the phone's HeaderTile). */
@Composable
fun HeaderStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(Corners.tile))
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = OnBanner, style = MaterialTheme.typography.headlineSmall)
        Text(label, color = OnBannerMuted, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        color = color,
        trackColor = color.copy(alpha = 0.16f),
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
fun StatusPill(status: TrackStatus) {
    Row(
        Modifier
            .background(Color.White, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(status.color(), CircleShape))
        Text(
            status.label,
            color = Color(0xFF1B1F2A),
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
fun ScreenColumn(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
}
