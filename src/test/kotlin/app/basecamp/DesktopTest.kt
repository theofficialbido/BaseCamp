package app.basecamp

import app.todo.data.PlanMilestone
import app.todo.data.PlanPhase
import app.todo.data.PlanReference
import app.todo.data.PlanItem
import app.todo.data.StudyPlan
import app.todo.sync.SyncJson
import app.todo.sync.SyncSnapshot
import app.todo.sync.SyncTask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

class DesktopTest {
    @get:Rule val tmp = TemporaryFolder()

    private val today = LocalDate.of(2026, 10, 21).toEpochDay() // a Wednesday

    private fun act(id: Long, dayOffset: Long, min: Int, done: Boolean, phase: String = "P1") = SyncTask(
        id = id, planItemId = "i$id", title = "Lab ${min / 60}h: task $id", dueDay = today + dayOffset, done = done,
        completedDay = if (done) today else null, category = "P1 Linux", kind = "LAB", plannedMinutes = min,
        refs = emptyList(), weekNo = 1, phaseId = phase,
    )

    private val plan = StudyPlan(
        title = "Test plan", start = "2026-10-17", end = "2027-08-26",
        phases = listOf(PlanPhase("P1", "Linux", 10, 90, "Learn Linux", "Write-up #1, Linux scripts", "")),
        milestones = listOf(PlanMilestone("EXAM", "2027-08-26", 45, "Pass the exam")),
        items = listOf(PlanItem("i1", "2026-10-17", "LAB", 60, "x", emptyList(), 1, "P1")),
        references = mapOf("R01" to PlanReference("R01", "Topic", "Material", "example.org", 1.0)),
    )

    private fun snapshot(tasks: List<SyncTask>) = SyncSnapshot("Pixel", 1_000, today, 7, tasks, plan)

    @Test
    fun weekStartIsSaturday() {
        val sat = LocalDate.of(2026, 10, 17).toEpochDay()
        assertEquals(sat, Analyzer.weekStart(today))
        assertEquals(sat, Analyzer.weekStart(sat))
        assertEquals(sat, Analyzer.weekStart(sat + 6))
        assertEquals(sat + 7, Analyzer.weekStart(sat + 7))
    }

    @Test
    fun statusFollowsOverdueHours() {
        fun status(vararg t: SyncTask) = Analyzer.analyze(snapshot(t.toList()), today).status
        assertEquals(TrackStatus.NO_PLAN, Analyzer.analyze(null, today).status)
        assertEquals(TrackStatus.ON_TRACK, status(act(1, -1, 60, false), act(2, 1, 120, false)))
        assertEquals(TrackStatus.SLIGHTLY_BEHIND, status(act(1, -2, 240, false)))
        assertEquals(TrackStatus.BEHIND, status(act(1, -2, 900, false)))
        assertEquals(TrackStatus.NOT_STARTED, status(act(1, 3, 120, false)))
    }

    @Test
    fun countsHoursWeeksAndPhases() {
        val a = Analyzer.analyze(
            snapshot(listOf(act(1, -3, 60, true), act(2, -1, 120, false), act(3, 2, 120, false), act(4, 10, 60, false))),
            today,
        )
        assertEquals(4, a.totalTasks)
        assertEquals(1, a.doneTasks)
        assertEquals(360, a.plannedMinutes)
        assertEquals(60, a.doneMinutes)
        assertEquals(120, a.overdueMinutes)
        assertEquals(1, a.phases.single().doneTasks)
        // today is Wed 21 Oct: week of Sat 17 Oct holds tasks 1-3 (days -3, -1, +2)
        assertEquals(300, a.thisWeek!!.plannedMinutes)
        assertEquals(60, a.thisWeek!!.doneMinutes)
        assertEquals(2, a.weeks.size)
        assertEquals(360, a.weeks.last().cumulativePlanned)
    }

    @Test
    fun suggestsShiftWhenFarBehind() {
        val a = Analyzer.analyze(snapshot(listOf(act(1, -10, 1600, false))), today)
        assertEquals(TrackStatus.BEHIND, a.status)
        assertEquals(3, a.weeksBehind) // 1600 min over 780 per week
    }

