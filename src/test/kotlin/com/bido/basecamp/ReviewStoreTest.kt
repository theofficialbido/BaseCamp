package com.bido.basecamp

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReviewStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun aReviewFileWithABadWeekIsSkipped() {
        val dir = DataDir(tmp.newFolder("data"))
        dir.reviewsDir.mkdirs()
        ReviewStore.save(dir, WeeklyReview("2026-11-28", null, 3.0, 4, "", "", "", "", "", "x"))
        File(dir.reviewsDir, "bad.json").writeText(
            """{"weekStart":"not a date","planWeekNo":null,"hoursDone":1.0,"energy":3}""",
        )
        assertEquals(listOf("2026-11-28"), ReviewStore.load(dir).map { it.weekStart })
    }
}
