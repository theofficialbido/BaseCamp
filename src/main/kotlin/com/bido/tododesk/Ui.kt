package com.bido.tododesk

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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

val Indigo = Color(0xFF4553C4)
val Teal = Color(0xFF00897B)
val Good = Color(0xFF2E9E6B)
val Warn = Color(0xFFD99A1E)
val Bad = Color(0xFFD64545)

private val Light = lightColorScheme(
    primary = Indigo, secondary = Teal,
    background = Color(0xFFF4F5FA), surface = Color.White,
    surfaceVariant = Color(0xFFE8EAF6), onSurfaceVariant = Color(0xFF5F6477),
    outlineVariant = Color(0xFFE1E4F0),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9FA8F0), onPrimary = Color(0xFF10131A), secondary = Color(0xFF4DB6AC),
    background = Color(0xFF10131A), surface = Color(0xFF1B1F2A),
    surfaceVariant = Color(0xFF2A2F3E), onSurfaceVariant = Color(0xFFA6ABBD),
    outlineVariant = Color(0xFF30364A),
)

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val scheme = if (dark) Dark else Light
    MaterialTheme(colorScheme = scheme, typography = AppTypography) {
        // Text without its own color takes this one; without it Compose falls back to black, unreadable in dark mode.
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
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
        drawPath(p, Teal, style = Stroke(width = w * 0.065f, cap = StrokeCap.Round))
    }
}

@Composable
fun GradientHeader(modifier: Modifier = Modifier, colors: List<Color> = listOf(Indigo, Teal), content: @Composable () -> Unit) {
    Box(
        modifier
            .fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp)
            .background(
                Brush.linearGradient(colors),
                RoundedCornerShape(24.dp),
            )
            .padding(horizontal = 28.dp, vertical = 22.dp),
    ) { content() }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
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
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(bottom = 8.dp),
    )
}

@Composable
fun Subtle(text: String, modifier: Modifier = Modifier, size: Int = 13) {
    Text(text, fontSize = size.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
fun HeaderStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .background(Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
            .padding(vertical = 14.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text(label, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun Bar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        strokeCap = StrokeCap.Round,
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

/** Slightly tighter, heavier headings than the Material defaults, so pages scan faster. */
private val AppTypography = androidx.compose.material3.Typography(
    titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleMedium = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
    bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 15.sp),
    bodyMedium = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
)
