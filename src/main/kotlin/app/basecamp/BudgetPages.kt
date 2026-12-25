package app.basecamp

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.basecamp.budget.BudgetView
import app.basecamp.budget.EntryKind
import app.basecamp.budget.INCOME
import app.basecamp.budget.MonthPoint
import app.basecamp.budget.PhoneEntry
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---- History: the phone's "History and trends" ------------------------------------------------------------------

@Composable
internal fun BudgetHistory(app: AppState, nav: Nav) {
    val v = app.budgetView ?: return NoBudget(app, nav, "History and trends")
    val ui = nav.budgetUi
    val selected = ui.historyMonth(v.month)
    val points = remember(v) { v.history(6) }
    val current = remember(v, selected) { v.lines(selected) }
    val previous = remember(v, selected) { v.lines(selected.minusMonths(1)) }
    val spent = v.spent(selected)
    val before = v.spent(selected.minusMonths(1))
    val prevName = shortMonth(selected.minusMonths(1))
    val rows = current.filter { it.actual > 0 || (previous.firstOrNull { p -> p.name == it.name }?.actual ?: 0.0) > 0 }.sortedByDescending { it.actual }

    ScreenColumn {
        Column(Modifier.verticalScroll(ui.historyScroll)) {
            BrandHeader("History and trends", monthLabel(selected), actions = { BudgetHeaderActions(app) }) {
                Text("Spent in ${fullMonth(selected)}", color = OnBannerMuted, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = Spacing.sm))
                Row(verticalAlignment = Alignment.Bottom) {
                    FitText(
                        egp(spent), style = MaterialTheme.typography.displaySmall, color = OnBanner,
                        minFontSize = MaterialTheme.typography.titleLarge.fontSize, modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                    )
                    Text(" EGP", color = OnBannerMuted, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.alignByBaseline())
                }
                StatLine(
                    listOf("${egp(v.received(selected))} in", "${egp(spent)} out") +
                        (if (selected == v.month) listOfNotNull(v.leftToSpend?.let { "${egp(it)} left" }) else emptyList()),
                    color = OnBannerMuted, modifier = Modifier.padding(top = Spacing.sm),
                )
                val diff = spent - before
                if (before > 0 || spent > 0) {
                    Text(
                        when {
                            before <= 0 -> "Nothing recorded in $prevName to compare with."
                            diff > 0.5 -> "${egp(diff)} EGP more than $prevName."
                            diff < -0.5 -> "${egp(-diff)} EGP less than $prevName."
                            else -> "About the same as $prevName."
                        },
                        color = OnBanner, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = Spacing.sm),
                    )
                }
            }
            Column(Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                BudgetStatusBanner(app, nav)
                TwoColumns(
                    leftWeight = 1.1f,
                    left = {
                        AppCard {
                            Column(Modifier.padding(Spacing.lg)) {
                                Text("Spending by month", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Click a month to look at it.", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = Spacing.md),
                                )
                                MonthBars(points, selected) { ui.selectHistoryMonth(v.month, it) }
                                Row(Modifier.padding(top = Spacing.md), horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                                    LegendDot(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), "Spent")
                                    LegendDot(incomeColor(), "Received")
                                }
                            }
                        }
                        Subtle(
                            "This month is the phone's own summary. Earlier months are added up from the entries it sent, " +
                                "without transfers, and start on the 1st.",
                            size = 12,
                        )
                    },
                    right = {
                        SectionHeader("Where it went")
                        if (rows.isEmpty()) EmptyNote("Nothing recorded in ${monthLabel(selected)}. Pick another month.")
                        val total = rows.sumOf { it.actual }.coerceAtLeast(1.0)
                        rows.forEach { c ->
                            val was = previous.firstOrNull { it.name == c.name }?.actual ?: 0.0
                            val change = c.actual - was
                            val share = (c.actual / total).toFloat().coerceIn(0f, 1f)
                            val (icon, changeText) = when {
                                was <= 0 && c.actual > 0 -> Icons.Rounded.AutoAwesome to "New this month"
                                change > 0.5 -> Icons.Rounded.ArrowUpward to "${egp(change)} more than $prevName"
                                change < -0.5 -> Icons.Rounded.ArrowDownward to "${egp(-change)} less than $prevName"
                                else -> Icons.Rounded.Remove to "Same as $prevName"
                            }
                            AppCard(onClick = { nav.openBudget(BudgetRoute.Category(c.name, selected)) }, clickLabel = "Open ${c.name}") {
                                Column(Modifier.padding(Spacing.md)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconBadge(c.name)
                                        Spacer(Modifier.width(Spacing.md))
                                        Column(Modifier.weight(1f)) {
                                            Text(c.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(icon, null, Modifier.size(14.dp), tint = if (change > 0.5) watchColor() else MaterialTheme.colorScheme.onSurfaceVariant)
                                                Spacer(Modifier.width(Spacing.xs))
                                                Text(changeText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                            }
                                        }
                                        Column(Modifier.padding(start = Spacing.sm), horizontalAlignment = Alignment.End) {
                                            Text(egp(c.actual), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                            Text("${(share * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    CardProgress(share, categoryColor(c.name), Modifier.padding(top = Spacing.md))
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

/** A rounded bar per month, a green tick for income; the chosen month is wider and in the banner gradient. */
@Composable
private fun MonthBars(points: List<MonthPoint>, selected: YearMonth, onSelect: (YearMonth) -> Unit) {
    val top = points.maxOfOrNull { maxOf(it.spent, it.income) }?.coerceAtLeast(1.0) ?: 1.0
    val chartHeight = 180.dp
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
        points.forEach { p ->
            val isSelected = p.month == selected
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            val bar = (p.spent / top).toFloat()
            val tick = (p.income / top).toFloat().coerceIn(0f, 1f)
            val description = "${fullMonth(p.month)}, spent ${egp(p.spent)} EGP" +
                (if (p.income > 0) ", received ${egp(p.income)} EGP" else "") + if (isSelected) ", selected" else ""
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(Corners.chip))
                    .background(if (hovered && !isSelected) MaterialTheme.colorScheme.surfaceContainerLow else androidx.compose.ui.graphics.Color.Transparent)
                    .hoverable(source)
                    .hoverClick(label = "Show ${fullMonth(p.month)}") { onSelect(p.month) }
                    .semantics(mergeDescendants = true) { contentDescription = description; this.selected = isSelected },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    egpShort(p.spent), style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Spacing.xs))
                Box(Modifier.fillMaxWidth().height(chartHeight), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier.width(if (isSelected) 40.dp else 28.dp).fillMaxHeight(bar.coerceIn(0.02f, 1f))
                            .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp, bottomStart = 4.dp, bottomEnd = 4.dp))
                            .then(
                                if (isSelected) Modifier.background(HeaderGradient)
                                else Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = if (hovered) 0.45f else 0.3f)),
                            ),
                    )
                    if (p.income > 0) {
                        Box(Modifier.fillMaxHeight(tick).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.width(44.dp).height(3.dp).background(incomeColor(), RoundedCornerShape(2.dp)))
                        }
                    }
                }
                Text(
                    shortMonth(p.month), style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = Spacing.xs),
                )
            }
        }
    }
}

