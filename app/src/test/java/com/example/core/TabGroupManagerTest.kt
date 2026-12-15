package com.example.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TabGroupManagerTest {

    @Test
    fun `open link in group auto-creates host group and places tab after source`() {
        val initial = TabClusterState(
            tabs = listOf(
                BrowserTab(id = "t1", url = "https://www.nasa.gov/missions", title = "NASA"),
                BrowserTab(id = "t2", url = "https://wikipedia.org", title = "Wiki")
            ),
            groups = emptyList(),
            activeTabId = "t1"
        )

        val next = TabGroupManager.openLinkInGroup(
            state = initial,
            sourceTabId = "t1",
            url = "https://www.nasa.gov/artemis",
            newTabId = "t3",
            newGroupId = "g1"
        )

        assertEquals(listOf("t1", "t3", "t2"), next.tabs.map { it.id })
        assertEquals("t1", next.activeTabId)
        assertEquals(1, next.groups.size)
        val group = next.groups.first()
        assertEquals("nasa.gov", group.name)
        assertEquals("g1", next.tabs[0].groupId)
        assertEquals("g1", next.tabs[1].groupId)
        assertNull(next.tabs[2].groupId)
    }

    @Test
    fun `open link in existing group reuses group and cycles tabs`() {
        val state = TabClusterState(
            tabs = listOf(
                BrowserTab(id = "t1", url = "https://space.com", groupId = "g1"),
                BrowserTab(id = "t2", url = "https://space.com/news", groupId = "g1")
            ),
            groups = listOf(TabGroup(id = "g1", name = "space.com", color = GroupColor.LUNAR_CYAN, isPrivate = false)),
            activeTabId = "t1"
        )

        val withThird = TabGroupManager.openLinkInGroup(state, "t1", "https://space.com/moon", newTabId = "t3")
        assertEquals(listOf("t1", "t3", "t2"), withThird.tabs.map { it.id })
        assertTrue(withThird.tabs.all { it.groupId == "g1" })

        val cycled1 = TabGroupManager.cycleGroupTab(withThird, "t1")
        assertEquals("t3", cycled1.activeTabId)
        val cycled2 = TabGroupManager.cycleGroupTab(cycled1, "t3")
        assertEquals("t2", cycled2.activeTabId)
        val cycled3 = TabGroupManager.cycleGroupTab(cycled2, "t2")
        assertEquals("t1", cycled3.activeTabId)
    }

    @Test
    fun `ungroup clears groupId and removes group while keeping tabs`() {
        val state = TabClusterState(
            tabs = listOf(BrowserTab(id = "t1", url = "https://nasa.gov", groupId = "g1")),
            groups = listOf(TabGroup("g1", "nasa.gov", GroupColor.NEBULA_VIOLET, false)),
            activeTabId = "t1"
        )
        val ungrouped = TabGroupManager.ungroup(state, "g1")
        assertTrue(ungrouped.groups.isEmpty())
        assertNull(ungrouped.tabs.first().groupId)
        assertNotNull(ungrouped.activeTabId)
    }
}
