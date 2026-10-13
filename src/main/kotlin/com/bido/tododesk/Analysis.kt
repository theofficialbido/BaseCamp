package com.bido.tododesk

import com.bido.todo.data.StudyPlan
import com.bido.todo.sync.SyncSnapshot
import com.bido.todo.sync.SyncTask
import java.time.LocalDate

enum class TrackStatus(val label: String) {
    NO_PLAN("No plan yet"),
    NOT_STARTED("Not started"),
    ON_TRACK("On track"),
    SLIGHTLY_BEHIND("Slightly behind"),
    BEHIND("Behind"),
}

data class PhaseStat(
    val id: String,
    val name: String,
    val tasks: Int,
    val doneTasks: Int,
    val plannedMinutes: Int,
    val doneMinutes: Int,
    val startDay: Long?,
    val endDay: Long?,
) {
    val fraction: Float get() = if (plannedMinutes > 0) doneMinutes / plannedMinutes.toFloat() else 0f
    val finished: Boolean get() = tasks > 0 && doneTasks == tasks
}

data class MilestoneStat(val id: String, val doneWhen: String, val dueDay: Long, val done: Boolean)

data class WeekStat(
    val weekStart: Long,
    val weekNo: Int?,
    val plannedMinutes: Int,
    val doneMinutes: Int,
    val cumulativePlanned: Int,
    val cumulativeDone: Int,
)

data class Analysis(
    val status: TrackStatus,
    val today: Long,
    val totalTasks: Int,
    val doneTasks: Int,
    val plannedMinutes: Int,
    val doneMinutes: Int,
    val overdueTasks: List<SyncTask>,
    val overdueMinutes: Int,
    val weeksBehind: Int,
    val examDay: Long?,
    val shiftedExamDay: Long?,
    val daysToExam: Long?,
    val thisWeek: WeekStat?,
    val phases: List<PhaseStat>,
    val milestones: List<MilestoneStat>,
    val weeks: List<WeekStat>,
    val nextUp: List<SyncTask>,
) {
    val percentDone: Int get() = if (plannedMinutes > 0) (100L * doneMinutes / plannedMinutes).toInt() else 0
}

object Analyzer {
    /** Overdue work up to this many minutes still counts as on track (the plan's daily slack). */
    const val ON_TRACK_SLACK_MIN = 120
    /** One normal plan week is 13 h; up to a week of overdue work is "slightly behind". */
    const val WEEK_MIN = 13 * 60

    /** Saturday that starts the plan week containing [day] (weeks run Saturday to Friday). */
    fun weekStart(day: Long): Long {
        val dow = LocalDate.ofEpochDay(day).dayOfWeek.value // Mon=1 .. Sun=7
        return day - ((dow + 1) % 7)
    }

    fun analyze(snapshot: SyncSnapshot?, today: Long): Analysis {
        val tasks = snapshot?.tasks.orEmpty()
        val plan: StudyPlan? = snapshot?.plan
        val activities = tasks.filter { it.isPlan && !it.isMilestone }
        val milestoneTasks = tasks.filter { it.isMilestone }

        val planned = activities.sumOf { it.plannedMinutes ?: 0 }
        val done = activities.filter { it.done }.sumOf { it.plannedMinutes ?: 0 }
        val overdue = activities.filter { !it.done && it.dueDay < today }.sortedBy { it.dueDay }
        val overdueMin = overdue.sumOf { it.plannedMinutes ?: 0 }
        val firstDue = activities.minOfOrNull { it.dueDay }

        val status = when {
            activities.isEmpty() -> TrackStatus.NO_PLAN
            done == 0 && firstDue != null && today < firstDue -> TrackStatus.NOT_STARTED
            overdueMin <= ON_TRACK_SLACK_MIN -> TrackStatus.ON_TRACK
            overdueMin <= WEEK_MIN -> TrackStatus.SLIGHTLY_BEHIND
            else -> TrackStatus.BEHIND
        }
        val weeksBehind = if (overdueMin <= ON_TRACK_SLACK_MIN) 0 else (overdueMin + WEEK_MIN - 1) / WEEK_MIN

        val phaseIds = (plan?.phases?.map { it.id }.orEmpty() + activities.mapNotNull { it.phaseId }).distinct().sorted()
        val phases = phaseIds.mapNotNull { id ->
            val own = activities.filter { it.phaseId == id }
            if (own.isEmpty()) return@mapNotNull null
            PhaseStat(
                id = id,
                name = plan?.categoryName(id) ?: id,
                tasks = own.size,
                doneTasks = own.count { it.done },
                plannedMinutes = own.sumOf { it.plannedMinutes ?: 0 },
                doneMinutes = own.filter { it.done }.sumOf { it.plannedMinutes ?: 0 },
                startDay = own.minOf { it.dueDay },
                endDay = own.maxOf { it.dueDay },
            )
        }

        val milestones = milestoneTasks.map {
            val id = it.planItemId?.removePrefix("ms-") ?: "?"
            val text = plan?.milestones?.firstOrNull { m -> m.id == id }?.doneWhen
                ?: it.title.substringAfter(": ", it.title)
            MilestoneStat(id, text, it.dueDay, it.done)
        }.sortedBy { it.dueDay }

        var cumPlanned = 0
        var cumDone = 0
        val weeks = activities.groupBy { weekStart(it.dueDay) }.toSortedMap().map { (ws, list) ->
            val p = list.sumOf { it.plannedMinutes ?: 0 }
            val d = list.filter { it.done }.sumOf { it.plannedMinutes ?: 0 }
            cumPlanned += p
            cumDone += d
            WeekStat(ws, list.firstNotNullOfOrNull { it.weekNo }, p, d, cumPlanned, cumDone)
        }
        val thisWeekStart = weekStart(today)

        val examDay = milestones.firstOrNull { it.id == "EXAM" }?.dueDay
        return Analysis(
            status = status,
            today = today,
            totalTasks = activities.size,
            doneTasks = activities.count { it.done },
            plannedMinutes = planned,
            doneMinutes = done,
            overdueTasks = overdue,
            overdueMinutes = overdueMin,
            weeksBehind = weeksBehind,
            examDay = examDay,
            shiftedExamDay = if (examDay != null && weeksBehind > 0) examDay + 7L * weeksBehind else null,
            daysToExam = examDay?.let { it - today },
            thisWeek = weeks.firstOrNull { it.weekStart == thisWeekStart },
            phases = phases,
            milestones = milestones,
            weeks = weeks,
            nextUp = tasks.filter { !it.done && it.dueDay >= today && !it.isMilestone }
                .sortedWith(compareBy({ it.dueDay }, { it.id })).take(8),
        )
    }

    fun summary(a: Analysis, date: LocalDate): DaySummary = DaySummary(
        date = date.toString(),
        tasksDone = a.doneTasks, tasksTotal = a.totalTasks,
        minutesDone = a.doneMinutes, minutesPlanned = a.plannedMinutes,
        overdueMinutes = a.overdueMinutes,
    )
}

fun formatMinutes(min: Int): String {
    if (min <= 0) return "0h"
    val h = min / 60
    val m = min % 60
    return when {
        h == 0 -> "${m}m"
        m == 0 -> "${h}h"
        else -> "${h}h ${m}m"
    }
}
