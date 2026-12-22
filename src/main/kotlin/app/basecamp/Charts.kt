package app.basecamp

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate

/** Categorical colors, in a fixed order so a category keeps its color across charts. */
val ChartPalette = listOf(
    Color(0xFF4553C4), Color(0xFF00897B), Color(0xFFD99A1E), Color(0xFFD64545),
    Color(0xFF8E5BD1), Color(0xFF2E9E6B), Color(0xFFE0782B), Color(0xFF3A8FD6),
)
/** The "planned" series: a quiet tint of the theme's accent. */
val PlannedColor: Color
    @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)

/** One line or one set of bars. A null value leaves a gap (line) or no bar. */
data class Series(val name: String, val color: Color, val values: List<Double?>, val dashed: Boolean = false)

/** Rounds up to 1, 2 or 5 times a power of ten so the axis gets tidy gridlines. */
fun niceMax(v: Double): Double {
    if (v <= 0.0) return 1.0
    val exp = Math.pow(10.0, Math.floor(Math.log10(v)))
    val f = v / exp
    val nice = when {
        f <= 1.0 -> 1.0
        f <= 2.0 -> 2.0
        f <= 5.0 -> 5.0
        else -> 10.0
    }
    return nice * exp
}

/** Short axis numbers: 1.2k, 340. */
fun compact(v: Double): String = when {
    Math.abs(v) >= 1000 -> String.format(java.util.Locale.US, "%.1fk", v / 1000).replace(".0k", "k")
    else -> plainNumber(v)
}

/** A whole number as an integer, anything else with up to two decimals and no trailing zeros: 3, 1.25, 0.5. */
fun plainNumber(v: Double): String =
    if (v == Math.rint(v)) v.toLong().toString()
    else String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

@Composable
fun ChartLegend(items: List<Pair<String, Color>>, modifier: Modifier = Modifier) {
    Row(modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (name, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(10.dp)) { drawCircle(color) }
                Text(name, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun ChartEmpty(message: String, height: Dp = 120.dp) {
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        Subtle(message, size = 14)
    }
}

/**
 * Shared frame for canvas charts: tracks the hovered slot, draws through [draw] and shows a tooltip box on the
 * side away from the pointer. [snap] picks the nearest point (lines) instead of the slot under the pointer (bars).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun HoverChart(
    height: Dp, count: Int, leftPad: Dp, rightPad: Dp, snap: Boolean, description: String,
    tooltip: (Int) -> String, external: Int?, onHover: ((Int?) -> Unit)?, draw: DrawScope.(hover: Int?) -> Unit,
) {
    var hover by remember { mutableStateOf<Int?>(null) }
    var widthPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val l = with(density) { leftPad.toPx() }
    val r = with(density) { rightPad.toPx() }
    Box(
        Modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = description }
            .onSizeChanged { widthPx = it.width }
            .onPointerEvent(PointerEventType.Move) { e ->
                val x = e.changes.first().position.x
                val plotW = widthPx - l - r
                hover = if (count == 0 || plotW <= 0f) null else {
                    val pos = (x - l) / plotW
                    if (snap) Math.round(pos * (count - 1).coerceAtLeast(1)).toInt().coerceIn(0, count - 1)
                    else (pos * count).toInt().coerceIn(0, count - 1)
                }
                onHover?.invoke(hover)
            }
            .onPointerEvent(PointerEventType.Exit) { hover = null; onHover?.invoke(null) },
    ) {
        val shown = hover ?: external
        Canvas(Modifier.fillMaxSize()) { draw(shown) }
        shown?.let { i ->
            Box(
                Modifier.align(if (i < count / 2) Alignment.TopEnd else Alignment.TopStart).padding(start = leftPad + 4.dp, end = 8.dp)
                    .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(8.dp)).padding(8.dp),
            ) {
                Text(tooltip(i), fontSize = 12.sp, color = MaterialTheme.colorScheme.inverseOnSurface)
            }
        }
    }
}

private fun DrawScope.gridAndLabels(
    left: Float, top: Float, plotW: Float, plotH: Float, max: Double, steps: Int,
    measurer: androidx.compose.ui.text.TextMeasurer, label: Color, grid: Color, fmt: (Double) -> String,
) {
    for (i in 0..steps) {
        val v = max * i / steps
        val y = top + plotH - plotH * (v / max).toFloat()
        drawLine(grid, Offset(left, y), Offset(left + plotW, y), strokeWidth = 1f)
        drawText(measurer, fmt(v), Offset(0f, y - 8.dp.toPx()), TextStyle(color = label, fontSize = 10.sp))
    }
}

/** A tiny trend line with no axes; the last point is marked. */
@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier = Modifier, height: Dp = 44.dp, description: String = "Trend") {
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = description }) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 0.0).coerceAtLeast(1e-9)
        val pad = 4.dp.toPx()
        val w = size.width - 2 * pad
        val h = size.height - 2 * pad
        fun x(i: Int) = pad + w * i / (values.size - 1)
        fun y(v: Double) = pad + h - h * (v / max).toFloat()
        val path = Path()
        values.forEachIndexed { i, v -> if (i == 0) path.moveTo(x(i), y(v)) else path.lineTo(x(i), y(v)) }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(color, 3.5.dp.toPx(), Offset(x(values.size - 1), y(values.last())))
    }
}

