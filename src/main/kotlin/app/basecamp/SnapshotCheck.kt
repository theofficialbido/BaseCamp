package app.basecamp

import app.todo.sync.SyncSnapshot

/** Epoch days from 1900, the earliest day the ToDo app accepts, to about 2240. */
private val TASK_DAYS = -25_567L..100_000L

/**
 * The snapshot, if its days are real calendar days. The dashboard turns them into dates while it draws, so one wild
 * number that got stored would stop BaseCamp opening.
 */
internal fun SyncSnapshot.checked(): SyncSnapshot {
    require(today in TASK_DAYS) { "today is not a date" }
    require(tasks.all { it.dueDay in TASK_DAYS && (it.completedDay ?: 0L) in TASK_DAYS }) { "a task has a day that is not a date" }
    return this
}
