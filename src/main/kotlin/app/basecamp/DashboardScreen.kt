package app.basecamp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.todo.sync.SyncTask
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DayFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private val ShortFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

fun fmtDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DayFmt)
fun fmtShort(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(ShortFmt)

/** "1 task", "3 tasks": a count with its noun, singular when the count is 1. */
fun plural(n: Number, word: String, many: String = word + "s"): String = n.toString() + " " + if (n.toLong() == 1L) word else many

/** "2 hours ago", "3 days ago": how stale the phone's data is. */
fun ago(millis: Long, now: Long = System.currentTimeMillis()): String {
    val min = ((now - millis) / 60_000).coerceAtLeast(0)
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 60 * 24 -> "${min / 60} h ago"
        else -> plural(min / (60 * 24), "day") + " ago"
    }
}

@Composable
fun DashboardScreen(app: AppState, onOpenSettings: () -> Unit) {
    val a = app.analysis
    val last = app.lastSyncMillis
    ScreenColumn {
        GradientHeader {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Progress", color = OnBanner, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            app.snapshot?.plan?.title ?: "Waiting for your phone to sync",
                            color = OnBannerMuted,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        StatusPill(a.status)
                        SourceChip("Phone", phoneFreshness(last, app.nowMillis), last?.let { ago(it, app.nowMillis) }, Modifier.padding(top = 8.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    HeaderStat("Hours done", "${formatMinutes(a.doneMinutes)} / ${formatMinutes(a.plannedMinutes)}", Modifier.weight(1f))
                    HeaderStat("Complete", "${a.percentDone}%", Modifier.weight(1f))
                    HeaderStat("Overdue", formatMinutes(a.overdueMinutes), Modifier.weight(1f))
                    HeaderStat(
                        if ((a.daysToExam ?: 0) < 0) "Days since exam date" else "Days to exam",
                        a.daysToExam?.let { kotlin.math.abs(it).toString() } ?: "-",
                        Modifier.weight(1f),
                    )
                }
            }
        }

        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                app.snapshot == null -> Panel(Modifier.fillMaxWidth()) {
                    SectionTitle("Connect your phone")
                    Subtle(
                        "Nothing has arrived yet. Open Settings to see this PC's address and pairing code, then enter " +
                            "them in the phone app under Plan screen, Laptop sync.",
                    )
                    androidx.compose.material3.Button(onClick = onOpenSettings, modifier = Modifier.padding(top = 12.dp)) {
                        Text("Open Settings")
                    }
                }
                a.status == TrackStatus.NO_PLAN -> Panel(Modifier.fillMaxWidth()) {
                    SectionTitle("No study plan on the phone")
                    Subtle("Tasks are syncing, but no plan is loaded. In the phone app, load the example or import your PDF.")
                }
            }

            if (last != null && app.nowMillis - last > 24L * 60 * 60 * 1000) {
                Panel(Modifier.fillMaxWidth()) {
                    Text("Phone last synced ${ago(last, app.nowMillis)}", fontWeight = FontWeight.SemiBold, color = textTone(Warn))
                    Subtle("Progress below may be out of date. Open the phone app on the same Wi-Fi to refresh.")
                }
            }

            if (a.weeksBehind > 0) BehindCard(a)

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    WeekPanel(a)
                    PhasesPanel(a)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    MilestonesPanel(a)
                    if (a.overdueTasks.isNotEmpty()) TaskListPanel("Overdue", a.overdueTasks.take(8), a.overdueTasks.size, true)
                    if (a.nextUp.isNotEmpty()) TaskListPanel("Next up", a.nextUp, a.nextUp.size, false)
                }
            }
            ChartsSection(app)
        }
    }
}

@Composable
private fun BehindCard(a: Analysis) {
    Panel(Modifier.fillMaxWidth()) {
        Text(
            plural(a.overdueTasks.size, "overdue task") + ", ${formatMinutes(a.overdueMinutes)} of work",
            color = textTone(a.status.color()), fontWeight = FontWeight.Bold, fontSize = 18.sp,
        )
        Subtle(
            "Your own rule is to shift, not squeeze. On the phone: Plan screen, Behind? Shift the plan by " +
                "${a.weeksBehind} week${if (a.weeksBehind == 1) "" else "s"}." +
                (a.shiftedExamDay?.let { " That would move the exam to ${fmtDay(it)}." } ?: ""),
            modifier = Modifier.padding(top = 4.dp),
            size = 14,
        )
    }
}

@Composable
private fun WeekPanel(a: Analysis) {
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("This week (Sat to Fri)")
        val w = a.thisWeek
        if (w == null) {
            Subtle("No plan hours scheduled this week.")
        } else {
            Subtle(
                "${formatMinutes(w.doneMinutes)} done of ${formatMinutes(w.plannedMinutes)} planned" +
                    (w.weekNo?.let { "  ·  plan week $it" } ?: ""),
                modifier = Modifier.padding(bottom = 10.dp),
            )
            Bar(if (w.plannedMinutes > 0) w.doneMinutes / w.plannedMinutes.toFloat() else 0f, MaterialTheme.colorScheme.secondary)
        }
    }
}

@Composable
private fun PhasesPanel(a: Analysis) {
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("Phases")
        if (a.phases.isEmpty()) Subtle("No phases yet.")
        a.phases.forEachIndexed { i, p ->
            if (i > 0) androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(
                    if (p.finished) "Done" else "${(p.fraction * 100).toInt()}%",
                    color = if (p.finished) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                )
            }
            Subtle(
                "${p.startDay?.let(::fmtShort) ?: "-"} to ${p.endDay?.let(::fmtShort) ?: "-"}  ·  " +
                    "${p.doneTasks}/${p.tasks} tasks  ·  ${formatMinutes(p.doneMinutes)}/${formatMinutes(p.plannedMinutes)}",
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                size = 12,
            )
            Bar(p.fraction, if (p.finished) Good else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun MilestonesPanel(a: Analysis) {
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle("Milestones")
        if (a.milestones.isEmpty()) Subtle("No milestones yet.")
        a.milestones.forEach { m ->
            val overdue = !m.done && m.dueDay < a.today
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                Icon(
                    if (m.done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = if (m.done) "Done" else if (overdue) "Overdue" else "Not done",
                    tint = if (m.done) Good else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 10.dp),
                )
                Column {
                    Text(
                        "${m.id}  ·  ${fmtDay(m.dueDay)}",
                        fontWeight = FontWeight.SemiBold,
                        color = if (overdue) Bad else MaterialTheme.colorScheme.onSurface,
                    )
                    Subtle(m.doneWhen, size = 12)
                }
            }
        }
    }
}

@Composable
private fun TaskListPanel(title: String, tasks: List<SyncTask>, total: Int, overdue: Boolean) {
    Panel(Modifier.fillMaxWidth()) {
        SectionTitle(if (total > tasks.size) "$title ($total)" else title)
        tasks.forEach { t ->
            Row(Modifier.padding(vertical = 4.dp)) {
                Text(
                    fmtShort(t.dueDay),
                    fontSize = 12.sp,
                    color = if (overdue) Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp).width(52.dp),
                )
                Text(t.title, fontSize = 13.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}
