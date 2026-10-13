package com.bido.tododesk

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay

enum class Page(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    TASKS("ToDo", Icons.Filled.Checklist),
    BUDGET("Budget", Icons.Filled.AccountBalanceWallet),
    SETTINGS("Settings", Icons.Filled.Settings),
}

val TodoTabs = listOf("Overview", "Review", "Portfolio")
val BudgetTabs = listOf("Overview", "Spending", "Transactions")

/** Where the user is. The tab of each project page is remembered while you visit another page. */
class Nav {
    var page by mutableStateOf(Page.HOME)
    var todoTab by mutableStateOf(0)
    var budgetTab by mutableStateOf(0)

    fun go(p: Page, tab: Int? = null) {
        page = p
        if (tab != null) when (p) {
            Page.TASKS -> todoTab = tab.coerceIn(TodoTabs.indices)
            Page.BUDGET -> budgetTab = tab.coerceIn(BudgetTabs.indices)
            else -> Unit
        }
    }
}

fun main() = application {
    val app = remember { AppState(DataDir.default()).also { it.refreshMemory() } }
    val nav = remember { Nav() }
    Window(
        onCloseRequest = {
            app.shutdown()
            exitApplication()
        },
        title = "ToDoDesk – Projects Dashboard",
        icon = AppIconPainter(),
        state = rememberWindowState(size = DpSize(1240.dp, 820.dp)),
        onPreviewKeyEvent = { ev ->
            if (ev.type != KeyEventType.KeyDown) return@Window false
            when {
                ev.key == Key.F5 -> { app.refreshBudget(); true }
                ev.isCtrlPressed && ev.key == Key.One -> { nav.go(Page.HOME); true }
                ev.isCtrlPressed && ev.key == Key.Two -> { nav.go(Page.TASKS); true }
                ev.isCtrlPressed && ev.key == Key.Three -> { nav.go(Page.BUDGET); true }
                ev.isCtrlPressed && ev.key == Key.Four -> { nav.go(Page.SETTINGS); true }
                else -> false
            }
        },
    ) {
        val dark = when (app.settings.theme) {
            ThemeChoice.SYSTEM -> isSystemInDarkTheme()
            ThemeChoice.LIGHT -> false
            ThemeChoice.DARK -> true
        }
        AppTheme(dark) {
            val bar = MaterialTheme.colorScheme.surface
            val barText = MaterialTheme.colorScheme.onSurface
            LaunchedEffect(dark) { TitleBar.apply(window, dark, bar, barText) }
            Root(app, nav)
        }
    }
}

@Composable
private fun Root(app: AppState, nav: Nav) {
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            app.tick()
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val compact = maxWidth < 1000.dp
        CompositionLocalProvider(LocalCompact provides compact) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(app, nav, compact)
                Box(Modifier.weight(1f).fillMaxSize()) {
                    when (nav.page) {
                        Page.HOME -> HomeScreen(app, nav)
                        Page.TASKS -> TodoPage(app, nav)
                        Page.BUDGET -> BudgetPage(app, nav)
                        Page.SETTINGS -> SettingsScreen(app)
                    }
                }
            }
        }
    }
}