/** Bars grouped per label, one bar per series. */
@Composable
fun GroupedBarChart(
    labels: List<String>, series: List<Series>, modifier: Modifier = Modifier, height: Dp = 240.dp,
    labelEvery: Int = 1, format: (Double) -> String = { compact(it) }, emptyText: String = "No data yet.",
    markIndex: Int? = null, tipFormat: ((Double) -> String)? = null, hoverIndex: Int? = null, onHover: ((Int?) -> Unit)? = null,
) {
    val max = series.flatMap { it.values }.filterNotNull().maxOrNull() ?: 0.0
    if (labels.isEmpty() || max <= 0.0) {
        ChartEmpty(emptyText)
        return
    }
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val markColor = ThemePrimary
    val grid = MaterialTheme.colorScheme.surfaceVariant
    val top = niceMax(max)
    val summary = "Bar chart of " + series.joinToString(" and ") { it.name } + " across " + labels.size + " periods"
    HoverChart(
        height = height, count = labels.size, leftPad = 44.dp, rightPad = 0.dp, snap = false, description = summary, external = hoverIndex, onHover = onHover,
        tooltip = { i -> labels[i] + "\n" + series.joinToString("\n") { s -> s.name + ": " + (s.values.getOrNull(i)?.let(tipFormat ?: format) ?: "-") } },
    ) { hover ->
        val left = 44.dp.toPx()
        val bottom = 26.dp.toPx()
        val topPad = 8.dp.toPx()
        val plotW = size.width - left
        val plotH = size.height - bottom - topPad
        gridAndLabels(left, topPad, plotW, plotH, top, 4, measurer, labelColor, grid, format)
        val slot = plotW / labels.size
        val barW = (slot * 0.7f / series.size).coerceAtMost(22.dp.toPx())
        labels.forEachIndexed { i, label ->
            val cx = left + slot * i + slot / 2
            if (hover == i) drawRect(grid.copy(alpha = 0.5f), Offset(left + slot * i, topPad), Size(slot, plotH))
            series.forEachIndexed { si, s ->
                val v = s.values.getOrNull(i) ?: return@forEachIndexed
                val bh = plotH * (v / top).toFloat()
                val x = cx - barW * series.size / 2 + barW * si
                drawRect(s.color, Offset(x, topPad + plotH - bh), Size(barW - 1f, bh))
            }
            if (markIndex == i) drawLine(markColor, Offset(cx, topPad), Offset(cx, topPad + plotH), strokeWidth = 2f)
            if (i % labelEvery == 0) {
                axisLabel(measurer, label, cx - 14.dp.toPx(), size.height - bottom + 6.dp.toPx(), labelColor)
            }
        }
    }
}

