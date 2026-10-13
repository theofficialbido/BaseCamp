package com.bido.tododesk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

@Composable
fun ChartsScreen(app: AppState) {
    val a = app.analysis
    ScreenColumn {
        GradientHeader {
            Column {
                Text("Charts and history", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Hours per week and the running total, planned against actually done.",
                    color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp,
                )
            }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (a.weeks.isEmpty()) {
                Panel(Modifier.fillMaxWidth()) {
                    SectionTitle("No data yet")
                    Subtle("Charts appear once the phone has synced a study plan.")
                }
                return@Column
            }
            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Hours per week")
                Legend()
                WeeklyBars(a.weeks, a.today)
            }
            Panel(Modifier.fillMaxWidth()) {
                SectionTitle("Running total")
                Legend()
                CumulativeLines(a.weeks, a.today)
                Subtle(
                    "The gap between the lines is how far behind you are at the end of each week. " +
                        "Weeks in the future only show the plan.",
                    modifier = Modifier.padding(top = 8.dp),
                    size = 12,
                )
            }
            if (app.history.size >= 2) {
                Panel(Modifier.fillMaxWidth()) {
                    SectionTitle("Overdue work over time")
                    OverdueLine(app.history)
                    Subtle("One point per day the phone synced. Lower is better.", modifier = Modifier.padding(top = 8.dp), size = 12)
                }
            }
        }
    }
}

