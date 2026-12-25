package app.basecamp

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun kept(dir: DataDir, file: File) = dir.root.listFiles()!!.filter { it.name.startsWith(file.name + ".bad-") }

    @Test fun unreadableHistoryIsKeptBeforeTheNextDayReplacesIt() {
        val dir = DataDir(tmp.newFolder("data"))
        dir.historyFile.writeText("[{\"date\":\"2026-10-01\",")   // cut off mid-write
        assertEquals(emptyList<DaySummary>(), HistoryStore.load(dir))
        HistoryStore.upsert(dir, DaySummary("2026-10-02", 1, 2, 60, 120, 0))
        assertEquals(listOf("2026-10-02"), HistoryStore.load(dir).map { it.date })
        assertEquals("[{\"date\":\"2026-10-01\",", kept(dir, dir.historyFile).single().readText())
    }

    @Test fun unreadableReviewDraftsSurviveClosing() {
        val dir = DataDir(tmp.newFolder("data"))
        dir.reviewDraftsFile.writeText("{\"20000\":{\"hours\":\"3\"")   // cut off
        assertEquals(emptyMap<Long, ReviewDraft>(), ReviewStore.loadDrafts(dir))
        ReviewStore.saveDrafts(dir, emptyMap())   // what closing the app does
        assertEquals("{\"20000\":{\"hours\":\"3\"", kept(dir, dir.reviewDraftsFile).single().readText())
    }

    @Test fun onlyOneCopyHoldsTheInstanceLock() {
        val file = File(tmp.newFolder("lock"), "instance.lock")
        val first = InstanceLock.acquire(file, waitMs = 0)!!
        assertEquals(null, InstanceLock.acquire(file, waitMs = 0))
        first.release()
        InstanceLock.acquire(file, waitMs = 0)!!.release()
    }

    @Test fun portfolioItemsThatCannotBeReadAreKeptInACopy() {
        val dir = DataDir(tmp.newFolder("data"))
        val text = """[{"id":"a","title":"A","kind":"PROJECT","status":"IDEA"},{"id":"b","title":"B","kind":"FROM_THE_FUTURE","status":"IDEA"}]"""
        dir.portfolioFile.writeText(text)
        val items = PortfolioStore.load(dir)
        assertEquals(listOf("a"), items.map { it.id })
        PortfolioStore.load(dir)   // reading it again does not pile up copies
        PortfolioStore.save(dir, items)
        assertEquals(text, kept(dir, dir.portfolioFile).single().readText())
    }
}
