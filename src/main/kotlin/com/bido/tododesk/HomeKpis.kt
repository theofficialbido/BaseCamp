package com.bido.tododesk

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.bido.tododesk.budget.money
import com.bido.tododesk.budget.moneyWhole

/** The top row of Home: five numbers, each one a shortcut to the page that explains it. */
@Composable
fun HomeKpis(app: AppState, nav: Nav) {
    val a = app.analysis
    val b = app.budgetAnalysis
    val due = app.snapshot?.tasks.orEmpty().filter { !it.isMilestone && it.dueDay == app.today }
    val done = due.count { it.done }
    val w = a.thisWeek
    fun tile(m: Modifier, go: () -> Unit) = m.clip(RoundedCornerShape(16.dp)).clickable { go() }
    TileRow {
        StatTile(
            "Tasks today", if (app.snapshot == null) "-" else done.toString() + " / " + due.size,
            tile(Modifier.weight(1f)) { nav.go(Page.TASKS, 0) },
            hint = if (due.isEmpty()) "Nothing scheduled" else "Done so far",
            tone = if (due.isNotEmpty() && done == due.size) Good else null,
        )
        StatTile(
            "This week",
            w?.let { if (it.plannedMinutes > 0) (100 * it.doneMinutes / it.plannedMinutes).toString() + "%" else "-" } ?: "-",
            tile(Modifier.weight(1f)) { nav.go(Page.TASKS, 0) },
            hint = w?.let { formatMinutes(it.doneMinutes) + " of " + formatMinutes(it.plannedMinutes) } ?: "No plan hours",
        )
        StatTile(
            "Overdue", a.overdueTasks.size.toString(), tile(Modifier.weight(1f)) { nav.go(Page.TASKS, 0) },
            hint = if (a.overdueMinutes == 0) "No overdue work" else formatMinutes(a.overdueMinutes) + " of work",
            tone = if (a.overdueTasks.isEmpty()) null else a.status.color(),
        )
        StatTile(
            "Left to spend", b?.let { money(it.forecast.leftToSpend) } ?: "-",
            tile(Modifier.weight(1f)) { nav.go(Page.BUDGET, 0) },
            hint = b?.let { plural(it.forecast.daysLeft, "day") + " left" } ?: "No budget data",
            tone = if (b != null && b.forecast.leftToSpend < 0) Bad else null,
        )
        StatTile(
            "Spent today", b?.let { money(it.spentToday) } ?: "-",
            tile(Modifier.weight(1f)) { nav.go(Page.BUDGET, 2) },
            hint = b?.let { "Safe per day: " + moneyWhole(it.forecast.safePerDay, down = true) } ?: "No budget data",
        )
    }
}
