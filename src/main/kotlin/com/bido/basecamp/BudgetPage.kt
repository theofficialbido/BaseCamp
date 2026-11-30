package com.bido.basecamp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.basecamp.budget.AccountRow
import com.bido.basecamp.budget.BudgetCalc
import com.bido.basecamp.budget.CategorySummary
import com.bido.basecamp.budget.money
import com.bido.basecamp.budget.moneyWhole
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The BudgetSync project: Overview, Spending and Transactions as tabs. */
@Composable
fun BudgetPage(app: AppState, nav: Nav) {
    Column(Modifier.fillMaxSize()) {
        if (LocalCompact.current) PageTabs(BudgetTabs, nav.budgetTab) { nav.budgetTab = it }
        when (nav.budgetTab) {
            0 -> BudgetOverview(app, nav)
            1 -> BudgetSpending(app, nav)
            else -> BudgetTransactions(app, nav)
        }
    }
}

internal fun monthTitle(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH))
internal fun monthShort(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH))

internal fun statusColor(status: String): Color = when (status) {
    "OVER" -> Bad
    "WATCH" -> Warn
    "UNPLANNED" -> NeutralGrey
    else -> Good
}

@Composable
internal fun BudgetHeader(app: AppState, title: String, subtitle: String) {
    GradientHeader(colors = BudgetGradient) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp)
            }
            val last = app.budgetPhoneMillis
            SourceChip("Budget phone", app.budgetFresh(), last?.let { ago(it, app.budgetNow) })
            RefreshButton { app.refreshBudget() }
        }
    }
}

/** Shown above the Budget pages whenever the data is not live, with what happened and what to do. */
@Composable
internal fun BudgetStatusBanner(app: AppState, nav: Nav) {
    val f = app.budgetFresh()
    if (f == Freshness.LIVE) return
    val title = when (f) {
        Freshness.WAITING -> "Waiting for the phone"
        Freshness.STALE -> "Showing the phone's last update"
        else -> "Cannot read the phone's data"
    }
    Banner(title = title, body = app.budgetStatusText(), tone = f.color()) {
        Row {
            // Retry re-reads the files BaseCamp stored; it cannot make the phone sync.
            TextButton(onClick = { app.refreshBudget() }) { Text("Retry") }
            TextButton(onClick = { nav.go(Page.SETTINGS) }) { Text("Settings") }
        }
    }
}

@Composable
private fun BudgetOverview(app: AppState, nav: Nav) {
    val a = app.budgetAnalysis
    ScreenColumn {
        BudgetHeader(app, "Budget", a?.let { monthTitle(it.month) } ?: "Budget Tracker")
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BudgetStatusBanner(app, nav)
            if (a == null) {
                EmptyState(
                    "No budget data yet",
                    "The phone has not sent its budget yet. Open the Budget app on the same Wi-Fi as this laptop; the numbers appear here by themselves.",
                    "Check again",
                ) { app.refreshBudget() }
                return@Column
            }
            val f = a.forecast
            val total = a.summary.total
            a.pending?.let {
                Banner(
                    monthTitle(it.month) + " still needs a decision",
                    "It ended with " + money(it.balance) + ". Choose on the phone whether to carry it over or start the new month at 0.",
                    Warn,
                )
            }
            TileRow {
                StatTile(
                    "Left to spend", money(f.leftToSpend), Modifier.weight(1f),
                    hint = if (a.summary.carriedIn != 0.0) "Incl. " + money(a.summary.carriedIn) + " carried in" else "This month",
                    tone = if (f.leftToSpend < 0) Bad else null,
                )
                StatTile(
                    "Spent", money(total.actual), Modifier.weight(1f), hint = "Out of " + money(total.planned) + " planned",
                    tone = statusColor(total.status).takeIf { total.status != "OK" },
                )
                StatTile("Income received", money(a.summary.incomeReceived), Modifier.weight(1f), hint = "This month")
                StatTile("Safe per day", moneyWhole(f.safePerDay, down = true), Modifier.weight(1f), hint = plural(f.daysLeft, "day") + " left")
                val p = f.projectedTotal
                StatTile(
                    "Month-end projection", p?.let { moneyWhole(it) } ?: "-", Modifier.weight(1f),
                    hint = if (p == null) "Needs " + plural(BudgetCalc.MIN_DAYS_FOR_PROJECTION, "day") + " of data" else "Plan: " + money(f.plannedTotal),
                    tone = if (p != null && p > f.plannedTotal) Bad else null,
                )
            }
            AccountsPanel(a.state.accounts)
            CategoriesPanel(a.summary.categories)
            if (f.atRisk.isNotEmpty()) {
                Panel(Modifier.fillMaxWidth()) {
                    SectionTitle("On pace to go over plan")
                    f.atRisk.forEach {
                        Text(
                            it.name + ": " + moneyWhole(it.projected) + " projected against " + money(it.planned) + " planned",
                            color = Warn, fontWeight = FontWeight.Medium, modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                    Subtle("Based on your everyday rate so far. One-off big purchases are not counted as a habit.", Modifier.padding(top = 6.dp), 12)
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Spending through the month")
                SpendLine(app)
            }
        }
    }
}

/** The phone's own account balances (QNB hub, HSBC, Telda, Cash), shown exactly as the phone reports them. */
@Composable
private fun AccountsPanel(accounts: List<AccountRow>) {
    if (accounts.isEmpty()) return
    TileRow {
        accounts.forEach {
            StatTile(it.name, money(it.balance), Modifier.weight(1f), hint = if (it.hub) "Hub account" else "Account", tone = if (it.balance < 0) Bad else null)
        }
    }
}

@Composable
private fun CategoriesPanel(categories: List<CategorySummary>) {
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("Planned against actual")
        HBarList(
            categories.map {
                HBarRow(
                    label = it.name, value = it.actual, max = maxOf(it.planned, it.actual),
                    marker = it.planned.takeIf { p -> p > 0 }, color = statusColor(it.status),
                    trailing = money(it.actual) + " of " + money(it.planned), badge = it.status.takeIf { s -> s != "OK" },
                )
            },
            emptyText = "No categories from the phone yet.",
        )
        Subtle("The dark tick marks the plan. Color and the label both show the status.", Modifier.padding(top = 10.dp), 12)
    }
}

@Composable
private fun SpendLine(app: AppState) {
    val a = app.budgetAnalysis ?: return
    val len = a.month.lengthOfMonth()
    val days = BudgetCalc.dailySpend(a.entries, a.month, a.today)
    val cum = BudgetCalc.cumulative(days)
    val todayIdx = a.today.dayOfMonth - 1
    val planned = a.summary.total.planned
    val spent = List(len) { i -> if (i < cum.size) cum[i] else null }
    val plan = List(len) { i -> planned * (i + 1) / len }
    val series = ArrayList<Series>()
    series += Series("Spent so far", Indigo, spent)
    series += Series("Even pace of the plan", PlannedColor, plan)
    val proj = a.forecast.projectedTotal
    if (proj != null && todayIdx < len - 1 && cum.isNotEmpty()) {
        val now = cum.last()
        val span = (len - 1 - todayIdx).coerceAtLeast(1)
        series += Series("Projection", Warn, List(len) { i -> if (i < todayIdx) null else now + (proj - now) * (i - todayIdx) / span }, dashed = true)
    }
    ChartLegend(series.map { it.name to it.color })
    LineChart(
        labels = (1..len).map { it.toString() }, series = series, labelEvery = 5,
        tipFormat = { money(it) }, markIndex = todayIdx, emptyText = "Log an expense and the line starts here.",
    )
}