/** An x-axis label on one line, moved left when it would run past the chart's edge. */
internal fun DrawScope.axisLabel(measurer: androidx.compose.ui.text.TextMeasurer, text: String, x: Float, y: Float, color: Color) {
    val label = measurer.measure(text, TextStyle(color = color, fontSize = 10.sp), softWrap = false, maxLines = 1)
    drawText(label, topLeft = Offset(x.coerceAtMost(size.width - label.size.width).coerceAtLeast(0f), y))
}

/** One or more lines over shared x labels. Null values break a line; dashed series draw as a projection. */
@Composable
fun LineChart(
    labels: List<String>, series: List<Series>, modifier: Modifier = Modifier, height: Dp = 240.dp,
    labelEvery: Int = 1, format: (Double) -> String = { compact(it) }, emptyText: String = "No data yet.",
    markIndex: Int? = null, tipFormat: ((Double) -> String)? = null, hoverIndex: Int? = null, onHover: ((Int?) -> Unit)? = null,
) {
    val max = series.flatMap { it.values }.filterNotNull().maxOrNull() ?: 0.0
    if (labels.size < 2 || max <= 0.0) {
        ChartEmpty(emptyText)
        return
    }
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val markColor = ThemePrimary
    val grid = MaterialTheme.colorScheme.surfaceVariant
    val top = niceMax(max)
    val summary = "Line chart of " + series.joinToString(" and ") { it.name } + " across " + labels.size + " points"
    HoverChart(
        height = height, count = labels.size, leftPad = 44.dp, rightPad = 8.dp, snap = true, description = summary, external = hoverIndex, onHover = onHover,
        tooltip = { i -> labels[i] + "\n" + series.joinToString("\n") { s -> s.name + ": " + (s.values.getOrNull(i)?.let(tipFormat ?: format) ?: "-") } },
    ) { hover ->
        val left = 44.dp.toPx()
        val bottom = 26.dp.toPx()
        val topPad = 8.dp.toPx()
        val plotW = size.width - left - 8.dp.toPx()
        val plotH = size.height - bottom - topPad
        gridAndLabels(left, topPad, plotW, plotH, top, 4, measurer, labelColor, grid, format)
        fun x(i: Int) = left + plotW * i / (labels.size - 1)
        fun y(v: Double) = topPad + plotH - plotH * (v / top).toFloat()
        series.forEach { s ->
            val path = Path()
            var open = false
            s.values.forEachIndexed { i, v ->
                if (v == null) {
                    open = false
                } else if (!open) {
                    path.moveTo(x(i), y(v))
                    open = true
                } else {
                    path.lineTo(x(i), y(v))
                }
            }
            val effect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null
            drawPath(path, s.color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, pathEffect = effect))
        }
        if (markIndex != null) drawLine(markColor, Offset(x(markIndex), topPad), Offset(x(markIndex), topPad + plotH), strokeWidth = 2f)
        if (hover != null) {
            drawLine(labelColor.copy(alpha = 0.5f), Offset(x(hover), topPad), Offset(x(hover), topPad + plotH), strokeWidth = 1f)
            series.forEach { s -> s.values.getOrNull(hover)?.let { drawCircle(s.color, 5.dp.toPx(), Offset(x(hover), y(it))) } }
        }
        labels.forEachIndexed { i, label ->
            if (i % labelEvery == 0) {
                axisLabel(measurer, label, x(i) - 14.dp.toPx(), size.height - bottom + 6.dp.toPx(), labelColor)
            }
        }
    }
}

