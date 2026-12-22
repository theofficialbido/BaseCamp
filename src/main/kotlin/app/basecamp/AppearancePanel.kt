package app.basecamp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.basecamp.theme.ThemeMode
import app.basecamp.theme.ThemeSpec
import app.basecamp.theme.Themes

/**
 * Settings, Appearance: the same choices as the phone's Appearance screen (mode, the eight presets, a custom accent)
 * plus "Follow my phone's theme", on by default, which uses the theme the Budget phone sends with every sync.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearancePanel(app: AppState) {
    val s = app.settings
    val following = app.themeFromPhone
    val phone = app.budget?.theme
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("Appearance")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Follow my phone's theme", style = MaterialTheme.typography.titleSmall)
                Subtle(
                    when {
                        !s.followPhoneTheme -> "Off: BaseCamp uses the choices below."
                        phone == null -> "On, but the Budget phone has not sent a theme yet (it needs app 1.20 or later), so BaseCamp uses the choices below."
                        following -> "On: using the phone's " + phoneThemeName(phone.preset) + " theme" +
                            (phone.mode?.let { ", " + it.label.lowercase() + " mode" } ?: "") + ". It changes when the phone's does."
                        else -> "On, but the phone's theme could not be read, so BaseCamp uses the choices below."
                    },
                    size = 12,
                )
            }
            Switch(checked = s.followPhoneTheme, onCheckedChange = { app.setFollowPhoneTheme(it) }, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand))
        }

        val dim = following
        Column(Modifier.padding(top = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("Mode", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ThemeMode.values().forEach { m ->
                    FilterChip(
                        selected = s.theme == m, onClick = { app.setTheme(m) }, label = { Text(m.label) },
                        enabled = !dim, modifier = if (dim) Modifier else Modifier.pointerHoverIcon(PointerIcon.Hand),
                    )
                }
            }
            Text("Colour theme", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = Spacing.sm))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Themes.PRESETS.forEach { t ->
                    ThemeSwatch(t, selected = s.themePreset == t.id, enabled = !dim) { app.setThemePreset(t.id) }
                }
                ThemeSwatch(Themes.custom(s.themeAccent), selected = s.themePreset == Themes.CUSTOM, enabled = !dim) {
                    app.setThemeAccent(s.themeAccent)
                }
            }
            Text("Custom accent", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = Spacing.sm))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Themes.SWATCHES.forEach { c ->
                    val picked = s.themePreset == Themes.CUSTOM && (s.themeAccent or (0xFF shl 24)) == c
                    Box(
                        Modifier.alpha(if (dim) DisabledAlpha else 1f).size(32.dp).clip(CircleShape).background(Color(c))
                            .border(if (picked) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            .hoverClick(enabled = !dim, label = "Custom accent " + Themes.hex(c)) { app.setThemeAccent(c) },
                        contentAlignment = Alignment.Center,
                    ) { if (picked) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                }
            }
            if (dim) Subtle("Turn off \"Follow my phone's theme\" to choose here.", size = 12)
            Subtle("Status colours (on track, watch, over, income) stay the same in every theme, so they always mean the same thing.", size = 12)
        }
    }
}

/** Material's strength for content that cannot be used. */
private const val DisabledAlpha = 0.38f

private fun phoneThemeName(preset: String?): String =
    preset?.let { Themes.preset(it)?.name } ?: if (preset == Themes.CUSTOM) "custom" else "own"

/** A small preview card: the banner gradient with the theme's name, and its accent as a dot. */
@Composable
private fun ThemeSwatch(t: ThemeSpec, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(Corners.tile)
    Column(
        Modifier.alpha(if (enabled) 1f else DisabledAlpha).width(120.dp).clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .hoverClick(enabled = enabled, label = "Use the ${t.name} theme", onClick = onClick),
    ) {
        Box(
            Modifier.fillMaxWidth().height(44.dp).background(Brush.linearGradient(listOf(Color(t.bannerStart), Color(t.bannerEnd)))),
            contentAlignment = Alignment.TopEnd,
        ) {
            if (selected) Icon(Icons.Rounded.Check, "Selected", tint = Color.White, modifier = Modifier.padding(6.dp).size(18.dp))
        }
        Row(Modifier.padding(horizontal = Spacing.sm, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(Color(t.accent), CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(t.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
