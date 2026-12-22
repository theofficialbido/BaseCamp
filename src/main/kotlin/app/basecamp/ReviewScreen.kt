package app.basecamp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReviewScreen(app: AppState) {
    val a = app.analysis
    val thisWeek = Analyzer.weekStart(app.today)
    val weekStart = app.reviewWeek ?: thisWeek
    val existing = app.reviews.firstOrNull { it.weekStart == LocalDate.ofEpochDay(weekStart).toString() }
    val stat = a.weeks.firstOrNull { it.weekStart == weekStart }

    // The draft lives in AppState so it survives leaving the tab; it is dropped on save.
    val draft = app.reviewDrafts[weekStart] ?: ReviewDraft.initial(existing, stat?.doneMinutes ?: 0)
    fun edit(f: (ReviewDraft) -> ReviewDraft) { app.reviewDrafts[weekStart] = f(draft) }
    val hours = draft.hours
    val energy = draft.energy
    val wentWell = draft.wentWell
    val blockers = draft.blockers
    val learned = draft.learned
    val links = draft.links
    val nextFocus = draft.nextFocus
    var savedNote by remember(weekStart) { mutableStateOf<String?>(null) }

    ScreenColumn {
        GradientHeader {
            Column {
                Text("Weekly review", color = OnBanner, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Thursday is for writing up the week: it shows what you really understood.",
                    color = OnBannerMuted, style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(
                Modifier.weight(1.6f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Panel(Modifier.fillMaxWidth()) {
                    SectionTitle("Which week")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 1, 2, 3).forEach { back ->
                            val ws = thisWeek - 7L * back
                            FilterChip(
                                selected = weekStart == ws,
                                onClick = { app.reviewWeek = ws },
                                label = { Text(if (back == 0) "This week" else if (back == 1) "Last week" else "${fmtShort(ws)}") },
                            )
                        }
                    }
                    Subtle(
                        "Sat ${fmtShort(weekStart)} to Fri ${fmtShort(weekStart + 6)}" +
                            (stat?.let { "  ·  plan: ${formatMinutes(it.doneMinutes)} done of ${formatMinutes(it.plannedMinutes)}" } ?: ""),
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                Panel(Modifier.fillMaxWidth()) {
                    SectionTitle("How it went")
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = hours,
                            onValueChange = { v -> edit { it.copy(hours = v.filter { c -> c.isDigit() || c == '.' || c == ',' }.take(5)) } },
                            label = { Text("Hours actually done") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Column(Modifier.weight(1.4f)) {
                            Subtle("Energy", size = 12)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                (1..5).forEach { n ->
                                    FilterChip(selected = energy == n, onClick = { edit { it.copy(energy = n) } }, label = { Text("$n") })
                                }
                            }
                        }
                    }
                    Field("What went well", wentWell) { v -> edit { it.copy(wentWell = v) } }
                    Field("What got in the way", blockers) { v -> edit { it.copy(blockers = v) } }
                    Field("What I learned", learned) { v -> edit { it.copy(learned = v) } }
                    Field("Links (write-ups, repos, notes)", links) { v -> edit { it.copy(links = v) } }
                    Field("Focus for next week", nextFocus) { v -> edit { it.copy(nextFocus = v) } }
                    Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            val saved = app.saveReview(
                                WeeklyReview(
                                    weekStart = LocalDate.ofEpochDay(weekStart).toString(),
                                    planWeekNo = stat?.weekNo,
                                    hoursDone = ReviewDraft.parseHours(hours) ?: 0.0,
                                    energy = energy,
                                    wentWell = wentWell, blockers = blockers, learned = learned,
                                    links = links, nextFocus = nextFocus,
                                    savedAt = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")),
                                )
                            )
                            savedNote = if (saved) "Saved. It is now part of the notes folder." else "Not saved."
                        }, enabled = ReviewDraft.parseHours(hours) != null) { Text(if (existing == null) "Save review" else "Update review") }
                        if (ReviewDraft.parseHours(hours) == null) Subtle("Enter the hours as a number, like 12.5.", Modifier.padding(start = 14.dp))
                        savedNote?.let { Subtle(it, Modifier.padding(start = 14.dp)) }
                    }
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SectionTitle("Past reviews")
                if (app.reviews.isEmpty()) Subtle("Your saved reviews will appear here.")
                app.reviews.forEach { r ->
                    val ws = LocalDate.parse(r.weekStart).toEpochDay()
                    Panel(Modifier.fillMaxWidth().clip(RoundedCornerShape(Corners.card)).hoverClick { app.reviewWeek = ws }) {
                        Text("Week of ${fmtShort(ws)}", fontWeight = FontWeight.SemiBold)
                        Subtle("${String.format(java.util.Locale.US, "%.1f", r.hoursDone)} h  ·  energy ${r.energy}/5")
                        if (r.learned.isNotBlank()) {
                            Text(
                                r.learned.trim(),
                                fontSize = 13.sp,
                                maxLines = 3,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        minLines = 2,
        maxLines = 6,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
}

/** Unsaved text of one weekly review; kept in AppState per week so it survives leaving the tab. */
data class ReviewDraft(
    val hours: String, val energy: Int, val wentWell: String, val blockers: String,
    val learned: String, val links: String, val nextFocus: String,
) {
    companion object {
        /** The hours field as a number; a comma counts as a decimal point. Null when it is not a number (nothing is saved then). */
        fun parseHours(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

        /** What the form shows when nothing has been typed yet: the saved review, or the plan's done hours. */
        fun initial(existing: WeeklyReview?, doneMinutes: Int) = ReviewDraft(
            // A saved figure is shown exactly, or "Update review" would save the rounded one.
            hours = existing?.let { java.math.BigDecimal.valueOf(it.hoursDone).stripTrailingZeros().toPlainString() }
                ?: String.format(java.util.Locale.US, "%.1f", doneMinutes / 60.0),
            energy = existing?.energy ?: 3,
            wentWell = existing?.wentWell ?: "", blockers = existing?.blockers ?: "", learned = existing?.learned ?: "",
            links = existing?.links ?: "", nextFocus = existing?.nextFocus ?: "",
        )
    }
}
