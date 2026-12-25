package app.basecamp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyListState
import app.basecamp.budget.BudgetView
import app.basecamp.budget.EntryKind
import app.basecamp.budget.CategoryLine
import app.basecamp.budget.INCOME
import app.basecamp.budget.PhoneEntry
import app.basecamp.budget.PhoneSummary
import app.basecamp.budget.TRANSFER
import java.time.YearMonth

/**
 * What the Budget tabs remember while a category or account page is open on top (or another tab is shown), so Back
 * returns to the same filters, month and scroll position.
 */
class BudgetUiState {
    var recentFilter by mutableStateOf<String?>(null)
    var query by mutableStateOf("")
    var monthPick by mutableStateOf<Int?>(0)
    var kind by mutableStateOf<EntryKind?>(null)
    var account by mutableStateOf<String?>(null)
    val entriesList = LazyListState()
    val overviewScroll = ScrollState(0)
    val historyScroll = ScrollState(0)

    private var listed: Any? = null

    /** Takes Entries back to the top when its [filters] change, but not when it is only shown again after Back. */
    fun entriesFiltered(filters: Any) {
        if (listed != null && listed != filters) entriesList.requestScrollToItem(0)
        listed = filters
    }

    private var historyPick by mutableStateOf<YearMonth?>(null)
    private var historyBase by mutableStateOf<YearMonth?>(null)

    /** The month History shows: the one picked, unless the phone has moved on to a new month since. */
    fun historyMonth(current: YearMonth): YearMonth = historyPick?.takeIf { historyBase == current } ?: current

    fun selectHistoryMonth(current: YearMonth, picked: YearMonth) {
        historyBase = current
        historyPick = picked
    }
}

/** A page opened from the Budget pages, like the phone's category and account screens. Esc or the back arrow closes it. */
sealed class BudgetRoute {
    data class Category(val name: String, val month: YearMonth? = null) : BudgetRoute()
    data class Account(val name: String) : BudgetRoute()
}

/**
 * The Budget project, laid out like the phone app: Overview (the phone's Home), History (its History and trends) and
 * Entries (everything it sent), with category and account pages opened on top. Read-only: the phone is the source of truth.
 */
@Composable
fun BudgetPage(app: AppState, nav: Nav) {
    CompositionLocalProvider(LocalPhoneBudget provides app.budget) {
        Column(Modifier.fillMaxSize()) {
            val route = nav.budgetRoute
            if (LocalCompact.current && route == null) PageTabs(BudgetTabs, nav.budgetTab) { nav.go(Page.BUDGET, it) }
            when (route) {
                is BudgetRoute.Category -> CategoryPage(app, nav, route)
                is BudgetRoute.Account -> AccountPage(app, nav, route)
                null -> when (nav.budgetTab) {
                    0 -> BudgetOverview(app, nav)
                    1 -> BudgetHistory(app, nav)
                    else -> BudgetEntries(app, nav)
                }
            }
        }
    }
}

/** The freshness chip ("Budget phone · Live") and the refresh button, for the right of every Budget banner. */
@Composable
internal fun BudgetHeaderActions(app: AppState) {
    SourceChip("Budget phone", app.budgetFresh(), app.budgetPhoneMillis?.let { ago(it, app.budgetNow) })
    HeaderAction(Icons.Rounded.Refresh, "Refresh now (F5)") { app.refreshBudget() }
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

internal const val NoBudgetData =
    "The phone has not sent its budget yet. Open the Budget app on the same Wi-Fi as this PC; the numbers appear here by themselves."

/** The page body when there is nothing to show yet. */
@Composable
internal fun NoBudget(app: AppState, nav: Nav, title: String) {
    ScreenColumn {
        BrandHeader(title, "Budget Tracker", actions = { BudgetHeaderActions(app) })
        Column(Modifier.padding(Spacing.screen), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            BudgetStatusBanner(app, nav)
            EmptyState("No budget data yet", NoBudgetData, "Check again") { app.refreshBudget() }
        }
    }
}

/** Two columns on a wide window, one under the other on a narrow one. */
@Composable
internal fun TwoColumns(
    left: @Composable ColumnScope.() -> Unit,
    right: @Composable ColumnScope.() -> Unit,
    leftWeight: Float = 1f,
) {
    if (LocalCompact.current) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) { left(); right() }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xl), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(leftWeight), verticalArrangement = Arrangement.spacedBy(Spacing.md), content = left)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.md), content = right)
        }
    }
}

// ---- Overview: the phone's Home ---------------------------------------------------------------------------------

