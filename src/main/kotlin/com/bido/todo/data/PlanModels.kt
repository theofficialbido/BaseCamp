package com.bido.todo.data

import org.json.JSONArray
import org.json.JSONObject

data class PlanPhase(
    val id: String,
    val name: String,
    val plannedHours: Int,
    val practicePercent: Int,
    val goal: String,
    val proofOfWork: String,
    val fallback: String,
)

data class PlanMilestone(val id: String, val due: String, val week: Int, val doneWhen: String)

data class PlanItem(
    val id: String,
    val date: String,
    val kind: String,
    val minutes: Int,
    val text: String,
    val refs: List<String>,
    val weekNo: Int,
    val phaseId: String,
)

data class PlanReference(val code: String, val topic: String, val material: String, val link: String, val hours: Double)

/** The study plan exactly as extracted from the PDF by tools/extract_plan.ps1. */
data class StudyPlan(
    val title: String,
    val start: String,
    val end: String,
    val phases: List<PlanPhase>,
    val milestones: List<PlanMilestone>,
    val items: List<PlanItem>,
    val references: Map<String, PlanReference>,
) {
    /** Name used for the category of a phase's tasks, e.g. "P1 Linux and command line". */
    fun categoryName(phaseId: String): String {
        val name = phases.firstOrNull { it.id == phaseId }?.name
            ?: if (phaseId == "P0") "Kickoff" else null
        return if (name == null) phaseId else "$phaseId $name"
    }

    /** Same schema [parse] reads, so an imported plan can be stored and reloaded. */
    fun toJson(): String {
        val root = JSONObject()
        root.put("title", title)
        root.put("start", start)
        root.put("end", end)
        root.put("phases", JSONArray().also { arr ->
            phases.forEach { p ->
                arr.put(
                    JSONObject().put("id", p.id).put("name", p.name).put("plannedHours", p.plannedHours)
                        .put("practicePercent", p.practicePercent).put("goal", p.goal)
                        .put("proofOfWork", p.proofOfWork).put("fallback", p.fallback)
                )
            }
        })
        root.put("milestones", JSONArray().also { arr ->
            milestones.forEach { m ->
                arr.put(JSONObject().put("id", m.id).put("due", m.due).put("week", m.week).put("doneWhen", m.doneWhen))
            }
        })
        root.put("weeks", JSONArray().also { arr ->
            items.groupBy { it.weekNo }.toSortedMap().forEach { (n, list) ->
                arr.put(
                    JSONObject().put("n", n).put("phaseId", list.first().phaseId).put(
                        "items",
                        JSONArray().also { a ->
                            list.forEach { i ->
                                a.put(
                                    JSONObject().put("id", i.id).put("date", i.date).put("kind", i.kind)
                                        .put("minutes", i.minutes).put("text", i.text)
                                        .put("refs", JSONArray(i.refs))
                                )
                            }
                        },
                    )
                )
            }
        })
        root.put("references", JSONObject().also { o ->
            references.forEach { (code, r) ->
                o.put(
                    code,
                    JSONObject().put("topic", r.topic).put("material", r.material).put("link", r.link).put("hours", r.hours),
                )
            }
        })
        return root.toString()
    }

    companion object {
        fun parse(json: String): StudyPlan {
            val root = JSONObject(json)
            val phases = root.getJSONArray("phases").objects().map {
                PlanPhase(
                    id = it.getString("id"), name = it.getString("name"),
                    plannedHours = it.getInt("plannedHours"), practicePercent = it.getInt("practicePercent"),
                    goal = it.optString("goal"), proofOfWork = it.optString("proofOfWork"),
                    fallback = it.optString("fallback"),
                )
            }
            val milestones = root.getJSONArray("milestones").objects().map {
                PlanMilestone(it.getString("id"), it.getString("due"), it.getInt("week"), it.getString("doneWhen"))
            }
            val items = ArrayList<PlanItem>()
            for (w in root.getJSONArray("weeks").objects()) {
                val weekNo = w.getInt("n")
                val phaseId = w.getString("phaseId")
                for (i in w.getJSONArray("items").objects()) {
                    val refs = i.optJSONArray("refs")?.strings() ?: emptyList()
                    items += PlanItem(
                        id = i.getString("id"), date = i.getString("date"), kind = i.getString("kind"),
                        minutes = i.getInt("minutes"), text = i.getString("text"), refs = refs,
                        weekNo = weekNo, phaseId = phaseId,
                    )
                }
            }
            val refs = LinkedHashMap<String, PlanReference>()
            val refObj = root.getJSONObject("references")
            for (code in refObj.keys()) {
                val r = refObj.getJSONObject(code)
                refs[code] = PlanReference(
                    code, r.getString("topic"), r.getString("material"), r.optString("link"), r.optDouble("hours", 0.0),
                )
            }
            return StudyPlan(
                title = root.getString("title"), start = root.getString("start"), end = root.getString("end"),
                phases = phases, milestones = milestones, items = items, references = refs,
            )
        }

        private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }
        private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }
    }
}
