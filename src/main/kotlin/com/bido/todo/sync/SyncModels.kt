package com.bido.todo.sync

import com.bido.todo.data.StudyPlan
import org.json.JSONArray
import org.json.JSONObject

/** One task as the phone reports it to the laptop. Dates are epoch days (LocalDate.toEpochDay()). */
data class SyncTask(
    val id: Long,
    val planItemId: String?,
    val title: String,
    val dueDay: Long,
    val done: Boolean,
    val completedDay: Long?,
    val category: String?,
    val kind: String?,
    val plannedMinutes: Int?,
    val refs: List<String>,
    val weekNo: Int?,
    val phaseId: String?,
) {
    val isPlan: Boolean get() = planItemId != null
    val isMilestone: Boolean get() = kind == "MILESTONE"
}

/** Everything the laptop needs to know, sent as one JSON document each sync. */
data class SyncSnapshot(
    val device: String,
    /** Epoch millis on the phone when the snapshot was taken. */
    val generatedAt: Long,
    /** The phone's "today" as an epoch day. */
    val today: Long,
    val allTimeDone: Int,
    val tasks: List<SyncTask>,
    /** The study plan in use, or null when no plan has been loaded. */
    val plan: StudyPlan?,
) {
    companion object {
        const val VERSION = 1
    }
}

object SyncJson {
    fun encode(s: SyncSnapshot): String {
        val root = JSONObject()
        root.put("version", SyncSnapshot.VERSION)
        root.put("device", s.device)
        root.put("generatedAt", s.generatedAt)
        root.put("today", s.today)
        root.put("allTimeDone", s.allTimeDone)
        val tasks = JSONArray()
        for (t in s.tasks) {
            val o = JSONObject()
            o.put("id", t.id)
            o.put("planItemId", t.planItemId ?: JSONObject.NULL)
            o.put("title", t.title)
            o.put("dueDay", t.dueDay)
            o.put("done", t.done)
            o.put("completedDay", t.completedDay ?: JSONObject.NULL)
            o.put("category", t.category ?: JSONObject.NULL)
            o.put("kind", t.kind ?: JSONObject.NULL)
            o.put("plannedMinutes", t.plannedMinutes ?: JSONObject.NULL)
            o.put("refs", JSONArray(t.refs))
            o.put("weekNo", t.weekNo ?: JSONObject.NULL)
            o.put("phaseId", t.phaseId ?: JSONObject.NULL)
            tasks.put(o)
        }
        root.put("tasks", tasks)
        root.put("plan", s.plan?.let { JSONObject(it.toJson()) } ?: JSONObject.NULL)
        return root.toString()
    }

    fun decode(text: String): SyncSnapshot {
        val root = JSONObject(text)
        val version = root.optInt("version", 0)
        require(version in 1..SyncSnapshot.VERSION) { "Unsupported sync version $version" }
        val arr = root.getJSONArray("tasks")
        val tasks = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val refs = o.optJSONArray("refs")
            SyncTask(
                id = o.getLong("id"),
                planItemId = o.optStringOrNull("planItemId"),
                title = o.getString("title"),
                dueDay = o.getLong("dueDay"),
                done = o.getBoolean("done"),
                completedDay = if (o.isNull("completedDay")) null else o.getLong("completedDay"),
                category = o.optStringOrNull("category"),
                kind = o.optStringOrNull("kind"),
                plannedMinutes = if (o.isNull("plannedMinutes")) null else o.getInt("plannedMinutes"),
                refs = if (refs == null) emptyList() else (0 until refs.length()).map { refs.getString(it) },
                weekNo = if (o.isNull("weekNo")) null else o.getInt("weekNo"),
                phaseId = o.optStringOrNull("phaseId"),
            )
        }
        val plan = if (root.isNull("plan")) null else StudyPlan.parse(root.getJSONObject("plan").toString())
        return SyncSnapshot(
            device = root.optString("device", "phone"),
            generatedAt = root.getLong("generatedAt"),
            today = root.getLong("today"),
            allTimeDone = root.optInt("allTimeDone", 0),
            tasks = tasks,
            plan = plan,
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else getString(key)
}
