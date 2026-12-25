package app.basecamp

import androidx.compose.ui.graphics.Color
import app.basecamp.budget.PhoneSummary
import app.basecamp.budget.money

/**
 * One line in the Home needs-attention list, with where tapping it should go. [project] is the one it is about, which
 * differs from [page] when the remedy is in Settings; null for BaseCamp itself.
 */
data class Attention(
    val text: String, val tone: Color, val page: Page, val tab: Int? = null,
    val project: Page? = page.takeIf { it != Page.SETTINGS },
)

/** The lines about [project], or all of them for null. */
fun List<Attention>.about(project: Page?): List<Attention> = if (project == null) this else filter { it.project == project }

private const val PHONE_STALE_MS = 24L * 60 * 60 * 1000

/** The month's categories that are over, unplanned, close to plan or heading over it; each category once. */
fun budgetAttention(s: PhoneSummary): List<Attention> {
    val heading = s.atRisk.map { it.name.lowercase() }.toSet()
    return s.categories.mapNotNull {
        val used = " (" + (it.percent * 100).toInt() + "% of " + money(it.planned) + ")"
        val text = when (it.status) {
            "OVER" -> " is over plan$used"
            "UNPLANNED" -> " has " + money(it.actual) + " spent but no plan"
            "WATCH" -> if (it.name.lowercase() in heading) null else " is close to its plan$used"
            else -> null
        }
        text?.let { t -> Attention(it.name + t, budgetTone(it.status), Page.BUDGET, 0) }
    } + s.atRisk.map { Attention(it.name + " is on pace to go over plan this month", Warn, Page.BUDGET, 0) }
}

/** Merges what needs a look from both projects, worst first. */
fun attentionItems(app: AppState): List<Attention> {
    val out = ArrayList<Attention>()
    val a = app.analysis
    val snap = app.snapshot

    val last = app.lastSyncMillis
    if (snap != null && last != null && app.nowMillis - last > PHONE_STALE_MS) {
        out += Attention("ToDo phone last synced " + ago(last, app.nowMillis) + ". Open the ToDo app on the same Wi-Fi.", Warn, Page.SETTINGS, project = Page.TASKS)
    }
    if (a.overdueTasks.isNotEmpty()) {
        val n = a.overdueTasks.size
        out += Attention(
            n.toString() + " overdue task" + (if (n == 1) "" else "s") + ", " + formatMinutes(a.overdueMinutes) + " of work",
            a.status.color(), Page.TASKS, 0,
        )
    }
    a.milestones.filter { !it.done && it.dueDay < a.today }.forEach {
        out += Attention("Milestone " + it.id + " was due " + fmtShort(it.dueDay), Bad, Page.TASKS, 0)
    }

    app.budgetView?.summary?.let { out += budgetAttention(it) }
    if (app.desktopUpdate.info.status == UpdateStatus.OUT_OF_DATE) {
        out += Attention("BaseCamp's source has changed since this build. Update it from Settings.", Warn, Page.SETTINGS)
    }
    app.phoneUpdates.info.forEach { (p, i) ->
        if (i.status == UpdateStatus.OUT_OF_DATE) {
            out += Attention(
                "The " + p.label + " app on the phone is out of date. Update it from Settings.", Warn, Page.SETTINGS,
                project = if (p == PhoneApp.TODO) Page.TASKS else Page.BUDGET,
            )
        }
    }
    when (app.budgetFresh()) {
        Freshness.OFFLINE -> out += Attention(app.budgetStatusText(), Bad, Page.BUDGET, 0)
        Freshness.STALE -> out += Attention(app.budgetStatusText(), Warn, Page.BUDGET, 0)
        else -> Unit
    }

    fun rank(c: Color) = if (c == Bad) 0 else if (c == Warn) 1 else 2
    return out.sortedBy { rank(it.tone) }
}

/** A budget status as one of the three attention tones (ranking needs plain colours, not the themed ones). */
fun budgetTone(status: String): Color = when (status) {
    "OVER", "UNPLANNED" -> Bad
    "WATCH" -> Warn
    else -> Good
}