    @Test
    fun syncServerRequiresCodeAndAcceptsSnapshots() {
        val received = mutableListOf<SyncSnapshot>()
        val server = SyncServer(0, { "SECRET12" }) { received += it }
        server.start()
        try {
            val port = server.boundPort
            val body = SyncJson.encode(snapshot(listOf(act(1, 0, 60, false)))).toByteArray()

            fun post(code: String?): Int {
                val c = URL("http://127.0.0.1:$port/api/todo/sync").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                if (code != null) RequestSigner.headers(code, "POST", "/api/todo/sync", body).forEach { (k, v) -> c.setRequestProperty(k, v) }
                c.outputStream.use { it.write(body) }
                return c.responseCode
            }
            assertEquals(401, post(null))
            assertEquals(401, post("WRONG"))
            assertTrue(received.isEmpty())
            assertEquals(200, post("SECRET12"))
            assertEquals(1, received.size)
            assertEquals("Pixel", received[0].device)

            val bad = URL("http://127.0.0.1:$port/api/todo/sync").openConnection() as HttpURLConnection
            bad.requestMethod = "POST"
            bad.doOutput = true
            RequestSigner.headers("SECRET12", "POST", "/api/todo/sync", "not json".toByteArray()).forEach { (k, v) -> bad.setRequestProperty(k, v) }
            bad.outputStream.use { it.write("not json".toByteArray()) }
            assertEquals(400, bad.responseCode)
        } finally {
            server.stop()
        }
    }

    @Test
    fun appStateStoresSnapshotHistoryPortfolioAndMemory() {
        val dir = DataDir(tmp.newFolder("data"))
        val memory = tmp.newFolder("memory")
        File_settings(dir, memory.path)
        val app = AppState(dir, autoPollBudget = false)
        try {
            val s = snapshot(listOf(act(1, -1, 60, true), act(2, 1, 120, false)))
            app.receive(s)
            app.flush()

            assertTrue(dir.snapshotFile.exists())
            assertEquals(1, app.history.size)
            assertTrue(app.portfolio.any { it.title.contains("Linux scripts") })
            assertTrue(app.portfolio.any { it.title == "Write-up #1" })
            assertTrue(java.io.File(memory, "CLAUDE.md").exists())
            val progress = java.io.File(memory, "progress.md").readText()
            assertTrue(progress.contains("Status:"))
            assertTrue(progress.contains("Test plan") || progress.contains("Linux"))
            assertTrue(java.io.File(memory, "plan.md").readText().contains("Pass the exam"))
            assertTrue(java.io.File(memory, "history.csv").readText().lines().size >= 2)

            app.saveReview(
                WeeklyReview("2026-10-17", 1, 6.5, 4, "ok", "", "pipes", "", "scripts", "now")
            )
            app.flush()
            assertTrue(java.io.File(memory, "reviews.md").readText().contains("pipes"))
            assertEquals(1, ReviewStore.load(dir).size)

            // A second app instance reads everything back from disk.
            val again = AppState(dir, autoPollBudget = false)
            assertEquals(2, again.snapshot!!.tasks.size)
            assertFalse(again.portfolio.isEmpty())
            again.shutdown()
        } finally {
            app.shutdown()
        }
    }

    @Test
    fun choosingAFolderWithItsOwnFilesNeverOverwritesThem() {
        val project = tmp.newFolder("project")
        val own = java.io.File(project, "CLAUDE.md").apply { writeText("# My project rules") }
        val dir = DataDir(tmp.newFolder("data"))
        File_settings(dir, tmp.newFolder("memory").path)
        val app = AppState(dir, autoPollBudget = false, budgetDataDir = tmp.newFolder("budget").toPath())
        try {
            app.setMemoryDir(project.path)
            app.flush()
            assertEquals("# My project rules", own.readText())
            val notes = java.io.File(project, "BaseCamp Notes")
            assertEquals(notes.path, app.settings.memoryDir)
            assertTrue(java.io.File(notes, "CLAUDE.md").exists())
            // A folder BaseCamp wrote before is used as it is.
            assertEquals(notes, MemoryWriter.folderFor(notes))
        } finally {
            app.shutdown()
        }
    }