@Composable
private fun BudgetOverview(app: AppState, nav: Nav) {
    val v = app.budgetView ?: return NoBudget(app, nav, "Budget")
    ScreenColumn {
        Column(Modifier.verticalScroll(nav.budgetUi.overviewScroll)) {
            BalanceBanner(app, v)
            Column(
                Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                BudgetStatusBanner(app, nav)
                AccountsRow(v, nav)
                val s = v.summary
                if (s != null && (s.planned > 0 || s.leftToSpend != 0.0)) PaceCard(s)
                TwoColumns(
                    left = { CategoriesSection(v, nav) },
                    right = { RecentSection(v, nav) },
                )
            }
        }
    }
}

/**
 * The banner: the month, one hero number (left to spend: the total of the four accounts, with a quiet caption saying
 * so), a slim bar of spent against planned, and one quiet line with money in, money out and the days left.
 */
@Composable
private fun BalanceBanner(app: AppState, v: BudgetView) {
    val s = v.summary
    BrandHeader(
        title = monthLabel(v.month),
        subtitle = s?.let { "${dateLabelLong(it.monthStart)} to ${dateLabelLong(it.monthEnd)}" },
        actions = { BudgetHeaderActions(app) },
    ) {
        val hero: @Composable ColumnScope.() -> Unit = {
            Text("Left to spend", color = OnBannerMuted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = Spacing.sm))
            val left = v.leftToSpend
            Row(verticalAlignment = Alignment.Bottom) {
                FitText(
                    left?.let { egp(it) } ?: "—",
                    style = MaterialTheme.typography.displaySmall,
                    color = if (left != null && left < 0) onBannerStatus("OVER") else OnBanner,
                    minFontSize = MaterialTheme.typography.titleLarge.fontSize,
                    modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                )
                Text(" EGP", color = OnBannerMuted, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.alignByBaseline())
            }
            Text(
                if (v.budget.hasOpeningBalances) "From your ${v.budget.accounts.size} accounts" else "From your accounts · set starting balances on the phone",
                color = OnBannerMuted, style = MaterialTheme.typography.bodySmall,
            )
        }
        val bar: @Composable ColumnScope.() -> Unit = {
            if (s != null) {
                val planned = s.planned
                val spent = s.spent
                val frac = if (planned <= 0) (if (spent > 0) 1f else 0f) else (spent / planned).toFloat()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HeaderProgress(frac, onBannerStatus(s.status), Modifier.weight(1f))
                    Spacer(Modifier.width(Spacing.md))
                    Text(
                        if (planned > 0) "${egp(spent)} / ${egp(planned)}" else "${egp(spent)} spent",
                        color = OnBannerMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    )
                }
                StatLine(
                    listOf("${egp(s.received)} in", "${egp(spent)} out", plural(s.daysLeft, "day") + " left"),
                    color = OnBannerMuted, modifier = Modifier.padding(top = Spacing.sm),
                )
                if (planned <= 0) {
                    Text(
                        "Set a plan in each category on the phone to see spent against planned.",
                        color = OnBannerMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Spacing.sm),
                    )
                }
            }
        }
        if (LocalCompact.current) {
            Column { hero(); Spacer(Modifier.size(Spacing.lg)); bar() }
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f), content = hero)
                Spacer(Modifier.width(Spacing.xxl))
                Column(Modifier.weight(1f).padding(bottom = Spacing.xxs), content = bar)
            }
        }
    }
}

internal fun dateLabelLong(d: java.time.LocalDate): String =
    d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH))

