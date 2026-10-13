package com.bido.tododesk

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bido.tododesk.budget.BudgetCalc
import com.bido.tododesk.budget.money
import java.time.LocalDate
import java.util.Locale

private val ChartHeight: Dp = 210.dp

@Composable
private fun Chips(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, l -> FilterChip(selected = i == selected, onClick = { onSelect(i) }, label = { Text(l) }) }
    }
}

/** Two charts over the same days. Hover one and the other shows the same day, so work and spending line up. */
@Composable
fun ActivityPanel(app: AppState) {
    val ranges = listOf(7, 30, 90)
    var rangeIdx by remember { mutableStateOf(1) }
    var todoMode by remember { mutableStateOf(0) }
    var budgetMode by remember { mutableStateOf(0) }
    var hover by remember { mutableStateOf<Int?>(null) }
    val range = ranges[rangeIdx]
    val today = LocalDate.ofEpochDay(app.today)
    val from = today.minusDays(range - 1L)
    val days = (0 until range).map { from.plusDays(it.toLong()) }
    val labels = days.map { it.dayOfMonth.toString() + "/" + it.monthValue }
    val every = (range / 6).coerceAtLeast(1)

    val finished = app.snapshot?.tasks.orEmpty().filter { it.done && it.completedDay != null }
    val perDay = days.map { d -> finished.filter { it.completedDay == d.toEpochDay() } }
    val todoValues = perDay.map { if (todoMode == 0) it.size.toDouble() else it.sumOf { t -> t.plannedMinutes ?: 0 } / 60.0 }
    val b = app.budgetAnalysis
    val spend = b?.let { BudgetCalc.spendBetween(it.entries, from, today) }
    val spendValues = spend?.let { s -> if (budgetMode == 0) s.map { it.spent } else BudgetCalc.cumulative(s) }

    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionTitle("Activity")
                Subtle(
                    "Last " + range + " days: " + plural(perDay.sumOf { it.size }, "task") + " done" +
                        (spend?.let { ", " + money(it.sumOf { d -> d.spent }) + " spent" } ?: ""),
                    size = 13,
                )
            }
            Chips(ranges.map { it.toString() + " days" }, rangeIdx) { rangeIdx = it; hover = null }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 14.dp)) {
            val todoChart: @Composable () -> Unit = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Work completed", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Chips(listOf("Tasks", "Hours"), todoMode) { todoMode = it }
                    }
                    GroupedBarChart(
                        labels, listOf(Series(if (todoMode == 0) "Tasks done" else "Hours done", Teal, todoValues)),
                        height = ChartHeight, labelEvery = every,
                        tipFormat = { if (todoMode == 0) plural(it.toInt(), "task") else String.format(Locale.US, "%.1fh", it) },
                        emptyText = "Finish a task and it shows up here.", hoverIndex = hover, onHover = { hover = it },
                    )
                }
            }
            val budgetChart: @Composable () -> Unit = {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Money spent", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Chips(listOf("Per day", "Running total"), budgetMode) { budgetMode = it }
                    }
                    if (spendValues == null) {
                        ChartEmpty(budgetFetchMessage(app.budgetFetch), ChartHeight)
                    } else if (budgetMode == 0) {
                        GroupedBarChart(
                            labels, listOf(Series("Spent", Indigo, spendValues)), height = ChartHeight, labelEvery = every,
                            tipFormat = { money(it) }, emptyText = "No spending in this period.",
                            hoverIndex = hover, onHover = { hover = it },
                        )
                    } else {
                        LineChart(
                            labels, listOf(Series("Spent", Indigo, spendValues)), height = ChartHeight, labelEvery = every,
                            tipFormat = { money(it) }, emptyText = "No spending in this period.",
                            hoverIndex = hover, onHover = { hover = it },
                        )
                    }
                }
            }
            if (maxWidth < 760.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) { todoChart(); budgetChart() }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f)) { todoChart() }
                    Column(Modifier.weight(1f)) { budgetChart() }
                }
            }
        }
    }
}
