package app.basecamp

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeAttentionTest {
    @Test fun aWarningFixedInSettingsStillBelongsToItsProject() {
        val stale = Attention("ToDo phone is stale", Warn, Page.SETTINGS, project = Page.TASKS)
        val over = Attention("Food is over plan", Bad, Page.BUDGET, 0)
        val own = Attention("BaseCamp has changed", Warn, Page.SETTINGS)
        val all = listOf(stale, over, own)
        assertEquals(listOf(stale), all.about(Page.TASKS))
        assertEquals(listOf(over), all.about(Page.BUDGET))
        assertEquals(all, all.about(null))
    }
}
