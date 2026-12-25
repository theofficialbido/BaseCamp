package app.basecamp

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import app.basecamp.theme.ThemeMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** True when the window is narrow: the sidebar shrinks to icons and project pages show tabs instead. */
val LocalCompact = compositionLocalOf { false }

private val ShortcutFor = mapOf(Page.HOME to "Ctrl+1", Page.TASKS to "Ctrl+2", Page.BUDGET to "Ctrl+3", Page.SETTINGS to "Ctrl+4")

/** Names what the narrow sidebar shows only as an icon or a dot, on hover. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CompactTip(text: String, compact: Boolean, content: @Composable () -> Unit) {
    if (!compact) return content()
    TooltipArea(
        tooltip = {
            Text(
                text, color = MaterialTheme.colorScheme.inverseOnSurface, fontSize = 12.sp,
                modifier = Modifier.background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
            )
        },
        content = content,
    )
}

@Composable
private fun NavRow(
    label: String, icon: ImageVector?, selected: Boolean, accent: Color, compact: Boolean,
    onClick: () -> Unit, modifier: Modifier = Modifier, hint: String? = null, indent: Boolean = false,
) = CompactTip(label, compact) {
    val shape = RoundedCornerShape(12.dp)
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Row(
        modifier.fillMaxWidth()
            .clip(shape)
            .background(
                when {
                    selected -> accent.copy(alpha = 0.14f)
                    hovered -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)
                    else -> Color.Transparent
                },
                shape,
            )
            .hoverable(source)
            .hoverClick(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = if (indent) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = label, tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        } else {
            Box(Modifier.padding(start = 6.dp).size(6.dp).background(if (selected) accent else MaterialTheme.colorScheme.outlineVariant, CircleShape))
        }
        if (!compact) {
            Text(
                label, fontSize = if (indent) 13.sp else 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 14.dp).weight(1f),
            )
            if (hint != null) Subtle(hint, size = 11)
        }
    }
}

@Composable
private fun Brand(compact: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start) {
        Image(remember { AppIconPainter() }, contentDescription = "BaseCamp", modifier = Modifier.size(34.dp))
        if (!compact) {
            Column(Modifier.padding(start = 12.dp)) {
                Text("BaseCamp", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Subtle("Desktop hub", size = 11)
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, top = 18.dp, bottom = 6.dp),
    )
}

@Composable
private fun ProjectGroup(
    page: Page, tabs: List<String>, selectedTab: Int, accent: Color, nav: Nav, compact: Boolean,
) {
    val open = nav.page == page
    NavRow(
        page.label, page.icon, open && (compact || false), accent, compact, { nav.go(page) },
        hint = ShortcutFor[page],
    )
    if (open && !compact) {
        tabs.forEachIndexed { i, label ->
            NavRow(label, null, i == selectedTab, accent, false, { nav.go(page, i) }, Modifier.padding(start = 20.dp), indent = true)
        }
    }
}

@Composable
private fun SourceStatus(app: AppState, compact: Boolean) {
    val phone = app.lastSyncMillis
    val rows = listOf(
        Triple("ToDo phone", phoneFreshness(phone), phone?.let { ago(it, app.nowMillis) }),
        Triple("Budget phone", app.budgetFresh(), app.budgetPhoneMillis?.let { ago(it, app.budgetNow) }),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        rows.forEach { (name, f, detail) ->
            val state = f.word + (detail?.let { ", $it" } ?: "")
            CompactTip("$name: $state", compact) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (compact) Arrangement.Center else Arrangement.Start,
                    modifier = Modifier.fillMaxWidth().then(if (compact) Modifier.semantics { contentDescription = "$name: $state" } else Modifier)) {
                    Box(Modifier.size(9.dp).background(f.color(), CircleShape))
                    if (!compact) {
                        Text(name, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
                        Subtle(state, size = 11)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeSwitch(app: AppState, nav: Nav, compact: Boolean) {
    // While the colours and mode follow the phone, this opens Settings instead of fighting it.
    if (app.themeFromPhone) {
        NavRow("Theme: from phone", Icons.Filled.Palette, false, MaterialTheme.colorScheme.primary, compact, { nav.go(Page.SETTINGS) }, hint = "Change")
        return
    }
    val (icon, label, next) = when (app.settings.theme) {
        ThemeMode.SYSTEM -> Triple(Icons.Filled.BrightnessAuto, "Theme: system", ThemeMode.LIGHT)
        ThemeMode.LIGHT -> Triple(Icons.Filled.LightMode, "Theme: light", ThemeMode.DARK)
        ThemeMode.DARK -> Triple(Icons.Filled.DarkMode, "Theme: dark", ThemeMode.SYSTEM)
    }
    NavRow(label, icon, false, MaterialTheme.colorScheme.primary, compact, { app.setTheme(next) }, hint = "Click to change")
}

/** The left menu: Home, one group per project with its pages nested underneath, then Settings, status and theme. */
@Composable
fun Sidebar(app: AppState, nav: Nav, compact: Boolean) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        Modifier.width(if (compact) 76.dp else 248.dp).fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp),
    ) {
        Brand(compact)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            NavRow("Home", Page.HOME.icon, nav.page == Page.HOME, accent, compact, { nav.go(Page.HOME) }, hint = ShortcutFor[Page.HOME])
            if (!compact) SectionLabel("Projects")
            ProjectGroup(Page.TASKS, TodoTabs, nav.todoTab, accent, nav, compact)
            ProjectGroup(Page.BUDGET, BudgetTabs, nav.budgetTab, accent, nav, compact)
        }
        SourceStatus(app, compact)
        NavRow("Settings", Page.SETTINGS.icon, nav.page == Page.SETTINGS, accent, compact, { nav.go(Page.SETTINGS) }, hint = ShortcutFor[Page.SETTINGS])
        ThemeSwitch(app, nav, compact)
    }
}
