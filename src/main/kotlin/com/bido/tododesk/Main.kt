package com.bido.tododesk

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShowChart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay

private enum class Screen(val label: String, val icon: ImageVector) {
    DASHBOARD("Progress", Icons.Filled.Dashboard),
    REVIEW("Review", Icons.Filled.EditNote),
    PORTFOLIO("Portfolio", Icons.Filled.AutoStories),
    CHARTS("Charts", Icons.Filled.ShowChart),
    SETTINGS("Settings", Icons.Filled.Settings),
}

fun main() = application {
    val app = remember { AppState(DataDir.default()).also { it.refreshMemory() } }
    Window(
        onCloseRequest = {
            app.shutdown()
            exitApplication()
        },
        title = "ToDoDesk",
        icon = AppIconPainter(),
        state = rememberWindowState(size = DpSize(1240.dp, 820.dp)),
    ) {
        val dark = when (app.settings.theme) {
            ThemeChoice.SYSTEM -> isSystemInDarkTheme()
            ThemeChoice.LIGHT -> false
            ThemeChoice.DARK -> true
        }
        AppTheme(dark) { Root(app) }
    }
}

@Composable
private fun Root(app: AppState) {
    var screen by remember { mutableStateOf(Screen.DASHBOARD) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            app.tick()
        }
    }
    Row(Modifier.fillMaxSize()) {
        NavigationRail {
            Screen.values().forEach { s ->
                NavigationRailItem(
                    selected = screen == s,
                    onClick = { screen = s },
                    icon = { Icon(s.icon, contentDescription = s.label) },
                    label = { Text(s.label) },
                )
            }
        }
        when (screen) {
            Screen.DASHBOARD -> DashboardScreen(app, onOpenSettings = { screen = Screen.SETTINGS })
            Screen.REVIEW -> ReviewScreen(app)
            Screen.PORTFOLIO -> PortfolioScreen(app)
            Screen.CHARTS -> ChartsScreen(app)
            Screen.SETTINGS -> SettingsScreen(app)
        }
    }
}
