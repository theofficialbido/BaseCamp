package com.bido.basecamp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The ToDo project: Overview (progress and charts), weekly Review and Portfolio, as tabs. */
@Composable
fun TodoPage(app: AppState, nav: Nav) {
    Column(Modifier.fillMaxSize()) {
        if (LocalCompact.current) PageTabs(TodoTabs, nav.todoTab) { nav.todoTab = it }
        when (nav.todoTab) {
            0 -> DashboardScreen(app, onOpenSettings = { nav.go(Page.SETTINGS) })
            1 -> ReviewScreen(app)
            else -> PortfolioScreen(app)
        }
    }
}