    @Test
    fun aFailedSaveIsReportedAndChangesNothing() {
        val dir = DataDir(tmp.newFolder("data"))
        File_settings(dir, tmp.newFolder("memory").path)
        val app = AppState(dir, autoPollBudget = false, budgetDataDir = tmp.newFolder("budget").toPath())
        try {
            // A folder with something in it cannot be replaced by a file, whoever runs the test.
            java.io.File(dir.portfolioFile, "x").mkdirs()
            val item = PortfolioItem("a", "A", PortfolioKind.PROJECT, PortfolioStatus.IDEA, "", "", "")
            assertFalse(app.savePortfolio(listOf(item)))
            assertTrue(app.portfolio.isEmpty())
            assertTrue(app.saveError!!.contains("portfolio"))
            dir.portfolioFile.deleteRecursively()
            assertTrue(app.savePortfolio(listOf(item)))
            assertEquals(null, app.saveError)
        } finally {
            app.shutdown()
        }
    }

    @Test
    fun unsavedReviewTextSurvivesARestartUntilItIsSaved() {
        val dir = DataDir(tmp.newFolder("data"))
        File_settings(dir, tmp.newFolder("memory").path)
        val budget = tmp.newFolder("budget").toPath()
        val week = LocalDate.of(2026, 10, 17).toEpochDay()
        val draft = ReviewDraft("4.5", 2, "ok", "", "pipes", "", "more")
        AppState(dir, autoPollBudget = false, budgetDataDir = budget).apply { reviewDrafts[week] = draft }.shutdown()
        val again = AppState(dir, autoPollBudget = false, budgetDataDir = budget)
        try {
            assertEquals(draft, again.reviewDrafts[week])
            assertTrue(again.saveReview(WeeklyReview("2026-10-17", 1, 4.5, 2, "ok", "", "pipes", "", "more", "now")))
            assertTrue(again.reviewDrafts.isEmpty())
            assertFalse(dir.reviewDraftsFile.exists())
        } finally {
            again.shutdown()
        }
    }

    @Test
    fun aHugeWriteUpNumberInThePlanDoesNotBreakSyncs() {
        val dir = DataDir(tmp.newFolder("data"))
        File_settings(dir, tmp.newFolder("memory").path)
        val app = AppState(dir, autoPollBudget = false)
        try {
            val odd = plan.copy(phases = listOf(PlanPhase("P1", "Linux", 10, 90, "Learn Linux", "Write-up #99999999999 and #3, Write-up #1-#99999999999", "")))
            app.receive(SyncSnapshot("Pixel", 1_000, today, 7, listOf(act(1, -1, 60, true)), odd))
            app.flush()
            assertEquals(listOf("Write-up #3"), app.portfolio.map { it.title })
        } finally {
            app.shutdown()
        }
    }

    @Test
    fun anUnreadableSettingsFileIsKeptBeforeDefaultsReplaceIt() {
        val dir = DataDir(tmp.newFolder("data"))
        dir.settingsFile.writeText("{\"token\":\"ABCDEFGHJKMNPQRS\",\"port\":")   // cut off mid-write
        val s = AppSettings.load(dir)
        assertEquals(AppSettings.DEFAULT_PORT, s.port)
        val kept = dir.root.listFiles()!!.filter { it.name.startsWith("settings.json.bad-") }
        assertEquals(1, kept.size)
        assertEquals("{\"token\":\"ABCDEFGHJKMNPQRS\",\"port\":", kept.single().readText())
    }

    @Suppress("FunctionName")
    private fun File_settings(dir: DataDir, memoryDir: String) {
        AppSettings("TESTCODE", 0, memoryDir, app.basecamp.theme.ThemeMode.LIGHT).save(dir)
    }
}
