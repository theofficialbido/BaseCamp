package app.basecamp

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.TextButton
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
import app.basecamp.theme.ThemeMode
import java.io.File
import javax.swing.JOptionPane
import kotlin.system.exitProcess

enum class Page(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    TASKS("ToDo", Icons.Filled.Checklist),
    BUDGET("Budget", Icons.Filled.AccountBalanceWallet),
    SETTINGS("Settings", Icons.Filled.Settings),
}

val TodoTabs = listOf("Overview", "Review", "Portfolio")
// The phone's Home, History and the full list of entries; category and account pages open on top (Nav.budgetRoute).
val BudgetTabs = listOf("Overview", "History", "Entries")

/** Where the user is. The tab of each project page is remembered while you visit another page. */
class Nav {
    var page by mutableStateOf(Page.HOME)
    var todoTab by mutableStateOf(0)
    var budgetTab by mutableStateOf(0)
    /** A category or account page open over the Budget tabs, or null. */
    var budgetRoute by mutableStateOf<BudgetRoute?>(null)
    /** The Budget tabs' filters, month and scroll, kept while a category or account page is open. */
    val budgetUi = BudgetUiState()

    fun go(p: Page, tab: Int? = null) {
        page = p
        if (p != Page.BUDGET || tab != null) budgetRoute = null
        if (tab != null) when (p) {
            Page.TASKS -> todoTab = tab.coerceIn(TodoTabs.indices)
            Page.BUDGET -> budgetTab = tab.coerceIn(BudgetTabs.indices)
            else -> Unit
        }
    }

    fun openBudget(route: BudgetRoute) {
        page = Page.BUDGET
        budgetRoute = route
    }

    /** Closes the open category or account page; true if one was open. */
    fun backBudget(): Boolean {
        if (budgetRoute == null) return false
        budgetRoute = null
        return true
    }
}

/** Kept here so it is held until the process ends. */
private var instanceLock: InstanceLock? = null

fun main() {
    val dir = DataDir.default()
    instanceLock = InstanceLock.acquire(File(dir.root, "instance.lock"))
    if (instanceLock == null) {
        JOptionPane.showMessageDialog(null, "BaseCamp is already running. Look for its window on the taskbar.", "BaseCamp", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(0)
    }
    runApp(dir)
}

private fun runApp(dir: DataDir) = application {
    val app = remember { AppState(dir).also { it.refreshMemory() } }
    val nav = remember { Nav() }
    Window(
        onCloseRequest = {
            app.shutdown()
            exitApplication()
        },
        title = "BaseCamp",
        icon = AppIconPainter(),
        state = rememberWindowState(size = DpSize(1240.dp, 820.dp)),
        onPreviewKeyEvent = { ev ->
            if (ev.type != KeyEventType.KeyDown) return@Window false
            when {
                ev.key == Key.F5 -> { app.refreshBudget(); true }
                ev.key == Key.Escape && nav.page == Page.BUDGET -> nav.backBudget()
                ev.isCtrlPressed && ev.key == Key.One -> { nav.go(Page.HOME); true }
                ev.isCtrlPressed && ev.key == Key.Two -> { nav.go(Page.TASKS); true }
                ev.isCtrlPressed && ev.key == Key.Three -> { nav.go(Page.BUDGET); true }
                ev.isCtrlPressed && ev.key == Key.Four -> { nav.go(Page.SETTINGS); true }
                else -> false
            }
        },
    ) {
        val choice = app.themeChoice
        val dark = when (choice.mode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        AppTheme(choice, dark) {
            val bar = MaterialTheme.colorScheme.surface
            val barText = MaterialTheme.colorScheme.onSurface
            LaunchedEffect(dark, bar) { TitleBar.apply(window, dark, bar, barText) }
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
                androidx.compose.foundation.layout.Column(Modifier.weight(1f).fillMaxSize()) {
                    if (nav.page != Page.SETTINGS) {
                        UpdateBanner(app)
                    }
                    app.saveError?.let { e ->
                        Box(Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp)) {
                            Banner("Not saved", e, Bad) { TextButton(onClick = { app.dismissSaveError() }) { Text("Dismiss") } }
                        }
                    }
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
}
