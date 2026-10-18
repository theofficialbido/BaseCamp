package com.bido.basecamp

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bido.basecamp.budget.BudgetCalc
import com.bido.basecamp.budget.money
import com.bido.basecamp.budget.moneyWhole
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun greeting(): String {
    val h = LocalTime.now().hour
    return when {
        h < 12 -> "Good morning"
        h < 18 -> "Good afternoon"
        else -> "Good evening"
    }
}

/** The welcome screen: one card per project, today at a glance, and what needs attention. */
@Composable
fun HomeScreen(app: AppState, nav: Nav) {
    ScreenColumn {
        GradientHeader {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(greeting(), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(
                        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)),
                        color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp,
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val phone = app.lastSyncMillis
                    SourceChip("ToDo phone", phoneFreshness(phone), phone?.let { ago(it) })
                    val bud = app.budgetLastOk
                    SourceChip("Budget file", budgetFreshness(app.budgetFetch, bud), bud?.let { ago(it) })
                    val bphone = app.budgetPhoneMillis
                    SourceChip("Budget phone", phoneFreshness(bphone), bphone?.let { ago(it) })
                }
            }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            HomeKpis(app, nav)
            ActivityPanel(app)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 860.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        TodoCard(app, nav, Modifier.fillMaxWidth())
                        BudgetCard(app, nav, Modifier.fillMaxWidth())
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TodoCard(app, nav, Modifier.weight(1f))
                        BudgetCard(app, nav, Modifier.weight(1f))
                    }
                }
            }
            AttentionPanel(app, nav)
        }
    }
}

/** A whole-card button: colored top edge, title, content and a footer that says where it leads. */
@Composable
private fun ProjectCard(
    title: String, accent: List<Color>, footer: String, onClick: () -> Unit, modifier: Modifier,
    badge: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        onClick = onClick, modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).background(Brush.horizontalGradient(accent)))
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                badge()
            }
            content()
            Text(footer, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier, tone: Color? = null) {
    Column(modifier) {
        Subtle(label, size = 12)
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = tone ?: MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun TodoCard(app: AppState, nav: Nav, modifier: Modifier) {
    val a = app.analysis
    ProjectCard(
        "ToDo", listOf(Indigo, Teal), "Open ToDo details", { nav.go(Page.TASKS, 0) }, modifier,
        badge = { if (app.snapshot != null && a.status != TrackStatus.NO_PLAN) StatusPill(a.status) },
    ) {
        if (app.snapshot == null) {
            Subtle("Waiting for the phone's first sync. Open Settings to see this PC's address and pairing code.", size = 14)
            return@ProjectCard
        }
        val w = a.thisWeek
        if (w != null) {
            Column {
                Subtle("This week (Sat to Fri)", size = 12)
                Text(
                    formatMinutes(w.doneMinutes) + " of " + formatMinutes(w.plannedMinutes),
                    fontSize = 22.sp, fontWeight = FontWeight.Bold,
                )
            }
            Bar(if (w.plannedMinutes > 0) w.doneMinutes / w.plannedMinutes.toFloat() else 0f, MaterialTheme.colorScheme.secondary)
        } else {
            Subtle("No plan hours scheduled this week.", size = 14)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat("Complete", a.percentDone.toString() + "%", Modifier.weight(1f))
            MiniStat(
                "Overdue", plural(a.overdueTasks.size, "task"), Modifier.weight(1f),
                tone = if (a.overdueTasks.isEmpty()) null else a.status.color(),
            )
            MiniStat(
                if ((a.daysToExam ?: 0) < 0) "Days since exam date" else "Days to exam",
                a.daysToExam?.let { kotlin.math.abs(it).toString() } ?: "-", Modifier.weight(1f),
            )
        }
        if (a.nextUp.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Subtle("Next up", size = 12)
                a.nextUp.take(3).forEach {
                    Row {
                        Subtle(fmtShort(it.dueDay), Modifier.padding(end = 10.dp), 12)
                        Text(it.title, fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
        val thisWeek = Analyzer.weekStart(a.today)
        val trend = a.weeks.filter { it.weekStart <= thisWeek }.takeLast(4).map { it.doneMinutes / 60.0 }
        if (trend.size >= 2) {
            Column {
                Subtle("Hours done, last ${trend.size} weeks", size = 12)
                Sparkline(trend, Teal, description = "Hours done per week, recent weeks")
            }
        }
    }
}

@Composable
private fun BudgetCard(app: AppState, nav: Nav, modifier: Modifier) {
    val b = app.budgetAnalysis
    ProjectCard(
        "Budget", BudgetGradient, "Open budget details", { nav.go(Page.BUDGET, 0) }, modifier,
        badge = {
            b?.let {
                val s = it.summary.total.status
                Text(
                    "Plan: " + s.lowercase().replaceFirstChar { c -> c.uppercase() },
                    color = statusColor(s), fontWeight = FontWeight.Bold, fontSize = 13.sp,
                )
            }
        },
    ) {
        if (b == null) {
            Subtle(budgetFetchMessage(app.budgetFetch), size = 14)
            return@ProjectCard
        }
        val f = b.forecast
        val t = b.summary.total
        Column {
            Subtle("Left to spend in " + monthTitle(b.month), size = 12)
            Text(
                money(f.leftToSpend), fontSize = 22.sp, fontWeight = FontWeight.Bold,
                color = if (f.leftToSpend < 0) Bad else MaterialTheme.colorScheme.onSurface,
            )
        }
        Bar(if (t.planned > 0) (t.actual / t.planned).toFloat() else 0f, statusColor(t.status))
        Subtle("Spent " + money(t.actual) + " of " + money(t.planned) + " planned", size = 13)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniStat("Safe per day", moneyWhole(f.safePerDay, down = true), Modifier.weight(1f))
            MiniStat("Income", money(b.summary.incomeReceived), Modifier.weight(1f))
            MiniStat("Days left", f.daysLeft.toString(), Modifier.weight(1f))
        }
        val risk = f.atRisk.firstOrNull()
        when {
            risk != null -> Text(risk.name + " is on pace to go over plan", color = Warn, fontWeight = FontWeight.Medium, fontSize = 13.sp)
            f.projectedTotal != null -> Subtle("On pace to finish within plan.", size = 13)
        }
        val daily = BudgetCalc.dailySpend(b.entries, b.month, b.today).map { it.spent }
        if (daily.size >= 2 && daily.any { it > 0 }) {
            Column {
                Subtle("Spending per day this month", size = 12)
                Sparkline(daily, Indigo, description = "Spending per day this month")
            }
        }
    }
}

@Composable
private fun AttentionPanel(app: AppState, nav: Nav) {
    var filter by remember { mutableStateOf(0) }
    val items = attentionItems(app, 12)
        .filter { filter == 0 || (filter == 1 && it.page == Page.TASKS) || (filter == 2 && it.page == Page.BUDGET) }.take(6)
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionTitle("Needs attention") }
            listOf("All", "ToDo", "Budget").forEachIndexed { i, l ->
                androidx.compose.material3.FilterChip(
                    selected = filter == i, onClick = { filter = i }, label = { Text(l) },
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (items.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(Good, CircleShape))
                Text("All clear. Nothing needs your attention right now.", modifier = Modifier.padding(start = 10.dp))
            }
        }
        items.forEach {
            Row(
                Modifier.fillMaxWidth().clickable { nav.go(it.page, it.tab) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(10.dp).background(it.tone, CircleShape))
                Text(it.text, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                Text("Open", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