@Composable
private fun Legend() {
    Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendDot(Color(0xFFB8BEE0), "Planned")
        LegendDot(Teal, "Done")
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        Text(label, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WeeklyBars(weeks: List<WeekStat>, today: Long) {
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.surfaceVariant
    val planned = Color(0xFFB8BEE0)
    val currentWeek = Analyzer.weekStart(today)
    Canvas(Modifier.fillMaxWidth().height(240.dp)) {
        val left = 36.dp.toPx()
        val bottom = 26.dp.toPx()
        val top = 8.dp.toPx()
        val plotW = size.width - left
        val plotH = size.height - bottom - top
        val maxH = (weeks.maxOf { maxOf(it.plannedMinutes, it.doneMinutes) } / 60f).coerceAtLeast(1f)
        val niceMax = Math.ceil(maxH / 5.0).toInt() * 5f
        for (i in 0..4) {
            val v = niceMax * i / 4
            val y = top + plotH - plotH * (v / niceMax)
            drawLine(grid, Offset(left, y), Offset(size.width, y), strokeWidth = 1f)
            drawText(measurer, "${v.toInt()}h", Offset(0f, y - 8.dp.toPx()), TextStyle(color = labelColor, fontSize = 10.sp))
        }
        val slot = plotW / weeks.size
        val barW = (slot * 0.34f).coerceAtMost(14.dp.toPx())
        weeks.forEachIndexed { i, w ->
            val cx = left + slot * i + slot / 2
            val ph = plotH * (w.plannedMinutes / 60f / niceMax)
            val dh = plotH * (w.doneMinutes / 60f / niceMax)
            drawRect(planned, Offset(cx - barW - 1f, top + plotH - ph), Size(barW, ph))
            drawRect(Teal, Offset(cx + 1f, top + plotH - dh), Size(barW, dh))
            if (w.weekStart == currentWeek) {
                drawLine(Indigo, Offset(cx, top), Offset(cx, top + plotH), strokeWidth = 2f)
            }
            if (i % 4 == 0 || weeks.size <= 12) {
                drawText(
                    measurer, fmtShort(w.weekStart), Offset(cx - 14.dp.toPx(), size.height - bottom + 6.dp.toPx()),
                    TextStyle(color = labelColor, fontSize = 10.sp),
                )
            }
        }
    }
}

@Composable
private fun CumulativeLines(weeks: List<WeekStat>, today: Long) {
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.surfaceVariant
    val currentWeek = Analyzer.weekStart(today)
    Canvas(Modifier.fillMaxWidth().height(240.dp)) {
        val left = 40.dp.toPx()
        val bottom = 26.dp.toPx()
        val top = 8.dp.toPx()
        val plotW = size.width - left - 8.dp.toPx()
        val plotH = size.height - bottom - top
        val maxH = weeks.last().cumulativePlanned / 60f
        val niceMax = Math.ceil(maxOf(maxH, 1f) / 50.0).toInt() * 50f
        for (i in 0..4) {
            val v = niceMax * i / 4
            val y = top + plotH - plotH * (v / niceMax)
            drawLine(grid, Offset(left, y), Offset(left + plotW, y), strokeWidth = 1f)
            drawText(measurer, "${v.toInt()}h", Offset(0f, y - 8.dp.toPx()), TextStyle(color = labelColor, fontSize = 10.sp))
        }
        fun x(i: Int) = left + if (weeks.size == 1) plotW / 2 else plotW * i / (weeks.size - 1)
        fun y(min: Int) = top + plotH - plotH * (min / 60f / niceMax)

        val plannedPath = Path()
        weeks.forEachIndexed { i, w -> if (i == 0) plannedPath.moveTo(x(i), y(w.cumulativePlanned)) else plannedPath.lineTo(x(i), y(w.cumulativePlanned)) }
        drawPath(plannedPath, Color(0xFFB8BEE0), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

        // Done line: only up to and including the current week.
        val donePath = Path()
        var started = false
        weeks.forEachIndexed { i, w ->
            if (w.weekStart > currentWeek) return@forEachIndexed
            if (!started) { donePath.moveTo(x(i), y(w.cumulativeDone)); started = true } else donePath.lineTo(x(i), y(w.cumulativeDone))
        }
        if (started) drawPath(donePath, Teal, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

        val idx = weeks.indexOfFirst { it.weekStart == currentWeek }
        if (idx >= 0) drawLine(Indigo, Offset(x(idx), top), Offset(x(idx), top + plotH), strokeWidth = 2f)
        weeks.forEachIndexed { i, w ->
            if (i % 6 == 0) {
                drawText(
                    measurer, fmtShort(w.weekStart), Offset(x(i) - 14.dp.toPx(), size.height - bottom + 6.dp.toPx()),
                    TextStyle(color = labelColor, fontSize = 10.sp),
                )
            }
        }
    }
}

@Composable
private fun OverdueLine(history: List<DaySummary>) {
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.surfaceVariant
    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val left = 40.dp.toPx()
        val bottom = 26.dp.toPx()
        val top = 8.dp.toPx()
        val plotW = size.width - left - 8.dp.toPx()
        val plotH = size.height - bottom - top
        val maxH = history.maxOf { it.overdueMinutes } / 60f
        val niceMax = Math.ceil(maxOf(maxH, 1f) / 5.0).toInt() * 5f
        for (i in 0..2) {
            val v = niceMax * i / 2
            val y = top + plotH - plotH * (v / niceMax)
            drawLine(grid, Offset(left, y), Offset(left + plotW, y), strokeWidth = 1f)
            drawText(measurer, "${v.toInt()}h", Offset(0f, y - 8.dp.toPx()), TextStyle(color = labelColor, fontSize = 10.sp))
        }
        val path = Path()
        history.forEachIndexed { i, h ->
            val x = left + plotW * i / (history.size - 1)
            val y = top + plotH - plotH * (h.overdueMinutes / 60f / niceMax)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Bad, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        val first = LocalDate.parse(history.first().date)
        val last = LocalDate.parse(history.last().date)
        drawText(measurer, "${first.dayOfMonth}/${first.monthValue}", Offset(left, size.height - bottom + 6.dp.toPx()), TextStyle(color = labelColor, fontSize = 10.sp))
        drawText(measurer, "${last.dayOfMonth}/${last.monthValue}", Offset(left + plotW - 24.dp.toPx(), size.height - bottom + 6.dp.toPx()), TextStyle(color = labelColor, fontSize = 10.sp))
    }
}
