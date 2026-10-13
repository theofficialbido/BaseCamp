package com.bido.todo.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncJsonTest {
    private val task = SyncTask(
        id = 7, planItemId = "w01-2026-10-17-0", title = "Study 1h: Command line basics", dueDay = 20_000,
        done = true, completedDay = 20_001, category = "P1 Linux and command line", kind = "STUDY",
        plannedMinutes = 60, refs = listOf("R01"), weekNo = 1, phaseId = "P1",
    )

    @Test
    fun roundTripsATaskAndMetadata() {
        val snap = SyncSnapshot("Pixel", 1_700_000_000_000, 20_001, 12, listOf(task), plan = null)
        val back = SyncJson.decode(SyncJson.encode(snap))
        assertEquals(snap, back)
        assertNull(back.plan)
    }

    @Test
    fun keepsNullsForOrdinaryTasks() {
        val plain = SyncTask(1, null, "Buy milk", 5, false, null, null, null, null, emptyList(), null, null)
        val back = SyncJson.decode(SyncJson.encode(SyncSnapshot("p", 1, 5, 0, listOf(plain), null)))
        assertEquals(plain, back.tasks.single())
        assertTrue(!back.tasks.single().isPlan)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownVersions() {
        SyncJson.decode("""{"version":99,"generatedAt":1,"today":1,"tasks":[]}""")
    }
}
