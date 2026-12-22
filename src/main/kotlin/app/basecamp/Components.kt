package app.basecamp

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.basecamp.budget.BudgetFetch

val NeutralGrey = Color(0xFF7C8294)
/** An update handed over but not yet confirmed by the phone. */
val SentTone = Color(0xFF4553C4)

/**
 * A fixed status tone as a text colour: the theme's readable version of it, since the fixed ones are made for dots and
 * bars and are too pale on white or too dark on black to read.
 */
@Composable @ReadOnlyComposable
fun textTone(tone: Color): Color = when (tone) {
    Good -> incomeColor()
    Warn -> watchColor()
    Bad -> negativeColor()
    NeutralGrey -> MaterialTheme.colorScheme.onSurfaceVariant
    SentTone -> MaterialTheme.colorScheme.primary
    else -> tone
}

/** How fresh a data source is, shown as a colored dot and a word (never color alone). */
enum class Freshness(val word: String) {
    LIVE("Live"), STALE("Stale"), OFFLINE("Offline"), WAITING("Waiting");

    fun color(): Color = when (this) {
        LIVE -> Good
        STALE -> Warn
        OFFLINE -> Bad
        WAITING -> NeutralGrey
    }
}

private const val STALE_AFTER_MS = 60L * 60 * 1000

fun phoneFreshness(lastSync: Long?, now: Long = System.currentTimeMillis()): Freshness = when {
    lastSync == null -> Freshness.WAITING
    now - lastSync > STALE_AFTER_MS -> Freshness.STALE
    else -> Freshness.LIVE
}

/** The phone syncs on every change and hourly while on the PC's network, so two hours without a sync is stale. */
const val BUDGET_STALE_AFTER_MS = 2L * 60 * 60 * 1000

/**
 * Freshness of the Budget pages = when the phone last actually synced. Never live because a file is merely readable:
 * nothing or a version 1 snapshot is WAITING, unreadable files are OFFLINE, a sync under two hours old is LIVE, older is STALE.
 */
fun budgetFreshness(fetch: BudgetFetch?, now: Long = System.currentTimeMillis()): Freshness = when (fetch) {
    null, BudgetFetch.Waiting -> Freshness.WAITING
    is BudgetFetch.Error -> Freshness.OFFLINE
    is BudgetFetch.Ok -> if (now - fetch.receivedAt < BUDGET_STALE_AFTER_MS) Freshness.LIVE else Freshness.STALE
}

/** One line saying what the freshness means, for chips and banners. */
fun budgetFetchMessage(fetch: BudgetFetch?, now: Long = System.currentTimeMillis()): String = when (fetch) {
    null -> "Checking what the phone last sent..."
    BudgetFetch.Waiting -> "Waiting for the phone. Open the Budget app on the same Wi-Fi as this PC to send its first update."
    is BudgetFetch.Error -> "Could not read what the phone sent: ${fetch.message}"
    is BudgetFetch.Ok ->
        if (budgetFreshness(fetch, now) == Freshness.LIVE) "Synced from the phone ${ago(fetch.receivedAt, now)}."
        else "Last synced from the phone ${ago(fetch.receivedAt, now)}. Open the Budget app on the same Wi-Fi as this PC to update."
}

/** A small white pill for gradient headers: "ToDo - Live - 2 min ago". */
@Composable
fun SourceChip(name: String, freshness: Freshness, detail: String?, modifier: Modifier = Modifier) {
    Row(
        modifier.background(Color.White, RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).background(freshness.color(), CircleShape))
        Text(
            name + "  " + freshness.word + (detail?.let { "  ·  $it" } ?: ""),
            color = Color(0xFF1B1F2A), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** The KPI tile used on every page: a small label, a big value and an optional hint line. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, hint: String? = null, tone: Color? = null) {
    Column(
        modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).padding(16.dp),
    ) {
        Subtle(label, size = 12)
        FitText(
            value, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), minFontSize = 14.sp,
            color = tone?.let { textTone(it) } ?: MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 4.dp),
        )
        if (hint != null) Subtle(hint, modifier = Modifier.padding(top = 2.dp), size = 12)
    }
}

/** Equal-width row of tiles; the Row keeps a 16 dp gap like every other layout. */
@Composable
fun TileRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), content = content)
}

/** What to show before any data exists: says what is missing and the one next step. */
@Composable
fun EmptyState(title: String, body: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center)
            Subtle(body, modifier = Modifier.padding(top = 6.dp), size = 14)
            if (actionLabel != null && onAction != null) {
                Button(onClick = onAction, modifier = Modifier.padding(top = 14.dp)) { Text(actionLabel) }
            }
        }
    }
}

/** A colored notice strip, for offline and stale data. */
@Composable
fun Banner(title: String, body: String, tone: Color, action: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().background(tone.copy(alpha = 0.14f), RoundedCornerShape(16.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = textTone(tone))
            Subtle(body, size = 13)
        }
        action?.invoke()
    }
}

@Composable
fun RefreshButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.Refresh, contentDescription = "Refresh now", tint = Color.White)
    }
}

@Composable
fun PageTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    TabRow(
        selectedTabIndex = selected,
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.primary,
    ) {
        labels.forEachIndexed { i, label ->
            Tab(selected = i == selected, onClick = { onSelect(i) }, text = { Text(label) })
        }
    }
}