/** The accounts as tiles under the banner, each with the look chosen on the phone. Click one to open it. */
@Composable
private fun AccountsRow(v: BudgetView, nav: Nav) {
    if (v.budget.accounts.isEmpty()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        v.budget.accounts.forEach { a ->
            AppCard(Modifier.weight(1f), onClick = { nav.openBudget(BudgetRoute.Account(a.name)) }, clickLabel = "Open ${a.name}") {
                Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                    AccountBadge(a.name, size = 40.dp)
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(
                            a.name + if (a.hub) "  ·  main" else "", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        FitText(
                            egpPrecise(a.balance) + " EGP", style = MaterialTheme.typography.titleMedium,
                            color = if (a.balance < -0.005) negativeColor() else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/** What you can spend per day to last the month, plus a warning only when something is off pace (the phone's own figures). */
@Composable
private fun PaceCard(s: PhoneSummary) {
    val days = plural(s.daysLeft, "day")
    AppCard {
        Row(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            TonalIcon(Icons.Rounded.Speed, MaterialTheme.colorScheme.primary, size = 36.dp, iconSize = 20.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                if (s.leftToSpend <= 0) {
                    Text("Nothing left to spend", style = MaterialTheme.typography.titleSmall)
                    Text("$days to go. Add income on the phone when it arrives and this updates.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(
                        buildAnnotatedString {
                            append("About ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(egp(Math.floor(s.safePerDay))) }
                            append(" EGP a day")
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Normal),
                    )
                    Text("to last the $days left", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                val projected = s.projectedSpend
                if (projected == null) {
                    Text("Month-end projection not available yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text(
                        if (s.planned > 0) "At this pace: ${egp(projected)} of ${egp(s.planned)} planned" else "At this pace: ${egp(projected)} EGP this month",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (s.planned > 0 && projected > s.planned) watchColor() else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                s.atRisk.firstOrNull()?.let { c ->
                    val more = s.atRisk.size - 1
                    Text(
                        "${c.name} heading for ${egp(c.projected)} of ${egp(c.planned)}" + if (more > 0) " (+$more more)" else "",
                        style = MaterialTheme.typography.bodySmall, color = watchColor(), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoriesSection(v: BudgetView, nav: Nav) {
    SectionHeader("Categories", action = "History", onAction = { nav.go(Page.BUDGET, 1) })
    if (v.lines.isEmpty()) {
        Subtle("No categories from the phone yet.")
        return
    }
    v.lines.forEach { line -> CategoryCard(line) { nav.openBudget(BudgetRoute.Category(line.name)) } }
}

/** A category: its icon badge, "176 of 3,200 EGP", the status pill and a progress bar, in the phone's order. */
@Composable
internal fun CategoryCard(t: CategoryLine, onClick: () -> Unit) {
    val color = statusColor(t.status)
    val frac = if (t.planned <= 0) (if (t.actual > 0) 1f else 0f) else (t.actual / t.planned).toFloat()
    AppCard(onClick = onClick, clickLabel = "Open ${t.name}") {
        Column(Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md, bottom = Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(t.name)
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(t.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (t.planned > 0) "${egp(t.actual)} of ${egp(t.planned)} EGP" else "${egp(t.actual)} EGP, no plan set", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Spacer(Modifier.width(Spacing.sm))
                Pill(t.status, color)
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.xs).size(20.dp),
                )
            }
            CardProgress(frac, color, Modifier.padding(top = Spacing.md))
        }
    }
}

/** The newest entries, filtered like the phone's chips, grouped by day. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentSection(v: BudgetView, nav: Nav) {
    var filter by nav.budgetUi::recentFilter
    SectionHeader("Recent", action = "All entries", onAction = { nav.go(Page.BUDGET, 2) })
    val options = listOf<String?>(null, INCOME, TRANSFER) + v.budget.categories.map { it.name }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        options.forEach { o ->
            FilterChip(
                selected = filter == o, onClick = { filter = o }, label = { Text(o ?: "All") },
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            )
        }
    }
    val all = v.newestFirst(v.budget.entries)
    val shown = all.filter { filter == null || it.category.equals(filter, ignoreCase = true) }.take(40)
    if (shown.isEmpty()) {
        EmptyNote(if (all.isEmpty()) "Nothing here yet. Entries added on the phone show up here." else "Nothing in this filter.")
    }
    EntriesByDay(shown, nav)
}

/** Entries under "Today", "Yesterday", "Mon 28 Sep". Clicking one opens its category (a transfer opens the account it left). */
@Composable
internal fun EntriesByDay(entries: List<PhoneEntry>, nav: Nav, note: ((PhoneEntry) -> String?)? = null) {
    BudgetView.byDay(entries).forEach { (day, list) ->
        DayHeader(day)
        list.forEach { e ->
            Column {
                EntryRow(e, onClick = { nav.openBudget(entryRoute(e)) })
                note?.invoke(e)?.let {
                    Text(
                        it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.md, top = Spacing.xxs),
                    )
                }
            }
        }
    }
}

/** [EntriesByDay] for a long list: draws the first rows and a "Show more" button, so a year of history does not freeze the page. */
@Composable
internal fun CappedEntriesByDay(entries: List<PhoneEntry>, nav: Nav, resetKey: Any?, note: ((PhoneEntry) -> String?)? = null) {
    var limit by remember(resetKey) { mutableStateOf(EntryPageSize) }
    EntriesByDay(entries.take(limit), nav, note)
    if (entries.size > limit) {
        TextButton(onClick = { limit += EntryPageSize }, modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)) {
            Text("Show more (${entries.size - limit} left)")
        }
    }
}

private const val EntryPageSize = 100

internal fun entryRoute(e: PhoneEntry): BudgetRoute =
    if (e.isTransfer && e.account != null) BudgetRoute.Account(e.account) else BudgetRoute.Category(e.category, null)

@Composable
internal fun EmptyNote(text: String) {
    Row(Modifier.padding(vertical = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Spacing.sm))
        Subtle(text, size = 14)
    }
}
