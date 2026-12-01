package com.bido.basecamp

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.basecamp.theme.SchemeColors
import com.bido.basecamp.theme.ThemeSpec
import com.bido.basecamp.theme.Themes

// The Budget phone app's design system (its ui/Theme.kt), adapted to the desktop: the same colours, type scale, spacing,
// corners and building blocks, so BaseCamp reads as the same family. Hover states and a hand cursor stand in for touch.

/** The theme's brand colours that are not Material roles: the banner gradient's two stops. Read with `LocalBrand.current`. */
@Immutable
data class Brand(val bannerStart: Color, val bannerEnd: Color, val accentOnWhite: Color, val dark: Boolean) {
    val gradient: Brush = Brush.linearGradient(listOf(bannerStart, bannerEnd))
}

fun brandOf(spec: ThemeSpec, dark: Boolean) = Brand(Color(spec.bannerStart), Color(spec.bannerEnd), Color(spec.light.primary), dark)

val LocalBrand = staticCompositionLocalOf { brandOf(Themes.EMERALD, dark = false) }

/** Whether the app is drawing dark right now (the phone asks Android; here [AppTheme] says). */
val LocalDark = staticCompositionLocalOf { false }

/** Text on the banner: the main colour, and a muted one for secondary lines (≥ 4.5:1 on every theme's gradient). */
val OnBanner = Color(Themes.ON_BANNER)
val OnBannerMuted = Color.White.copy(alpha = Themes.ON_BANNER_MUTED_ALPHA)

fun SchemeColors.toColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = Color(primary), onPrimary = Color(onPrimary),
        primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
        inversePrimary = Color(if (dark) primaryContainer else primary),
        secondary = Color(secondary), onSecondary = Color(onSecondary),
        secondaryContainer = Color(secondaryContainer), onSecondaryContainer = Color(onSecondaryContainer),
        tertiary = Color(tertiary), onTertiary = Color(onTertiary),
        tertiaryContainer = Color(tertiaryContainer), onTertiaryContainer = Color(onTertiaryContainer),
        error = Color(error), onError = Color(onError),
        background = Color(background), onBackground = Color(onBackground),
        surface = Color(surface), onSurface = Color(onSurface),
        surfaceVariant = Color(surfaceVariant), onSurfaceVariant = Color(onSurfaceVariant),
        surfaceTint = Color(primary),
        outline = Color(outline), outlineVariant = Color(outlineVariant),
        surfaceBright = Color(if (dark) surfaceContainerHighest else surface),
        surfaceDim = Color(if (dark) background else surfaceContainerHighest),
        surfaceContainerLowest = Color(surfaceContainerLowest), surfaceContainerLow = Color(surfaceContainerLow),
        surfaceContainer = Color(surfaceContainer), surfaceContainerHigh = Color(surfaceContainerHigh),
        surfaceContainerHighest = Color(surfaceContainerHighest),
    )
}

/** The phone's type scale: display for the one hero number, title for headers, body for sentences, label for chips. */
private val Base = Typography()
val AppTypography = Typography(
    displaySmall = Base.displaySmall.copy(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp, fontFeatureSettings = "tnum"),
    headlineSmall = Base.headlineSmall.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = Base.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.sp),
    titleSmall = Base.titleSmall.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = Base.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = Base.labelLarge.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = Base.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = Base.labelSmall.copy(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

/** Spacing on a 4/8 dp grid; pages use [screen] at the sides (wider than the phone's 16) and [md] between cards. */
object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val screen = 24.dp
}

/** Corner radii: cards 20, tiles and fields 16, chips 12, banner 28. */
object Corners {
    val card = 20.dp
    val tile = 16.dp
    val chip = 12.dp
    val banner = 28.dp
}

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(Corners.chip),
    medium = RoundedCornerShape(Corners.tile),
    large = RoundedCornerShape(Corners.card),
    extraLarge = RoundedCornerShape(28.dp),
)

// ---- semantic colours: the same in every theme (Themes.INCOME / OVER / WATCH), so they always mean the same thing ----

@Composable @ReadOnlyComposable
fun incomeColor(): Color = Color(if (LocalDark.current) Themes.INCOME.second else Themes.INCOME.first)

/** The soft coral for negative amounts and "over". */
@Composable @ReadOnlyComposable
fun negativeColor(): Color = Color(if (LocalDark.current) Themes.OVER.second else Themes.OVER.first)

@Composable @ReadOnlyComposable
fun watchColor(): Color = Color(if (LocalDark.current) Themes.WATCH.second else Themes.WATCH.first)

/** A transfer between your own accounts: neither income nor spending, so a neutral grey. */
@Composable @ReadOnlyComposable
fun transferColor(): Color = if (LocalDark.current) Color(0xFFB0BEC5) else Color(0xFF607D8B)

/** OK is green, WATCH amber, OVER and UNPLANNED a soft coral (the phone's statusColor). */
@Composable @ReadOnlyComposable
fun statusColor(status: String): Color = when (status) {
    "OVER", "UNPLANNED" -> negativeColor()
    "WATCH" -> watchColor()
    else -> incomeColor()
}