// ---- Category: the phone's category page ------------------------------------------------------------------------

@Composable
internal fun CategoryPage(app: AppState, nav: Nav, route: BudgetRoute.Category) {
    val v = app.budgetView ?: return NoBudget(app, nav, route.name)
    val category = route.name
    var month by remember(route) { mutableStateOf(route.month ?: v.month) }
    val isIncome = category.equals(INCOME, ignoreCase = true)
    val line = remember(v, month) { v.lines(month) }.firstOrNull { it.name.equals(category, ignoreCase = true) }
    val items = remember(v, category, month) { v.categoryEntries(category, month) }
    val total = items.sumOf { it.amount }
    val groups = remember(items) { BudgetView.groups(items) }
    var expanded by remember(route, month) { mutableStateOf(setOf<String>()) }

    ScreenColumn {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            BrandHeader(category, if (isIncome) "Income" else "Category", onBack = { nav.backBudget() }, actions = { BudgetHeaderActions(app) }) {
                Row(Modifier.padding(top = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    HeaderAction(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous month") { month = month.minusMonths(1) }
                    Text(
                        monthLabel(month), color = OnBanner, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                        modifier = Modifier.width(180.dp),
                    )
                    if (month < v.month) HeaderAction(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next month") { month = month.plusMonths(1) }
                }
                Row(Modifier.padding(top = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(category, 48.dp)
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(if (isIncome) "Received" else "Spent", color = OnBannerMuted, style = MaterialTheme.typography.labelLarge)
                        Row(verticalAlignment = Alignment.Bottom) {
                            FitText(
                                egp(total), style = MaterialTheme.typography.displaySmall, color = OnBanner,
                                minFontSize = MaterialTheme.typography.titleLarge.fontSize, modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                            )
                            Text(" EGP", color = OnBannerMuted, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.alignByBaseline())
                        }
                    }
                    if (line != null) Pill(line.status, onBannerStatus(line.status), Modifier.padding(start = Spacing.sm))
                }
                if (line != null) {
                    val frac = if (line.planned <= 0) (if (line.actual > 0) 1f else 0f) else line.percent.toFloat()
                    Row(Modifier.padding(top = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                        HeaderProgress(frac, onBannerStatus(line.status), Modifier.weight(1f))
                        Spacer(Modifier.width(Spacing.md))
                        Text(
                            if (line.planned > 0) "${egp(line.actual)} / ${egp(line.planned)}" else "No plan set",
                            color = OnBannerMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        )
                    }
                }
                val parts = buildList {
                    if (line != null && line.planned > 0) add("${(line.percent * 100).toInt()}% of plan used")
                    if (items.isNotEmpty()) {
                        add(plural(items.size, "entry", "entries"))
                        add("average ${egpPrecise(Math.round(total / items.size * 100) / 100.0)} EGP")
                    }
                }
                if (parts.isNotEmpty()) StatLine(parts, color = OnBannerMuted, modifier = Modifier.padding(top = Spacing.sm))
            }
            Column(Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                BudgetStatusBanner(app, nav)
                if (items.isEmpty()) {
                    EmptyNote("Nothing in $category in ${monthLabel(month)}.")
                    return@Column
                }
                TwoColumns(
                    left = {
                        if (line != null) {
                            AppCard {
                                Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                                    Text("Monthly plan", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(if (line.planned > 0) "${egp(line.planned)} EGP" else "Not set", style = MaterialTheme.typography.titleMedium)
                                    Subtle("Change it on the phone: the phone is the source of truth.", size = 12)
                                }
                            }
                        }
                        SectionHeader("Where it went")
                        groups.forEach { g ->
                            val open = g.label in expanded
                            val share = if (total <= 0) 0f else (g.total / total).toFloat().coerceIn(0f, 1f)
                            AppCard(onClick = { expanded = if (open) expanded - g.label else expanded + g.label }, clickLabel = if (open) "Collapse" else "Expand") {
                                Column(Modifier.padding(Spacing.md)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(g.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${g.entries.size}× · ${(share * 100).toInt()}% of ${category.lowercase()}",
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                                            )
                                        }
                                        Text(egpPrecise(g.total), style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.padding(start = Spacing.sm))
                                        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Spacing.xs))
                                    }
                                    CardProgress(share, categoryColor(category), Modifier.padding(top = Spacing.md))
                                    if (open) {
                                        Column(Modifier.padding(top = Spacing.sm)) {
                                            g.entries.forEach { e ->
                                                Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text(dateLabel(e.day), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                                    e.account?.let { AccountLabel(it); Spacer(Modifier.width(Spacing.md)) }
                                                    Text(egpPrecise(e.amount), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    right = {
                        SectionHeader("All entries")
                        CappedEntriesByDay(items, nav, resetKey = route to month)
                    },
                )
            }
        }
    }
}

// ---- Account: the phone's account page --------------------------------------------------------------------------

private val LongDay = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

@Composable
internal fun AccountPage(app: AppState, nav: Nav, route: BudgetRoute.Account) {
    val v = app.budgetView ?: return NoBudget(app, nav, route.name)
    val b = v.budget.account(route.name)
    if (b == null) {
        ScreenColumn {
            BrandHeader(route.name, "Account", onBack = { nav.backBudget() })
            Column(Modifier.padding(Spacing.screen)) { EmptyNote("The phone did not send an account called ${route.name}.") }
        }
        return
    }
    val mine = remember(v, b.name) { v.accountEntries(b.name) }
    val month = remember(v, b.name) { mine.filter { e -> v.monthOf(e) == v.month } }
    fun effect(e: PhoneEntry): Double = when {
        e.isTransfer -> if (e.toAccount.equals(b.name, true)) e.amount else -e.amount
        e.isIncome -> e.amount
        else -> -e.amount
    }
    ScreenColumn {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            BrandHeader(b.name, if (b.hub) "Main account, funds the others" else "Account", onBack = { nav.backBudget() }, actions = { BudgetHeaderActions(app) }) {
                Row(Modifier.padding(top = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                    AccountBadge(b.name, size = 48.dp, onBanner = true)
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text("Balance", color = OnBannerMuted, style = MaterialTheme.typography.labelLarge)
                        Row(verticalAlignment = Alignment.Bottom) {
                            FitText(
                                egpPrecise(b.balance), style = MaterialTheme.typography.displaySmall,
                                color = if (b.balance < 0) onBannerStatus("OVER") else OnBanner,
                                minFontSize = MaterialTheme.typography.titleLarge.fontSize, modifier = Modifier.weight(1f, fill = false).alignByBaseline(),
                            )
                            Text(" EGP", color = OnBannerMuted, style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.alignByBaseline())
                        }
                    }
                }
                Text(
                    "From ${egpPrecise(b.openingBalance)} EGP on ${b.openingDay?.format(LongDay) ?: "its opening day"}",
                    color = OnBannerMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = Spacing.sm),
                )
            }
            Column(Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                BudgetStatusBanner(app, nav)
                TwoColumns(
                    leftWeight = 0.7f,
                    left = {
                        AppCard {
                            Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                Text("Opening balance", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "What ${b.name} held at the start of its opening day. Entries from that day on are added. " +
                                        "The balance above is the phone's own figure.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        AppCard {
                            Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                                Text("In ${monthLabel(v.month)}", style = MaterialTheme.typography.titleSmall)
                                val inflow = month.map(::effect).filter { it > 0 }.sum()
                                val outflow = -month.map(::effect).filter { it < 0 }.sum()
                                StatLine(
                                    listOf("${egp(inflow)} in", "${egp(outflow)} out", plural(month.size, "entry", "entries")),
                                    modifier = Modifier.padding(top = Spacing.xs),
                                )
                            }
                        }
                    },
                    right = {
                        SectionHeader("Entries")
                        if (mine.isEmpty()) EmptyNote("Entries paid from or into ${b.name} show up here.")
                        CappedEntriesByDay(mine, nav, resetKey = route) { e ->
                            val day = b.openingDay
                            if (day != null && e.day != null && e.day.isBefore(day)) "Before the opening day, not counted" else null
                        }
                    },
                )
            }
        }
    }
}

// ---- Entries: everything the phone sent ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BudgetEntries(app: AppState, nav: Nav) {
    val v = app.budgetView ?: return NoBudget(app, nav, "Entries")
    val ui = nav.budgetUi
    var query by ui::query
    var monthPick by ui::monthPick
    var kind by ui::kind
    var account by ui::account
    val months = remember(v) { v.history(6).map { it.month }.reversed() }
    val month = monthPick?.let { months.getOrNull(it) }
    val q = query.trim().lowercase()
    val rows = remember(v, q, month, kind, account) {
        v.newestFirst(v.budget.entries)
            .filter { month == null || v.monthOf(it) == month }
            .filter { kind == null || it.kind == kind }
            .filter { account == null || it.account.equals(account, true) || it.toAccount.equals(account, true) }
            .filter {
                q.isEmpty() || it.title.lowercase().contains(q) || it.description.lowercase().contains(q) ||
                    it.place.lowercase().contains(q) || it.category.lowercase().contains(q)
            }
    }
    LaunchedEffect(q, month, kind, account) { ui.entriesFiltered(listOf(q, month, kind, account)) }
    val days = remember(rows) { BudgetView.byDay(rows) }
    val chip = Modifier.pointerHoverIcon(PointerIcon.Hand)

    ScreenColumn {
        BrandHeader("Entries", "Everything the phone sent. Read-only: add or change entries on the phone.", actions = { BudgetHeaderActions(app) })
        Column(Modifier.padding(start = Spacing.screen, end = Spacing.screen, top = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            BudgetStatusBanner(app, nav)
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text("Search merchant, description or category") }, modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                months.forEachIndexed { i, m -> FilterChip(selected = monthPick == i, onClick = { monthPick = i }, label = { Text(shortMonth(m)) }, modifier = chip) }
                FilterChip(selected = monthPick == null, onClick = { monthPick = null }, label = { Text("All time") }, modifier = chip)
                Spacer(Modifier.width(Spacing.lg))
                listOf(null to "All", EntryKind.EXPENSE to "Expenses", EntryKind.INCOME to "Income", EntryKind.TRANSFER to "Transfers").forEach { (k, l) ->
                    FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(l) }, modifier = chip)
                }
                Spacer(Modifier.width(Spacing.lg))
                FilterChip(selected = account == null, onClick = { account = null }, label = { Text("Any account") }, modifier = chip)
                v.budget.accounts.forEach { a ->
                    FilterChip(
                        selected = account == a.name, onClick = { account = if (account == a.name) null else a.name },
                        label = { Text(a.name) }, leadingIcon = { AccountGlyph(a.name, 18.dp) }, modifier = chip,
                    )
                }
            }
            StatLine(
                listOf(
                    plural(rows.size, "entry", "entries"),
                    "spent ${egp(rows.filter { it.isSpending }.sumOf { it.amount })} EGP",
                    "received ${egp(rows.filter { it.isIncome }.sumOf { it.amount })} EGP",
                ),
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = Spacing.xs),
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        if (rows.isEmpty()) {
            Column(Modifier.padding(horizontal = Spacing.screen)) { EmptyNote("No entries match these filters.") }
        } else {
            LazyColumn(
                state = ui.entriesList,
                modifier = Modifier.fillMaxSize().padding(horizontal = Spacing.screen),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = Spacing.md),
            ) {
                days.forEach { (day, list) ->
                    item { DayHeader(day) }
                    items(list) { e -> EntryRow(e, onClick = { nav.openBudget(entryRoute(e)) }) }
                }
            }
        }
    }
}
