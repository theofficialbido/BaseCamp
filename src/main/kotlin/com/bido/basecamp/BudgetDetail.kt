package com.bido.basecamp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.basecamp.budget.BudgetCalc
import com.bido.basecamp.budget.Entry
import com.bido.basecamp.budget.money
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.util.Locale

private val NoData = "The phone has not sent its budget yet. Open the Budget app on the same Wi-Fi as this laptop; the numbers appear here by themselves."

@Composable
internal fun BudgetSpending(app: AppState, nav: Nav) {
    val a = app.budgetAnalysis
    var picked by remember { mutableStateOf(0) }
    ScreenColumn {
        BudgetHeader(app, "Spending", "Where the money goes and how the months compare")
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BudgetStatusBanner(app, nav)
            if (a == null) {
                EmptyState("No budget data yet", NoData, "Check again") { app.refreshBudget() }
                return@Column
            }
            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Last 6 months")
                ChartLegend(listOf("Spent" to Indigo, "Income" to Good, "Planned" to PlannedColor))
                GroupedBarChart(
                    labels = a.history.map { monthShort(it.month) },
                    series = listOf(
                        Series("Spent", Indigo, a.history.map { it.spent }),
                        Series("Income", Good, a.history.map { it.income }),
                        Series("Planned", PlannedColor, a.history.map { it.planned }),
                    ),
                    tipFormat = { money(it) }, markIndex = a.history.lastIndex,
                    emptyText = "Months fill in as you log expenses.",
                )
            }
            val months = a.history.map { it.month }.reversed()
            val month = months[picked.coerceIn(months.indices)]
            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Where the money went")
                Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    months.forEachIndexed { i, m ->
                        FilterChip(selected = i == picked, onClick = { picked = i }, label = { Text(monthShort(m)) })
                    }
                }
                val s = BudgetCalc.summarize(a.state, a.entries, month, a.closings)
                DonutChart(
                    s.categories.map { it.name to it.actual }, centerLabel = compact(s.total.actual),
                    format = { money(it) }, emptyText = "Nothing spent in " + monthTitle(month) + ".",
                )
            }
            WeekdayPanel(a.entries, a.today)
            TopItemsPanel(a.entries, month)
            ClosingsPanel(a)
        }
    }
}

@Composable
private fun WeekdayPanel(entries: List<Entry>, today: java.time.LocalDate) {
    val avg = BudgetCalc.weekdayAverages(entries, today)
    val order = DayOfWeek.values().toList()
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("Average spend by weekday")
        GroupedBarChart(
            labels = order.map { it.getDisplayName(DayStyle.SHORT, Locale.ENGLISH) },
            series = listOf(Series("Average per day", Teal, order.map { avg[it] ?: 0.0 })),
            height = 200.dp, tipFormat = { money(it) }, emptyText = "Needs a few weeks of entries.",
        )
        Subtle("Over the last 12 weeks, counting days with no spending as 0.", Modifier.padding(top = 8.dp), 12)
    }
}

@Composable
private fun TopItemsPanel(entries: List<Entry>, month: YearMonth) {
    val items = BudgetCalc.topItems(entries, month)
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("Biggest spending in " + monthTitle(month))
        if (items.isEmpty()) Subtle("No expenses logged in this month.")
        items.forEach {
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it.label, modifier = Modifier.weight(1f))
                Subtle(it.count.toString() + "x", Modifier.padding(end = 14.dp), 12)
                Text(money(it.total), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ClosingsPanel(a: com.bido.basecamp.budget.BudgetAnalysis) {
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("Month-end decisions")
        val list = a.closings.sortedByDescending { it.month }
        if (list.isEmpty()) Subtle("When a month ends with money left, your choice on the phone is recorded here.")
        list.forEach { c ->
            Row(Modifier.padding(vertical = 4.dp)) {
                Text(monthTitle(c.month), fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Subtle(
                    if (c.reset) "Started at 0  ·  invested " + money(c.invested) + ", treated " + money(c.splurged) else "Carried over",
                    size = 13,
                )
            }
        }
    }
}

private val RowDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

@Composable
internal fun BudgetTransactions(app: AppState, nav: Nav) {
    val a = app.budgetAnalysis
    var query by remember { mutableStateOf("") }
    var monthPick by remember { mutableStateOf<Int?>(0) }
    var type by remember { mutableStateOf(0) }
    ScreenColumn {
        BudgetHeader(app, "Transactions", "Everything in Budget.xlsx. Read-only: add or edit entries on the phone.")
        if (a == null) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                BudgetStatusBanner(app, nav)
                EmptyState("No budget data yet", NoData, "Check again") { app.refreshBudget() }
            }
            return@ScreenColumn
        }
        val months = a.history.map { it.month }.reversed()
        val month = monthPick?.let { months.getOrNull(it) }
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BudgetStatusBanner(app, nav)
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Search description or category") }, modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                months.forEachIndexed { i, m ->
                    FilterChip(selected = monthPick == i, onClick = { monthPick = i }, label = { Text(monthShort(m)) })
                }
                FilterChip(selected = monthPick == null, onClick = { monthPick = null }, label = { Text("All time") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Expenses", "Income").forEachIndexed { i, l ->
                    FilterChip(selected = type == i, onClick = { type = i }, label = { Text(l) })
                }
            }
        }
        val q = query.trim().lowercase()
        val rows = remember(a, q, month, type) {
            a.entries
                .filter { month == null || (it.date != null && YearMonth.from(it.date) == month) }
                .filter { type == 0 || (type == 1 && !it.isIncome) || (type == 2 && it.isIncome) }
                .filter { q.isEmpty() || it.description.lowercase().contains(q) || it.category.lowercase().contains(q) }
                .sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.row })
        }
        val spent = rows.filter { !it.isIncome }.sumOf { it.amount }
        val income = rows.filter { it.isIncome }.sumOf { it.amount }
        Subtle(
            plural(rows.size, "entry", "entries") + "  ·  spent " + money(spent) + "  ·  income " + money(income),
            Modifier.padding(horizontal = 24.dp, vertical = 10.dp), 13,
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Subtle("Date", Modifier.width(110.dp), 12)
            Subtle("Description", Modifier.weight(1f), 12)
            Subtle("Category", Modifier.width(170.dp), 12)
            Subtle("Amount", Modifier.width(120.dp), 12)
        }
        HorizontalDivider(Modifier.padding(horizontal = 24.dp))
        if (rows.isEmpty()) {
            ChartEmpty("No entries match these filters.", 160.dp)
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                items(rows) { e -> TransactionRow(e) }
            }
        }
    }
}

@Composable
private fun TransactionRow(e: Entry) {
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(e.date?.format(RowDate) ?: "-", fontSize = 13.sp, modifier = Modifier.width(110.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(e.description.ifBlank { e.category }, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(e.category, fontSize = 13.sp, modifier = Modifier.width(170.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            (if (e.isIncome) "+" else "") + money(e.amount), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            color = if (e.isIncome) Good else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End, modifier = Modifier.width(120.dp),
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
}