/** Status colours that stay readable on the banner: soft coral for over, warm yellow for watch. */
fun onBannerStatus(status: String): Color = when (status) {
    "OVER", "UNPLANNED" -> Color(Themes.CORAL_ON_BANNER)
    "WATCH" -> Color(Themes.WATCH_ON_BANNER)
    else -> Color.White
}

/** The banner gradient of the current theme. */
val HeaderGradient: Brush
    @Composable @ReadOnlyComposable get() = LocalBrand.current.gradient

/** A hand cursor and a hover flag for anything clickable, since a mouse has no ripple to tell it apart. */
@Composable
fun Modifier.hoverClick(enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier {
    if (!enabled) return this
    return this.pointerHoverIcon(PointerIcon.Hand).clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
}

/**
 * The phone's gradient banner as a desktop page header: a [title] (and [subtitle]), a back arrow with [onBack], small
 * round [actions] on the right, and whatever the page shows inside ([content]).
 */
@Composable
fun BrandHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(start = Spacing.screen, end = Spacing.screen, top = 20.dp)
            .background(HeaderGradient, RoundedCornerShape(Corners.banner))
            .padding(start = if (onBack != null) Spacing.md else 28.dp, end = Spacing.lg, top = Spacing.md, bottom = 22.dp),
    ) {
        Row(Modifier.heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) HeaderAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back (Esc)", onBack)
            Column(Modifier.weight(1f).padding(start = if (onBack != null) Spacing.sm else 0.dp, end = Spacing.sm)) {
                Text(
                    title, color = OnBanner, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                subtitle?.let { Text(it, color = OnBannerMuted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically, content = actions)
        }
        Column(Modifier.padding(start = if (onBack != null) 16.dp else 0.dp, end = Spacing.sm), content = content)
    }
}

/** A compact round icon button for the banner. */
@Composable
fun HeaderAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White.copy(alpha = 0.14f), contentColor = OnBanner),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

/** The slim progress bar used on the banner. */
@Composable
fun HeaderProgress(fraction: Float, color: Color = Color.White, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
        color = color,
        trackColor = Color.White.copy(alpha = 0.22f),
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** The rounded progress bar used inside cards. */
@Composable
fun CardProgress(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
        color = color,
        trackColor = color.copy(alpha = 0.16f),
        strokeCap = StrokeCap.Round,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** One quiet line of figures joined with " · ", e.g. "0 in · 620 out · 32 days left". */
@Composable
fun StatLine(
    parts: List<String>, modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant, style: TextStyle = MaterialTheme.typography.bodySmall,
) {
    Text(parts.filter { it.isNotBlank() }.joinToString(" · "), modifier = modifier, color = color, style = style)
}

/** The header above a group of cards, with one optional quiet text action on the right (e.g. "History"). */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (action != null && onAction != null) {
            TextButton(
                onClick = onAction, contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            ) { Text(action, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}

/**
 * The plain card every list item sits on: 20 dp corners, no shadow, a hairline edge. With [onClick] it is a button:
 * the hairline takes the accent and the surface lifts a little while the mouse is over it.
 */
@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, clickLabel: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(Corners.card)
    val source = remember { MutableInteractionSource() }
    // Only clickable cards light up, so the others skip the hover collector (a coroutine per card in long lists).
    val hovered = if (onClick != null) source.collectIsHoveredAsState().value else false
    val scheme = MaterialTheme.colorScheme
    val lit = hovered
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (lit) scheme.surfaceContainerLow else scheme.surface)
            .border(BorderStroke(1.dp, if (lit) scheme.primary.copy(alpha = 0.55f) else scheme.outlineVariant), shape)
            .then(if (onClick != null) Modifier.hoverable(source).then(Modifier.hoverClick(label = clickLabel, onClick = onClick)) else Modifier),
        content = content,
    )
}

/** An icon in a soft circle of its own colour: the building block for category, account and notice badges. */
@Composable
fun TonalIcon(icon: ImageVector, tint: Color, size: Dp = 40.dp, iconSize: Dp = size * 0.55f, contentDescription: String? = null) {
    Box(Modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** A small coloured pill, e.g. a category's status. */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = modifier.background(color.copy(alpha = 0.14f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = Spacing.xs),
    )
}

/** One line that shrinks (down to [minFontSize]) rather than wrap or cut off, for figures in narrow tiles. */
@Composable
fun FitText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleSmall,
    color: Color = Color.Unspecified,
    minFontSize: TextUnit = 10.sp,
) {
    var size by remember(text, style) { mutableStateOf(style.fontSize) }
    var ready by remember(text, style) { mutableStateOf(false) }
    Text(
        text, color = color, style = style.copy(fontSize = size, lineHeight = TextUnit.Unspecified), maxLines = 1, softWrap = false,
        modifier = modifier.drawWithContent { if (ready) drawContent() },
        onTextLayout = { r ->
            if (r.hasVisualOverflow && size.value > minFontSize.value) size = (size.value * 0.9f).coerceAtLeast(minFontSize.value).sp
            else ready = true
        },
    )
}

/** A dot and a label, for legends. */
@Composable
fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.width(Spacing.xs))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
