package dev.flux.browser.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserTabManagerTest {

    @Test
    fun enforcesHardFiveTabLimit() {
        val manager = BrowserTabManager()
        var state = manager.initialSnapshot()
        assertEquals(1, state.tabs.size)
        assertTrue(state.canOpenNewTab)

        repeat(4) {
            val result = manager.openNewTab(state)
            assertTrue(result is TabOpenResult.Opened)
            state = (result as TabOpenResult.Opened).snapshot
        }

        assertEquals(5, state.tabs.size)
        assertEquals("5/5", state.countLabel)
        assertFalse(state.canOpenNewTab)

        val blocked = manager.openNewTab(state)
        assertTrue(blocked is TabOpenResult.LimitReached)
        assertEquals(5, (blocked as TabOpenResult.LimitReached).snapshot.tabs.size)
    }

    @Test
    fun closesActiveTabAndSelectsNearestNeighbor() {
        val manager = BrowserTabManager()
        var state = manager.initialSnapshot() // tab-1
        state = (manager.openNewTab(state) as TabOpenResult.Opened).snapshot // tab-2
        state = (manager.openNewTab(state) as TabOpenResult.Opened).snapshot // tab-3
        state = manager.selectTab(state, "tab-2")

        val closed = manager.closeTab(state, "tab-2")
        assertEquals("tab-2", closed.closedTabId)
        assertEquals(listOf("tab-1", "tab-3"), closed.snapshot.tabs.map { it.id })
        assertEquals("tab-3", closed.snapshot.activeTabId)
    }

    @Test
    fun closingFinalTabResetsToFreshBlankTab() {
        val manager = BrowserTabManager()
        val initial = manager.initialSnapshot()
        val closed = manager.closeTab(initial, initial.activeTabId)

        assertEquals(1, closed.snapshot.tabs.size)
        assertTrue(closed.replacementTabId != null)
        assertEquals(closed.replacementTabId, closed.snapshot.activeTabId)
        assertEquals(null, closed.snapshot.activeTab.url)
    }

    @Test
    fun updatesSingleTabWithoutMutatingOthers() {
        val manager = BrowserTabManager()
        var state = manager.initialSnapshot()
        state = (manager.openNewTab(state) as TabOpenResult.Opened).snapshot

        state = manager.updateTab(state, "tab-1") {
            it.copy(title = "Docs", url = "https://example.org", isSecureHttps = true)
        }

        assertEquals("Docs", state.tabs[0].label)
        assertTrue(state.tabs[0].isSecureHttps)
        assertEquals("New Tab", state.tabs[1].label)
        assertFalse(state.tabs[1].isSecureHttps)
    }
}