/** Share of a total as a ring with a center label, and a legend that carries the exact values. */
@Composable
fun DonutChart(
    slices: List<Pair<String, Double>>, centerLabel: String, modifier: Modifier = Modifier,
    format: (Double) -> String = { compact(it) }, emptyText: String = "No data yet.",
) {
    val data = slices.filter { it.second > 0 }
    val total = data.sumOf { it.second }
    if (total <= 0.0) {
        ChartEmpty(emptyText)
        return
    }
    val colors = data.indices.map { ChartPalette[it % ChartPalette.size] }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Box(Modifier.size(170.dp).semantics { contentDescription = "Donut chart, total " + format(total) }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 26.dp.toPx()
                val inset = stroke / 2
                var start = -90f
                data.forEachIndexed { i, (_, v) ->
                    val sweep = (v / total * 360.0).toFloat()
                    drawArc(
                        colors[i], start, (sweep - 1.5f).coerceAtLeast(0.5f), useCenter = false,
                        topLeft = Offset(inset, inset), size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(width = stroke),
                    )
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(centerLabel, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Subtle("Total", size = 11)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            data.forEachIndexed { i, (name, v) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(10.dp)) { drawCircle(colors[i]) }
                    Text(name, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp).weight(1f))
                    Text(format(v), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Subtle((100 * v / total).toInt().toString() + "%", modifier = Modifier.padding(start = 10.dp), size = 12)
                }
            }
        }
    }
}

/** One row of HBarList: a bar for value against max, with a tick at marker (the plan). */
data class HBarRow(
    val label: String, val value: Double, val max: Double, val marker: Double?,
    val color: Color, val trailing: String, val badge: String? = null,
)

@Composable
fun HBarList(rows: List<HBarRow>, emptyText: String = "Nothing to show yet.") {
    if (rows.isEmpty()) {
        ChartEmpty(emptyText)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        rows.forEach { r ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.label, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    r.badge?.let {
                        Text(it, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = r.color, modifier = Modifier.padding(end = 10.dp))
                    }
                    Subtle(r.trailing, size = 12)
                }
                Box(Modifier.padding(top = 6.dp).semantics { contentDescription = r.label + " " + r.trailing }) {
                    Bar((r.value / r.max.coerceAtLeast(1e-9)).toFloat(), r.color)
                    r.marker?.let { m ->
                        val f = (m / r.max.coerceAtLeast(1e-9)).toFloat().coerceIn(0f, 1f)
                        val tick = MaterialTheme.colorScheme.onSurface
                        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                            drawLine(tick, Offset(size.width * f, -2.dp.toPx()), Offset(size.width * f, size.height + 2.dp.toPx()), strokeWidth = 2.dp.toPx())
                        }
                    }
                }
            }
        }
    }
}

/** A week-by-weekday grid like a contribution graph. Darker means more done that day. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CalendarHeatmap(counts: Map<LocalDate, Int>, today: LocalDate, weeks: Int = 14, unit: String = "task") {
    if (counts.values.sum() == 0) {
        ChartEmpty("Completed tasks will fill this in as you finish them.")
        return
    }
    var hovered by remember { mutableStateOf<LocalDate?>(null) }
    val max = counts.values.maxOrNull() ?: 1
    // Columns are plan weeks, Saturday to Friday, like the rest of the app.
    val weekStart = today.minusDays(((today.dayOfWeek.value + 1) % 7).toLong())
    val firstDay = weekStart.minusWeeks((weeks - 1).toLong())
    val base = MaterialTheme.colorScheme.surfaceVariant
    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (w in 0 until weeks) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (d in 0 until 7) {
                        val date = firstDay.plusDays((w * 7 + d).toLong())
                        val n = if (date.isAfter(today)) -1 else counts[date] ?: 0
                        val color = when {
                            n < 0 -> Color.Transparent
                            n == 0 -> base
                            else -> ThemeSecondary.copy(alpha = 0.25f + 0.75f * n / max)
                        }
                        Box(
                            Modifier.size(18.dp).background(color, RoundedCornerShape(4.dp))
                                .onPointerEvent(PointerEventType.Enter) { if (n >= 0) hovered = date }
                                .onPointerEvent(PointerEventType.Exit) { if (hovered == date) hovered = null },
                        )
                    }
                }
            }
        }
        val h = hovered
        Subtle(
            if (h == null) "Hover a square to see that day." else fmtDay(h.toEpochDay()) + ": " + plural(counts[h] ?: 0, unit) + " done",
            modifier = Modifier.padding(top = 10.dp), size = 12,
        )
    }
}
